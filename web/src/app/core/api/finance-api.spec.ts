import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { DashboardResponse, Draft, FinanceApi } from './finance-api';
import { apiError, requestState } from './request-state';

describe('FastAPI finance adapter', () => {
  let api: FinanceApi;
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(FinanceApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('uses the account endpoint balance rather than recomputing it', async () => {
    const result = firstValueFrom(api.accounts());
    http.expectOne('/api/v1/accounts').flush([{
      id: 'id', name: 'Cash', account_type: 'CASH', currency: 'INR', opening_balance: '100.00',
      current_balance: '123.45', account_number_suffix: null, archived_at: null,
    }]);
    expect((await result)[0]?.current).toBe(12345);
  });

  it('keeps the confirmed account edit when the immediate list response is older', async () => {
    const original = {
      id: 'id', name: 'Cash', account_type: 'CASH', currency: 'INR', opening_balance: '100.00',
      current_balance: '123.45', account_number_suffix: null, archived_at: null,
      created_at: '2026-12-01T00:00:00Z', updated_at: '2026-12-02T00:00:00.000001Z',
    };
    const edit = firstValueFrom(api.updateAccount('id', 'Reserve', null));
    http.expectOne('/api/v1/accounts/id').flush({ ...original, name: 'Reserve', updated_at: '2026-12-02T00:00:00.000002Z' });
    const acknowledged = await edit;

    const stale = firstValueFrom(api.accounts(acknowledged));
    http.expectOne('/api/v1/accounts').flush([original]);
    expect((await stale)[0]?.name).toBe('Reserve');

    const fresh = firstValueFrom(api.accounts(acknowledged));
    http.expectOne('/api/v1/accounts').flush([{
      ...original, name: 'Reserve', current_balance: '128.45', updated_at: '2026-12-02T00:00:00.000003Z',
    }]);
    expect((await fresh)[0]?.current).toBe(12845);
  });

  it('posts two-legged transfers with an idempotency key', async () => {
    const draft: Draft = {
      transaction_type: 'TRANSFER', account_id: 'from', to_account_id: 'to', currency: 'INR',
      transaction_date: '2026-12-01T00:00:00Z', amount: '15.01', category: null, description: null,
    };
    const result = firstValueFrom(api.post(draft, 'transfer-1'));
    const request = http.expectOne('/api/v1/accounts/transfer');
    expect(request.request.method).toBe('POST');
    expect(request.request.headers.get('Idempotency-Key')).toBe('transfer-1');
    expect(request.request.body).toEqual(draft);
    request.flush({ id: 'transfer' });
    await result;
  });

  it('preserves adjustment type and leaves an unknown imported time blank', async () => {
    const result = firstValueFrom(api.pending(1));
    http.expectOne(request => request.url === '/api/v1/transaction-candidates').flush({
      items: [{
        id: 'synthetic-refund', version: 1, source: 'GMAIL', draft: null, transaction_id: null,
        facts: { amount: '25.00', currency: 'INR', direction: 'credit', timestamp: null,
          kind: 'refund', merchant: null, account_reference: null, parse_confidence: '0.55' },
      }],
      page: 1, limit: 25, has_more: false,
    });
    const candidate = (await result).items[0];
    expect(candidate?.observationKind).toBe('refund');
    expect(candidate?.direction).not.toBe('Income');
    expect(candidate?.date).toBe('');
    expect(candidate?.occurredAt).toBeUndefined();
  });

  it('keeps an empty result distinct from loading and retries failures', () => {
    const status = TestBed.runInInjectionContext(() => requestState<DashboardResponse>());
    const dashboard = api.dashboard('2026-12');
    status.load(dashboard);
    expect(status.loading()).toBeTrue();
    http.expectOne('/api/v1/analytics/dashboard?month=2026-12').flush(
      { detail: 'Internal information' }, { status: 503, statusText: 'Unavailable' },
    );
    expect(status.loading()).toBeFalse();
    expect(status.error()).toBe('The service is unavailable. Try again.');
    status.retry();
    http.expectOne('/api/v1/analytics/dashboard?month=2026-12').flush({ recent_transactions: [], total_balance: '0.00' });
    expect(status.value()?.recent_transactions).toEqual([]);
    expect(status.error()).toBe('');
    expect(apiError(new Error('Invalid total'))).toBe('Invalid total');
  });
});
