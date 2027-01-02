import { BrnDialogService } from '@spartan-ng/brain/dialog';
import { HlmSelect } from '../../shared/helm-select';
import { HlmButton, HlmInput } from '../../shared/helm-controls';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { faEllipsis, faMagnifyingGlass } from '@fortawesome/free-solid-svg-icons';
import { HlmTableImports } from '../../shared/helm-table';
import { HlmBadge } from '../../shared/helm-badge';
import { HlmDropdownMenuImports } from '../../shared/helm-dropdown-menu';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { firstValueFrom, forkJoin, map } from 'rxjs';
import { Draft, FinanceApi, LedgerRow, Page, RealAccount, ReviewCandidate } from '../../core/api/finance-api';
import { requestState } from '../../core/api/request-state';
import { RequestStatus } from '../../shared/request-status';
import { Category, Direction } from '../../models/finance';
import { formatIstDate, formatIstIsoDate, istToday } from '../../models/date';
import { inr, paise, today } from '../../models/money';
import { FinanceStore } from '../../state/finance-store';
import { GmailDemo } from '../../mocks/gmail-demo';
import { openDetails } from '../../shared/details';
import { entities, openEditor, options } from '../../shared/editor';
import { icons } from '../../shared/icons';
import { StateMessage } from '../../shared/state-message';
import {
  ReviewContext,
  canFindMatch,
  isAdjustment,
  openMatchDialog,
  openRejectDialog,
  openReviewEditor,
  reviewBadge,
} from './review-actions';

/** Searchable transaction ledger with integrated Needs review exception queue. */
@Component({
  imports: [FaIconComponent, HlmButton, HlmInput, HlmSelect, HlmTableImports, HlmBadge,
    HlmDropdownMenuImports, StateMessage, RequestStatus],
  styleUrls: ['../../shared/helm-ledger.css', './transactions.css'], templateUrl: './transactions.html',
  host: { '(window:focus)': 'refreshOnFocus()' },
})
export class Transactions {
  readonly store = inject(FinanceStore);
  private readonly api = inject(FinanceApi);
  private readonly router = inject(Router);
  private readonly dialog = inject(BrnDialogService);
  private readonly sandbox = inject(GmailDemo);
  private readonly route = inject(ActivatedRoute);
  readonly inr = inr;
  protected readonly searchIcon = faMagnifyingGlass;
  protected readonly moreIcon = faEllipsis;
  protected readonly splitIcon = icons.splits;
  readonly query = signal('');
  readonly directionOptions = [{ value: '', label: 'All types' }, ...options(this.store.demo
    ? ['Income', 'Expense'] : ['Income', 'Expense', 'Transfer'])];
  readonly sourceOptions = [{ value: '', label: 'All sources' }, ...options(['Manual', 'SMS', 'Gmail'])];
  readonly statusOptions = this.store.demo
    ? [{ value: '', label: 'All statuses' }, { value: 'Posted', label: 'Confirmed' }, { value: 'needs_review', label: 'Needs review' }]
    : [{ value: '', label: 'Confirmed' }, { value: 'needs_review', label: 'Needs review' }, { value: 'All history', label: 'Include voided' }];
  readonly direction = signal('');
  readonly source = signal('');
  readonly status = signal(this.initialStatus());
  readonly needsReview = computed(() => this.status() === 'needs_review');
  readonly filtersActive = computed(() => !!(this.query() || this.direction() || this.source() || this.status()));
  readonly page = signal(1);
  readonly request = requestState<Page<LedgerRow>>();
  readonly pendingRequest = requestState<Page<ReviewCandidate>>();
  readonly choices = requestState<ReviewContext>();
  readonly context = computed<ReviewContext | null>(() => this.store.demo
    ? { accounts: [this.sandbox.account], categories: this.sandbox.categories } : this.choices.value());
  readonly activeLoading = computed(() => this.needsReview()
    ? (!this.store.demo && (this.pendingRequest.loading() || (!this.pendingRequest.value() && !this.pendingRequest.error())))
    : (this.request.loading() || (!this.store.demo && !this.request.value() && !this.request.error())));
  readonly activeError = computed(() => this.needsReview() ? this.pendingRequest.error() : this.request.error());
  readonly pendingRows = computed<ReviewCandidate[]>(() => {
    const items = this.store.demo ? this.sandbox.pending() : this.pendingRequest.value()?.items ?? [];
    return this.filterLocal(items);
  });
  readonly rows = computed<LedgerRow[]>(() => {
    if (this.needsReview()) return this.pendingRows();
    if (!this.store.demo) return this.request.value()?.items ?? [];
    return this.filterLocal(this.store.transactions().filter(row => !this.status() || row.status === this.status()));
  });
  readonly activePage = computed(() => this.needsReview() ? this.pendingRequest.value() : this.request.value());

  constructor() {
    this.route.queryParamMap.subscribe(params => {
      const param = params.get('status');
      if (param === 'needs_review' || param === 'Pending') this.filter('status', 'needs_review');
    });
    if (this.store.demo) return;
    this.loadChoices();
    effect(onCleanup => {
      const page = this.page();
      const q = this.query().trim();
      const type = this.direction().toUpperCase();
      const source = this.source().toUpperCase();
      const status = this.status();
      if (status === 'needs_review') {
        this.pendingRequest.load(this.api.pending(page), true);
        return;
      }
      const include_voided = status === 'All history';
      const timer = setTimeout(() => this.request.load(this.api.transactions({
        page, include_voided, ...(q ? { q } : {}), ...(type ? { type } : {}), ...(source ? { source } : {}),
      }), true), 200);
      onCleanup(() => clearTimeout(timer));
    });
  }

  /** Refresh Needs review if another client resolved items while this tab was inactive. */
  refreshOnFocus(): void {
    if (!this.store.demo && this.needsReview() && !this.pendingRequest.loading()) this.pendingRequest.retry();
  }

  /** Refresh account and category choices for editing and review confirmation. */
  loadChoices(): void {
    this.choices.load(forkJoin({ accounts: this.api.accounts(), categories: this.api.categories() }));
  }

  /** Retry whichever list is currently active. */
  retryActive(): void {
    if (this.needsReview()) this.pendingRequest.retry();
    else this.request.retry();
  }

  /** Reset the page on a filter change. */
  filter(target: 'query' | 'source' | 'direction' | 'status', value: string): void {
    this[target].set(value);
    this.page.set(1);
  }

  /** Restore the default ledger view and restart at the first page. */
  clearFilters(): void {
    this.query.set('');
    this.direction.set('');
    this.source.set('');
    this.status.set('');
    this.page.set(1);
  }

  /** Whether a row is an imported adjustment that cannot use the standard payment editor. */
  isAdjustmentRow(row: LedgerRow): boolean {
    return this.isCandidate(row) && isAdjustment(row);
  }

  /** Whether a row supports finding cross-source or recurring matches. */
  canMatchRow(row: LedgerRow): boolean {
    return this.isCandidate(row) && canFindMatch(row, this.store.demo);
  }

  /** Optional warning badge label explaining why an item requires review. */
  badgeFor(row: LedgerRow): string | null {
    if (!this.isCandidate(row)) return null;
    const allPending = this.store.demo ? this.sandbox.pending() : this.pendingRequest.value()?.items ?? [];
    const posted = this.store.demo ? this.sandbox.posted() : [];
    return reviewBadge(row, this.store.demo, allPending, posted);
  }

  /** Confirm a candidate inline directly from the Needs review filter. */
  confirmCandidate(row: LedgerRow): void {
    const context = this.context();
    if (!this.isCandidate(row) || !context || isAdjustment(row)) return;
    void openReviewEditor({
      dialog: this.dialog, api: this.api, router: this.router, sandbox: this.sandbox,
      demo: this.store.demo, context, row, confirm: true, refresh: () => this.refreshReview(),
    });
  }

  /** Let the dropdown restore trigger focus before opening a row dialog. */
  rowAction(row: LedgerRow, action: 'details' | 'review' | 'edit' | 'match' | 'shared' | 'reject' | 'void'): void {
    queueMicrotask(() => {
      if (this.isCandidate(row)) {
        this.candidateAction(row, action);
        return;
      }
      switch (action) {
        case 'details': this.details(row); break;
        case 'review': this.edit(row, true); break;
        case 'edit': this.edit(row); break;
        case 'void': this.voidRow(row); break;
      }
    });
  }

  /** Resolve an account's display name by ID without needing a row wrapper. */
  accountLabel(id: string): string {
    const accounts = this.choices.value()?.accounts ?? (this.store.demo ? [this.sandbox.account, ...this.store.data().accounts] : []);
    return accounts.find(item => item.id === id)?.name ?? '—';
  }

  /** Resolve the account's current display name or extracted suffix hint. */
  accountName(row: LedgerRow): string {
    const found = this.accountLabel(row.accountId);
    if (found !== '—') return found;
    if (this.isCandidate(row)) return row.reference ? 'Unassigned · ' + row.reference : 'Not assigned';
    return '—';
  }

  /** Resolve the category's current display name. */
  categoryName(id: string): string {
    return this.store.demo ? this.store.data().categories.find(row => row.id === id)?.name ?? 'Uncategorized' : id || 'Uncategorized';
  }

  /** Return the owner's personal share in paise only when the transaction is linked to a split bill. */
  personalShare(row: LedgerRow): number | null {
    if (this.store.demo) return this.store.splitFor(row.id) ? this.store.personalAmount(row) : null;
    return row.personalAmount ?? null;
  }

  /** Format a transaction date or timestamp in IST without a timezone suffix. */
  formatDate(value: string): string {
    return formatIstDate(value);
  }

  /** Show amounts, provenance and review status without modifying the ledger. */
  details(row: LedgerRow): void {
    if (!this.store.demo && row.status !== 'Pending') {
      openDetails(this.dialog, { title: row.name, load: this.api.transaction(row.id).pipe(map(item => this.liveDetails(item))) });
      return;
    }
    openDetails(this.dialog, { title: row.name, fields: [
      { label: 'Date', value: row.date || 'Date unknown' }, { label: 'Account', value: this.accountName(row) },
      { label: 'Category', value: this.categoryName(row.categoryId) }, { label: 'Type', value: row.direction },
      { label: 'Gross amount', value: inr(row.amount, row.currency) },
      ...(this.store.demo ? [{ label: 'Personal amount', value: inr(this.store.personalAmount(row)) }] : []),
      { label: 'Source', value: row.sources?.join(', ') || row.source }, { label: 'Status', value: row.status },
    ] }, '460');
  }

  /** Open manual creation, edit, or explicit demo import review. */
  edit(row?: LedgerRow, review = false): void {
    if (!this.store.demo) { this.editLive(row, row?.direction === 'Transfer'); return; }
    const split = row ? this.store.splitFor(row.id) : undefined;
    openEditor(this.dialog, {
      action: review ? 'Post transaction' : undefined,
      title: review ? 'Review and post transaction' : row ? 'Edit transaction' : 'Add transaction',
      fields: [
        { key: 'name', label: 'Description', value: row?.name },
        { key: 'date', label: 'Date', type: 'date', value: row?.date ?? today() },
        ...(!split ? [
          { key: 'amount', label: 'Amount (INR)', type: 'text', value: row ? String(row.amount / 100) : '' },
          { key: 'account', label: 'Account', options: entities(this.store.data().accounts), value: row?.accountId },
        ] : []),
        { key: 'category', label: 'Category', options: this.store.data().categories
          .filter(category => !split || category.direction === 'Expense')
          .map(category => ({ value: category.id, label: category.name + ' · ' + category.direction })), value: row?.categoryId },
      ],
      save: value => {
        const amount = split && row ? row.amount : paise(value['amount'] ?? '');
        const accountId = split && row ? row.accountId : value['account']!;
        const category = this.store.data().categories.find(item => item.id === value['category']);
        if (!Number.isSafeInteger(amount) || amount <= 0 || !category ||
          !this.store.data().accounts.some(account => account.id === accountId)) {
          throw new Error('Select an account and category, and enter a positive INR amount with up to two decimals.');
        }
        const direction: Direction = category.direction;
        this.store.save('transactions', {
          id: row?.id ?? crypto.randomUUID(), name: value['name']!, date: value['date']!,
          amount, accountId, categoryId: category.id, direction, source: row?.source ?? 'Manual',
          status: review ? 'Posted' : row?.status ?? 'Posted',
        });
      },
    });
  }

  /** Open a two-account transfer editor. */
  transfer(): void { this.editLive(undefined, true); }

  /** Confirm deleting all transactions, candidates, and linked splits for testing. */
  deleteAll(): void {
    openEditor(this.dialog, {
      title: 'Delete all transactions?', action: 'Delete all', fields: [], destructive: true,
      message: 'This permanently deletes all transactions, pending review items, and split allocations, and resets account balances to their opening balances.',
      save: async () => {
        await firstValueFrom(this.api.deleteAll());
        this.page.set(1);
        this.refreshReview();
      },
    });
  }

  /** Confirm voiding; the server reverses the account effects. */
  voidRow(row: LedgerRow): void {
    openEditor(this.dialog, {
      title: 'Void ' + row.name, action: 'Void transaction', fields: [], destructive: true,
      message: 'This reverses the balance changes and keeps the entry in your history.',
      save: async () => { await firstValueFrom(this.api.void(row.id)); this.request.retry(); },
    });
  }

  private initialStatus(): string {
    const param = this.route.snapshot.queryParamMap.get('status');
    return param === 'needs_review' || param === 'Pending' ? 'needs_review' : '';
  }

  private isCandidate(row: LedgerRow): row is ReviewCandidate {
    return this.needsReview() && 'observedAmount' in row;
  }

  private filterLocal<T extends LedgerRow>(items: T[]): T[] {
    const q = this.query().trim().toLowerCase();
    return items.filter(row =>
      (!this.direction() || row.direction === this.direction()) &&
      (!this.source() || row.source === this.source() || (row.sources?.includes(this.source() as never) ?? false)) &&
      (!q || [row.name, this.accountName(row), this.categoryName(row.categoryId)].some(
        value => value.toLowerCase().includes(q))),
    );
  }

  private candidateAction(row: ReviewCandidate, action: string): void {
    const context = this.context();
    const deps = {
      dialog: this.dialog, api: this.api, router: this.router, sandbox: this.sandbox,
      demo: this.store.demo, row, refresh: () => this.refreshReview(),
    };
    switch (action) {
      case 'details': this.details(row); break;
      case 'review': if (context) void openReviewEditor({ ...deps, context, confirm: true }); break;
      case 'edit': if (context) void openReviewEditor({ ...deps, context }); break;
      case 'shared': if (context) void openReviewEditor({ ...deps, context, confirm: true, split: true }); break;
      case 'match': if (context) void openMatchDialog({ ...deps, context }); break;
      case 'reject': openRejectDialog(deps); break;
    }
  }

  private refreshReview(): void {
    this.pendingRequest.retry();
    if (!this.store.demo) this.request.retry();
  }

  private liveDetails(row: LedgerRow) {
    return [
      { label: 'Date', value: formatIstIsoDate(row.occurredAt ?? row.date) }, { label: 'Account', value: this.accountName(row) },
      ...(row.draft?.to_account_id ? [{ label: 'Destination', value: this.accountName({ ...row, accountId: row.draft.to_account_id }) }] : []),
      { label: 'Amount', value: inr(row.amount, row.currency) },
      ...(row.personalAmount != null ? [{ label: 'Your share', value: inr(row.personalAmount, row.currency) }] : []),
      { label: 'Type', value: row.direction },
      { label: 'Category', value: this.categoryName(row.categoryId) },
      { label: 'Sources', value: row.sources?.join(', ') || row.source }, { label: 'Status', value: row.status },
      { label: 'Revision', value: String(row.version ?? 1) },
    ];
  }

  private editLive(row: LedgerRow | undefined, transfer: boolean): void {
    const context = this.choices.value();
    if (!context) return;
    const key = crypto.randomUUID();
    const accounts = context.accounts.filter(account => !account.archived);
    const categories = context.categories.map(category => ({ value: category.id, label: category.name + ' · ' + category.direction }));
    const assigned = context.categories.find(category => category.name === row?.categoryId && category.direction === row.direction);
    const legacy = !!row?.categoryId && !assigned;
    if (legacy) categories.unshift({ value: 'historical', label: row.categoryId + ' · Historical' });
    openEditor(this.dialog, {
      title: row ? 'Edit transaction' : transfer ? 'Transfer funds' : 'Add transaction',
      action: transfer && !row ? 'Transfer funds' : undefined,
      fields: [
        { key: 'name', label: 'Description', value: row?.draft?.description ?? row?.name, optional: true },
        { key: 'date', label: 'Date', type: 'date', value: row?.occurredAt ? formatIstIsoDate(row.occurredAt) : row?.date ?? istToday() },
        { key: 'amount', label: 'Amount', value: row ? String(row.amount / 100) : '', type: 'text' },
        { key: 'account', label: 'Account', options: entities(accounts), value: row?.accountId },
        ...(transfer ? [{ key: 'to', label: 'Destination account', options: entities(accounts), value: row?.draft?.to_account_id ?? '' }] : [
          { key: 'direction', label: 'Type', options: options(['Income', 'Expense']), value: row?.direction ?? 'Expense' },
          { key: 'category', label: 'Category', options: [{ value: '', label: 'Uncategorized' }, ...categories],
            value: assigned?.id ?? (legacy ? 'historical' : ''), optional: true },
        ]),
      ],
      save: async values => {
        const draft = this.buildDraft(values, accounts, context.categories, row, transfer);
        if (row) await firstValueFrom(this.api.edit(row.id, row.version!, draft));
        else await firstValueFrom(this.api.post(draft, key));
        this.request.retry();
      },
    });
  }

  private buildDraft(
    values: Record<string, string>, accounts: RealAccount[], categories: Category[],
    row: LedgerRow | undefined, transfer: boolean,
  ): Draft {
    const account = accounts.find(item => item.id === values['account']);
    const destination = accounts.find(item => item.id === values['to']);
    const chosen = categories.find(item => item.id === values['category']);
    const amount = values['amount'] ?? '';
    if (!account || !(paise(amount) > 0)) throw new Error('Select an account and enter a positive amount with up to two decimals.');
    if (transfer && (!destination || destination.id === account.id || destination.currency !== account.currency)) {
      throw new Error('Choose two different accounts in the same currency.');
    }
    const direction = values['direction'];
    if ((chosen && chosen.direction !== direction) || (values['category'] === 'historical' && row?.direction !== direction)) {
      throw new Error('Choose a category that matches the transaction type.');
    }
    const date = values['date'];
    return {
      account_id: account.id, to_account_id: transfer ? destination!.id : null, currency: account.currency,
      transaction_type: transfer ? 'TRANSFER' : direction === 'Income' ? 'INCOME' : 'EXPENSE',
      amount, transaction_date: date === (row?.occurredAt ? formatIstIsoDate(row.occurredAt) : row?.date) && row?.occurredAt
        ? row.occurredAt : date + 'T00:00:00Z',
      category: transfer ? null : values['category'] === 'historical' ? row?.categoryId ?? null : chosen?.name ?? null,
      description: values['name'] || null, notes: row?.draft?.notes, payment_method: row?.draft?.payment_method,
    };
  }
}
