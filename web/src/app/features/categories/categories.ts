import { Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { firstValueFrom } from 'rxjs';
import { FinanceApi } from '../../core/api/finance-api';
import { requestState } from '../../core/api/request-state';
import { RequestStatus } from '../../shared/request-status';
import { Category } from '../../models/finance';
import { FinanceStore } from '../../state/finance-store';
import { openEditor, options } from '../../shared/editor';

/** Default and user-created categories. */
@Component({
  imports: [MatButtonModule, RequestStatus],
  template: `
    <div class="page-head">
      <div><h1>Categories</h1><p>Organize income and spending for clearer reports.</p></div>
      <button mat-flat-button (click)="edit()">Add category</button>
    </div>
    <app-request-status [loading]="request.loading()" [error]="request.error()" (retry)="request.retry()" />
    @if (store.demo || request.value()) { <div class="two-columns">
      @for (direction of directions; track direction) {
        <section class="panel">
          <h2>{{ direction }} categories</h2>
          <ul class="mt-3">
            @for (row of rows(); track row.id) {
              @if (row.direction === direction) {
                <li class="flex min-h-12 flex-wrap items-center justify-between gap-2">
                  <span>{{ row.name }}</span>
                  <div class="flex items-center gap-2"><span class="badge">{{ row.builtIn ? 'Default' : 'Custom' }}</span>
                    @if (!row.builtIn) { <button mat-button (click)="edit(row)">Edit</button> }
                  </div>
                </li>
              }
            }
          </ul>
        </section>
      }
    </div> }
  `,
})
export class Categories {
  readonly store = inject(FinanceStore);
  private readonly api = inject(FinanceApi);
  readonly request = requestState<Category[]>();
  readonly rows = computed(() => this.store.demo ? this.store.data().categories : this.request.value() ?? []);

  constructor() { this.reload(); }

  private reload(): void {
    if (!this.store.demo) this.request.load(this.api.categories());
  }

  readonly directions = ['Expense', 'Income'] as const;
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);

  /** Add a category or rename an existing custom category. */
  edit(row?: Category): void {
    openEditor(this.dialog, this.snack, {
      title: row ? 'Edit category' : 'Add category',
      fields: [
        { key: 'name', label: 'Name', value: row?.name },
        ...(!row ? [{ key: 'direction', label: 'Type', options: options(this.directions), value: 'Expense' }] : []),
      ],
      save: async value => {
        const name = value['name']!;
        const direction = row?.direction ?? this.directions.find(item => item === value['direction']);
        if (!direction) throw new Error('Choose a category type.');
        if (!this.store.demo) {
          if (row) await firstValueFrom(this.api.renameCategory(row.id, name));
          else await firstValueFrom(this.api.createCategory(name, direction));
          this.reload();
          return;
        }
        if (this.store.data().categories.some(item =>
          item.id !== row?.id && item.direction === direction && item.name.toLowerCase() === name.toLowerCase())) {
          throw new Error('Choose a unique category name for this type.');
        }
        this.store.save('categories', { id: row?.id ?? crypto.randomUUID(), name, direction, builtIn: false });
      },
    });
  }
}
