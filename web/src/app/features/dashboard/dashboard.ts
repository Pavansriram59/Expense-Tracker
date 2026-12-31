import { BrnCollapsibleImports } from '@spartan-ng/brain/collapsible';
import { HlmSelect } from '../../shared/helm-select';
import { HlmButton, HlmInput } from '../../shared/helm-controls';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FinanceApi, DashboardResponse, LedgerRow, ledgerRow } from '../../core/api/finance-api';
import { requestState } from '../../core/api/request-state';
import { RequestStatus } from '../../shared/request-status';
import { formatIstIsoDate, formatMonthLabel, istCurrentMonth } from '../../models/date';
import { decimalCurrency, inr } from '../../models/money';
import { FinanceStore } from '../../state/finance-store';
import { Chart } from '../../shared/chart';
import { StateMessage } from '../../shared/state-message';
import { statementMonth } from '../../mocks/fixtures';
import { demoBudgetRows } from '../../mocks/budget-progress';
import { BudgetView, PlanningApi } from '../../core/api/planning-api';
import { FinanceIcon } from '../../shared/finance-icon';
import { FinanceProgress } from '../../shared/finance-progress';
import { SourceLabel } from '../../shared/source-label';
import { cashFlowChart, sparkline, spendingDonut } from '../../shared/financial-charts';

/** Snapshot of balances, personal cash flow and recent activity. */
@Component({
  imports: [BrnCollapsibleImports, RouterLink, HlmButton, HlmSelect, HlmInput, Chart, StateMessage, RequestStatus,
    FinanceIcon, FinanceProgress, SourceLabel],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.css',
})
export class Dashboard {
  readonly store = inject(FinanceStore);
  private readonly api = inject(FinanceApi);
  private readonly planning = inject(PlanningApi);
  readonly request = requestState<DashboardResponse>();
  readonly budgetRequest = requestState<BudgetView[]>();
  readonly month = signal(this.store.demo ? statementMonth : istCurrentMonth());
  readonly currency = computed(() => this.request.value()?.currency ?? 'INR');
  readonly pending = computed(() => this.store.demo ? this.store.pendingCount() : this.request.value()?.pending_count ?? 0);

  readonly budgets = computed(() => this.store.demo
    ? demoBudgetRows(this.store).filter(row => row.month === this.month())
    : this.budgetRequest.value() ?? []);

  constructor() { if (!this.store.demo) this.selectMonth(this.month()); }

  /** Select a statement and replace any stale aggregation request. */
  selectMonth(month: string): void {
    if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(month)) return;
    this.month.set(month);
    if (!this.store.demo) {
      this.request.load(this.api.dashboard(month), true);
      this.budgetRequest.load(this.planning.budgets(month), true);
    }
  }

  /** Format server decimals exactly; demo values use integer paise. */
  money(value: string | number, currency = this.currency()): string {
    return typeof value === 'string' ? decimalCurrency(value, currency) : inr(value, currency);
  }
  readonly months = computed(() => Array.from(new Set([statementMonth, ...this.store.posted().map(row => row.date.slice(0, 7))])).sort().reverse());
  readonly monthOptions = computed(() => this.months().map(value => ({ value, label: this.monthLabel(value) })));
  readonly balance = computed(() => !this.store.demo ? this.request.value()?.total_balance ?? '0.00' : this.store.data().accounts.reduce((sum, account) => sum + this.store.balance(account.id), 0));
  readonly totals = computed(() => {
    if (!this.store.demo) {
      const data = this.request.value();
      return { income: data?.income ?? '0.00', expense: data?.expenses ?? '0.00', savings: data?.savings ?? '0.00' };
    }
    const totals = this.monthTotals(this.month());
    return { ...totals, savings: totals.income - totals.expense };
  });
  readonly recent = computed<LedgerRow[]>(() => this.store.demo ? this.store.transactions().slice(0, 5).map(row => ({ ...row, currency: 'INR' })) : (this.request.value()?.recent_transactions ?? []).map(ledgerRow));
  readonly categories = computed(() => !this.store.demo
    ? (this.request.value()?.categories ?? []).map(row => ({ name: row.name, value: Number(row.amount), exact: row.amount }))
    : this.store.data().categories.map(category => ({
    name: category.name,
    value: this.store.posted().filter(row => row.direction === 'Expense' && row.categoryId === category.id && row.date.startsWith(this.month()))
      .reduce((sum, row) => sum + this.store.personalAmount(row), 0),
  })).filter(item => item.value > 0).sort((a, b) => b.value - a.value).map(row => ({ ...row, exact: row.value, value: row.value / 100 })));
  readonly trend = computed(() => !this.store.demo
    ? (this.request.value()?.trend ?? []).map(row => ({ label: this.monthLabel(row.month, true), income: row.income, expense: row.expenses }))
    : this.months().filter(month => month <= this.month()).slice(0, 6).reverse().map(month => ({
    label: this.monthLabel(month, true),
    ...this.monthTotals(month),
  })));
  private readonly plotTrend = computed(() => this.trend().map(row => ({
    label: row.label, income: this.plotAmount(row.income), expense: this.plotAmount(row.expense),
  })));
  readonly cashFlow = computed(() => cashFlowChart(this.plotTrend(), this.currency()));
  readonly incomeTrend = computed(() => sparkline(this.plotTrend().map(row => row.income)));
  readonly expenseTrend = computed(() => sparkline(this.plotTrend().map(row => row.expense)));
  readonly spending = computed(() => spendingDonut(this.categories().map(row => ({
    label: row.name, amount: this.plotAmount(row.exact),
  })), this.currency()));

  private plotAmount(value: string | number): string {
    return typeof value === 'number' ? (value / 100).toFixed(2) : value;
  }

  /** Format an ISO statement month in IST without local timezone drift. */
  monthLabel(month: string, short = false): string {
    return formatMonthLabel(month, short);
  }

  /** Format an ISO date or timestamp as `YYYY-MM-DD` in IST. */
  formatDate(value: string): string {
    return formatIstIsoDate(value);
  }

  private monthTotals(month: string) {
    const rows = this.store.posted().filter(row => row.date.startsWith(month));
    return {
      income: rows.filter(row => row.direction === 'Income').reduce((sum, row) => sum + row.amount, 0),
      expense: rows.filter(row => row.direction === 'Expense').reduce((sum, row) => sum + this.store.personalAmount(row), 0),
    };
  }
}
