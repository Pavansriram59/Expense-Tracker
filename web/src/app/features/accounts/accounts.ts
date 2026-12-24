import { BrnDialogService } from '@spartan-ng/brain/dialog';
import { HlmButton } from '../../shared/helm-controls';
import { FinanceIcon } from '../../shared/finance-icon';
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

/** Accounts list, details and local create/edit actions. */
@Component({
  imports: [FinanceIcon, HlmButton, StateMessage, RequestStatus],
  styleUrl: './accounts.css', templateUrl: './accounts.html',
})
export class Accounts {
  readonly store = inject(FinanceStore);
  private readonly api = inject(FinanceApi);
  private readonly session = inject(BrowserSession);
  readonly request = requestState<RealAccount[]>();
  readonly rows = computed(() => this.store.demo ? this.store.data().accounts : this.request.value() ?? []);

  constructor() { this.reload(); }

  private reload(): void {
    if (!this.store.demo) this.request.load(this.api.accounts());
  }

  /** Display current balance from the account response. */
  balance(row: Account): string {
    return 'current' in row ? inr((row as RealAccount).current, (row as RealAccount).currency)
      : inr(this.store.balance(row.id));
  }

  /** Check whether the account is archived. */
  archived(row: Account): boolean { return 'archived' in row && (row as RealAccount).archived; }

  /** Confirm archival before applying the server mutation. */
  archive(row: Account): void {
    openEditor(this.dialog, {
      title: 'Archive ' + row.name, action: 'Archive', fields: [],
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
          { key: 'opening', label: 'Opening balance (' + currency + ')', value: '0.00' },
        ] : []),
        { key: 'suffix', label: 'Account suffix (last four digits)', value: row?.suffix ?? '', optional: true },
      ],
      save: async value => {
        const name = value['name']!;
        const suffix = value['suffix'] || null;
        if (row) {
          const updated = await firstValueFrom(this.api.updateAccount(row.id, name, suffix));
          this.request.load(this.api.accounts(updated));
          return;
        }
        const kind = this.kinds.find(item => item === value['kind']);
        const opening = value['opening'] ?? '';
        if (!kind || !Number.isSafeInteger(paise(opening))) throw new Error('Enter a valid opening balance.');
        const created = await firstValueFrom(this.api.createAccount(name, kind, opening, currency, suffix));
        this.request.load(this.api.accounts(created));
      },
    });
  }
}
