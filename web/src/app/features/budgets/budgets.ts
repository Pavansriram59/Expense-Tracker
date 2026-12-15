import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { firstValueFrom } from 'rxjs';
import { FinanceApi } from '../../core/api/finance-api';
import { BudgetView, PlanningApi } from '../../core/api/planning-api';
import { requestState } from '../../core/api/request-state';
import { BrowserSession } from '../../core/api/session';
import { Category } from '../../models/finance';
import { decimalCurrency, paise } from '../../models/money';
import { statementMonth } from '../../mocks/fixtures';
import { FinanceStore } from '../../state/finance-store';
import { openEditor } from '../../shared/editor';
import { RequestStatus } from '../../shared/request-status';
import { StateMessage } from '../../shared/state-message';

/** Monthly category limits and server-owned spending progress. */
@Component({
  imports: [MatButtonModule, MatInputModule, RouterLink, RequestStatus, StateMessage],
  templateUrl: './budgets.html',
  styleUrl: './budgets.css',
})
export class Budgets {
  readonly store = inject(FinanceStore);
  private readonly api = inject(PlanningApi);
  private readonly finance = inject(FinanceApi);
  private readonly session = inject(BrowserSession);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  readonly request = requestState<BudgetView[]>();
  readonly catalog = requestState<Category[]>();
  readonly month = signal(this.store.demo ? statementMonth : new Date().toISOString().slice(0, 7));
  readonly money = decimalCurrency;
  readonly percentage = Number;
  readonly rows = computed(() => this.store.demo ? this.demoRows() : this.request.value() ?? []);

  constructor() {
    if (!this.store.demo) {
      this.request.load(this.api.budgets(this.month()));
      this.catalog.load(this.finance.categories());
    }
  }

  /** Reload budget progress for the selected month. */
  selectMonth(month: string): void {
    if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(month)) return;
    this.month.set(month);
    if (!this.store.demo) this.request.load(this.api.budgets(month), true);
  }

  /** Create a limit or edit its month, category, amount and alert threshold. */
  edit(row?: BudgetView): void {
    const catalog = (this.store.demo ? this.store.data().categories : this.catalog.value() ?? [])
      .filter(item => item.direction === 'Expense');
    const options = catalog.map(item => ({ value: this.store.demo ? item.id : item.name, label: item.name }));
    if (row && !options.some(option => option.value === row.category)) options.push({ value: row.category, label: row.category });
    const currency = row?.currency ?? (this.store.demo ? 'INR' : this.session.profile()?.base_currency ?? '');
    openEditor(this.dialog, this.snack, {
      title: row ? 'Edit budget' : 'Create budget',
      fields: [
        { key: 'category', label: 'Category', value: row?.category, options: options.length ? options : undefined },
        { key: 'month', label: 'Month', type: 'month', value: row?.month ?? this.month() },
        { key: 'limit', label: currency ? 'Limit (' + currency + ')' : 'Limit amount', value: row?.limit_amount },
        ...(!this.store.demo ? [{ key: 'threshold', label: 'Threshold % (blank disables)', type: 'number',
          optional: true, value: row ? row.threshold_percent?.toString() ?? '' : '80' }] : []),
      ],
      save: async value => {
        const month = value['month']!;
        const category = value['category']!;
        const amount = value['limit']!;
        if (this.store.demo) this.saveDemo(category, month, amount);
        else await firstValueFrom(this.api.saveBudget({
          month, category, limit_amount: amount,
          threshold_percent: value['threshold'] ? Number(value['threshold']) : null,
        }, row?.id));
        this.selectMonth(month);
      },
    });
  }

  /** Delete a limit without changing any expense. */
  remove(row: BudgetView): void {
    openEditor(this.dialog, this.snack, {
      title: 'Delete budget?', message: 'Posted expenses will not change.', action: 'Delete', fields: [],
      save: async () => {
        await firstValueFrom(this.api.deleteBudget(row.id));
        this.request.load(this.api.budgets(this.month()));
      },
    });
  }

  private saveDemo(category: string, month: string, amount: string): void {
    const limit = paise(amount);
    if (!Number.isSafeInteger(limit) || limit <= 0 || !/^\d{4}-(0[1-9]|1[0-2])$/.test(month)) {
      throw new Error('Enter a valid month and a positive INR limit with up to two decimals.');
    }
    if (this.store.data().budgets.some(item => item.month === month && item.categoryId === category)) {
      throw new Error('A budget already exists for this category and month.');
    }
    this.store.save('budgets', { id: crypto.randomUUID(), categoryId: category, month, limit });
  }

  private demoRows(): BudgetView[] {
    return this.store.data().budgets.map(row => {
      const spent = this.store.posted().filter(item => item.direction === 'Expense' &&
        item.categoryId === row.categoryId && item.date.startsWith(row.month))
        .reduce((sum, item) => sum + this.store.personalAmount(item), 0);
      const decimal = (number: number) => (number / 100).toFixed(2);
      return {
        id: row.id, month: row.month, category: this.store.data().categories.find(item => item.id === row.categoryId)?.name ?? 'Category',
        limit_amount: decimal(row.limit), currency: 'INR', threshold_percent: 80, spent: decimal(spent),
        remaining: decimal(Math.max(0, row.limit - spent)), overspent_amount: decimal(Math.max(0, spent - row.limit)),
        utilization_percent: (spent * 100 / row.limit).toFixed(2), threshold_reached: spent >= row.limit * 0.8,
        overspent: spent > row.limit,
      };
    });
  }
}
