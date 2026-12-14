import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatInputModule } from '@angular/material/input';
import { BrowserSession } from '../../core/api/session';
import { apiError } from '../../core/api/request-state';
import { Preferences } from '../../core/preferences';
import { FinanceStore } from '../../state/finance-store';

/** UI-only login, account creation and password reset preview. */
@Component({
  imports: [RouterLink, ReactiveFormsModule, MatButtonModule, MatInputModule],
  template: `
    <main class="auth-shell">
      <section class="panel auth-card" aria-labelledby="auth-title">
        <div class="brand"><span class="brand-mark" aria-hidden="true">◒</span>Canopy</div>
        <h1 id="auth-title">{{ mode === 'register' ? 'Create an account' : mode === 'reset' ? 'Reset password' : 'Welcome back' }}</h1>
        <p class="panel-sub">{{ store.demo ? 'Demo only. Use synthetic information, not a real password.' : 'Sign in to manage your personal finances.' }}</p>
        <form [formGroup]="form" (ngSubmit)="submit()">
          @if (mode === 'register') {
            <mat-form-field appearance="outline"><mat-label>Name</mat-label><input matInput formControlName="name" required autocomplete="name"><mat-error>Enter your name.</mat-error></mat-form-field>
          }
          <mat-form-field appearance="outline"><mat-label>Email</mat-label><input matInput formControlName="email" type="email" required autocomplete="email"><mat-error>Enter a valid email address.</mat-error></mat-form-field>
          @if (mode !== 'reset') {
            <mat-form-field appearance="outline"><mat-label>Password</mat-label><input matInput formControlName="password" type="password" required [attr.autocomplete]="mode === 'register' ? 'new-password' : 'current-password'"><mat-error>Use at least 8 characters.</mat-error></mat-form-field>
          }
          <button mat-flat-button type="submit" [disabled]="saving()">{{ mode === 'reset' ? 'Preview reset' : mode === 'register' ? (store.demo ? 'Create demo account' : 'Create account') : 'Log in' }}</button>
        </form>
        @if (error()) { <p class="form-error section-gap" role="alert">{{ error() }}</p> }
        @if (notice()) { <p class="section-gap" role="status">{{ notice() }}</p> }
        <div class="flex flex-wrap justify-between gap-2 section-gap">
          @if (mode === 'login') {
            <a routerLink="/register">Create account</a><a routerLink="/forgot-password">Forgot password?</a>
          } @else { <a routerLink="/login">Back to login</a> }
        </div>
        @if (mode === 'login' && store.demo) { <button mat-stroked-button class="section-gap w-full" type="button" (click)="enter()">Explore demo</button> }
      </section>
    </main>
  `,
})
export class Auth {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly preferences = inject(Preferences);
  readonly store = inject(FinanceStore);
  private readonly session = inject(BrowserSession);
  readonly saving = signal(false);
  readonly error = signal(this.route.snapshot.queryParamMap.has('unavailable')
    ? 'Your session could not be restored. Try signing in again.'
    : this.route.snapshot.queryParamMap.has('expired') ? 'Your session ended. Sign in again.' : '');
  readonly mode: string = this.route.snapshot.data['mode'];
  readonly notice = signal('');
  readonly form = new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: this.mode === 'register' ? [Validators.required, Validators.pattern(/.*\S.*/)] : [] }),
    email: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.email] }),
    password: new FormControl('', { nonNullable: true, validators: this.mode === 'reset' ? [] : [Validators.required, Validators.minLength(this.mode === 'login' && !this.store.demo ? 1 : 8), Validators.maxLength(128)] }),
  });

  /** Validate the preview without storing or transmitting passwords. */
  async submit(): Promise<void> {
    if (this.saving()) return;
    this.error.set('');
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    if (this.mode === 'reset') {
      this.notice.set('Password reset preview only. No email was sent.');
      return;
    }
    const { name, email, password } = this.form.getRawValue();
    if (!this.store.demo) {
      this.saving.set(true);
      try {
        const credentials = { email, password };
        if (this.mode === 'register') await this.session.register(credentials, name.trim());
        else await this.session.login(credentials);
        this.form.controls.password.reset();
        await this.router.navigateByUrl('/dashboard');
      } catch (error) { this.error.set(apiError(error)); }
      finally { this.saving.set(false); }
      return;
    }
    if (this.mode === 'register') this.store.profile({ name: name.trim(), email });
    this.form.controls.password.reset();
    this.enter();
  }

  /** Open the synthetic workspace. */
  enter(): void {
    this.preferences.signedIn.set(true);
    void this.router.navigateByUrl('/dashboard');
  }
}
