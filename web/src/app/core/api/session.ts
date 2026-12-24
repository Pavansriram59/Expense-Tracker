import { HttpClient, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, firstValueFrom, from, switchMap, throwError } from 'rxjs';
import { apiRoot, browserHeaders } from './config';

interface Access { access_token: string; expires_in: number; token_type: 'bearer' }
export interface Profile { id: string; full_name: string; email: string; base_currency: string }
export interface Credentials { email: string; password: string }

/** In-memory access token plus a same-origin HttpOnly refresh cookie. */
@Injectable({ providedIn: 'root' })
export class BrowserSession {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly identity = signal<Profile | null>(null);
  readonly profile = this.identity.asReadonly();
  private access = '';
  private refreshFlight?: Promise<string>;
  private restoreFlight?: Promise<boolean>;
  private generation = 0;
  private subject = '';

  /** Return the current bearer credential without persisting it. */
  token(): string { return this.access; }

  /** Identify the sign-in that owns an in-flight request, independently of token rotation. */
  epoch(): number { return this.generation; }

  /** Register using the native contract, then create the browser session. */
  async register(values: Credentials, name: string): Promise<void> {
    await firstValueFrom(this.http.post<Profile>(apiRoot + '/auth/register', {
      ...values, full_name: name, base_currency: 'INR',
    }));
    await this.login(values);
  }

  /** Create a cookie session and read the authenticated profile. */
  async login(values: Credentials): Promise<void> {
    await this.exclusive(async () => {
      this.clear();
      const issued = await firstValueFrom(this.http.post<Access>(
        apiRoot + '/auth/browser/login', values, { headers: browserHeaders },
      ));
      this.accept(issued);
    });
    await this.readProfile();
  }

  /** Restore once for concurrent navigation; unauthorized means signed out. */
  restore(): Promise<boolean> {
    if (this.profile()) return Promise.resolve(true);
    this.restoreFlight ??= this.refresh().then(() => this.readProfile()).then(() => true)
      .catch(error => {
        if (error instanceof HttpErrorResponse && error.status === 401) return false;
        throw error;
      }).finally(() => { this.restoreFlight = undefined; });
    return this.restoreFlight;
  }

  /** Rotate once per access generation, sharing the result across requests. */
  refresh(previous = this.access): Promise<string> {
    if (this.access && previous !== this.access) return Promise.resolve(this.access);
    const generation = this.generation;
    this.refreshFlight ??= this.exclusive(async () => {
      if (generation !== this.generation) throw new HttpErrorResponse({ status: 401 });
      const issued = await firstValueFrom(this.http.post<Access>(
        apiRoot + '/auth/browser/refresh', null, { headers: browserHeaders },
      ));
      if (generation !== this.generation) throw new HttpErrorResponse({ status: 401 });
      return this.accept(issued);
    }).finally(() => { this.refreshFlight = undefined; });
    return this.refreshFlight;
  }

  /** Revoke this session; a network failure is surfaced so logout can be retried. */
  async logout(): Promise<void> {
    try {
      if (!this.access) await this.refresh();
      await this.exclusive(() => this.revoke(this.access));
    } catch (error) {
      if (!(error instanceof HttpErrorResponse) || error.status !== 401) throw error;
      try {
        await this.refresh();
        await this.exclusive(() => this.revoke(this.access));
      } catch (failure) {
        if (!(failure instanceof HttpErrorResponse) || failure.status !== 401) throw failure;
      }
    }
    this.clear();
    await this.router.navigateByUrl('/login');
  }

  /** Drop stale credentials and send protected views back to login. */
  expire(): void {
    const active = !!this.profile();
    this.clear();
    if (active) void this.router.navigate(['/login'], { queryParams: { expired: 1 } });
  }

  /** Save and display server-owned profile fields. */
  async updateName(name: string): Promise<void> {
    this.identity.set(await firstValueFrom(this.http.patch<Profile>(apiRoot + '/users/me', { full_name: name })));
  }

  private async readProfile(): Promise<void> {
    const generation = this.generation;
    const user = await firstValueFrom(this.http.get<Profile>(apiRoot + '/users/me'));
    if (generation === this.generation) this.identity.set(user);
  }

  private revoke(access: string): Promise<void> {
    return firstValueFrom(this.http.post<void>(apiRoot + '/auth/browser/logout', null, {
      headers: { ...browserHeaders, Authorization: 'Bearer ' + access },
    }));
  }

  private accept(issued: Access): string {
    // Client decoding is only a session continuity check, never authorization.
    const encoded = issued.access_token.split('.')[1] ?? '';
    const claims: { sub?: string; sid?: string } = JSON.parse(atob(encoded.replace(/-/g, '+').replace(/_/g, '/')));
    const subject = JSON.stringify([claims.sub, claims.sid]);
    if (this.subject && subject !== this.subject) {
      throw new HttpErrorResponse({ status: 401 });
    }
    this.subject = subject;
    return this.access = issued.access_token;
  }

  private clear(): void {
    this.generation++;
    this.access = '';
    this.subject = '';
    this.identity.set(null);
  }

  private async exclusive<T>(work: () => Promise<T>): Promise<T> {
    return navigator.locks ? navigator.locks.request('canopy-browser-session', work) : work();
  }
}

/** Attach authorization only to this app's API; retry once on access expiry. */
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  if (!request.url.startsWith(apiRoot + '/') || request.url.startsWith(apiRoot + '/auth/')) return next(request);
  const session = inject(BrowserSession);
  const token = session.token();
  const epoch = session.epoch();
  const authorized = (access: string) => request.clone({ setHeaders: { Authorization: 'Bearer ' + access } });

  return next(token ? authorized(token) : request).pipe(catchError((error: unknown) => {
    if (!(error instanceof HttpErrorResponse) || error.status !== 401 || !token || session.epoch() !== epoch) {
      return throwError(() => error);
    }
    return from(session.refresh(token)).pipe(
      switchMap(access => session.epoch() === epoch ? next(authorized(access)) : throwError(() => error)),
      catchError((failure: unknown) => {
        if (failure instanceof HttpErrorResponse && failure.status === 401 && session.epoch() === epoch) {
          session.expire();
        }
        return throwError(() => failure);
      }),
    );
  }));
};
