import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { map } from 'rxjs';
import { Account, AccountKind, Category, Direction, Source, Transaction } from '../../models/finance';
import { formatIstIsoDate } from '../../models/date';
import { paise } from '../../models/money';
import { apiRoot } from './config';

type Kind = 'INCOME' | 'EXPENSE' | 'TRANSFER';
type WireSource = 'MANUAL' | 'SMS' | 'GMAIL';
const accountTypes = { Bank: 'BANK', Cash: 'CASH', Card: 'CREDIT_CARD', Wallet: 'UPI_WALLET' } as const;
type WireAccountKind = typeof accountTypes[AccountKind];
const displayKinds = { BANK: 'Bank', CASH: 'Cash', CREDIT_CARD: 'Card', UPI_WALLET: 'Wallet' } as const;
const displaySources: Record<WireSource, Source> = { MANUAL: 'Manual', SMS: 'SMS', GMAIL: 'Gmail' };

interface WireAccount {
  id: string; name: string; account_type: WireAccountKind; currency: string;
  opening_balance: string; current_balance: string; account_number_suffix: string | null; archived_at: string | null;
  created_at: string; updated_at: string;
}
interface WireCategory { id: string; name: string; direction: 'INCOME' | 'EXPENSE'; built_in: boolean }
export interface Draft {
  transaction_type: Kind; account_id: string; to_account_id: string | null; amount: string;
  currency: string; transaction_date: string; category: string | null; description: string | null;
  notes?: string | null; payment_method?: string | null;
}
export interface WireTransaction extends Draft {
  id: string; version: number; status: 'CONFIRMED' | 'VOIDED'; original_amount: string;
  personal_amount?: string | null;
  needs_check?: boolean;
  sources: { source: WireSource }[];
}
interface WireCandidate {
  id: string; version: number; source: WireSource; draft: Draft | null;
  sources?: { source: WireSource }[];
  facts: { amount: string; currency: string; direction: 'debit' | 'credit' | null; timestamp: string | null;
    kind?: 'payment' | 'refund' | 'reversal';
    merchant: string | null; account_reference: string | null; parse_confidence: string };
  transaction_id: string | null;
}
export interface CandidateMatch {
  candidate_id: string; transaction_id: string | null; source: WireSource;
  occurrence_id?: string | null;
  merchant: string | null; timestamp: string | null; reasons: string[];
}
export interface Page<T> { items: T[]; page: number; limit: number; has_more: boolean }
interface Month { month: string; income: string; expenses: string }
export interface DashboardResponse extends Month {
  total_balance: string; savings: string; receivables: string; currency: string; pending_count: number;
  categories: { name: string; amount: string }[]; trend: Month[]; recent_transactions: WireTransaction[];
}
export interface LedgerRow extends Transaction {
  version?: number; currency?: string; draft?: Draft; sources?: Source[]; occurredAt?: string;
  personalAmount?: number | null;
  needsCheck?: boolean;
}
export interface ReviewCandidate extends LedgerRow {
  version: number; currency: string; confidence: number; reference: string | null;
  observedAmount: string; observedDirection: Direction; observedDate: string;
  observationKind?: 'payment' | 'refund' | 'reversal';
  unknownDirection?: boolean;
}
export interface RealAccount extends Account { current: number; currency: string; archived: boolean; suffix: string | null }

/** Map one ledger response without recomputing backend financial values. */
export function ledgerRow(row: WireTransaction): LedgerRow {
  const sources = [...new Set(row.sources.map(item => displaySources[item.source]))];
  return {
    id: row.id, name: row.description ?? (row.transaction_type === 'TRANSFER' ? 'Account transfer' : 'Transaction'),
    amount: paise(row.amount), accountId: row.account_id, categoryId: row.category ?? '',
    direction: row.transaction_type === 'TRANSFER' ? 'Transfer' : row.transaction_type === 'INCOME' ? 'Income' : 'Expense',
    date: formatIstIsoDate(row.transaction_date), source: sources[0] ?? 'Manual', sources,
    occurredAt: row.transaction_date, status: row.status === 'VOIDED' ? 'Voided' : 'Posted', version: row.version, currency: row.currency,
    personalAmount: row.personal_amount != null ? paise(row.personal_amount) : null,
    needsCheck: row.needs_check === true, draft: row,
  };
}

function candidateRow(row: WireCandidate): ReviewCandidate {
  const draft = row.draft;
  const date = draft?.transaction_date ?? row.facts.timestamp ?? '';
  const observationKind = row.facts.kind ?? 'payment';
  const observedDirection = observationKind === 'payment' && row.facts.direction === 'credit' ? 'Income' : 'Expense';
  return {
    id: row.id, name: draft?.description ?? row.facts.merchant ?? 'Imported transaction',
    amount: paise(draft?.amount ?? row.facts.amount), accountId: draft?.account_id ?? '', categoryId: draft?.category ?? '',
    direction: draft ? draft.transaction_type === 'INCOME' ? 'Income' : 'Expense' : observedDirection,
    date: date ? formatIstIsoDate(date) : '', source: displaySources[row.source] ?? 'Other import',
    sources: [...new Set((row.sources ?? [{ source: row.source }]).map(item => displaySources[item.source]))],
    occurredAt: date || undefined, status: 'Pending', version: row.version, currency: draft?.currency ?? row.facts.currency,
    draft: draft ?? undefined, confidence: Number(row.facts.parse_confidence), reference: row.facts.account_reference,
    observedAmount: row.facts.amount, observedDirection, observedDate: row.facts.timestamp ?? '',
    observationKind, unknownDirection: row.facts.direction === null,
  };
}

function account(row: WireAccount): RealAccount {
  return { id: row.id, name: row.name, kind: displayKinds[row.account_type], opening: paise(row.opening_balance),
    current: paise(row.current_balance), currency: row.currency, archived: row.archived_at !== null, suffix: row.account_number_suffix };
}

function compareAccountTimestamps(left: string, right: string): number {
  // PostgreSQL can distinguish writes within the same JavaScript millisecond.
  const fraction = (value: string) => Number('0.' + (value.match(/\.(\d+)/)?.[1] ?? '0'));
  return Date.parse(left) - Date.parse(right) || fraction(left) - fraction(right);
}

function includeAcknowledgedAccount(rows: WireAccount[], acknowledged?: WireAccount): WireAccount[] {
  if (!acknowledged) return rows;
  const current = rows.find(row => row.id === acknowledged.id);
  if (!current) {
    return [...rows, acknowledged].sort((left, right) =>
      compareAccountTimestamps(left.created_at, right.created_at) || left.id.localeCompare(right.id));
  }
  if (compareAccountTimestamps(current.updated_at, acknowledged.updated_at) >= 0) return rows;
  return rows.map(row => row.id === acknowledged.id ? acknowledged : row);
}

function category(row: WireCategory): Category {
  return { id: row.id, name: row.name, direction: row.direction === 'INCOME' ? 'Income' : 'Expense', builtIn: row.built_in };
}

/** Typed client for the FastAPI financial endpoints. */
@Injectable({ providedIn: 'root' })
export class FinanceApi {
  private readonly http = inject(HttpClient);

  /** Read accounts without letting a stale list replace a server-acknowledged write. */
  accounts(acknowledged?: WireAccount) {
    return this.http.get<WireAccount[]>(apiRoot + '/accounts')
      .pipe(map(rows => includeAcknowledgedAccount(rows, acknowledged).map(account)));
  }
  /** Reload live account detail. */
  account(id: string) { return this.http.get<WireAccount>(apiRoot + '/accounts/' + id).pipe(map(account)); }
  /** Create an account and its opening position. */
  createAccount(name: string, kind: AccountKind, opening: string, currency: string, suffix: string | null) {
    return this.http.post<WireAccount>(apiRoot + '/accounts', {
      name, account_type: accountTypes[kind], opening_balance: opening, currency, account_number_suffix: suffix,
    });
  }
  /** Update metadata and optionally opening balance without dropping confirmed transaction effects. */
  updateAccount(id: string, name: string, suffix: string | null, openingBalance?: string) {
    const body = openingBalance === undefined
      ? { name, account_number_suffix: suffix }
      : { name, account_number_suffix: suffix, opening_balance: openingBalance };
    return this.http.patch<WireAccount>(apiRoot + '/accounts/' + id, body);
  }
  /** Archive without deleting historical entries. */
  archiveAccount(id: string) { return this.http.post<WireAccount>(apiRoot + '/accounts/' + id + '/archive', null); }

  /** Read default and custom category choices. */
  categories() { return this.http.get<WireCategory[]>(apiRoot + '/categories').pipe(map(rows => rows.map(category))); }
  /** Add a custom category to the caller's catalog. */
  createCategory(name: string, direction: Direction) {
    return this.http.post<WireCategory>(apiRoot + '/categories', { name, direction: direction.toUpperCase() });
  }
  /** Rename a custom category. */
  renameCategory(id: string, name: string) {
    return this.http.patch<WireCategory>(apiRoot + '/categories/' + id, { name });
  }

  /** Read a filtered ledger page. */
  transactions(params: Record<string, string | number | boolean>) {
    return this.http.get<Page<WireTransaction>>(apiRoot + '/transactions', { params })
      .pipe(map(page => ({ ...page, items: page.items.map(ledgerRow) })));
  }
  /** Read queued observations separately from the ledger. */
  pending(page: number) {
    return this.http.get<Page<WireCandidate>>(apiRoot + '/transaction-candidates', { params: { page, status: 'PENDING' } })
      .pipe(map(result => ({ ...result, items: result.items.map(candidateRow) })));
  }
  /** Read a canonical entry and its source attribution. */
  transaction(id: string) {
    return this.http.get<WireTransaction>(apiRoot + '/transactions/' + id).pipe(map(ledgerRow));
  }
  /** Post a new payment or transfer with a caller-provided idempotency key. */
  post(draft: Draft, key: string) {
    const path = draft.transaction_type === 'TRANSFER' ? '/accounts/transfer' : '/transactions';
    return this.http.post<WireTransaction>(apiRoot + path, draft, { headers: { 'Idempotency-Key': key } });
  }
  /** Edit the observed ledger revision, preserving original source and metadata. */
  edit(id: string, version: number, draft: Draft) {
    return this.http.patch<WireTransaction>(apiRoot + '/transactions/' + id, { version, draft });
  }
  /** Void a posted entry using the backend reversal rules. */
  void(id: string) { return this.http.delete<WireTransaction>(apiRoot + '/transactions/' + id); }
  /** Delete all owner transactions, candidates, and splits for testing reset. */
  deleteAll() {
    return this.http.delete<{ deleted_transactions: number; deleted_candidates: number }>(apiRoot + '/transactions');
  }
  /** Explicitly confirm a reviewed candidate. */
  confirm(id: string, version: number, draft: Draft, separate = false, occurrence?: string) {
    return this.decide(id, { version, action: 'CONFIRM', draft, ...(separate ? { allow_separate: true } : {}),
      ...(occurrence ? { occurrence_id: occurrence } : {}) });
  }
  /** Save reviewed corrections separately from posting. */
  editCandidate(id: string, version: number, draft: Draft) {
    return this.http.patch<WireCandidate>(apiRoot + '/transaction-candidates/' + id, { version, draft });
  }
  /** Dismiss an incorrectly detected payment without affecting balances. */
  reject(id: string, version: number) {
    return this.decide(id, { version, action: 'REJECT' });
  }
  /** Attach an observation to a compatible confirmed posting without posting again. */
  linkDuplicate(id: string, version: number, transaction_id: string) {
    return this.decide(id, { version, action: 'DUPLICATE', transaction_id });
  }
  /** Retrieve backend suggestions without client-side amount matching. */
  matches(id: string) {
    return this.http.get<CandidateMatch[]>(apiRoot + '/transaction-candidates/' + id + '/matches');
  }
  /** Combine two pending observations, leaving the selected primary unposted. */
  linkCandidate(id: string, version: number, other_candidate_id: string) {
    return this.decide(id, { version, action: 'LINK_CANDIDATE', other_candidate_id });
  }
  private decide(id: string, body: {
    version: number; action: 'CONFIRM' | 'REJECT' | 'DUPLICATE' | 'LINK_CANDIDATE';
    draft?: Draft; transaction_id?: string; other_candidate_id?: string; allow_separate?: boolean; occurrence_id?: string;
  }) {
    return this.http.post<WireCandidate>(apiRoot + '/transaction-candidates/' + id + '/decisions', body);
  }
  /** Load authoritative monthly and account totals. */
  dashboard(month: string) {
    return this.http.get<DashboardResponse>(apiRoot + '/analytics/dashboard', { params: { month } });
  }
}
