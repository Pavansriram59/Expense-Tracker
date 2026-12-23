import type { BudgetView } from '../core/api/planning-api';
import type { FinanceStore } from '../state/finance-store';

/** Display the existing synthetic budget progress without issuing live requests. */
export function demoBudgetRows(store: FinanceStore): BudgetView[] {
  return store.data().budgets.map(row => {
    const spent = store.posted().filter(item => item.direction === 'Expense' &&
      item.categoryId === row.categoryId && item.date.startsWith(row.month))
      .reduce((sum, item) => sum + store.personalAmount(item), 0);
    const decimal = (number: number) => (number / 100).toFixed(2);
    return {
      id: row.id, month: row.month, category: store.data().categories.find(item => item.id === row.categoryId)?.name ?? 'Category',
      limit_amount: decimal(row.limit), currency: 'INR', threshold_percent: 80, spent: decimal(spent),
      remaining: decimal(Math.max(0, row.limit - spent)), overspent_amount: decimal(Math.max(0, spent - row.limit)),
      utilization_percent: (spent * 100 / row.limit).toFixed(2), threshold_reached: spent >= row.limit * 0.8,
      overspent: spent > row.limit,
    };
  });
}
