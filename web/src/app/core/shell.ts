import { Component, ElementRef, inject, signal, viewChild } from '@angular/core';
import { IsActiveMatchOptions, NavigationEnd, NavigationSkipped, NavigationSkippedCode, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { filter } from 'rxjs';
import { BrnButton } from '@spartan-ng/brain/button';
import { BrnTooltip, provideBrnTooltipDefaultOptions } from '@spartan-ng/brain/tooltip';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { icons } from '../shared/icons';
import { MatMenuModule } from '@angular/material/menu';
import { FinanceStore } from '../state/finance-store';
import { BrowserSession } from './api/session';
import { apiError } from './api/request-state';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Preferences } from './preferences';

const navigation = [
  { name: 'Workspace', links: [
    { path: 'dashboard', name: 'Overview', icon: icons.dashboard },
    { path: 'accounts', name: 'Accounts', icon: icons.accounts },
    { path: 'transactions', name: 'Transactions', icon: icons.transactions },
    { path: 'transactions/review', name: 'Pending review', icon: icons.review },
    { path: 'categories', name: 'Categories', icon: icons.categories },
  ] },
  { name: 'Planning', links: [
    { path: 'budgets', name: 'Budgets', icon: icons.budgets },
    { path: 'splits', name: 'Split expenses', icon: icons.splits },
    { path: 'analytics', name: 'Analytics', icon: icons.analytics, liveOnly: true },
    { path: 'savings-goals', name: 'Savings goals', icon: icons.goals, liveOnly: true },
    { path: 'recurring', name: 'Recurring payments', icon: icons.recurring, liveOnly: true },
  ] },
  { name: 'Preferences', links: [{ path: 'settings', name: 'Settings', icon: icons.settings }] },
];

/** Responsive app navigation and profile actions. */
@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive, BrnButton, BrnTooltip, FaIconComponent, MatMenuModule],
  providers: [provideBrnTooltipDefaultOptions({ tooltipContentClasses: 'finance-tooltip', position: 'bottom' })],
  styleUrl: './shell.css', templateUrl: './shell.html',
})
export class Shell {
  readonly store = inject(FinanceStore);
  private readonly session = inject(BrowserSession);
  private readonly snack = inject(MatSnackBar);
  readonly userName = () => this.store.demo ? this.store.data().user.name : this.session.profile()?.full_name ?? '';
  readonly signingOut = signal(false);
  readonly preferences = inject(Preferences);
  readonly navigation = navigation;
  readonly ledgerMatch: IsActiveMatchOptions = { paths: 'exact', queryParams: 'ignored', fragment: 'ignored', matrixParams: 'ignored' };
  readonly icons = icons;
  readonly menuOpen = signal(false);
  readonly title = signal('Overview');
  private readonly router = inject(Router);
  private readonly content = viewChild<ElementRef<HTMLElement>>('content');

  constructor() {
    this.router.events.pipe(filter(event => event instanceof NavigationEnd ||
      (event instanceof NavigationSkipped && event.code === NavigationSkippedCode.IgnoredSameUrlNavigation)),
      takeUntilDestroyed()).subscribe(() => {
      const current = this.router.routerState.snapshot.root.firstChild?.firstChild?.title;
      this.title.set(current ?? 'Overview');
      if (this.menuOpen()) {
        this.menuOpen.set(false);
        this.content()?.nativeElement.focus({ preventScroll: true });
      }
    });
  }

  /** Open the preceding navigation region at its first link. */
  toggleMenu(nav: HTMLElement): void {
    this.menuOpen.update(open => !open);
    if (this.menuOpen()) requestAnimationFrame(() => {
      if (this.menuOpen()) nav.querySelector<HTMLAnchorElement>('nav a')?.focus();
    });
  }

  /** Dismiss the mobile disclosure and restore its keyboard trigger. */
  closeMenu(trigger: HTMLButtonElement): void {
    if (!this.menuOpen()) return;
    this.menuOpen.set(false);
    trigger.focus();
  }

  /** End the local demo session. */
  async signOut(): Promise<void> {
    if (!this.store.demo) {
      if (this.signingOut()) return;
      this.signingOut.set(true);
      try { await this.session.logout(); }
      catch (error) { this.snack.open(apiError(error), 'Dismiss'); }
      finally { this.signingOut.set(false); }
      return;
    }
    this.preferences.signedIn.set(false);
    void this.router.navigateByUrl('/login');
  }
}
