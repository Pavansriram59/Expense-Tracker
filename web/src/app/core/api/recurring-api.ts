import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { WireTransaction } from './finance-api';
import { apiRoot } from './config';

export type ScheduleStatus = 'ACTIVE' | 'PAUSED' | 'CANCELLED';
export type ScheduleInput = {
  name: string; account_id: string; transaction_type: 'INCOME' | 'EXPENSE'; amount: string;
  frequency: 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'YEARLY'; start_date: string; end_date: string | null;
  category: string | null; reminder_days: number | null;
};
export type Schedule = ScheduleInput & {
  id: string; currency: string; status: ScheduleStatus; version: number; next_due_date: string | null;
};
export interface ReminderPreferences { enabled: boolean; lead_days: number }
export interface Occurrence {
  id: string; schedule_id: string; name: string; transaction_type: 'INCOME' | 'EXPENSE';
  amount: string; currency: string; due_date: string; status: 'UPCOMING' | 'DUE' | 'OVERDUE' | 'PAID' | 'CANCELLED';
  transaction_id: string | null; reminder_at: string | null; reminder_visible: boolean; dismissed: boolean;
  attempts: number; last_error: string | null; last_error_detail: string | null;
}
export interface RecurringWorkspace {
  schedules: Schedule[]; upcoming: Occurrence[]; preferences: ReminderPreferences; more_due: boolean;
}

/** Owner-scoped schedules and confirmation of actual payments. */
@Injectable({ providedIn: 'root' })
export class RecurringApi {
  private readonly http = inject(HttpClient);
  private readonly base = apiRoot + '/recurring';

  /** Process expected occurrences without posting any payment. */
  sync() { return this.http.post<RecurringWorkspace>(this.base + '/sync', null); }
  /** Create or replace rule settings. */
  save(body: ScheduleInput, current?: Schedule) {
    return current ? this.http.put<Schedule>(this.base + '/' + current.id, { ...body, version: current.version })
      : this.http.post<Schedule>(this.base, body);
  }
  /** Pause, resume, or cancel the current revision. */
  state(row: Schedule, status: ScheduleStatus) {
    return this.http.post<Schedule>(this.base + '/' + row.id + '/state', { status, version: row.version });
  }
  /** Read a page of history for one rule. */
  history(id: string, offset: number) {
    return this.http.get<Occurrence[]>(this.base + '/' + id + '/history', { params: { offset } });
  }
  /** Load compatible canonical transactions for manual link review. */
  matches(id: string) { return this.http.get<WireTransaction[]>(this.occurrencePath(id) + '/matches'); }
  /** Record an actual payment or link a previously posted one. */
  confirm(id: string, body: { payment_date: string } | { transaction_id: string }, key: string) {
    return this.http.post<Occurrence>(this.occurrencePath(id) + '/confirm', body, { headers: { 'Idempotency-Key': key } });
  }
  /** Dismiss one reminder without marking it paid. */
  dismiss(id: string) { return this.http.post<Occurrence>(this.occurrencePath(id) + '/dismiss', null); }
  /** Save global in-app reminder preferences. */
  preferences(body: ReminderPreferences) { return this.http.put<ReminderPreferences>(this.base + '/preferences', body); }
  private occurrencePath(id: string) { return this.base + '/occurrences/' + id; }
}
