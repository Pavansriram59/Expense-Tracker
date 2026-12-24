import { computed, inject, Injectable, signal } from '@angular/core';
import { FINANCE_REPOSITORY } from '../core/finance-repository';
import { FinanceData, Share, Transaction } from '../models/finance';
import { today } from '../models/money';

type Collection = 'accounts' | 'categories' | 'transactions' | 'budgets' | 'splits' | 'settlements';

/** Demo ledger state and shared read models. */
@Injectable({ providedIn: 'root' })
export class FinanceStore {
  private readonly repository = inject(FINANCE_REPOSITORY, { optional: true });
  readonly demo = this.repository !== null;
  private readonly state = signal<FinanceData>(this.repository?.read() ?? {
    user: { name: '', email: '' }, accounts: [], categories: [], transactions: [], budgets: [],
    friends: [], splits: [], settlements: [], gmail: { status: 'Not connected' },
  });
  readonly data = this.state.asReadonly();
  readonly transactions = computed(() => [...this.data().transactions].sort((a, b) => b.date.localeCompare(a.date)));
  readonly posted = computed(() => this.transactions().filter(row => row.status === 'Posted'));
  readonly pendingCount = computed(() => this.transactions().length - this.posted().length);

  /** Replace one entity without altering any other ledger records. */
  save<K extends Collection>(key: K, item: FinanceData[K][number]): void {
    const rows = this.data()[key];
    const updated = rows.some(row => row.id === item.id)
      ? rows.map(row => row.id === item.id ? item : row)
      : [...rows, item];
    this.update({ [key]: updated });
  }

  /** Record receivables against an existing posted payment; never post a second expense. */
  split(transactionId: string, shares: Share[]): void {
    const transaction = this.posted().find(row => row.id === transactionId && row.direction === 'Expense');
    const validFriends = new Set(this.data().friends.map(friend => friend.id));
    const total = shares.reduce((sum, share) => sum + share.amount, 0);
    if (!transaction || this.splitFor(transactionId) || !shares.length || total > transaction.amount ||
        new Set(shares.map(share => share.friendId)).size !== shares.length ||
        shares.some(share => !validFriends.has(share.friendId) || !Number.isSafeInteger(share.amount) || share.amount < 1)) {
      throw new Error('Choose an unsplit payment and enter valid friend shares within the gross amount.');
    }
    this.save('splits', { id: crypto.randomUUID(), transactionId, shares });
  }

  /** Look up the split associated with a gross transaction. */
  splitFor(transactionId: string) {
    return this.data().splits.find(split => split.transactionId === transactionId);
  }

  /** Return the amount relevant to personal spending and budgets. */
  personalAmount(transaction: Transaction): number {
    return transaction.amount - (this.splitFor(transaction.id)?.shares.reduce((sum, share) => sum + share.amount, 0) ?? 0);
  }

  /** Return a friend's remaining receivable for one split. */
  remaining(splitId: string, share: Share): number {
    const paid = this.data().settlements
      .filter(item => item.splitId === splitId && item.friendId === share.friendId)
      .reduce((sum, item) => sum + item.amount, 0);
    return share.amount - paid;
  }

  /** Close an outstanding receivable without counting it as income. */
  settle(splitId: string, friendId: string): void {
    const share = this.data().splits.find(item => item.id === splitId)?.shares.find(item => item.friendId === friendId);
    if (!share) return;
    const amount = this.remaining(splitId, share);
    if (amount > 0) this.save('settlements', { id: crypto.randomUUID(), splitId, friendId, amount, date: today() });
  }

  /** Update the local demonstration profile. */
  profile(user: FinanceData['user']): void { this.update({ user }); }

  /** Derive current demo balance from opening, gross posted activity and repayments. */
  balance(accountId: string): number {
    const opening = this.data().accounts.find(row => row.id === accountId)?.opening ?? 0;
    const transactions = this.posted().filter(row => row.accountId === accountId);
    const repayments = this.data().settlements.filter(settlement => transactions.some(row =>
      this.splitFor(row.id)?.id === settlement.splitId));
    return opening + transactions.reduce((sum, row) =>
      sum + row.amount * (row.direction === 'Income' ? 1 : -1), 0)
      + repayments.reduce((sum, row) => sum + row.amount, 0);
  }

  private update(changes: Partial<FinanceData>): void {
    const next = { ...this.data(), ...changes };
    this.repository?.write(next);
    this.state.set(next);
  }
}
