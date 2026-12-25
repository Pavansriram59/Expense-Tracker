import { HlmButton, HlmInput } from '../../shared/helm-controls';
import { BackNavigation } from '../../shared/back-navigation';
import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { BrowserSession } from '../../core/api/session';
import { apiError } from '../../core/api/request-state';
import { Preferences } from '../../core/preferences';
import { FinanceStore } from '../../state/finance-store';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { icons } from '../../shared/icons';

/** UI-only login, account creation and password reset preview. */
@Component({
  imports: [BackNavigation, RouterLink, ReactiveFormsModule, HlmButton, HlmInput, FaIconComponent],
  styleUrl: './auth.css', templateUrl: './auth.html',
})
export class Auth {
  readonly brandIcon = icons.brand;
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
