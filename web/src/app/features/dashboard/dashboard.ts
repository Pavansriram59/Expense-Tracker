import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatSelectModule } from '@angular/material/select';
import type { EChartsOption } from 'echarts';
import { MatInputModule } from '@angular/material/input';
import { FinanceApi, DashboardResponse, ledgerRow } from '../../core/api/finance-api';
import { requestState } from '../../core/api/request-state';
import { RequestStatus } from '../../shared/request-status';
import { decimalCurrency, inr } from '../../models/money';
import { FinanceStore } from '../../state/finance-store';
import { Preferences } from '../../core/preferences';
import { Chart } from '../../shared/chart';
import { StateMessage } from '../../shared/state-message';

const statementMonth = '2026-12';

/** Snapshot of balances, personal cash flow and recent activity. */
@Component({
  imports: [RouterLink, MatButtonModule, MatSelectModule, MatInputModule, Chart, StateMessage, RequestStatus],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.css',
})
export class Dashboard {
  readonly store = inject(FinanceStore);
  readonly preferences = inject(Preferences);
  private readonly api = inject(FinanceApi);
  readonly request = requestState<DashboardResponse>();
  readonly month = signal(this.store.demo ? statementMonth : new Date().toISOString().slice(0, 7));
  readonly currency = computed(() => this.request.value()?.currency ?? 'INR');
  readonly pending = computed(() => this.store.demo ? this.store.pendingCount() : this.request.value()?.pending_count ?? 0);

  constructor() { if (!this.store.demo) this.request.load(this.api.dashboard(this.month())); }

  /** Select a statement and replace any stale aggregation request. */
  selectMonth(month: string): void {
    if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(month)) return;
    this.month.set(month);
    if (!this.store.demo) this.request.load(this.api.dashboard(month), true);
  }

  /** Format server decimals exactly; demo values use integer paise. */
  money(value: string | number, currency = this.currency()): string {
    return typeof value === 'string' ? decimalCurrency(value, currency) : inr(value, currency);
  }
  readonly months = computed(() => Array.from(new Set([statementMonth, ...this.store.posted().map(row => row.date.slice(0, 7))])).sort().reverse());
  readonly balance = computed(() => !this.store.demo ? this.request.value()?.total_balance ?? '0.00' : this.store.data().accounts.reduce((sum, account) => sum + this.store.balance(account.id), 0));
  readonly totals = computed(() => {
    if (!this.store.demo) {
      const data = this.request.value();
      return { income: data?.income ?? '0.00', expense: data?.expenses ?? '0.00', savings: data?.savings ?? '0.00' };
    }
    const totals = this.monthTotals(this.month());
    return { ...totals, savings: totals.income - totals.expense };
  });
  readonly recent = computed(() => this.store.demo ? this.store.transactions().slice(0, 5).map(row => ({ ...row, currency: 'INR' })) : (this.request.value()?.recent_transactions ?? []).map(ledgerRow));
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
  readonly cashFlow = computed<EChartsOption>(() => {
    const text = this.preferences.theme() === 'dark' ? '#b2c5b8' : '#52665c';
    return {
      animation: false, color: ['#49936c', '#a0b791'], tooltip: { trigger: 'axis', valueFormatter: value => inr(Math.round(Number(value) * 100), this.currency()) },
      grid: { top: 14, left: 53, right: 12, bottom: 27 },
      xAxis: { type: 'category', data: this.trend().map(item => item.label), axisLabel: { color: text } },
      yAxis: { type: 'value', axisLabel: { color: text, formatter: value => value === 0 ? '0' : value / 1000 + 'k' },
        splitLine: { lineStyle: { color: this.preferences.theme() === 'dark' ? '#34463a' : '#e4ebe4' } } },
      series: [
        { name: 'Income', type: 'bar', data: this.trend().map(item => typeof item.income === 'number' ? item.income / 100 : Number(item.income)), barMaxWidth: 25, itemStyle: { borderRadius: [4, 4, 0, 0] } },
        { name: 'Expenses', type: 'bar', data: this.trend().map(item => typeof item.expense === 'number' ? item.expense / 100 : Number(item.expense)), barMaxWidth: 25, itemStyle: { borderRadius: [4, 4, 0, 0] } },
      ],
    };
  });
  readonly spending = computed<EChartsOption>(() => ({
    animation: false, color: ['#49936c', '#a0b791', '#d0a45d', '#718eab', '#ab86ad'],
    tooltip: { trigger: 'item', valueFormatter: value => inr(Math.round(Number(value) * 100), this.currency()) },
    series: [{ type: 'pie', radius: ['58%', '85%'], label: { show: false }, data: this.categories() }],
  }));

  /** Format an ISO statement month without local timezone drift. */
  monthLabel(month: string, short = false): string {
    return new Intl.DateTimeFormat('en-IN', {
      month: short ? 'short' : 'long', year: short ? undefined : 'numeric', timeZone: 'UTC',
    }).format(new Date(month + '-01T00:00:00Z'));
  }

  private monthTotals(month: string) {
    const rows = this.store.posted().filter(row => row.date.startsWith(month));
    return {
      income: rows.filter(row => row.direction === 'Income').reduce((sum, row) => sum + row.amount, 0),
      expense: rows.filter(row => row.direction === 'Expense').reduce((sum, row) => sum + this.store.personalAmount(row), 0),
    };
  }
}
