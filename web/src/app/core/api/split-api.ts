import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { apiRoot } from './config';

export interface FriendBalance {
  id: string; name: string; archived: boolean; balances: Record<string, string>;
}
export interface SplitShare {
  friend_id: string; amount: string; settled_amount: string; outstanding_amount: string;
}
export interface SplitBill {
  id: string; transaction_id: string; description: string | null; currency: string;
  gross_amount: string; refunded_amount: string; personal_amount: string; version: number;
  voided: boolean; shares: SplitShare[];
}
export interface Allocation {
  strategy: 'EQUAL' | 'EXACT' | 'PERCENTAGE';
  members: { friend_id: string; value?: string }[];
  personal_value?: string;
}
export interface CashEvent {
  id: string; split_id: string; friend_id: string | null; account_id: string;
  kind: 'RECEIPT' | 'REFUND' | 'REVERSAL'; currency: string; amount: string;
  created_at: string; reverses_id: string | null;
}

/** Split ledger API: the server calculates shares and reconciles cash. */
@Injectable({ providedIn: 'root' })
export class SplitApi {
  private readonly http = inject(HttpClient);

  /** Read private contacts, allocations, and cash history. */
  friends() { return this.http.get<FriendBalance[]>(apiRoot + '/friends'); }
  bills() { return this.http.get<SplitBill[]>(apiRoot + '/splits'); }
  history() { return this.http.get<CashEvent[]>(apiRoot + '/settlements'); }

  /** Add or update a contact without touching its allocations. */
  addFriend(name: string) { return this.http.post<FriendBalance>(apiRoot + '/friends', { name }); }
  editFriend(id: string, change: { name?: string; archived?: boolean }) {
    return this.http.patch<FriendBalance>(apiRoot + '/friends/' + id, change);
  }

  /** Allocate or correct a canonical payment at the revision shown in the editor. */
  create(transaction_id: string, version: number, allocation: Allocation) {
    return this.http.post<SplitBill>(apiRoot + '/splits', { transaction_id, version, allocation });
  }
  edit(id: string, version: number, allocation: Allocation) {
    return this.http.patch<SplitBill>(apiRoot + '/splits/' + id, { version, allocation });
  }

  /** Collect an exact amount, retaining the key when retrying the same request. */
  receive(split_id: string, friend_id: string, account_id: string, amount: string, key: string) {
    return this.http.post<CashEvent>(apiRoot + '/settlements', { split_id, friend_id, account_id, amount },
      { headers: { 'Idempotency-Key': key } });
  }

  /** Record a merchant refund or reverse a mistaken receipt. */
  refund(id: string, version: number, amount: string, key: string) {
    return this.http.post<CashEvent>(apiRoot + '/splits/' + id + '/refunds', { version, amount },
      { headers: { 'Idempotency-Key': key } });
  }
  reverse(id: string) {
    return this.http.post<CashEvent>(apiRoot + '/settlements/' + id + '/reverse', null);
  }
}
