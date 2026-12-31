import { notify } from '../../shared/notification';
import { BrnDialogService } from '@spartan-ng/brain/dialog';
import { BrnCheckbox } from '@spartan-ng/brain/checkbox';
import { HlmSelect } from '../../shared/helm-select';
import { HlmButton, HlmInput } from '../../shared/helm-controls';
import { FinanceIcon } from '../../shared/finance-icon';
import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { firstValueFrom, forkJoin, Observable } from 'rxjs';
import { FinanceApi, LedgerRow, Page, RealAccount } from '../../core/api/finance-api';
import { Allocation, CashEvent, FriendBalance, SplitApi, SplitBill, SplitGroup, SplitShare } from '../../core/api/split-api';
import { apiError, requestState } from '../../core/api/request-state';
import { formatIstIsoDate } from '../../models/date';
import { decimalCurrency, equalShares, inr, paise } from '../../models/money';
import { FinanceStore } from '../../state/finance-store';
import { entities, openEditor } from '../../shared/editor';
import { RequestStatus } from '../../shared/request-status';
import { StateMessage } from '../../shared/state-message';

type Workspace = {
  friends: FriendBalance[]; groups: SplitGroup[]; bills: SplitBill[]; history: CashEvent[]; accounts: RealAccount[];
};

/** Allocate an existing payment and manage the resulting receivables. */
@Component({
  imports: [FinanceIcon, HlmButton, BrnCheckbox, HlmInput, HlmSelect, StateMessage, RequestStatus],
  templateUrl: './splits.html',
  styleUrl: './splits.css',
})
export class Splits {
  readonly store = inject(FinanceStore);
  private readonly api = inject(SplitApi);
  private readonly finance = inject(FinanceApi);
  private readonly dialog = inject(BrnDialogService);
  private readonly requestedId = inject(ActivatedRoute).snapshot.queryParamMap.get('transaction');
  private readonly keys = new Map<string, string>();
  readonly request = requestState<Workspace>();
  readonly expenses = requestState<Page<LedgerRow>>();
  readonly requested = requestState<LedgerRow>();
  readonly page = signal(1);
  readonly inr = inr;
  readonly formatDate = formatIstIsoDate;
  readonly creating = signal(false);
  readonly editing = signal<SplitBill | null>(null);
  readonly saving = signal(false);
  readonly canMutate = computed(() => !this.request.loading() && !this.request.error());
  readonly mode = signal<'Equal' | 'Custom' | 'Percentage'>('Equal');
  readonly methodOptions = [
    { value: 'Equal', label: 'Equal split' },
    { value: 'Custom', label: 'Custom amounts' },
    ...(!this.store.demo ? [{ value: 'Percentage', label: 'Percentages' } as const] : []),
  ] as const;
  readonly selected = signal('');
  readonly selectedGroupId = signal('');
  readonly people = signal<string[]>([]);
  readonly custom = signal<Record<string, string>>({});
  readonly personalValue = signal('');
  readonly error = signal('');
  readonly groupError = signal('');
  readonly managingGroupId = signal<string | null>(null);
  readonly groups = computed(() => this.store.demo ? [] : this.request.value()?.groups ?? []);
  readonly activeGroups = computed(() => this.groups().filter(group => group.status !== 'settled'));
  readonly settledGroups = computed(() => this.groups().filter(group => group.status === 'settled'));
  readonly groupOptions = computed(() => [
    { value: '', label: 'No group' },
    ...this.groups()
      .filter(group => !group.archived || this.editing()?.group_id === group.id)
      .map(group => ({ value: group.id, label: group.name })),
  ]);
  readonly eligible = computed<LedgerRow[]>(() => {
    if (this.store.demo) return this.store.posted().filter(row =>
      row.direction === 'Expense' && !this.store.splitFor(row.id));
    const rows = this.expenses.value()?.items ?? [];
    const requested = this.requested.value();
    const combined = requested && !rows.some(row => row.id === requested.id) ? [requested, ...rows] : rows;
    return combined.filter(row => row.direction === 'Expense' && row.status === 'Posted' &&
      !this.request.value()?.bills.some(bill => bill.transaction_id === row.id));
  });
  readonly expenseOptions = computed(() => this.eligible().map(row => ({
    value: row.id, label: row.name + ' · ' + inr(row.amount, row.currency),
  })));
  readonly payment = computed(() => this.eligible().find(row => row.id === this.selected()));
  readonly friends = computed(() => this.store.demo
    ? this.store.data().friends.map(row => ({ ...row, archived: false, balances: {} }))
    : this.request.value()?.friends ?? []);
  readonly selectableFriends = computed(() => {
    const groupId = this.selectedGroupId();
    const group = groupId ? this.groups().find(row => row.id === groupId) : null;
    return this.friends().filter(row => {
      const allowedByGroup = !group || group.member_ids.includes(row.id);
      const allowedByArchive = !row.archived || this.editing()?.shares.some(share => share.friend_id === row.id);
      return allowedByGroup && allowedByArchive;
    });
  });
  readonly currency = computed(() => this.editing()?.currency ??
    this.payment()?.currency ?? 'INR');
  readonly demoAllocation = computed(() => {
    if (!this.store.demo) return [];
    const equal = equalShares(this.payment()?.amount ?? 0, this.people().length + 1);
    return this.people().map((friendId, index) => ({
      friendId, amount: this.mode() === 'Equal' ? equal[index + 1] ?? 0 : paise(this.custom()[friendId] ?? ''),
    }));
  });
  readonly demoPersonal = computed(() => (this.payment()?.amount ?? 0) -
    this.demoAllocation().reduce((total, share) => total + share.amount, 0));
  readonly reversed = computed(() => new Set(this.request.value()?.history.map(event => event.reverses_id)));

  constructor() {
    this.reload();
    if (!this.store.demo && this.requestedId) {
      this.open();
      this.selected.set(this.requestedId);
      this.requested.load(this.finance.transaction(this.requestedId));
    }
  }

  private reload(): void {
    if (this.store.demo) return;
    this.request.load(forkJoin({ friends: this.api.friends(), groups: this.api.groups(), bills: this.api.bills(),
      history: this.api.history(), accounts: this.finance.accounts() }));
  }

  /** Browse posted expenses using the shared paginated ledger endpoint. */
  loadExpenses(page: number): void {
    if (this.store.demo) return;
    this.page.set(page);
    this.expenses.load(this.finance.transactions({ type: 'EXPENSE', page }), true);
  }

  /** Open the existing form, prefilled with the current allocation for edits. */
  open(bill?: SplitBill): void {
    this.close();
    this.creating.set(true);
    if (!bill) { this.loadExpenses(1); return; }
    this.editing.set(bill);
    this.selectedGroupId.set(bill.group_id ?? '');
    this.mode.set('Custom');
    this.personalValue.set(bill.personal_amount);
    this.people.set(bill.shares.map(share => share.friend_id));
    this.custom.set(Object.fromEntries(bill.shares.map(share => [share.friend_id, share.amount])));
  }

  /** Change the optional group and keep only friends belonging to it. */
  selectGroup(groupId: string): void {
    this.selectedGroupId.set(groupId);
    if (!groupId) return;
    const group = this.groups().find(row => row.id === groupId);
    if (!group) return;
    this.people.update(ids => ids.filter(id => group.member_ids.includes(id)));
  }

  /** Add or remove a selected friend. */
  toggle(id: string, checked: boolean): void {
    this.people.update(ids => checked ? [...ids, id] : ids.filter(item => item !== id));
  }

  /** Set a friend's input amount or percentage. */
  amount(id: string, value: string): void { this.custom.update(shares => ({ ...shares, [id]: value })); }

  /** Reset the editor without changing a payment. */
  close(): void {
    this.creating.set(false);
    this.editing.set(null);
    this.selected.set('');
    this.selectedGroupId.set('');
    this.people.set([]);
    this.custom.set({});
    this.mode.set('Equal');
    this.personalValue.set('');
    this.error.set('');
  }

  private allocation(): Allocation {
    const mode = this.mode();
    const strategy = mode === 'Equal' ? 'EQUAL' : mode === 'Custom' ? 'EXACT' : 'PERCENTAGE';
    return { strategy, members: this.people().map(friend_id => ({ friend_id,
      ...(mode === 'Equal' ? {} : { value: this.custom()[friend_id]?.trim() ?? '' }),
    })), ...(mode === 'Equal' ? {} : { personal_value: this.personalValue().trim() }) };
  }

  /** Submit allocation inputs; live money results always come from FastAPI. */
  async save(event: Event): Promise<void> {
    event.preventDefault();
    if (this.saving() || !this.people().length) return;
    this.saving.set(true);
    this.error.set('');
    try {
      if (this.store.demo) this.store.split(this.selected(), this.demoAllocation());
      else {
        const bill = this.editing();
        const payment = this.payment();
        const groupId = this.selectedGroupId() ? this.selectedGroupId() : null;
        if (bill) await firstValueFrom(this.api.edit(bill.id, bill.version, this.allocation(), groupId));
        else if (payment?.version) await firstValueFrom(this.api.create(payment.id, payment.version, this.allocation(), groupId));
        else throw new Error('Select a posted expense.');
      }
      this.close();
      this.reload();
      notify('Split saved. The original payment is unchanged.', 3500);
    } catch (error) {
      this.error.set(apiError(error));
    } finally {
      this.saving.set(false);
    }
  }

  /** Display contact, group, and payment names for historical demo and live rows. */
  friendName(id: string): string { return this.friends().find(row => row.id === id)?.name ?? 'Friend'; }
  groupName(id?: string | null): string | null {
    return id ? (this.groups().find(row => row.id === id)?.name ?? 'Group') : null;
  }
  paymentName(id: string): string { return this.store.transactions().find(row => row.id === id)?.name ?? 'Payment'; }
  currencyEntries(map: Record<string, string>): [string, string][] { return Object.entries(map).sort(); }
  billsForGroup(group: SplitGroup): SplitBill[] {
    const ids = new Set(group.bill_ids);
    return (this.request.value()?.bills ?? []).filter(bill => ids.has(bill.id));
  }
  eventsForGroup(group: SplitGroup): CashEvent[] {
    const ids = new Set(group.bill_ids);
    return (this.request.value()?.history ?? []).filter(event => ids.has(event.split_id)).slice().reverse();
  }
  memberNames(group: SplitGroup): string {
    return group.member_ids.map(id => this.friendName(id)).join(', ') || 'No members yet';
  }
  groupStatusLabel(group: SplitGroup): string {
    if (group.archived) return 'Archived';
    if (group.status === 'settled') return 'Settled';
    if (group.status === 'active') return 'Active';
    return 'Empty';
  }
  toggleManageGroup(groupId: string): void {
    this.groupError.set('');
    this.managingGroupId.update(current => current === groupId ? null : groupId);
  }
  groupForm(row?: SplitGroup): void {
    openEditor(this.dialog, {
      title: row ? 'Edit group' : 'New split group',
      fields: [
        { key: 'name', label: 'Group name', value: row?.name },
        { key: 'description', label: 'Description', value: row?.description ?? '', optional: true },
      ],
      save: async values => {
        const name = values['name'] ?? '';
        const description = values['description'] ? values['description'] : null;
        await firstValueFrom(row
          ? this.api.editGroup(row.id, { version: row.version, name, description })
          : this.api.addGroup({ name, description }));
        this.reload();
      },
    });
  }
  archiveGroup(row: SplitGroup): void {
    const action = row.archived ? 'Restore' : 'Archive';
    openEditor(this.dialog, {
      title: action + ' ' + row.name,
      action,
      fields: [],
      save: async () => {
        await firstValueFrom(this.api.editGroup(row.id, { version: row.version, archived: !row.archived }));
        this.reload();
      },
    });
  }
  deleteGroup(row: SplitGroup): void {
    openEditor(this.dialog, {
      title: 'Delete ' + row.name + '?',
      action: 'Delete',
      destructive: true,
      message: 'Empty groups are deleted permanently without deleting friends. Groups with linked bills must be archived or unlinked first.',
      fields: [],
      save: async () => {
        await firstValueFrom(this.api.deleteGroup(row.id));
        this.reload();
      },
    });
  }
  async toggleGroupMember(group: SplitGroup, friendId: string): Promise<void> {
    this.groupError.set('');
    try {
      const exists = group.member_ids.includes(friendId);
      await firstValueFrom(exists
        ? this.api.removeGroupMember(group.id, friendId)
        : this.api.addGroupMember(group.id, friendId));
      this.reload();
    } catch (error) {
      this.groupError.set(apiError(error));
    }
  }

  /** Format server currency without treating the decimal amount as minor units. */
  money(value: string, currency: string): string { return decimalCurrency(value, currency); }

  /** Show balances in stable currency order. */
  balanceEntries(row: FriendBalance): [string, string][] { return Object.entries(row.balances).sort(); }

  /** Display demo balances only; production uses the server projection. */
  outstanding(id: string): number {
    return this.store.data().splits.reduce((total, split) => total + split.shares.filter(share => share.friendId === id)
      .reduce((sum, share) => sum + this.store.remaining(split.id, share), 0), 0);
  }

  /** Reuse the existing editor for friend management. */
  friend(row?: FriendBalance): void {
    openEditor(this.dialog, {
      title: row ? 'Edit friend' : 'Add friend', fields: [{ key: 'name', label: 'Name', value: row?.name }],
      save: async values => {
        const name = values['name'] ?? '';
        await firstValueFrom(row ? this.api.editFriend(row.id, { name }) : this.api.addFriend(name));
        this.reload();
      },
    });
  }

  /** Archive or restore a contact without deleting history. */
  archive(row: FriendBalance): void {
    const action = row.archived ? 'Restore' : 'Archive';
    openEditor(this.dialog, {
      title: action + ' ' + row.name, action, fields: [],
      save: async () => { await firstValueFrom(this.api.editFriend(row.id, { archived: !row.archived })); this.reload(); },
    });
  }

  /** Permanently remove an unused friend after confirmation. */
  deleteFriend(row: FriendBalance): void {
    openEditor(this.dialog, {
      title: 'Delete ' + row.name + '?',
      action: 'Delete',
      destructive: true,
      message: 'Unused friends are removed permanently. Friends with group memberships or split history must be archived instead.',
      fields: [],
      save: async () => { await firstValueFrom(this.api.deleteFriend(row.id)); this.reload(); },
    });
  }

  /** Open full or partial receipt recording for a specific friend share. */
  receive(bill: SplitBill, share: SplitShare, full: boolean): void {
    const accounts = this.request.value()?.accounts.filter(row => !row.archived && row.currency === bill.currency) ?? [];
    const amount = share.outstanding_amount;
    openEditor(this.dialog, {
      title: full ? 'Settle in full' : 'Record partial settlement',
      message: this.friendName(share.friend_id) + ' owes ' + this.money(amount, bill.currency),
      fields: [{ key: 'account', label: 'Receiving account', options: entities(accounts), value: accounts[0]?.id },
        ...(!full ? [{ key: 'amount', label: 'Amount (' + bill.currency + ')' }] : [])],
      save: values => {
        const account = values['account'] ?? '';
        const received = full ? amount : values['amount'] ?? '';
        if (!account) throw new Error('Choose an active account in ' + bill.currency + '.');
        return this.cash(['receipt', bill.id, share.friend_id, account, received],
          key => this.api.receive(bill.id, share.friend_id, account, received, key));
      },
    });
  }

  /** Record a refund to the original account without modifying the gross payment. */
  refund(bill: SplitBill): void {
    openEditor(this.dialog, {
      title: 'Record merchant refund', fields: [{ key: 'amount', label: 'Amount (' + bill.currency + ')' }],
      save: values => {
        const amount = values['amount'] ?? '';
        return this.cash(['refund', bill.id, bill.version, amount], key => this.api.refund(bill.id, bill.version, amount, key));
      },
    });
  }

  /** Confirm compensation of a mistaken receipt. */
  reverse(event: CashEvent): void {
    openEditor(this.dialog, {
      title: 'Reverse receipt', action: 'Reverse receipt', fields: [],
      message: 'This removes the receipt from the account balance and reopens the friend’s debt.',
      save: async () => { await firstValueFrom(this.api.reverse(event.id)); this.reload(); },
    });
  }

  private async cash(request: (string | number)[], send: (key: string) => Observable<CashEvent>): Promise<void> {
    const identity = JSON.stringify(request);
    const key = this.keys.get(identity) ?? crypto.randomUUID();
    this.keys.set(identity, key);
    await firstValueFrom(send(key));
    this.keys.delete(identity);
    this.reload();
  }
}
