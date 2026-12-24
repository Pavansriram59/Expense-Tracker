import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatInputModule } from '@angular/material/input';
import { FinancialReport, PlanningApi } from '../../core/api/planning-api';
import { requestState } from '../../core/api/request-state';
import { decimalCurrency } from '../../models/money';
import { Chart } from '../../shared/chart';
import { RequestStatus } from '../../shared/request-status';
import { StateMessage } from '../../shared/state-message';
import { FinanceIcon } from '../../shared/finance-icon';
import { FinanceProgress } from '../../shared/finance-progress';
import { cashFlowChart, categoryComparison, moneyTrend } from '../../shared/financial-charts';

/** Explore personal spending and monthly comparisons across a UTC date range. */
@Component({
  imports: [RouterLink, MatButtonModule, MatInputModule, Chart, RequestStatus, StateMessage, FinanceIcon, FinanceProgress],
  templateUrl: './analytics.html',
  styleUrl: './analytics.css',
})
export class Analytics {
  private readonly api = inject(PlanningApi);
  readonly request = requestState<FinancialReport>();
  readonly filterError = signal('');
  readonly editedStart = signal<string | null>(null);
  readonly editedEnd = signal<string | null>(null);
  readonly money = decimalCurrency;
  private readonly monthly = computed(() => this.request.value()?.trend ?? []);
  private readonly currency = computed(() => this.request.value()?.currency ?? 'INR');
  readonly trend = computed(() => cashFlowChart(this.monthly().map(row => ({
    label: row.month, income: row.income, expense: row.expenses,
  })), this.currency()));
  readonly spendingTrend = computed(() => moneyTrend(this.monthly().map(row => ({
    label: row.month, amount: row.expenses,
  })), 'Expenses', this.currency(), true));
  readonly categories = computed(() => categoryComparison((this.request.value()?.categories ?? []).slice()
    .sort((a, b) => Number(b.amount) - Number(a.amount)).slice(0, 6)
    .map(row => ({ label: row.name, amount: row.amount })), this.currency()));

  constructor() { this.request.load(this.api.report()); }

  /** Apply inclusive UTC boundaries without recalculating the report locally. */
  apply(start: string, end: string): void {
    if (!start || !end || start > end) {
      this.filterError.set('Choose a start and end date in order.');
      return;
    }
    this.filterError.set('');
    this.request.load(this.api.report(start, end), true);
  }
}
