import { FinanceIcon } from '../../shared/finance-icon';
import { BrnButton } from '@spartan-ng/brain/button';
import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { firstValueFrom, forkJoin } from 'rxjs';
import { FinanceApi, RealAccount } from '../../core/api/finance-api';
import { Occurrence, RecurringApi, RecurringWorkspace, ReminderPreferences, Schedule, ScheduleInput, ScheduleStatus } from '../../core/api/recurring-api';
import { apiError, requestState } from '../../core/api/request-state';
import { Category } from '../../models/finance';
import { decimalCurrency } from '../../models/money';
import { openEditor, options } from '../../shared/editor';
import { RequestStatus } from '../../shared/request-status';
import { StateMessage } from '../../shared/state-message';

/** Manage recurring schedules and confirm or reconcile actual payments. */
@Component({
  imports: [FinanceIcon, BrnButton, MatButtonModule, RouterLink, RequestStatus, StateMessage],
  templateUrl: './recurring.html',
  styleUrl: './recurring.css',
})
export class Recurring {
  private readonly api = inject(RecurringApi);
  private readonly finance = inject(FinanceApi);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  readonly data = requestState<RecurringWorkspace>();
  readonly catalog = requestState<{ accounts: RealAccount[]; categories: Category[] }>();
  readonly history = requestState<Occurrence[]>();
  readonly selected = signal<Schedule | null>(null);
  readonly page = signal(0);
  readonly reminders = computed(() => this.data.value()?.upcoming.filter(item => item.reminder_visible) ?? []);
  readonly accounts = computed(() => this.catalog.value()?.accounts.filter(account => !account.archived) ?? []);
  readonly money = decimalCurrency;

  constructor() {
    this.refresh();
    this.catalog.load(forkJoin({ accounts: this.finance.accounts(), categories: this.finance.categories() }));
  }

  /** Refresh all upcoming dates and the selected history page. */
  refresh(): void {
    this.data.load(this.api.sync());
    const selected = this.selected();
    if (selected) this.history.load(this.api.history(selected.id, this.page() * 100), true);
  }

  /** Reuse the shared form for new and edited schedule details. */
  edit(row?: Schedule): void {
    const source = this.catalog.value();
    if (!source) return;
    const accounts = this.accounts();
    const categories = [...new Set(source.categories.map(item => item.name))];
    if (row?.category && !categories.includes(row.category)) categories.push(row.category);
    openEditor(this.dialog, this.snack, {
      title: row ? 'Edit recurring schedule' : 'Create recurring schedule',
      fields: [
        { key: 'name', label: 'Name or merchant', value: row?.name },
        { key: 'account', label: 'Account', value: row?.account_id,
          options: accounts.map(a => ({ value: a.id, label: a.name + ' · ' + a.currency })) },
        { key: 'kind', label: 'Type', value: row?.transaction_type ?? 'EXPENSE', options: options(['EXPENSE', 'INCOME']) },
        { key: 'amount', label: 'Expected amount', value: row?.amount },
        { key: 'category', label: 'Category', value: row?.category ?? '', optional: true, options: options(['', ...categories]) },
        { key: 'frequency', label: 'Frequency', value: row?.frequency ?? 'MONTHLY',
          options: options(['DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY']) },
        { key: 'starts', label: 'Start date (UTC)', type: 'date', value: row?.start_date ?? today() },
        { key: 'ends', label: 'End date (UTC)', type: 'date', optional: true, value: row?.end_date ?? '' },
        { key: 'lead', label: 'Reminder lead days (blank uses default)', type: 'number', optional: true,
          value: row?.reminder_days?.toString() ?? '' },
      ],
      save: async input => {
        await firstValueFrom(this.api.save({
          name: input['name']!, account_id: input['account']!, amount: input['amount']!,
          transaction_type: input['kind'] as ScheduleInput['transaction_type'],
          frequency: input['frequency'] as ScheduleInput['frequency'], category: input['category'] || null,
          start_date: input['starts']!, end_date: input['ends'] || null,
          reminder_days: input['lead'] ? Number(input['lead']) : null,
        }, row));
        this.refresh();
      },
    });
  }

  /** Change schedule status without deleting payment history. */
  change(row: Schedule, status: ScheduleStatus): void {
    const label = status === 'ACTIVE' ? 'Resume' : status === 'PAUSED' ? 'Pause' : 'Cancel';
    openEditor(this.dialog, this.snack, {
      title: label + ' schedule?', action: label, fields: [], message: 'Confirmed transactions are unchanged.',
      save: async () => { await firstValueFrom(this.api.state(row, status)); this.refresh(); },
    });
  }

  /** Open a history page. */
  showHistory(row: Schedule, page = 0): void {
    this.selected.set(row);
    this.page.set(page);
    this.history.load(this.api.history(row.id, page * 100), true);
  }

  /** Mark a bill paid or select an existing canonical transaction instead. */
  async pay(row: Occurrence): Promise<void> {
    try {
      const matches = await firstValueFrom(this.api.matches(row.id));
      const keys = new Map<string, string>();
      openEditor(this.dialog, this.snack, {
        title: 'Confirm payment: ' + row.name,
        message: 'Select a posted transaction if you already recorded this payment. Otherwise, only record money that actually moved.',
        fields: [
          { key: 'date', label: 'Actual payment date (UTC)', type: 'date', value: today() },
          { key: 'posting', label: 'Existing transaction', optional: true, options: [
            { value: '', label: 'Record a payment' }, ...matches.map(item => ({
              value: item.id, label: (item.description ?? 'Transaction') + ' · ' + item.transaction_date.slice(0, 10),
            })),
          ] },
        ],
        save: async result => {
          const body = result['posting'] ? { transaction_id: result['posting'] } : { payment_date: result['date']! };
          const identity = JSON.stringify(body);
          const key = keys.get(identity) ?? crypto.randomUUID();
          keys.set(identity, key);
          const updated = await firstValueFrom(this.api.confirm(row.id, body, key));
          this.refresh();
          if (updated.last_error_detail) throw new Error(updated.last_error_detail);
        },
      });
    } catch (error) {
      this.snack.open(apiError(error), 'Dismiss');
    }
  }

  /** Dismiss an in-app reminder, never the actual payment. */
  async dismiss(row: Occurrence): Promise<void> {
    try {
      await firstValueFrom(this.api.dismiss(row.id));
      this.refresh();
      this.snack.open('Reminder dismissed.', 'Dismiss', { duration: 3000 });
    } catch (error) {
      this.snack.open(apiError(error), 'Dismiss');
    }
  }

  /** Edit owner defaults; individual schedules can override lead time. */
  preferences(current: ReminderPreferences): void {
    openEditor(this.dialog, this.snack, {
      title: 'Bill reminder preferences',
      fields: [
        { key: 'enabled', label: 'In-app reminders', options: options(['Enabled', 'Disabled']),
          value: current.enabled ? 'Enabled' : 'Disabled' },
        { key: 'lead', label: 'Default lead days (0–30)', type: 'number', value: String(current.lead_days) },
      ],
      save: async value => {
        await firstValueFrom(this.api.preferences({ enabled: value['enabled'] === 'Enabled', lead_days: Number(value['lead']) }));
        this.refresh();
      },
    });
  }
}

function today(): string { return new Date().toISOString().slice(0, 10); }
