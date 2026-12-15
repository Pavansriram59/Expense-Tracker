import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { apiRoot } from './config';

export interface BudgetInput {
  month: string;
  category: string;
  limit_amount: string;
  threshold_percent: number | null;
}

export interface BudgetView extends BudgetInput {
  id: string;
  currency: string;
  spent: string;
  remaining: string;
  overspent_amount: string;
  utilization_percent: string;
  threshold_reached: boolean;
  overspent: boolean;
}

export interface GoalInput {
  name: string;
  target_amount: string;
  target_date: string | null;
}

export interface GoalView extends GoalInput {
  id: string;
  currency: string;
  contributed: string;
  remaining: string;
  progress_percent: string;
  completed: boolean;
}

export interface Contribution { id: string; amount: string; created_at: string }

export interface FinancialReport {
  currency: string;
  date_from: string;
  date_to: string;
  income: string;
  expenses: string;
  savings: string;
  categories: { name: string; amount: string }[];
  trend: { month: string; income: string; expenses: string }[];
  budgets: BudgetView[];
  goals: GoalView[];
}

/** Authenticated financial planning and reporting transport. */
@Injectable({ providedIn: 'root' })
export class PlanningApi {
  private readonly http = inject(HttpClient);
  private readonly budgetsPath = apiRoot + '/budgets';
  private readonly goalsPath = apiRoot + '/savings-goals';

  /** Load budget progress for a UTC calendar month. */
  budgets(month: string) { return this.http.get<BudgetView[]>(this.budgetsPath, { params: { month } }); }
  /** Create or replace a category limit without altering ledger history. */
  saveBudget(body: BudgetInput, id?: string) {
    return id ? this.http.put<BudgetView>(this.budgetsPath + '/' + id, body)
      : this.http.post<BudgetView>(this.budgetsPath, body);
  }
  /** Remove a limit, leaving posted expenses intact. */
  deleteBudget(id: string) { return this.http.delete<void>(this.budgetsPath + '/' + id); }
  /** Load current savings goal progress. */
  goals() { return this.http.get<GoalView[]>(this.goalsPath); }
  /** Create or replace goal metadata. */
  saveGoal(body: GoalInput, id?: string) {
    return id ? this.http.put<GoalView>(this.goalsPath + '/' + id, body)
      : this.http.post<GoalView>(this.goalsPath, body);
  }
  /** Delete a goal and its virtual allocations. */
  deleteGoal(id: string) { return this.http.delete<void>(this.goalsPath + '/' + id); }
  /** Load recorded contributions for one goal. */
  contributions(id: string) { return this.http.get<Contribution[]>(this.goalsPath + '/' + id + '/contributions'); }
  /** Retry a contribution with the same key and amount. */
  contribute(id: string, amount: string, key: string) {
    return this.http.post<Contribution>(this.goalsPath + '/' + id + '/contributions', { amount },
      { headers: { 'Idempotency-Key': key } });
  }
  /** Load authoritative totals; endpoints are inclusive UTC dates. */
  report(start?: string, end?: string) {
    return this.http.get<FinancialReport>(apiRoot + '/analytics/report', {
      params: start && end ? { date_from: start, date_to: end } : {},
    });
  }
}
