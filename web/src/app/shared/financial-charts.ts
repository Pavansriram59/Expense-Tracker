import type { BarSeriesOption, EChartsOption, LineSeriesOption } from 'echarts';
import { decimalCurrency } from '../models/money';

/** An exact amount used for display and converted to a number only for drawing. */
export type ChartAmount = { label: string; amount: string };
type Comparison = { label: string; income: string; expense: string };

const chartGrid = { top: 16, left: 12, right: 20, bottom: 8, outerBoundsMode: 'same' as const };
const roundedBar: BarSeriesOption['itemStyle'] = { borderRadius: [4, 4, 0, 0] };

function moneyAxis(currency: string) {
  const formatter = new Intl.NumberFormat('en-IN', { style: 'currency', currency, notation: 'compact', maximumFractionDigits: 1 });
  return { type: 'value' as const, scale: false, axisLabel: { formatter: (value: number) => formatter.format(value) } };
}

function values(amounts: string[], currency: string) {
  return {
    data: amounts.map(Number),
    tooltip: { valueFormatter: (_: unknown, index: number) => decimalCurrency(amounts[index] ?? '0', currency) },
  };
}

/** Zero-based grouped bars for comparable amounts in the same currency. */
export function cashFlowChart(rows: Comparison[], currency: string): EChartsOption {
  const series = (name: string, field: 'income' | 'expense'): BarSeriesOption => ({
    name, type: 'bar', barMaxWidth: 28, itemStyle: roundedBar, ...values(rows.map(row => row[field]), currency),
  });
  return {
    grid: chartGrid, tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    xAxis: { type: 'category', data: rows.map(row => row.label), axisLabel: { hideOverlap: true } },
    yAxis: moneyAxis(currency),
    series: [series('Income', 'income'), series('Expenses', 'expense')],
  };
}

/** Trend line, optionally shaded to the zero baseline. */
export function moneyTrend(rows: ChartAmount[], name: string, currency: string, area = false): EChartsOption {
  const series: LineSeriesOption = {
    name, type: 'line', showSymbol: rows.length < 4, symbolSize: 6, lineStyle: { width: 2 },
    ...(area ? { areaStyle: { opacity: .14 } } : {}),
    ...values(rows.map(row => row.amount), currency),
  };
  return {
    grid: chartGrid, tooltip: { trigger: 'axis' },
    xAxis: { type: 'category', boundaryGap: false, data: rows.map(row => row.label), axisLabel: { hideOverlap: true } },
    yAxis: moneyAxis(currency), series: [series],
  };
}

/** Ranked spending bars; exact figures remain in the adjacent data disclosure. */
export function categoryComparison(rows: ChartAmount[], currency: string): EChartsOption {
  return {
    grid: { ...chartGrid, left: 6 },
    xAxis: moneyAxis(currency),
    yAxis: { type: 'category', inverse: true, data: rows.map(row => row.label),
      axisLabel: { width: 88, overflow: 'truncate' } },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    series: [{ name: 'Spending', type: 'bar', barMaxWidth: 22,
      itemStyle: { borderRadius: [0, 4, 4, 0] }, ...values(rows.map(row => row.amount), currency) }],
  };
}

/** Category shares; the legend and center text are rendered as HTML alongside the canvas. */
export function spendingDonut(rows: ChartAmount[], currency: string): EChartsOption {
  return {
    tooltip: { trigger: 'item', valueFormatter: (_, index) => decimalCurrency(rows[index]?.amount ?? '0', currency) },
    series: [{ type: 'pie', radius: ['68%', '92%'], padAngle: 2, minAngle: 0, label: { show: false },
      data: rows.map(row => ({ name: row.label, value: Number(row.amount) })) }],
  };
}

/** Compact, decorative view of the same monthly amounts found in the full figures table. */
export function sparkline(amounts: string[]): EChartsOption {
  return {
    grid: { top: 4, right: 2, bottom: 4, left: 2 },
    xAxis: { type: 'category', show: false, data: amounts.map((_, index) => index) },
    yAxis: { type: 'value', show: false, scale: false },
    tooltip: { show: false },
    series: [{ type: 'line', showSymbol: false, silent: true,
      lineStyle: { width: 2 }, areaStyle: { opacity: .12 }, data: amounts.map(Number) }],
  };
}
