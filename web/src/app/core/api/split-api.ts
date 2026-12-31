import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { apiRoot } from './config';

export interface FriendBalance {
  id: string; name: string; archived: boolean; balances: Record<string, string>;
}
export type SplitGroupStatus = 'empty' | 'active' | 'settled';
export interface SplitGroup {
  id: string; name: string; description: string | null; archived: boolean; version: number;
  member_ids: string[]; bill_ids: string[];
  total_gross: Record<string, string>; total_outstanding: Record<string, string>;
  status: SplitGroupStatus; settled_at: string | null; created_at: string; updated_at: string;
}
export interface SplitShare {
  friend_id: string; amount: string; settled_amount: string; outstanding_amount: string;
}
export interface SplitBill {
  id: string; transaction_id: string; group_id?: string | null; description: string | null; currency: string;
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

  /** Read private contacts, groups, allocations, and cash history. */
  friends() { return this.http.get<FriendBalance[]>(apiRoot + '/friends'); }
  groups() { return this.http.get<SplitGroup[]>(apiRoot + '/split-groups'); }
  bills() { return this.http.get<SplitBill[]>(apiRoot + '/splits'); }
  history() { return this.http.get<CashEvent[]>(apiRoot + '/settlements'); }

  /** Add or update a contact without touching its allocations. */
  addFriend(name: string) { return this.http.post<FriendBalance>(apiRoot + '/friends', { name }); }
  editFriend(id: string, change: { name?: string; archived?: boolean }) {
    return this.http.patch<FriendBalance>(apiRoot + '/friends/' + id, change);
  }
  deleteFriend(id: string) {
    return this.http.delete<void>(apiRoot + '/friends/' + id);
  }

  /** Create, update, archive, or manage membership for split groups. */
  addGroup(body: { name: string; description?: string | null; member_ids?: string[] }) {
    return this.http.post<SplitGroup>(apiRoot + '/split-groups', body);
  }
  editGroup(id: string, change: { version: number; name?: string; description?: string | null; archived?: boolean }) {
    return this.http.patch<SplitGroup>(apiRoot + '/split-groups/' + id, change);
  }
  addGroupMember(groupId: string, friendId: string) {
    return this.http.post<SplitGroup>(apiRoot + '/split-groups/' + groupId + '/members', { friend_id: friendId });
  }
  removeGroupMember(groupId: string, friendId: string) {
    return this.http.delete<SplitGroup>(apiRoot + '/split-groups/' + groupId + '/members/' + friendId);
  }
  deleteGroup(id: string) {
    return this.http.delete<void>(apiRoot + '/split-groups/' + id);
  }

  /** Allocate or correct a canonical payment at the revision shown in the editor. */
  create(transaction_id: string, version: number, allocation: Allocation, group_id?: string | null) {
    const body = group_id === undefined ? { transaction_id, version, allocation } : { transaction_id, version, allocation, group_id };
    return this.http.post<SplitBill>(apiRoot + '/splits', body);
  }
  edit(id: string, version: number, allocation: Allocation, group_id?: string | null) {
    const body = group_id === undefined ? { version, allocation } : { version, allocation, group_id };
    return this.http.patch<SplitBill>(apiRoot + '/splits/' + id, body);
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
