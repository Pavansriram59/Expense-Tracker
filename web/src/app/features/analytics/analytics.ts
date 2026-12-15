import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatInputModule } from '@angular/material/input';
import type { EChartsOption } from 'echarts';
import { FinancialReport, PlanningApi } from '../../core/api/planning-api';
import { requestState } from '../../core/api/request-state';
import { Preferences } from '../../core/preferences';
import { decimalCurrency } from '../../models/money';
import { Chart } from '../../shared/chart';
import { RequestStatus } from '../../shared/request-status';
import { StateMessage } from '../../shared/state-message';

/** Explore personal spending and monthly comparisons across a UTC date range. */
@Component({
  imports: [RouterLink, MatButtonModule, MatInputModule, Chart, RequestStatus, StateMessage],
  templateUrl: './analytics.html',
  styleUrl: './analytics.css',
})
export class Analytics {
  private readonly api = inject(PlanningApi);
  private readonly preferences = inject(Preferences);
  readonly request = requestState<FinancialReport>();
  readonly filterError = signal('');
  readonly editedStart = signal<string | null>(null);
  readonly editedEnd = signal<string | null>(null);
  readonly money = decimalCurrency;
  readonly trend = computed<EChartsOption>(() => {
    const monthly = this.request.value()?.trend ?? [];
    const color = this.preferences.theme() === 'dark' ? '#b2c5b8' : '#52665c';
    return {
      animation: false,
      color: ['#49936c', '#a0b791'],
      tooltip: { trigger: 'axis' },
      grid: { top: 18, left: 70, right: 20, bottom: 28 },
      xAxis: { type: 'category', data: monthly.map(row => row.month), axisLabel: { color } },
      yAxis: { type: 'value', axisLabel: { color } },
      series: [
        { name: 'Income', type: 'bar', data: monthly.map(row => Number(row.income)) },
        { name: 'Expenses', type: 'bar', data: monthly.map(row => Number(row.expenses)) },
      ],
    };
  });

  constructor() { this.request.load(this.api.report()); }

  /** Apply inclusive UTC boundaries without recalculating the report locally. */
  apply(start: string, end: string): void {
    if (!start || !end || start > end) {
      this.filterError.set('Choose a start and end date in order.');
      return;
    }
    this.filterError.set('');
    this.request.load(this.api.report(start, end));
  }
}
