import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { firstValueFrom } from 'rxjs';
import { Contribution, GoalView, PlanningApi } from '../../core/api/planning-api';
import { requestState } from '../../core/api/request-state';
import { BrowserSession } from '../../core/api/session';
import { decimalCurrency } from '../../models/money';
import { openEditor } from '../../shared/editor';
import { RequestStatus } from '../../shared/request-status';
import { StateMessage } from '../../shared/state-message';
import { FinanceIcon } from '../../shared/finance-icon';
import { FinanceProgress } from '../../shared/finance-progress';
import { Chart } from '../../shared/chart';
import { moneyTrend } from '../../shared/financial-charts';

/** Manage targets, contributions and the selected goal's history. */
@Component({
  imports: [DatePipe, MatButtonModule, RequestStatus, StateMessage, FinanceIcon, FinanceProgress, Chart],
  templateUrl: './savings-goals.html',
  styleUrl: './savings-goals.css',
})
export class SavingsGoals {
  private readonly api = inject(PlanningApi);
  private readonly session = inject(BrowserSession);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  readonly goals = requestState<GoalView[]>();
  readonly history = requestState<Contribution[]>();
  readonly historyId = signal<string | null>(null);
  readonly money = decimalCurrency;
  readonly contributions = computed(() => {
    const current = this.goals.value()?.find(goal => goal.id === this.historyId());
    return moneyTrend((this.history.value() ?? []).slice().reverse().map(entry => ({
      label: entry.created_at.slice(0, 10), amount: entry.amount,
    })), 'Contribution', current?.currency ?? 'INR');
  });

  constructor() { this.goals.load(this.api.goals()); }

  /** Open an editor with the goal's fixed currency. */
  edit(goal?: GoalView): void {
    const currency = goal?.currency ?? this.session.profile()?.base_currency ?? '';
    openEditor(this.dialog, this.snack, {
      title: goal ? 'Edit savings goal' : 'Create savings goal',
      fields: [
        { key: 'name', label: 'Goal name', value: goal?.name },
        { key: 'target', label: currency ? 'Target (' + currency + ')' : 'Target amount', value: goal?.target_amount },
        { key: 'date', label: 'Target date (optional)', type: 'date', optional: true, value: goal?.target_date ?? '' },
      ],
      save: async value => {
        await firstValueFrom(this.api.saveGoal({
          name: value['name']!, target_amount: value['target']!, target_date: value['date'] || null,
        }, goal?.id));
        this.goals.load(this.api.goals());
      },
    });
  }

  /** Record one virtual allocation per editor, including after an interrupted response. */
  contribute(goal: GoalView): void {
    const key = crypto.randomUUID();
    openEditor(this.dialog, this.snack, {
      title: 'Contribute to ' + goal.name,
      fields: [{ key: 'amount', label: 'Amount (' + goal.currency + ')' }],
      save: async value => {
        await firstValueFrom(this.api.contribute(goal.id, value['amount']!, key));
        this.goals.load(this.api.goals());
        if (this.historyId() === goal.id) this.history.load(this.api.contributions(goal.id));
      },
    });
  }

  /** Expand or close a goal's history, canceling previous reads on selection changes. */
  toggleHistory(goal: GoalView): void {
    const next = this.historyId() === goal.id ? null : goal.id;
    this.historyId.set(next);
    if (next) this.history.load(this.api.contributions(next), true);
  }

  /** Confirm deletion of the goal and its history. */
  remove(goal: GoalView): void {
    openEditor(this.dialog, this.snack, {
      title: 'Delete savings goal?', message: 'This also removes the contribution history. Your accounts are not affected.',
      action: 'Delete', fields: [],
      save: async () => {
        await firstValueFrom(this.api.deleteGoal(goal.id));
        if (this.historyId() === goal.id) this.historyId.set(null);
        this.goals.load(this.api.goals());
      },
    });
  }
}
