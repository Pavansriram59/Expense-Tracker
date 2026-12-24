import { FinanceIcon } from '../../shared/finance-icon';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { BrowserSession } from '../../core/api/session';
import { apiError } from '../../core/api/request-state';
import { Preferences } from '../../core/preferences';
import { FinanceStore } from '../../state/finance-store';
import { StateMessage } from '../../shared/state-message';

/** Profile, theme, and provider placeholders for the synthetic workspace. */
@Component({
  imports: [FinanceIcon, ReactiveFormsModule, MatButtonModule, MatInputModule, MatRadioModule, StateMessage, RouterLink],
  styleUrl: './settings.css', templateUrl: './settings.html',
})
export class Settings {
  readonly store = inject(FinanceStore);
  readonly preferences = inject(Preferences);
  readonly saved = signal(false);
  private readonly session = inject(BrowserSession);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly form = new FormGroup({
    name: new FormControl(this.session.profile()?.full_name ?? this.store.data().user.name, { nonNullable: true, validators: [Validators.required, Validators.pattern(/.*\S.*/)] }),
    email: new FormControl({ value: this.session.profile()?.email ?? this.store.data().user.email, disabled: !this.store.demo }, { nonNullable: true, validators: [Validators.required, Validators.email] }),
  });

  /** Persist the profile to this demo session only. */
  async save(): Promise<void> {
    if (this.saving()) return;
    this.error.set('');
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    const { name, email } = this.form.getRawValue();
    this.saving.set(true);
    try {
      if (this.store.demo) this.store.profile({ name: name.trim(), email });
      else await this.session.updateName(name.trim());
      this.saved.set(true);
    } catch (error) { this.error.set(apiError(error)); }
    finally { this.saving.set(false); }
  }
}
