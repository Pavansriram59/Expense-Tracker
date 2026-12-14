import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Account, AccountKind } from '../../models/finance';
import { inr, paise } from '../../models/money';
import { FinanceStore } from '../../state/finance-store';
import { Details } from '../../shared/details';
import { openEditor, options } from '../../shared/editor';
import { StateMessage } from '../../shared/state-message';

/** Accounts list, details and local create/edit actions. */
@Component({
  imports: [MatButtonModule, StateMessage],
  template: `
    <div class="page-head">
      <div><h1>Accounts</h1><p>Keep track of where your money lives.</p></div>
      <button mat-flat-button (click)="edit()">Add account</button>
    </div>
    <div class="cards">
      @for (row of store.data().accounts; track row.id) {
        <article class="panel stat">
          <div><span class="badge">{{ row.kind }}</span></div>
          <h2>{{ row.name }}</h2><strong>{{ inr(store.balance(row.id)) }}</strong>
          <small>{{ row.kind === 'Card' ? 'Current balance, including debt' : 'Current balance' }}</small>
          <div><button mat-button (click)="details(row)">Details</button><button mat-button (click)="edit(row)">Edit</button></div>
        </article>
      } @empty { <app-state-message title="No accounts yet" message="Add an account to track a balance." /> }
    </div>
  `,
})
export class Accounts {
  readonly store = inject(FinanceStore);
  readonly inr = inr;
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly kinds: AccountKind[] = ['Bank', 'Cash', 'Card', 'Wallet'];

  /** Open the account details dialog. */
  details(row: Account): void {
    this.dialog.open(Details, { width: '420px', data: { title: row.name, fields: [
      { label: 'Type', value: row.kind },
      { label: 'Opening balance', value: inr(row.opening) },
      { label: 'Current balance', value: inr(this.store.balance(row.id)) },
    ] } });
  }

  /** Open a reusable editor for a new or existing account. */
  edit(row?: Account): void {
    openEditor(this.dialog, this.snack, {
      title: row ? 'Edit account' : 'Add account',
      fields: [
        { key: 'name', label: 'Name', value: row?.name },
        { key: 'kind', label: 'Account type', options: options(this.kinds), value: row?.kind ?? 'Bank' },
        { key: 'opening', label: 'Opening balance (INR)', type: 'text', value: String((row?.opening ?? 0) / 100) },
      ],
      save: value => {
        const opening = paise(value['opening'] ?? '');
        const kind = this.kinds.find(item => item === value['kind']);
        if (!Number.isSafeInteger(opening) || !kind) throw new Error('Enter an opening balance with up to two decimal places.');
        this.store.save('accounts', { id: row?.id ?? crypto.randomUUID(), name: value['name']!, kind, opening });
      },
    });
  }
}
