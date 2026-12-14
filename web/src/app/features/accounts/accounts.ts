import { Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { firstValueFrom, map } from 'rxjs';
import { FinanceApi, RealAccount } from '../../core/api/finance-api';
import { BrowserSession } from '../../core/api/session';
import { requestState } from '../../core/api/request-state';
import { RequestStatus } from '../../shared/request-status';
import { Account, AccountKind } from '../../models/finance';
import { inr, paise } from '../../models/money';
import { FinanceStore } from '../../state/finance-store';
import { Details } from '../../shared/details';
import { openEditor, options } from '../../shared/editor';
import { StateMessage } from '../../shared/state-message';

/** Accounts list, details and local create/edit actions. */
@Component({
  imports: [MatButtonModule, StateMessage, RequestStatus],
  template: `
    <div class="page-head">
      <div><h1>Accounts</h1><p>Keep track of where your money lives.</p></div>
      <button mat-flat-button (click)="edit()">Add account</button>
    </div>
    <app-request-status [loading]="request.loading()" [error]="request.error()" (retry)="request.retry()" />
    @if (store.demo || request.value()) { <div class="cards">
      @for (row of rows(); track row.id) {
        <article class="panel stat">
          <div><span class="badge">{{ row.kind }}</span></div>
          <h2>{{ row.name }}</h2><strong>{{ balance(row) }}</strong>
          <small>{{ row.kind === 'Card' ? 'Current balance, including debt' : 'Current balance' }}</small>
          <div>
            <button mat-button (click)="details(row)">Details</button>
            @if (archived(row)) { <span class="badge">Archived</span> }
            @else {
              <button mat-button (click)="edit(row)">Edit</button>
              @if (!store.demo) { <button mat-button (click)="archive(row)">Archive</button> }
            }
          </div>
        </article>
      } @empty { <app-state-message title="No accounts yet" message="Add an account to track a balance." /> }
    </div> }
  `,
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
    openEditor(this.dialog, this.snack, {
      title: 'Archive ' + row.name, action: 'Archive', fields: [],
      message: 'Archiving keeps the account balance and history but prevents new postings.',
      save: async () => { await firstValueFrom(this.api.archiveAccount(row.id)); this.reload(); },
    });
  }
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly kinds: AccountKind[] = ['Bank', 'Cash', 'Card', 'Wallet'];

  /** Open the account details dialog. */
  details(row: Account): void {
    if (!this.store.demo) {
      this.dialog.open(Details, { data: { title: row.name, load: this.api.account(row.id).pipe(map(item => [
        { label: 'Type', value: item.kind }, { label: 'Currency', value: item.currency },
        { label: 'Opening balance', value: inr(item.opening, item.currency) },
        { label: 'Current balance', value: inr(item.current, item.currency) },
        { label: 'Account suffix', value: item.suffix ?? '—' },
        { label: 'Status', value: item.archived ? 'Archived' : 'Active' },
      ])) } });
      return;
    }
    this.dialog.open(Details, { width: '420px', data: { title: row.name, fields: [
      { label: 'Type', value: row.kind },
      { label: 'Opening balance', value: inr(row.opening) },
      { label: 'Current balance', value: inr(this.store.balance(row.id)) },
    ] } });
  }

  /** Open a reusable editor for a new or existing account. */
  edit(row?: Account): void {
    if (!this.store.demo) { this.editLive(row as RealAccount | undefined); return; }
    openEditor(this.dialog, this.snack, {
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
    openEditor(this.dialog, this.snack, {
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
        if (row) await firstValueFrom(this.api.updateAccount(row.id, name, suffix));
        else {
          const kind = this.kinds.find(item => item === value['kind']);
          const opening = value['opening'] ?? '';
          if (!kind || !Number.isSafeInteger(paise(opening))) throw new Error('Enter a valid opening balance.');
          await firstValueFrom(this.api.createAccount(name, kind, opening, currency, suffix));
        }
        this.reload();
      },
    });
  }
}
