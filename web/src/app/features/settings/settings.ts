import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { environment } from '../../../environments/environment';
import { Preferences } from '../../core/preferences';
import { FinanceStore } from '../../state/finance-store';
import { StateMessage } from '../../shared/state-message';

/** Profile, theme, and provider placeholders for the synthetic workspace. */
@Component({
  imports: [ReactiveFormsModule, MatButtonModule, MatInputModule, MatRadioModule, StateMessage],
  template: `
    <div class="page-head"><div><h1>Settings</h1><p>Manage your profile, preferences and connections.</p></div></div>
    <div class="two-columns">
      <section class="panel">
        <h2>Profile</h2>
        <form [formGroup]="form" (ngSubmit)="save()" (input)="saved.set(false)" class="grid mt-4">
          <mat-form-field appearance="outline"><mat-label>Full name</mat-label><input matInput formControlName="name" required><mat-error>Enter a name.</mat-error></mat-form-field>
          <mat-form-field appearance="outline"><mat-label>Email</mat-label><input matInput formControlName="email" type="email" required><mat-error>Enter a valid email.</mat-error></mat-form-field>
          <div><button mat-flat-button type="submit">Save profile</button></div>
        </form>
        @if (saved()) { <app-state-message kind="success" title="Demo profile updated" /> }
      </section>
      <section class="panel">
        <h2>Appearance</h2><p class="panel-sub">Choose the color theme for this browser.</p>
        <mat-radio-group aria-label="Color theme" [value]="preferences.theme()" (change)="preferences.theme.set($event.value)">
          <mat-radio-button value="light">Light</mat-radio-button><mat-radio-button value="dark">Dark</mat-radio-button>
        </mat-radio-group>
      </section>
      <section class="panel">
        <h2>Connected accounts</h2><p class="panel-sub">Bank connections are unavailable in {{ dataMode }} mode.</p>
      </section>
      <section class="panel">
        <div class="flex flex-wrap items-center justify-between gap-2"><h2>Gmail</h2><span class="badge">{{ store.data().gmail.status }}</span></div>
        <p class="panel-sub">This preview does not request permissions or access email.</p>
      </section>
    </div>
  `,
})
export class Settings {
  readonly store = inject(FinanceStore);
  readonly preferences = inject(Preferences);
  readonly saved = signal(false);
  readonly dataMode = environment.dataMode;
  readonly form = new FormGroup({
    name: new FormControl(this.store.data().user.name, { nonNullable: true, validators: [Validators.required, Validators.pattern(/.*\S.*/)] }),
    email: new FormControl(this.store.data().user.email, { nonNullable: true, validators: [Validators.required, Validators.email] }),
  });

  /** Persist the profile to this demo session only. */
  save(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    const { name, email } = this.form.getRawValue();
    this.store.profile({ name: name.trim(), email });
    this.saved.set(true);
  }
}
