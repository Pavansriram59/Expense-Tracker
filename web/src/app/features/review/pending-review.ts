import { notify } from '../../shared/notification';
import { BrnDialogService } from '@spartan-ng/brain/dialog';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { faEllipsis } from '@fortawesome/free-solid-svg-icons';
import { HlmButton } from '../../shared/helm-controls';
import { HlmTableImports } from '../../shared/helm-table';
import { HlmBadge } from '../../shared/helm-badge';
import { HlmDropdownMenuImports } from '../../shared/helm-dropdown-menu';
import { HlmTooltip } from '../../shared/helm-tooltip';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { BackNavigation } from '../../shared/back-navigation';
import { firstValueFrom, forkJoin } from 'rxjs';
import { CandidateMatch, Draft, FinanceApi, LedgerRow, Page, RealAccount, ReviewCandidate } from '../../core/api/finance-api';
import { apiError, requestState } from '../../core/api/request-state';
import { GmailDemo } from '../../mocks/gmail-demo';
import { Category } from '../../models/finance';
import { formatIstDateTime, formatIstIsoDate } from '../../models/date';
import { inr, paise } from '../../models/money';
import { openDetails } from '../../shared/details';
import { entities, openEditor, options } from '../../shared/editor';
import { RequestStatus } from '../../shared/request-status';
import { StateMessage } from '../../shared/state-message';
import { FinanceStore } from '../../state/finance-store';

type Context = { accounts: RealAccount[]; categories: Category[] };

/** Use the original observation, not the editable amount, for possible matches. */
export function compatible(candidate: ReviewCandidate, other: LedgerRow): boolean {
  return candidate.id !== other.id && paise(candidate.observedAmount) === other.amount &&
    candidate.observedDirection === other.direction && candidate.currency === other.currency;
}

/** Candidate review for all backend sources, with an isolated synthetic mode. */
@Component({
  imports: [BackNavigation, HlmButton, HlmTableImports, HlmBadge, HlmDropdownMenuImports, HlmTooltip,
    FaIconComponent, RequestStatus, StateMessage],
  templateUrl: './pending-review.html',
  styleUrls: ['../../shared/helm-ledger.css', './pending-review.css'],
  host: { '(window:focus)': 'refreshReview()' },
})
export class PendingReview {
  private readonly api = inject(FinanceApi);
  private readonly router = inject(Router);
  private readonly dialog = inject(BrnDialogService);
  private readonly sandbox = inject(GmailDemo);
  readonly demo = inject(FinanceStore).demo || inject(ActivatedRoute).snapshot.data['synthetic'] === true;
  readonly inr = inr;
  readonly moreIcon = faEllipsis;
  readonly page = signal(1);
  readonly request = requestState<Page<ReviewCandidate>>();
  readonly context = requestState<Context>();
  readonly rows = computed(() => this.demo ? this.sandbox.pending() : this.request.value()?.items ?? []);
  readonly choices = computed(() => this.demo
    ? { accounts: [this.sandbox.account], categories: this.sandbox.categories } : this.context.value());

  constructor() {
    if (this.demo) return;
    this.context.load(forkJoin({ accounts: this.api.accounts(), categories: this.api.categories() }));
    effect(() => this.request.load(this.api.pending(this.page()), true));
  }

  /** A different client may have imported or resolved candidates while this tab was inactive. */
  refreshReview(): void {
    if (!this.demo && !this.request.loading()) this.request.retry();
  }

  /** Format a candidate date or timestamp as `YYYY-MM-DD` in IST. */
  formatDate(value: string): string {
    return formatIstIsoDate(value);
  }

  /** Show extracted account reference until the reviewer assigns an owned account. */
  accountName(row: ReviewCandidate): string {
    return this.choices()?.accounts.find(account => account.id === row.accountId)?.name ??
      (row.reference ? 'Unassigned · ' + row.reference : 'Not assigned');
  }

  /** A local hint is used only in the explicitly synthetic demo. */
  duplicate(row: ReviewCandidate): boolean {
    if (!this.demo || !this.canFindMatch(row)) return false;
    return this.rows().some(other => this.canFindMatch(other) && row.source !== other.source && compatible(row, {
      ...other, amount: paise(other.observedAmount), direction: other.observedDirection,
    }) && formatIstIsoDate(row.observedDate) === formatIstIsoDate(other.observedDate))
      || (this.demo && this.sandbox.posted().some(item => compatible(row, item)));
  }

  /** Missing time does not rule out a server-side reference match. */
  canFindMatch(row: ReviewCandidate): boolean {
    return !this.adjustment(row) && !row.unknownDirection && (this.demo ? !!row.observedDate : row.source !== 'Manual');
  }

  /** Imported adjustments cannot use the standard payment editor. */
  adjustment(row: ReviewCandidate): boolean {
    return row.observationKind === 'refund' || row.observationKind === 'reversal';
  }

  /** Save a corrected draft or confirm a posting. */
  async edit(row: ReviewCandidate, confirm = false, split = false, occurrence?: string): Promise<void> {
    const context = this.choices();
    if (!context || this.adjustment(row)) return;
    let separate = false;
    if (!this.demo && confirm && !occurrence && this.canFindMatch(row)) {
      const matches = await this.readMatches(row);
      if (!matches) return;
      separate = matches.length > 0;
    }
    const accounts = context.accounts.filter(item => !item.archived && item.currency === row.currency);
    openEditor(this.dialog, {
      title: confirm ? 'Confirm ' + row.name : 'Edit ' + row.name,
      action: separate ? 'Confirm as separate payment' : confirm ? 'Confirm transaction' : 'Save corrections',
      message: (separate ? 'Possible duplicate: use Find match to compare the observations, or explicitly post this separately. ' : '') +
        this.reviewMessage(row, confirm, split),
      fields: [
        { key: 'merchant', label: 'Merchant or description', value: row.name },
        { key: 'date', label: 'Date', type: 'date', value: row.occurredAt ? formatIstIsoDate(row.occurredAt) : row.date },
        { key: 'amount', label: 'Amount (' + row.currency + ')', value: (row.amount / 100).toFixed(2) },
        { key: 'account', label: 'Account', options: entities(accounts), value: row.accountId },
        { key: 'direction', label: 'Type', options: options(['Income', 'Expense']),
          value: row.unknownDirection && !row.draft ? '' : row.direction },
        { key: 'category', label: 'Category', optional: true, value: this.categoryValue(context, row),
          options: this.categoryOptions(context, row) },
      ],
      save: async values => {
        const draft = this.draft(row, values, accounts, context.categories);
        if (split && draft.transaction_type !== 'EXPENSE') throw new Error('Only an expense can be shared.');
        if (this.demo) {
          this.sandbox.review(row, confirm ? 'confirm' : 'edit', draft);
          if (split) this.openSplitPlaceholder();
          return;
        }
        let transactionId: string | null = null;
        await this.apply(async () => {
          const result = await firstValueFrom(confirm ? this.api.confirm(row.id, row.version, draft, separate, occurrence)
            : this.api.editCandidate(row.id, row.version, draft));
          transactionId = result.transaction_id;
        });
        if (split && transactionId) void this.router.navigate(['/splits'], { queryParams: { transaction: transactionId } });
      },
    });
  }

  /** Reject a misidentified payment without posting it. */
  reject(row: ReviewCandidate): void {
    openEditor(this.dialog, {
      title: 'Reject ' + row.name, message: 'This removes the candidate from the pending queue without changing balances.',
      action: 'Reject transaction', fields: [], destructive: true,
      save: () => this.apply(() => this.demo ? this.sandbox.review(row, 'reject')
        : firstValueFrom(this.api.reject(row.id, row.version))),
    });
  }

  /** Let the menu return focus to its trigger before a dialog records that focus target. */
  reviewAction(row: ReviewCandidate, action: 'edit' | 'match' | 'shared' | 'reject'): void {
    queueMicrotask(() => {
      switch (action) {
        case 'edit': void this.edit(row); break;
        case 'match': void this.findMatch(row); break;
        case 'shared': void this.edit(row, true, true); break;
        case 'reject': this.reject(row); break;
      }
    });
  }

  /** Open the explicitly selected linking flow; never post a second payment. */
  async findMatch(row: ReviewCandidate): Promise<void> {
    if (!this.canFindMatch(row)) return;
    if (this.demo) {
      this.openDemoMatchEditor(row, this.sandbox.posted().filter(item => compatible(row, item)));
      return;
    }
    const matches = await this.readMatches(row);
    if (!matches) return;
    if (!matches.length) {
      notify('No duplicates or ambiguous recurring payments found.');
      return;
    }
    openEditor(this.dialog, {
      title: 'Review possible matches', action: 'Select match',
      message: 'Link existing payments without posting again, or confirm an expected recurring payment.',
      fields: [{ key: 'target', label: 'Matching observation', options: matches.map(item => ({
        value: item.candidate_id,
        label: [item.occurrence_id ? 'Recurring' : item.source, item.merchant,
          item.timestamp ? formatIstDateTime(item.timestamp) : null, item.transaction_id ? 'Posted' : 'Pending',
          item.reasons.map(reason => reason.toLowerCase().replaceAll('_', ' ')).join(', ')]
          .filter(Boolean).join(' · '),
      })) }],
      save: async values => {
        const selected = matches.find(item => item.candidate_id === values['target']);
        if (!selected) throw new Error('Select a matching observation.');
        if (!selected.transaction_id && selected.occurrence_id) {
          await this.edit(row, true, false, selected.occurrence_id);
          return;
        }
        await this.apply(() => firstValueFrom(selected.transaction_id
          ? this.api.linkDuplicate(row.id, row.version, selected.transaction_id)
          : this.api.linkCandidate(row.id, row.version, selected.candidate_id)));
      },
    });
  }

  private async readMatches(row: ReviewCandidate): Promise<CandidateMatch[] | null> {
    try {
      return await firstValueFrom(this.api.matches(row.id));
    } catch (error) {
      notify(apiError(error));
      return null;
    }
  }

  private openDemoMatchEditor(row: ReviewCandidate, matches: LedgerRow[]): void {
    if (!matches.length) {
      openDetails(this.dialog, { title: 'No compatible posting found',
        fields: [{ label: 'Next step', value: 'Only confirmed postings on the original date were searched.' }] });
      return;
    }
    openEditor(this.dialog, {
      title: 'Link duplicate observation', action: 'Link without posting',
      message: 'Check the merchant, account and date. Linking preserves this source without changing the balance.',
      fields: [{ key: 'target', label: 'Confirmed transaction', options: matches.map(item => ({
        value: item.id, label: [item.name, this.choices()?.accounts.find(account => account.id === item.accountId)?.name,
          item.date, inr(item.amount, item.currency)].filter(Boolean).join(' · '),
      })) }],
      save: values => this.apply(() => this.sandbox.review(row, 'link', undefined, values['target'])),
    });
  }

  private categoryValue(context: Context, row: ReviewCandidate): string {
    if (!row.categoryId) return '';
    return context.categories.find(item => item.name === row.categoryId && item.direction === row.direction)?.id ?? 'historical';
  }

  private categoryOptions(context: Context, row: ReviewCandidate) {
    const list = context.categories.map(category => ({ value: category.id, label: category.name + ' · ' + category.direction }));
    if (this.categoryValue(context, row) === 'historical') list.push({ value: 'historical', label: row.categoryId });
    return [{ value: '', label: 'Uncategorized' }, ...list];
  }

  private draft(row: ReviewCandidate, values: Record<string, string>, accounts: RealAccount[], categories: Category[]): Draft {
    const amount = values['amount'] ?? '';
    const account = accounts.find(item => item.id === values['account']);
    const direction = values['direction'];
    const selected = categories.find(item => item.id === values['category']);
    const historical = values['category'] === 'historical';
    const category = historical ? row.categoryId : selected?.name ?? null;
    if (!account || !(paise(amount) > 0)) throw new Error('Select an account and enter a positive amount with up to two decimals.');
    if ((selected && selected.direction !== direction) || (historical && row.direction !== direction)) {
      throw new Error('Choose a category that matches the transaction type.');
    }
    return {
      account_id: account.id, to_account_id: null, amount, currency: account.currency, category,
      transaction_type: direction === 'Income' ? 'INCOME' : 'EXPENSE',
      transaction_date: values['date'] === (row.occurredAt ? formatIstIsoDate(row.occurredAt) : row.date)
        ? row.occurredAt ?? row.observedDate : values['date'] + 'T00:00:00Z',
      description: values['merchant']!, notes: row.draft?.notes, payment_method: row.draft?.payment_method,
    };
  }

  private reviewMessage(row: ReviewCandidate, confirm: boolean, split: boolean): string {
    const warning = this.duplicate(row) ? 'Possible duplicate: compare the sources or link to an existing posting before confirming. ' : '';
    if (split) return warning + (this.demo ? 'The synthetic payment will post once.' :
      'The full payment will post once. The split editor opens next.');
    return warning + (confirm ? 'Confirm to post once to the selected account.' : 'Corrections are saved without posting.');
  }

  private async apply(action: () => unknown): Promise<void> {
    try {
      await action();
      if (!this.demo) this.request.retry();
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 409) this.request.retry();
      throw error;
    }
  }

  private openSplitPlaceholder(): void {
    openDetails(this.dialog, { title: 'Split expense · Phase 6 preview',
      fields: [{ label: 'Status', value: 'Payment posted. Split allocation and settlement are not available yet.' }] });
  }
}
