import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { equalShares, inr, paise } from '../../models/money';
import { FinanceStore } from '../../state/finance-store';
import { StateMessage } from '../../shared/state-message';

/** Split an existing payment and track friend receivables separately. */
@Component({
  imports: [MatButtonModule, MatCheckboxModule, MatInputModule, MatSelectModule, StateMessage],
  templateUrl: './splits.html',
})
export class Splits {
  readonly store = inject(FinanceStore);
  private readonly snack = inject(MatSnackBar);
  readonly inr = inr;
  readonly creating = signal(false);
  readonly mode = signal<'Equal' | 'Custom'>('Equal');
  readonly selected = signal('');
  readonly people = signal<string[]>([]);
  readonly custom = signal<Record<string, string>>({});
  readonly error = signal('');
  readonly eligible = computed(() => this.store.posted().filter(row =>
    row.direction === 'Expense' && !this.store.splitFor(row.id)));
  readonly payment = computed(() => this.eligible().find(row => row.id === this.selected()));
  readonly allocation = computed(() => {
    const amount = this.payment()?.amount ?? 0;
    const equal = equalShares(amount, this.people().length + 1);
    return this.people().map((friendId, index) => ({
      friendId, amount: this.mode() === 'Equal' ? equal[index + 1] ?? 0 : paise(this.custom()[friendId] ?? ''),
    }));
  });
  readonly personal = computed(() => (this.payment()?.amount ?? 0) -
    this.allocation().reduce((total, share) => total + share.amount, 0));

  /** Add or remove a selected friend. */
  toggle(id: string, checked: boolean): void {
    this.people.update(ids => checked ? [...ids, id] : ids.filter(item => item !== id));
  }

  /** Update one editable custom share. */
  amount(id: string, value: string): void { this.custom.update(shares => ({ ...shares, [id]: value })); }

  /** Reset the split creator, leaving the original transaction untouched. */
  close(): void {
    this.creating.set(false);
    this.selected.set('');
    this.people.set([]);
    this.custom.set({});
    this.mode.set('Equal');
    this.error.set('');
  }

  /** Validate and post demo receivables. */
  save(event: Event): void {
    event.preventDefault();
    try {
      this.store.split(this.selected(), this.allocation());
      this.close();
      this.snack.open('Split saved. The original payment is unchanged.', 'Dismiss', { duration: 3500 });
    } catch (error) {
      this.error.set(error instanceof Error ? error.message : 'The split could not be saved.');
    }
  }

  /** Resolve friend and transaction display names for historical rows. */
  friendName(id: string): string { return this.store.data().friends.find(row => row.id === id)?.name ?? 'Friend'; }
  paymentName(id: string): string { return this.store.transactions().find(row => row.id === id)?.name ?? 'Payment'; }

  /** Sum a friend's unpaid shares across all splits. */
  outstanding(id: string): number {
    return this.store.data().splits.reduce((total, split) => total + split.shares.filter(share => share.friendId === id)
      .reduce((sum, share) => sum + this.store.remaining(split.id, share), 0), 0);
  }
}
