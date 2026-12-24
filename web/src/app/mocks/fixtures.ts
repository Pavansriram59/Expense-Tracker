import { FinanceData, Transaction } from '../models/finance';

/** Fixed December statement with five prior months of comparison data. */
export const statementMonth = '2026-12';

const december: Transaction[] = [
  { id: 't1', name: 'December payroll', amount: 8200000, date: '2026-12-01', accountId: 'a1', categoryId: 'salary', direction: 'Income', source: 'Manual', status: 'Posted' },
  { id: 't2', name: 'Apartment rent', amount: 2400000, date: '2026-12-02', accountId: 'a1', categoryId: 'home', direction: 'Expense', source: 'SMS', status: 'Posted' },
  { id: 't3', name: 'Neighbourhood Market', amount: 248000, date: '2026-12-11', accountId: 'a1', categoryId: 'food', direction: 'Expense', source: 'SMS', status: 'Posted' },
  { id: 't4', name: 'Monsoon Table', amount: 360000, date: '2026-12-12', accountId: 'a3', categoryId: 'food', direction: 'Expense', source: 'Manual', status: 'Posted' },
  { id: 't5', name: 'Metro travel pass', amount: 135000, date: '2026-12-09', accountId: 'a4', categoryId: 'travel', direction: 'Expense', source: 'Manual', status: 'Posted' },
  { id: 't6', name: 'Paper & Pine Books', amount: 185000, date: '2026-12-13', accountId: 'a3', categoryId: 'shopping', direction: 'Expense', source: 'Gmail', status: 'Pending' },
  { id: 't7', name: 'Saturday coffee', amount: 42000, date: '2026-12-13', accountId: 'a2', categoryId: 'food', direction: 'Expense', source: 'SMS', status: 'Pending' },
  { id: 't8', name: 'Studio illustration', amount: 1200000, date: '2026-12-10', accountId: 'a1', categoryId: 'freelance', direction: 'Income', source: 'Gmail', status: 'Posted' },
  { id: 't9', name: 'Winter essentials', amount: 760000, date: '2026-12-08', accountId: 'a3', categoryId: 'shopping', direction: 'Expense', source: 'Manual', status: 'Posted' },
  { id: 't10', name: 'Weekend rail tickets', amount: 425000, date: '2026-12-07', accountId: 'a1', categoryId: 'travel', direction: 'Expense', source: 'Manual', status: 'Posted' },
];

const history = [
  [74_000, 39_300], [78_500, 46_800], [81_000, 42_400], [77_000, 48_600], [92_000, 51_200],
].flatMap(([income = 0, expense = 0], index): Transaction[] => {
  const date = '2026-' + String(index + 7).padStart(2, '0') + '-01';
  return [
    { id: 'income-' + date, name: 'Monthly payroll', amount: income * 100, date, accountId: 'a1', categoryId: 'salary', direction: 'Income', source: 'Manual', status: 'Posted' },
    { id: 'expense-' + date, name: 'Monthly housing payment', amount: expense * 100, date, accountId: 'a1', categoryId: 'home', direction: 'Expense', source: 'Manual', status: 'Posted' },
  ];
});

/** Start each mock session with the same synthetic data. */
export function demoData(): FinanceData {
  return structuredClone({
    user: { name: 'Mira Shah', email: 'mira@example.test' },
    accounts: [
      { id: 'a1', name: 'Everyday savings', kind: 'Bank', opening: 4235000 },
      { id: 'a2', name: 'Cash on hand', kind: 'Cash', opening: 325000 },
      { id: 'a3', name: 'Everyday credit card', kind: 'Card', opening: -87500 },
      { id: 'a4', name: 'UPI wallet', kind: 'Wallet', opening: 870000 },
    ],
    categories: [
      { id: 'salary', name: 'Salary', direction: 'Income', builtIn: true },
      { id: 'freelance', name: 'Freelance', direction: 'Income', builtIn: false },
      { id: 'home', name: 'Housing', direction: 'Expense', builtIn: true },
      { id: 'food', name: 'Food & dining', direction: 'Expense', builtIn: true },
      { id: 'travel', name: 'Transport', direction: 'Expense', builtIn: true },
      { id: 'shopping', name: 'Shopping', direction: 'Expense', builtIn: true },
    ],
    transactions: [...december, ...history],
    budgets: [
      { id: 'b1', categoryId: 'food', month: statementMonth, limit: 600000 },
      { id: 'b2', categoryId: 'travel', month: statementMonth, limit: 700000 },
      { id: 'b3', categoryId: 'shopping', month: statementMonth, limit: 850000 },
    ],
    friends: [{ id: 'f1', name: 'Anika Rao' }, { id: 'f2', name: 'Rohan Mehta' }, { id: 'f3', name: 'Leena Patel' }],
    splits: [{ id: 's1', transactionId: 't4', shares: [{ friendId: 'f1', amount: 120000 }, { friendId: 'f2', amount: 120000 }] }],
    settlements: [{ id: 'p1', splitId: 's1', friendId: 'f1', amount: 60000, date: '2026-12-13' }],
    gmail: { status: 'Not connected' },
  });
}
