import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Budget } from '../../models/finance';
import { inr, paise } from '../../models/money';
import { statementMonth } from '../../mocks/fixtures';
import { FinanceStore } from '../../state/finance-store';
import { entities, openEditor } from '../../shared/editor';
import { StateMessage } from '../../shared/state-message';

/** Monthly expense category limits and spending progress. */
@Component({
  imports: [MatButtonModule, StateMessage],
  template: `
    <div class="page-head">
      <div><h1>Budgets</h1><p>Track personal spending against monthly category limits.</p></div>
      <button mat-flat-button (click)="create()">Create budget</button>
    </div>
    <div class="cards">
      @for (row of store.data().budgets; track row.id) {
        @let used = spending(row);
        @let name = categoryName(row.categoryId);
        <article class="panel stat">
          <div class="progress-text"><h2>{{ name }}</h2><span class="badge" [class.pending]="used >= row.limit * 0.8">{{ used >= row.limit ? 'Limit reached' : used >= row.limit * 0.8 ? 'Near limit' : 'On track' }}</span></div>
          <small>{{ row.month }}</small>
          <div class="progress-text"><span>{{ inr(used) }} spent</span><span>{{ inr(row.limit) }} limit</span></div>
          <progress [value]="used" [max]="row.limit" [attr.aria-label]="name + ' budget used'"></progress>
          <small>{{ used <= row.limit ? inr(row.limit - used) + ' remaining' : inr(used - row.limit) + ' over budget' }}</small>
        </article>
      } @empty { <app-state-message title="No budgets yet" message="Create a monthly spending limit." /> }
    </div>
  `,
})
export class Budgets {
  readonly store = inject(FinanceStore);
  readonly inr = inr;
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);

  /** Read the budget category name. */
  categoryName(id: string): string { return this.store.data().categories.find(item => item.id === id)?.name ?? 'Category'; }

  /** Sum posted personal expenses for one budget's month. */
  spending(budget: Budget): number {
    return this.store.posted().filter(row => row.direction === 'Expense' && row.categoryId === budget.categoryId && row.date.startsWith(budget.month))
      .reduce((sum, row) => sum + this.store.personalAmount(row), 0);
  }

  /** Create one limit per expense category and month. */
  create(): void {
    openEditor(this.dialog, this.snack, {
      title: 'Create budget',
      fields: [
        { key: 'category', label: 'Category', options: entities(this.store.data().categories.filter(item => item.direction === 'Expense')) },
        { key: 'month', label: 'Month', type: 'month', value: statementMonth },
        { key: 'limit', label: 'Limit (INR)', type: 'text' },
      ],
      save: value => {
        const limit = paise(value['limit'] ?? '');
        const month = value['month']!;
        const categoryId = value['category']!;
        if (!Number.isSafeInteger(limit) || limit <= 0 || !/^\d{4}-(0[1-9]|1[0-2])$/.test(month)) {
          throw new Error('Enter a valid month and a positive INR limit with up to two decimals.');
        }
        if (this.store.data().budgets.some(item => item.month === month && item.categoryId === categoryId)) {
          throw new Error('A budget already exists for this category and month.');
        }
        this.store.save('budgets', { id: crypto.randomUUID(), categoryId, month, limit });
      },
    });
  }
}
