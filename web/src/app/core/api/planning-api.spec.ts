import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { BudgetInput, PlanningApi } from './planning-api';

describe('Financial planning API', () => {
  let api: PlanningApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(PlanningApi);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('sends the filter and uses server progress without rounding', async () => {
    const budget: BudgetInput = { month: '2026-12', category: 'Food', limit_amount: '400.00', threshold_percent: 50 };
    const save = firstValueFrom(api.saveBudget(budget, 'owned'));
    const edit = http.expectOne('/api/v1/budgets/owned');
    expect(edit.request.method).toBe('PUT');
    expect(edit.request.body).toEqual(budget);
    const row = { ...budget, id: 'owned', spent: '199.99', utilization_percent: '50.00', threshold_reached: false };
    edit.flush(row);
    expect((await save).threshold_reached).toBeFalse();
    const budgets = firstValueFrom(api.budgets('2026-12'));
    http.expectOne('/api/v1/budgets?month=2026-12').flush([row]);
    expect((await budgets)[0]?.spent).toBe('199.99');
    const removed = firstValueFrom(api.deleteBudget('owned'));
    const deletion = http.expectOne('/api/v1/budgets/owned');
    expect(deletion.request.method).toBe('DELETE');
    deletion.flush(null, { status: 204, statusText: 'No Content' });
    await removed;
  });

  it('records savings without posting to the ledger and carries the retry key', async () => {
    const create = firstValueFrom(api.saveGoal({ name: 'Emergency', target_amount: '710.25', target_date: null }));
    const goal = http.expectOne('/api/v1/savings-goals');
    expect(goal.request.method).toBe('POST');
    goal.flush({ id: 'goal' });
    expect((await create).id).toBe('goal');
    const contribution = firstValueFrom(api.contribute('goal', '100.22', 'stable-key'));
    const request = http.expectOne('/api/v1/savings-goals/goal/contributions');
    expect(request.request.headers.get('Idempotency-Key')).toBe('stable-key');
    expect(request.request.body).toEqual({ amount: '100.22' });
    request.flush({ id: 'contribution', amount: '100.22' });
    expect((await contribution).amount).toBe('100.22');
  });

  it('passes inclusive UTC report boundaries without applying browser timezone conversion', async () => {
    const report = firstValueFrom(api.report('2026-11-30', '2026-12-02'));
    http.expectOne('/api/v1/analytics/report?date_from=2026-11-30&date_to=2026-12-02')
      .flush({ income: '3200.99', expenses: '101.25', categories: [{ name: 'Food', amount: '101.25' }] });
    expect((await report).categories[0]?.amount).toBe('101.25');
  });
});
