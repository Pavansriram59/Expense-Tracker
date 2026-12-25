import { Component, inject, signal } from '@angular/core';
import { FormControl, FormRecord, ReactiveFormsModule, Validators } from '@angular/forms';
import { BRN_ALERT_DIALOG_DEFAULT_OPTIONS } from '@spartan-ng/brain/alert-dialog';
import { BrnDialogClose, BrnDialogDescription, BrnDialogRef, BrnDialogService, BrnDialogTitle,
  injectBrnDialogContext } from '@spartan-ng/brain/dialog';

import { apiError } from '../core/api/request-state';
import { HlmButton, HlmInput } from './helm-controls';
import { HlmSelect, SelectOption } from './helm-select';
import { notify } from './notification';

export interface Field {
  key: string; label: string; value?: string; type?: string; optional?: boolean;
  options?: SelectOption[];
}
type Values = Record<string, string>;
interface EditorData {
  title: string; fields: Field[]; action?: string; message?: string; destructive?: boolean;
  save: (values: Values) => void | Promise<void>;
}

/** Shared accessible editor with validation and inline save errors. */
@Component({
  imports: [ReactiveFormsModule, HlmButton, HlmInput, HlmSelect, BrnDialogClose, BrnDialogDescription, BrnDialogTitle],
  styleUrl: './editor.css', templateUrl: './editor.html',
})
export class Editor {
  readonly data = injectBrnDialogContext<EditorData>();
  readonly form = new FormRecord(Object.fromEntries(this.data.fields.map(field => [
    field.key, new FormControl(field.value ?? '', { nonNullable: true, validators: field.optional ? [] : [Validators.required] }),
  ])));
  private readonly ref = inject<BrnDialogRef<boolean>>(BrnDialogRef);
  readonly fieldPrefix = 'editor-' + this.ref.dialogId + '-';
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
      this.ref.updateOptions({ disableClose: true, closeOnBackdropClick: false });
      await this.data.save(values);
      this.ref.updateOptions({ disableClose: false });
      this.ref.close(true);
    } catch (error) {
      this.error = apiError(error);
    } finally {
      if (this.ref.open) this.ref.updateOptions({ disableClose: false, closeOnBackdropClick: !this.data.destructive });
      this.saving.set(false);
    }
  }
}

/** Open a feature editor and announce successful saves. */
export function openEditor(dialog: BrnDialogService, data: EditorData): void {
  dialog.open(Editor, undefined, data, {
    panelClass: 'finance-dialog', backdropClass: 'finance-scrim', closeOnOutsidePointerEvents: false,
    ...(data.destructive ? { ...BRN_ALERT_DIALOG_DEFAULT_OPTIONS, autoFocus: '[data-editor-cancel]' } : {}),
  }).closed$.subscribe(saved => {
    if (saved) notify('Saved.', 3500);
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
