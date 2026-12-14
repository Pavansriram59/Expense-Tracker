import { TestBed } from '@angular/core/testing';
import { FINANCE_REPOSITORY } from '../core/finance-repository';
import { MockFinanceRepository } from '../mocks/mock-finance-repository';
import { FinanceStore } from './finance-store';

describe('FinanceStore', () => {
  let store: FinanceStore;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [{ provide: FINANCE_REPOSITORY, useClass: MockFinanceRepository }] });
    store = TestBed.inject(FinanceStore);
  });

  it('excludes pending imports until explicitly posted', () => {
    const row = store.transactions().find(item => item.status === 'Pending')!;
    const balance = store.balance(row.accountId);
    expect(store.posted()).not.toContain(row);
    store.save('transactions', { ...row, status: 'Posted' });
    expect(store.balance(row.accountId)).toBe(balance - row.amount);
    expect(store.pendingCount()).toBe(1);
  });

  it('keeps gross payments intact and settles a receivable once without posting income', () => {
    const row = store.posted().find(item => item.id === 't3')!;
    const balance = store.balance(row.accountId);
    store.split(row.id, [{ friendId: 'f1', amount: 10000 }]);
    expect(store.balance(row.accountId)).toBe(balance);
    expect(store.personalAmount(row)).toBe(row.amount - 10000);
    const split = store.splitFor(row.id)!;
    const postedCount = store.posted().length;
    store.settle(split.id, 'f1');
    store.settle(split.id, 'f1');
    expect(store.balance(row.accountId)).toBe(balance + 10000);
    expect(store.posted().length).toBe(postedCount);
  });

  it('rejects pending and oversized splits', () => {
    expect(() => store.split('t6', [{ friendId: 'f1', amount: 100 }])).toThrow();
    expect(() => store.split('t3', [{ friendId: 'f1', amount: 999999 }])).toThrow();
  });
});
