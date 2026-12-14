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
  imports: [ReactiveFormsModule, MatButtonModule, MatInputModule, MatRadioModule, StateMessage, RouterLink],
  template: `
    <div class="page-head"><div><h1>Settings</h1><p>Manage your profile, preferences and connections.</p></div></div>
    <div class="two-columns">
      <section class="panel">
        <h2>Profile</h2>
        <form [formGroup]="form" (ngSubmit)="save()" (input)="saved.set(false)" class="grid mt-4">
          <mat-form-field appearance="outline"><mat-label>Full name</mat-label><input matInput formControlName="name" required><mat-error>Enter a name.</mat-error></mat-form-field>
          <mat-form-field appearance="outline"><mat-label>Email</mat-label><input matInput formControlName="email" type="email" required><mat-error>Enter a valid email.</mat-error></mat-form-field>
          <div><button mat-flat-button type="submit" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save profile' }}</button></div>
        </form>
        @if (saved()) { <app-state-message kind="success" [title]="store.demo ? 'Demo profile updated' : 'Profile updated'" /> }
        @if (error()) { <app-state-message kind="error" [title]="error()" /> }
      </section>
      <section class="panel">
        <h2>Appearance</h2><p class="panel-sub">Choose the color theme for this browser.</p>
        <mat-radio-group aria-label="Color theme" [value]="preferences.theme()" (change)="preferences.theme.set($event.value)">
          <mat-radio-button value="light">Light</mat-radio-button><mat-radio-button value="dark">Dark</mat-radio-button>
        </mat-radio-group>
      </section>
      <section class="panel">
        <h2>Connected accounts</h2>
        <p class="panel-sub">Manage optional Gmail access and import review.</p>
        @if (store.demo) { <span class="badge">Not connected</span> }
        <a mat-button class="section-gap" routerLink="/settings/gmail">Manage Gmail</a>
        @if (!store.demo) { <a mat-button class="section-gap" routerLink="/settings/gmail/demo">Synthetic demo</a> }
      </section>
    </div>
  `,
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
