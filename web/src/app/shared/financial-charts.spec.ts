import type { BarSeriesOption } from 'echarts';
import { cashFlowChart, categoryComparison, spendingDonut } from './financial-charts';

describe('financial chart options', () => {
  it('draws numeric values but formats original decimals with Indian grouping', () => {
    const options = cashFlowChart([{ label: 'Jun', income: '1234567.81', expense: '0.50' }], 'INR');
    const [income, expenses] = options.series as BarSeriesOption[];
    expect(income?.data).toEqual([1234567.81]);
    expect(income?.tooltip?.valueFormatter?.(1234567, 0)).toBe('₹12,34,567.81');
    expect(expenses?.tooltip?.valueFormatter?.(0, 0)).toBe('₹0.50');
  });

  it('uses the zero baseline for comparison and retains negative savings-related values when provided', () => {
    const options = categoryComparison([{ label: 'Adjustment', amount: '-2.25' }], 'INR');
    expect(options.xAxis).toEqual(jasmine.objectContaining({ type: 'value', scale: false }));
    expect((options.series as BarSeriesOption[])[0]?.data).toEqual([-2.25]);
  });

  it('reads category tooltip values by index rather than rounding the plotted amount', () => {
    const options = spendingDonut([{ label: 'Food', amount: '99.95' }], 'INR');
    const tooltip = Array.isArray(options.tooltip) ? options.tooltip[0] : options.tooltip;
    expect(tooltip?.valueFormatter?.(100, 0)).toBe('₹99.95');
  });
});
