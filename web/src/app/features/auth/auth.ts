import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatInputModule } from '@angular/material/input';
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
        <p class="panel-sub">Demo only. Use synthetic information, not a real password.</p>
        <form [formGroup]="form" (ngSubmit)="submit()">
          @if (mode === 'register') {
            <mat-form-field appearance="outline"><mat-label>Name</mat-label><input matInput formControlName="name" required autocomplete="name"><mat-error>Enter your name.</mat-error></mat-form-field>
          }
          <mat-form-field appearance="outline"><mat-label>Email</mat-label><input matInput formControlName="email" type="email" required autocomplete="email"><mat-error>Enter a valid email address.</mat-error></mat-form-field>
          @if (mode !== 'reset') {
            <mat-form-field appearance="outline"><mat-label>Password</mat-label><input matInput formControlName="password" type="password" required [attr.autocomplete]="mode === 'register' ? 'new-password' : 'current-password'"><mat-error>Use at least 8 characters.</mat-error></mat-form-field>
          }
          <button mat-flat-button type="submit">{{ mode === 'reset' ? 'Preview reset' : mode === 'register' ? 'Create demo account' : 'Log in' }}</button>
        </form>
        @if (notice()) { <p class="section-gap" role="status">{{ notice() }}</p> }
        <div class="flex flex-wrap justify-between gap-2 section-gap">
          @if (mode === 'login') {
            <a routerLink="/register">Create account</a><a routerLink="/forgot-password">Forgot password?</a>
          } @else { <a routerLink="/login">Back to login</a> }
        </div>
        @if (mode === 'login') { <button mat-stroked-button class="section-gap w-full" type="button" (click)="enter()">Explore demo</button> }
      </section>
    </main>
  `,
})
export class Auth {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly preferences = inject(Preferences);
  private readonly store = inject(FinanceStore);
  readonly mode: string = this.route.snapshot.data['mode'];
  readonly notice = signal('');
  readonly form = new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: this.mode === 'register' ? [Validators.required, Validators.pattern(/.*\S.*/)] : [] }),
    email: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.email] }),
    password: new FormControl('', { nonNullable: true, validators: this.mode === 'reset' ? [] : [Validators.required, Validators.minLength(8)] }),
  });

  /** Validate the preview without storing or transmitting passwords. */
  submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    if (this.mode === 'reset') {
      this.notice.set('Password reset preview only. No email was sent.');
      return;
    }
    const { name, email } = this.form.getRawValue();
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
