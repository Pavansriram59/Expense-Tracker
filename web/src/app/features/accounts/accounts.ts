import { BrnDialogService } from '@spartan-ng/brain/dialog';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { faBuildingColumns, faCreditCard, faEllipsis, faMoneyBill, faWallet } from '@fortawesome/free-solid-svg-icons';
import { HlmButton } from '../../shared/helm-controls';
import { HlmCardImports } from '../../shared/helm-card';
import { HlmDropdownMenuImports } from '../../shared/helm-dropdown-menu';
import { HlmSkeleton } from '../../shared/helm-skeleton';
import { Component, computed, inject } from '@angular/core';
import { firstValueFrom, map } from 'rxjs';
import { FinanceApi, RealAccount } from '../../core/api/finance-api';
import { BrowserSession } from '../../core/api/session';
import { requestState } from '../../core/api/request-state';
import { RequestStatus } from '../../shared/request-status';
import { Account, AccountKind } from '../../models/finance';
import { inr, paise } from '../../models/money';
import { FinanceStore } from '../../state/finance-store';
import { openDetails } from '../../shared/details';
import { openEditor, options } from '../../shared/editor';
import { StateMessage } from '../../shared/state-message';
import { summarizePositions } from './account-overview';

const accountTypes = {
  Bank: { label: 'Bank account', icon: faBuildingColumns },
  Cash: { label: 'Cash', icon: faMoneyBill },
  Card: { label: 'Credit card', icon: faCreditCard },
  Wallet: { label: 'Digital wallet', icon: faWallet },
} satisfies Record<AccountKind, unknown>;

/** Accounts list, details and local create/edit actions. */
@Component({
  imports: [HlmButton, HlmCardImports, HlmDropdownMenuImports, HlmSkeleton, FaIconComponent, StateMessage, RequestStatus],
  styleUrls: ['../../shared/helm-ledger.css', './accounts.css'], templateUrl: './accounts.html',
})
export class Accounts {
  readonly store = inject(FinanceStore);
  private readonly api = inject(FinanceApi);
  private readonly session = inject(BrowserSession);
  readonly request = requestState<RealAccount[]>();
  private readonly rows = computed<(Account | RealAccount)[]>(() =>
    this.store.demo ? this.store.data().accounts : this.request.value() ?? []);
  protected readonly moreIcon = faEllipsis;
  protected readonly cards = computed(() => this.rows().map(row => {
    const amount = 'current' in row ? row.current : this.store.balance(row.id);
    const currency = 'currency' in row ? row.currency : 'INR';
    return {
      row, amount, currency, kind: row.kind,
      balance: inr(amount, currency),
      archived: 'archived' in row && row.archived,
      suffix: 'suffix' in row ? row.suffix?.slice(-4) : null,
      type: accountTypes[row.kind],
      liability: row.kind === 'Card' && amount < 0,
    };
  }));
  protected readonly overview = computed(() => summarizePositions(this.cards()));

  constructor() { this.reload(); }

  private reload(): void {
    if (!this.store.demo) this.request.load(this.api.accounts());
  }

  /** Let the menu restore focus to its trigger before opening a dialog. */
  openAction(row: Account, action: 'details' | 'edit' | 'archive'): void {
    queueMicrotask(() => this[action](row));
  }

  /** Confirm archival before applying the server mutation. */
  archive(row: Account): void {
    openEditor(this.dialog, {
      title: 'Archive ' + row.name, action: 'Archive', fields: [], destructive: true,
      message: 'Archiving keeps the account balance and history but prevents new postings.',
      save: async () => {
        const archived = await firstValueFrom(this.api.archiveAccount(row.id));
        this.request.load(this.api.accounts(archived));
      },
    });
  }
  private readonly dialog = inject(BrnDialogService);
  private readonly kinds: AccountKind[] = ['Bank', 'Cash', 'Card', 'Wallet'];

  /** Open the account details dialog. */
  details(row: Account): void {
    if (!this.store.demo) {
      openDetails(this.dialog, { title: row.name, load: this.api.account(row.id).pipe(map(item => [
        { label: 'Type', value: item.kind }, { label: 'Currency', value: item.currency },
        { label: 'Opening balance', value: inr(item.opening, item.currency) },
        { label: 'Current balance', value: inr(item.current, item.currency) },
        { label: 'Account suffix', value: item.suffix ?? '—' },
        { label: 'Status', value: item.archived ? 'Archived' : 'Active' },
      ])) });
      return;
    }
    openDetails(this.dialog, { title: row.name, fields: [
      { label: 'Type', value: row.kind },
      { label: 'Opening balance', value: inr(row.opening) },
      { label: 'Current balance', value: inr(this.store.balance(row.id)) },
    ] }, '420');
  }

  /** Open a reusable editor for a new or existing account. */
  edit(row?: Account): void {
    if (!this.store.demo) { this.editLive(row as RealAccount | undefined); return; }
    openEditor(this.dialog, {
      title: row ? 'Edit account' : 'Add account',
      fields: [
        { key: 'name', label: 'Name', value: row?.name },
        { key: 'kind', label: 'Account type', options: options(this.kinds), value: row?.kind ?? 'Bank' },
        { key: 'opening', label: 'Opening balance (INR)', type: 'text', value: String((row?.opening ?? 0) / 100) },
      ],
      save: value => {
        const opening = paise(value['opening'] ?? '');
        const kind = this.kinds.find(item => item === value['kind']);
        if (!Number.isSafeInteger(opening) || !kind) throw new Error('Enter an opening balance with up to two decimal places.');
        this.store.save('accounts', { id: row?.id ?? crypto.randomUUID(), name: value['name']!, kind, opening });
      },
    });
  }

  private editLive(row?: RealAccount): void {
    const currency = this.session.profile()?.base_currency ?? 'INR';
    openEditor(this.dialog, {
      title: row ? 'Edit account' : 'Add account',
      fields: [
        { key: 'name', label: 'Name', value: row?.name },
        ...(!row ? [
          { key: 'kind', label: 'Account type', options: options(this.kinds), value: 'Bank' },
        ] : []),
        {
          key: 'opening',
          label: 'Opening balance (' + (row?.currency ?? currency) + ')',
          value: row ? (row.opening / 100).toFixed(2) : '0.00',
        },
        { key: 'suffix', label: 'Account suffix (last four digits)', value: row?.suffix ?? '', optional: true },
      ],
      save: async value => {
        const name = value['name']!;
        const suffix = value['suffix'] || null;
        const opening = value['opening'] ?? '';
        if (!Number.isSafeInteger(paise(opening))) throw new Error('Enter a valid opening balance.');
        if (row) {
          const updated = await firstValueFrom(this.api.updateAccount(row.id, name, suffix, opening));
          this.request.load(this.api.accounts(updated));
          return;
        }
        const kind = this.kinds.find(item => item === value['kind']);
        if (!kind) throw new Error('Select a valid account type.');
        const created = await firstValueFrom(this.api.createAccount(name, kind, opening, currency, suffix));
        this.request.load(this.api.accounts(created));
      },
    });
  }
}
