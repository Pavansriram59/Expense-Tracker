import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatSelectModule } from '@angular/material/select';
import type { EChartsOption } from 'echarts';
import { FinanceStore } from '../../state/finance-store';
import { Preferences } from '../../core/preferences';
import { inr } from '../../models/money';
import { statementMonth } from '../../mocks/fixtures';
import { Chart } from '../../shared/chart';
import { StateMessage } from '../../shared/state-message';

/** Snapshot of balances, personal cash flow and recent activity. */
@Component({
  imports: [RouterLink, MatButtonModule, MatSelectModule, Chart, StateMessage],
  templateUrl: './dashboard.html',
})
export class Dashboard {
  readonly store = inject(FinanceStore);
  readonly preferences = inject(Preferences);
  readonly inr = inr;
  readonly month = signal(statementMonth);
  readonly months = computed(() => Array.from(new Set([statementMonth, ...this.store.posted().map(row => row.date.slice(0, 7))])).sort().reverse());
  readonly balance = computed(() => this.store.data().accounts.reduce((sum, account) => sum + this.store.balance(account.id), 0));
  readonly totals = computed(() => this.monthTotals(this.month()));
  readonly recent = computed(() => this.store.transactions().slice(0, 5));
  readonly categories = computed(() => this.store.data().categories.map(category => ({
    name: category.name,
    value: this.store.posted().filter(row => row.direction === 'Expense' && row.categoryId === category.id && row.date.startsWith(this.month()))
      .reduce((sum, row) => sum + this.store.personalAmount(row), 0),
  })).filter(item => item.value > 0).sort((a, b) => b.value - a.value));
  readonly trend = computed(() => this.months().filter(month => month <= this.month()).slice(0, 6).reverse().map(month => ({
    label: this.monthLabel(month, true),
    ...this.monthTotals(month),
  })));
  readonly cashFlow = computed<EChartsOption>(() => {
    const text = this.preferences.theme() === 'dark' ? '#b2c5b8' : '#52665c';
    return {
      animation: false, color: ['#49936c', '#a0b791'], tooltip: { trigger: 'axis', valueFormatter: value => inr(Number(value) * 100) },
      grid: { top: 14, left: 53, right: 12, bottom: 27 },
      xAxis: { type: 'category', data: this.trend().map(item => item.label), axisLabel: { color: text } },
      yAxis: { type: 'value', axisLabel: { color: text, formatter: value => value === 0 ? '0' : '₹' + value / 1000 + 'k' },
        splitLine: { lineStyle: { color: this.preferences.theme() === 'dark' ? '#34463a' : '#e4ebe4' } } },
      series: [
        { name: 'Income', type: 'bar', data: this.trend().map(item => item.income / 100), barMaxWidth: 25, itemStyle: { borderRadius: [4, 4, 0, 0] } },
        { name: 'Expenses', type: 'bar', data: this.trend().map(item => item.expense / 100), barMaxWidth: 25, itemStyle: { borderRadius: [4, 4, 0, 0] } },
      ],
    };
  });
  readonly spending = computed<EChartsOption>(() => ({
    animation: false, color: ['#49936c', '#a0b791', '#d0a45d', '#718eab', '#ab86ad'],
    tooltip: { trigger: 'item', valueFormatter: value => inr(Number(value)) },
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
