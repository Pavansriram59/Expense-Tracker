/** Monetary values are integer paise, including opening balances. */
export type Direction = 'Income' | 'Expense';
export type AccountKind = 'Bank' | 'Cash' | 'Card' | 'Wallet';
export type Source = 'Manual' | 'SMS' | 'Gmail' | 'Other import';
export interface User { name: string; email: string }
export interface Account { id: string; name: string; kind: AccountKind; opening: number }
export interface Category { id: string; name: string; direction: Direction; builtIn: boolean }
export interface Transaction {
  id: string; name: string; amount: number; accountId: string; categoryId: string;
  direction: Direction | 'Transfer'; date: string; source: Source; status: 'Posted' | 'Pending' | 'Voided';
}
export interface Budget { id: string; categoryId: string; month: string; limit: number }
export interface Friend { id: string; name: string }
export interface Share { friendId: string; amount: number }
export interface SplitExpense { id: string; transactionId: string; shares: Share[] }
export interface Settlement { id: string; splitId: string; friendId: string; amount: number; date: string }
export interface GmailConnection { status: 'Not connected' }
export interface FinanceData {
  user: User; accounts: Account[]; categories: Category[]; transactions: Transaction[];
  budgets: Budget[]; friends: Friend[]; splits: SplitExpense[]; settlements: Settlement[];
  gmail: GmailConnection;
}
