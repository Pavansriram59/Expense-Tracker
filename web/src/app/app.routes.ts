import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';
import { Preferences } from './core/preferences';
import { BrowserSession } from './core/api/session';
import { environment } from '../environments/environment';
import { Shell } from './core/shell';

export const routes: Routes = [
  { path: 'login', title: 'Log in | TrueSpend', data: { mode: 'login' }, loadComponent: () => import('./features/auth/auth').then(m => m.Auth) },
  { path: 'register', title: 'Create account | TrueSpend', data: { mode: 'register' }, loadComponent: () => import('./features/auth/auth').then(m => m.Auth) },
  { path: 'forgot-password', title: 'Reset password | TrueSpend', data: { mode: 'reset' }, loadComponent: () => import('./features/auth/auth').then(m => m.Auth) },
  { path: 'gmail', title: 'Return to TrueSpend', loadComponent: () => import('./features/auth/gmail-return').then(m => m.GmailReturn) },
  {
    path: '', component: Shell,
    canActivate: [() => {
      const router = inject(Router);
      const login = router.createUrlTree(['/login']);
      if (environment.dataMode === 'mock') return inject(Preferences).signedIn() || login;
      return inject(BrowserSession).restore().then(active => active || login).catch(() =>
        router.createUrlTree(['/login'], { queryParams: { unavailable: 1 } }));
    }],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      { path: 'dashboard', title: 'Overview | TrueSpend', loadComponent: () => import('./features/dashboard/dashboard').then(m => m.Dashboard) },
      { path: 'accounts', title: 'Accounts | TrueSpend', loadComponent: () => import('./features/accounts/accounts').then(m => m.Accounts) },
      { path: 'transactions/review/demo', title: 'Pending review | TrueSpend', data: { synthetic: true }, loadComponent: () => import('./features/review/pending-review').then(m => m.PendingReview) },
      { path: 'transactions/review', title: 'Pending review | TrueSpend', loadComponent: () => import('./features/review/pending-review').then(m => m.PendingReview) },
      { path: 'transactions', title: 'Transactions | TrueSpend', loadComponent: () => import('./features/transactions/transactions').then(m => m.Transactions) },
      { path: 'categories', title: 'Categories | TrueSpend', loadComponent: () => import('./features/categories/categories').then(m => m.Categories) },
      { path: 'budgets', title: 'Budgets | TrueSpend', loadComponent: () => import('./features/budgets/budgets').then(m => m.Budgets) },
      { path: 'savings-goals', title: 'Savings goals | TrueSpend', loadComponent: () => import('./features/savings-goals/savings-goals').then(m => m.SavingsGoals) },
      { path: 'analytics', title: 'Analytics | TrueSpend', loadComponent: () => import('./features/analytics/analytics').then(m => m.Analytics) },
      { path: 'recurring', title: 'Recurring payments | TrueSpend', loadComponent: () => import('./features/recurring/recurring').then(m => m.Recurring) },
      { path: 'splits', title: 'Split expenses | TrueSpend', loadComponent: () => import('./features/splits/splits').then(m => m.Splits) },
      { path: 'settings/gmail/demo', title: 'Connected accounts | TrueSpend', data: { synthetic: true }, loadComponent: () => import('./features/settings/connected-accounts').then(m => m.ConnectedAccounts) },
      { path: 'settings/gmail', title: 'Connected accounts | TrueSpend', loadComponent: () => import('./features/settings/connected-accounts').then(m => m.ConnectedAccounts) },
      { path: 'settings', title: 'Settings | TrueSpend', loadComponent: () => import('./features/settings/settings').then(m => m.Settings) },
    ],
  },
  { path: '**', redirectTo: 'dashboard' },
];
