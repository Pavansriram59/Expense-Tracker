import { HttpErrorResponse } from '@angular/common/http';
import { BrnDialogService } from '@spartan-ng/brain/dialog';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { CandidateMatch, Draft, FinanceApi, LedgerRow, RealAccount, ReviewCandidate } from '../../core/api/finance-api';
import { apiError } from '../../core/api/request-state';
import { GmailDemo } from '../../mocks/gmail-demo';
import { Category } from '../../models/finance';
import { formatIstDateTime, formatIstIsoDate } from '../../models/date';
import { inr, paise } from '../../models/money';
import { openDetails } from '../../shared/details';
import { entities, openEditor, options } from '../../shared/editor';
import { notify } from '../../shared/notification';

export type ReviewContext = { accounts: RealAccount[]; categories: Category[] };

/** Compare immutable observation facts, not the editable draft amount, for duplicate hints. */
export function compatibleObservation(candidate: ReviewCandidate, other: LedgerRow): boolean {
  return candidate.id !== other.id && paise(candidate.observedAmount) === other.amount &&
    candidate.observedDirection === other.direction && candidate.currency === other.currency;
}

/** Imported refunds and reversals cannot use the standard payment posting form. */
export function isAdjustment(row: ReviewCandidate): boolean {
  return row.observationKind === 'refund' || row.observationKind === 'reversal';
}

/** Missing time does not rule out a server-side reference match. */
export function canFindMatch(row: ReviewCandidate, demo: boolean): boolean {
  return !isAdjustment(row) && !row.unknownDirection && (demo ? !!row.observedDate : row.source !== 'Manual');
}

/** Summarize the reason a candidate remained in the Needs review filter. */
export function reviewBadge(
  row: ReviewCandidate, demo: boolean, pendingRows: ReviewCandidate[], postedRows: LedgerRow[],
): string | null {
  const adjustment = isAdjustment(row);
  const directionMissing = !adjustment && row.unknownDirection && !row.draft;
  const detailsMissing = !row.date || (!adjustment && (!row.accountId || directionMissing));
  const needsAttention = row.confidence < 0.8;
  const possibleDuplicate = demo && canFindMatch(row, demo) && (
    pendingRows.some(other => canFindMatch(other, demo) && row.source !== other.source && compatibleObservation(row, {
      ...other, amount: paise(other.observedAmount), direction: other.observedDirection,
    }) && formatIstIsoDate(row.observedDate) === formatIstIsoDate(other.observedDate))
    || postedRows.some(item => compatibleObservation(row, item))
  );
  if (possibleDuplicate && needsAttention) return 'Possible duplicate · Low confidence';
  if (possibleDuplicate) return 'Possible duplicate';
  if (needsAttention) return 'Needs attention';
  if (detailsMissing) return 'Missing details';
  return adjustment ? (row.observationKind === 'refund' ? 'Refund' : 'Reversal') : null;
}

/** Open the inline review editor to save corrections or confirm a posting. */
export async function openReviewEditor(deps: {
  dialog: BrnDialogService; api: FinanceApi; router: Router; sandbox: GmailDemo;
  demo: boolean; context: ReviewContext; row: ReviewCandidate;
  confirm?: boolean; split?: boolean; occurrence?: string; refresh: () => void;
}): Promise<void> {
  const { dialog, api, router, sandbox, demo, context, row, confirm = false, split = false, occurrence, refresh } = deps;
  if (isAdjustment(row)) return;
  let separate = false;
  if (!demo && confirm && !occurrence && canFindMatch(row, demo)) {
    const matches = await readMatches(api, row);
    if (!matches) return;
    separate = matches.length > 0;
  }
  const accounts = context.accounts.filter(item => !item.archived && item.currency === row.currency);
  openEditor(dialog, {
    title: confirm ? 'Confirm ' + row.name : 'Edit ' + row.name,
    action: separate ? 'Confirm as separate payment' : confirm ? 'Confirm transaction' : 'Save corrections',
    message: (separate ? 'Possible duplicate: use Find match to compare the observations, or explicitly post this separately. ' : '') +
      (split ? (demo ? 'The synthetic payment will post once.' : 'The full payment will post once. The split editor opens next.')
        : confirm ? 'Confirm to post once to the selected account.' : 'Corrections are saved without posting.'),
    fields: [
      { key: 'merchant', label: 'Merchant or description', value: row.name },
      { key: 'date', label: 'Date', type: 'date', value: row.occurredAt ? formatIstIsoDate(row.occurredAt) : row.date },
      { key: 'amount', label: 'Amount (' + row.currency + ')', value: (row.amount / 100).toFixed(2) },
      { key: 'account', label: 'Account', options: entities(accounts), value: row.accountId },
      { key: 'direction', label: 'Type', options: options(['Income', 'Expense']),
        value: row.unknownDirection && !row.draft ? '' : row.direction },
      { key: 'category', label: 'Category', optional: true, value: categoryValue(context, row),
        options: categoryOptions(context, row) },
    ],
    save: async values => {
      const draft = buildReviewDraft(row, values, accounts, context.categories);
      if (split && draft.transaction_type !== 'EXPENSE') throw new Error('Only an expense can be shared.');
      if (demo) {
        sandbox.review(row, confirm ? 'confirm' : 'edit', draft);
        if (split) {
          openDetails(dialog, { title: 'Split expense · preview',
            fields: [{ label: 'Status', value: 'Payment posted in demo mode.' }] });
        }
        return;
      }
      let transactionId: string | null = null;
      await applyMutation(demo, refresh, async () => {
        const result = await firstValueFrom(confirm
          ? api.confirm(row.id, row.version, draft, separate, occurrence)
          : api.editCandidate(row.id, row.version, draft));
        transactionId = result.transaction_id;
      });
      if (split && transactionId) void router.navigate(['/splits'], { queryParams: { transaction: transactionId } });
    },
  });
}

/** Reject a misidentified observation without altering account balances. */
export function openRejectDialog(deps: {
  dialog: BrnDialogService; api: FinanceApi; sandbox: GmailDemo;
  demo: boolean; row: ReviewCandidate; refresh: () => void;
}): void {
  const { dialog, api, sandbox, demo, row, refresh } = deps;
  openEditor(dialog, {
    title: 'Reject ' + row.name, message: 'This removes the candidate from Needs review without changing balances.',
    action: 'Reject transaction', fields: [], destructive: true,
    save: () => applyMutation(demo, refresh, () => demo ? sandbox.review(row, 'reject')
      : firstValueFrom(api.reject(row.id, row.version))),
  });
}

/** Open server-ranked duplicate and recurring matches for an ambiguous observation. */
export async function openMatchDialog(deps: {
  dialog: BrnDialogService; api: FinanceApi; router: Router; sandbox: GmailDemo;
  demo: boolean; context: ReviewContext; row: ReviewCandidate; refresh: () => void;
}): Promise<void> {
  const { dialog, api, sandbox, demo, context, row, refresh } = deps;
  if (!canFindMatch(row, demo)) return;
  if (demo) {
    const matches = sandbox.posted().filter(item => compatibleObservation(row, item));
    if (!matches.length) {
      openDetails(dialog, { title: 'No compatible posting found',
        fields: [{ label: 'Next step', value: 'Only confirmed postings on the original date were searched.' }] });
      return;
    }
    openEditor(dialog, {
      title: 'Link duplicate observation', action: 'Link without posting',
      message: 'Check the merchant, account and date. Linking preserves this source without changing the balance.',
      fields: [{ key: 'target', label: 'Confirmed transaction', options: matches.map(item => ({
        value: item.id, label: [item.name, context.accounts.find(a => a.id === item.accountId)?.name,
          item.date, inr(item.amount, item.currency)].filter(Boolean).join(' · '),
      })) }],
      save: values => applyMutation(demo, refresh, () => sandbox.review(row, 'link', undefined, values['target'])),
    });
    return;
  }
  const matches = await readMatches(api, row);
  if (!matches) return;
  if (!matches.length) {
    notify('No duplicates or ambiguous recurring payments found.');
    return;
  }
  openEditor(dialog, {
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
        await openReviewEditor({ ...deps, confirm: true, occurrence: selected.occurrence_id });
        return;
      }
      await applyMutation(demo, refresh, () => firstValueFrom(selected.transaction_id
        ? api.linkDuplicate(row.id, row.version, selected.transaction_id)
        : api.linkCandidate(row.id, row.version, selected.candidate_id)));
    },
  });
}

async function readMatches(api: FinanceApi, row: ReviewCandidate): Promise<CandidateMatch[] | null> {
  try {
    return await firstValueFrom(api.matches(row.id));
  } catch (error) {
    notify(apiError(error));
    return null;
  }
}

function categoryValue(context: ReviewContext, row: ReviewCandidate): string {
  if (!row.categoryId) return '';
  return context.categories.find(item => item.name === row.categoryId && item.direction === row.direction)?.id ?? 'historical';
}

function categoryOptions(context: ReviewContext, row: ReviewCandidate) {
  const list = context.categories.map(category => ({ value: category.id, label: category.name + ' · ' + category.direction }));
  if (categoryValue(context, row) === 'historical') list.push({ value: 'historical', label: row.categoryId });
  return [{ value: '', label: 'Uncategorized' }, ...list];
}

function buildReviewDraft(
  row: ReviewCandidate, values: Record<string, string>, accounts: RealAccount[], categories: Category[],
): Draft {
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

async function applyMutation(demo: boolean, refresh: () => void, action: () => unknown): Promise<void> {
  try {
    await action();
    if (!demo) refresh();
  } catch (error) {
    if (error instanceof HttpErrorResponse && error.status === 409) refresh();
    throw error;
  }
}
