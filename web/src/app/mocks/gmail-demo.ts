import { Injectable, signal } from '@angular/core';
import { Draft, LedgerRow, RealAccount, ReviewCandidate } from '../core/api/finance-api';
import { Category, Source } from '../models/finance';
import { paise } from '../models/money';

export interface DemoImport { id: number; at: string; status: 'Complete' | 'No new transactions' | 'Failed'; imported: number; error?: string }

const day = '2026-12-14';
function candidate(id: string, name: string, observedAmount: string, source: Source, confidence: number): ReviewCandidate {
  return {
    id, name, observedAmount, amount: paise(observedAmount), source, confidence, currency: 'INR',
    date: day, occurredAt: day + 'T09:00:00Z', observedDate: day + 'T09:00:00Z', observedDirection: 'Expense',
    reference: '••0421', accountId: 'demo-bank', categoryId: 'Shopping', direction: 'Expense', version: 1, status: 'Pending',
  };
}

/** Separate in-memory import sandbox. Does not read or write the live ledger. */
@Injectable({ providedIn: 'root' })
export class GmailDemo {
  readonly mailbox = 'canopy-demo@example.test';
  readonly connected = signal(false);
  readonly imports = signal<DemoImport[]>([]);
  readonly pending = signal<ReviewCandidate[]>([]);
  readonly posted = signal<LedgerRow[]>([]);
  readonly account: RealAccount = {
    id: 'demo-bank', name: 'Synthetic savings', kind: 'Bank', opening: 0, current: 0,
    currency: 'INR', archived: false, suffix: '0421',
  };
  readonly categories: Category[] = [
    { id: 'shopping', name: 'Shopping', direction: 'Expense', builtIn: true },
    { id: 'salary', name: 'Salary', direction: 'Income', builtIn: true },
  ];

  /** Simulate import success, empty results, or a provider failure. */
  sync(fail: boolean): DemoImport {
    if (!this.connected()) throw new Error('Connect the synthetic mailbox first.');
    const first = !this.imports().some(item => item.status === 'Complete');
    const entry: DemoImport = {
      id: this.imports().length + 1, at: new Date().toISOString(),
      status: fail ? 'Failed' : first ? 'Complete' : 'No new transactions',
      imported: fail || !first ? 0 : 3,
      ...(fail ? { error: 'Synthetic provider unavailable. Try again.' } : {}),
    };
    if (entry.imported) {
      this.pending.set([
        candidate('a', 'Corner Market', '250.00', 'Gmail', 0.96),
        candidate('b-gmail', 'Indigo Books', '1200.00', 'Gmail', 0.98),
        candidate('b-sms', 'Indigo Books', '1200.00', 'SMS', 0.91),
        candidate('c', 'Non-payment alert', '500.00', 'Gmail', 0.43),
      ]);
    }
    this.imports.update(history => [entry, ...history]);
    return entry;
  }

  /** Apply a local synthetic review decision without invoking any API. */
  review(row: ReviewCandidate, action: 'edit' | 'confirm' | 'reject' | 'link', draft?: Draft, target?: string): void {
    if (!this.pending().some(item => item.id === row.id && item.version === row.version)) {
      throw new Error('This synthetic item has already changed.');
    }
    const updated = draft ? {
      ...row, draft, name: draft.description ?? row.name, amount: paise(draft.amount),
      direction: draft.transaction_type === 'INCOME' ? 'Income' as const : 'Expense' as const,
      accountId: draft.account_id, categoryId: draft.category ?? '', date: draft.transaction_date.slice(0, 10),
      version: row.version + 1,
    } : row;
    if (action === 'confirm') this.posted.update(items => [...items, { ...updated, status: 'Posted' }]);
    if (action === 'link') this.posted.update(items => items.map(item => item.id === target
      ? { ...item, sources: [...new Set([...(item.sources ?? [item.source]), row.source])] } : item));
    this.pending.update(items => action === 'edit'
      ? items.map(item => item.id === row.id ? updated : item)
      : items.filter(item => item.id !== row.id));
  }
}
