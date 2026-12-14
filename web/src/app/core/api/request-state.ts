import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable, Subject, catchError, map, of, switchMap } from 'rxjs';

/** Convert expected API failures into safe user-facing messages. */
export function apiError(error: unknown): string {
  if (!(error instanceof HttpErrorResponse)) return error instanceof Error ? error.message : 'The request failed.';
  if (!error.status) return 'Cannot reach the service. Try again.';
  if (error.status === 401) return 'Sign in to continue.';
  if (error.status === 429) return 'Too many attempts. Wait a moment and try again.';
  if (error.status >= 500) return 'The service is unavailable. Try again.';
  const detail = error.error?.detail;
  const field = error.error?.errors?.[0]?.message;
  if (typeof field === 'string') return field;
  return typeof detail === 'string' ? detail : 'The request could not be completed.';
}

type Result<T> = { value: T; error?: never } | { value?: never; error: string };

/** Latest-query-wins signal state; cancels reads on replacement and navigation. */
export function requestState<T>() {
  const work = new Subject<Observable<T>>();
  const value = signal<T | null>(null);
  const loading = signal(false);
  const error = signal('');
  const retry = signal<Observable<T> | null>(null);
  work.pipe(
    switchMap(request => request.pipe(
      map((data): Result<T> => ({ value: data })),
      catchError((failure: unknown) => of<Result<T>>({ error: apiError(failure) })),
    )),
    takeUntilDestroyed(),
  ).subscribe(result => {
    if (result.error === undefined) value.set(result.value);
    else error.set(result.error);
    loading.set(false);
  });
  const load = (request: Observable<T>, reset = false) => {
    if (reset) value.set(null);
    retry.set(request);
    error.set('');
    loading.set(true);
    work.next(request);
  };
  return { value: value.asReadonly(), loading: loading.asReadonly(), error: error.asReadonly(), load,
    retry: () => { const request = retry(); if (request) load(request); } };
}
