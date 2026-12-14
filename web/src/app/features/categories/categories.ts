import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Category } from '../../models/finance';
import { FinanceStore } from '../../state/finance-store';
import { openEditor, options } from '../../shared/editor';

/** Default and user-created categories. */
@Component({
  imports: [MatButtonModule],
  template: `
    <div class="page-head">
      <div><h1>Categories</h1><p>Organize income and spending for clearer reports.</p></div>
      <button mat-flat-button (click)="edit()">Add category</button>
    </div>
    <div class="two-columns">
      @for (direction of directions; track direction) {
        <section class="panel">
          <h2>{{ direction }} categories</h2>
          <ul class="mt-3">
            @for (row of store.data().categories; track row.id) {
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
    </div>
  `,
})
export class Categories {
  readonly store = inject(FinanceStore);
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
      save: value => {
        const name = value['name']!;
        const direction = row?.direction ?? this.directions.find(item => item === value['direction']);
        if (!direction || this.store.data().categories.some(item =>
          item.id !== row?.id && item.direction === direction && item.name.toLowerCase() === name.toLowerCase())) {
          throw new Error('Choose a unique category name for this type.');
        }
        this.store.save('categories', { id: row?.id ?? crypto.randomUUID(), name, direction, builtIn: false });
      },
    });
  }
}
