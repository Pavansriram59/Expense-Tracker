import { Component, inject, signal } from '@angular/core';
import { FormControl, FormRecord, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';

import { apiError } from '../core/api/request-state';

export interface Field {
  key: string; label: string; value?: string; type?: string; optional?: boolean;
  options?: { value: string; label: string }[];
}
type Values = Record<string, string>;
interface EditorData { title: string; fields: Field[]; action?: string; message?: string; save: (values: Values) => void | Promise<void> }

/** Shared accessible editor with validation and inline save errors. */
@Component({
  imports: [ReactiveFormsModule, MatButtonModule, MatDialogModule, MatInputModule, MatSelectModule],
  styleUrl: './editor.css', templateUrl: './editor.html',
})
export class Editor {
  readonly data = inject<EditorData>(MAT_DIALOG_DATA);
  readonly form = new FormRecord(Object.fromEntries(this.data.fields.map(field => [
    field.key, new FormControl(field.value ?? '', { nonNullable: true, validators: field.optional ? [] : [Validators.required] }),
  ])));
  private readonly ref = inject(MatDialogRef<Editor>);
  error = '';
  readonly saving = signal(false);

  /** Validate before mutating the feature state. */
  async submit(): Promise<void> {
    if (this.saving()) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const values = Object.fromEntries(Object.entries(this.form.getRawValue()).map(([key, value]) => [key, value.trim()]));
    if (this.data.fields.some(field => !field.optional && !values[field.key])) {
      this.error = 'Complete all required fields.';
      return;
    }
    try {
      this.saving.set(true);
      this.ref.disableClose = true;
      await this.data.save(values);
      this.ref.close(true);
    } catch (error) {
      this.error = apiError(error);
    } finally {
      this.ref.disableClose = false;
      this.saving.set(false);
    }
  }
}

/** Open a feature editor and announce successful saves. */
export function openEditor(dialog: MatDialog, snack: MatSnackBar, data: EditorData): void {
  dialog.open<Editor, EditorData, boolean>(Editor, { width: '480px', data }).afterClosed().subscribe(saved => {
    if (saved) snack.open('Saved.', 'Dismiss', { duration: 3500 });
  });
}

/** Convert simple labels into editor options. */
export function options(values: readonly string[]): NonNullable<Field['options']> {
  return values.map(value => ({ value, label: value }));
}

/** Map named entities into editor options. */
export function entities(values: readonly { id: string; name: string }[]): NonNullable<Field['options']> {
  return values.map(value => ({ value: value.id, label: value.name }));
}
