import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Direction, Transaction } from '../../models/finance';
import { inr, paise, today } from '../../models/money';
import { FinanceStore } from '../../state/finance-store';
import { Details } from '../../shared/details';
import { entities, openEditor } from '../../shared/editor';
import { StateMessage } from '../../shared/state-message';

/** Searchable transaction ledger with mock manual entry and import review. */
@Component({
  imports: [MatButtonModule, MatInputModule, MatSelectModule, StateMessage],
  templateUrl: './transactions.html',
})
export class Transactions {
  readonly store = inject(FinanceStore);
  readonly inr = inr;
  readonly query = signal('');
  readonly direction = signal('');
  readonly source = signal('');
  readonly status = signal(inject(ActivatedRoute).snapshot.queryParamMap.get('status') === 'Pending' ? 'Pending' : '');
  readonly rows = computed(() => this.store.transactions().filter(row =>
    (!this.direction() || row.direction === this.direction()) &&
    (!this.source() || row.source === this.source()) &&
    (!this.status() || row.status === this.status()) &&
    [row.name, this.accountName(row.accountId), this.categoryName(row.categoryId)].some(
      value => value.toLowerCase().includes(this.query().trim().toLowerCase())),
  ));
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);

  /** Resolve the account's current display name. */
  accountName(id: string): string { return this.store.data().accounts.find(row => row.id === id)?.name ?? 'Unknown account'; }

  /** Resolve the category's current display name. */
  categoryName(id: string): string { return this.store.data().categories.find(row => row.id === id)?.name ?? 'Uncategorized'; }

  /** Show amounts, provenance and review status without modifying the ledger. */
  details(row: Transaction): void {
    this.dialog.open(Details, { width: '460px', data: { title: row.name, fields: [
      { label: 'Date', value: row.date }, { label: 'Account', value: this.accountName(row.accountId) },
      { label: 'Category', value: this.categoryName(row.categoryId) }, { label: 'Type', value: row.direction },
      { label: 'Gross amount', value: inr(row.amount) }, { label: 'Personal amount', value: inr(this.store.personalAmount(row)) },
      { label: 'Source', value: row.source }, { label: 'Status', value: row.status },
    ] } });
  }

  /** Open manual creation, edit, or explicit import review. */
  edit(row?: Transaction, review = false): void {
    const split = row ? this.store.splitFor(row.id) : undefined;
    openEditor(this.dialog, this.snack, {
      action: review ? 'Post transaction' : undefined,
      title: review ? 'Review and post transaction' : row ? 'Edit transaction' : 'Add transaction',
      fields: [
        { key: 'name', label: 'Description', value: row?.name },
        { key: 'date', label: 'Date', type: 'date', value: row?.date ?? today() },
        ...(!split ? [
          { key: 'amount', label: 'Amount (INR)', type: 'text', value: row ? String(row.amount / 100) : '' },
          { key: 'account', label: 'Account', options: entities(this.store.data().accounts), value: row?.accountId },
        ] : []),
        { key: 'category', label: 'Category', options: this.store.data().categories
          .filter(category => !split || category.direction === 'Expense')
          .map(category => ({ value: category.id, label: category.name + ' · ' + category.direction })), value: row?.categoryId },
      ],
      save: value => {
        const amount = split && row ? row.amount : paise(value['amount'] ?? '');
        const accountId = split && row ? row.accountId : value['account']!;
        const category = this.store.data().categories.find(item => item.id === value['category']);
        if (!Number.isSafeInteger(amount) || amount <= 0 || !category ||
          !this.store.data().accounts.some(account => account.id === accountId)) {
          throw new Error('Select an account and category, and enter a positive INR amount with up to two decimals.');
        }
        const direction: Direction = category.direction;
        this.store.save('transactions', {
          id: row?.id ?? crypto.randomUUID(), name: value['name']!, date: value['date']!,
          amount, accountId, categoryId: category.id, direction, source: row?.source ?? 'Manual',
          status: review ? 'Posted' : row?.status ?? 'Posted',
        });
      },
    });
  }
}
