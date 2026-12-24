import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { RecurringApi } from './recurring-api';

describe('Recurring payment transport', () => {
  let api: RecurringApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(RecurringApi);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('syncs only expected occurrences and shows authoritative reminder state', async () => {
    const response = firstValueFrom(api.sync());
    const call = http.expectOne('/api/v1/recurring/sync');
    expect(call.request.method).toBe('POST');
    expect(call.request.body).toBeNull();
    call.flush({ upcoming: [{ id: 'due', status: 'OVERDUE', reminder_visible: true }] });
    expect((await response).upcoming[0]?.reminder_visible).toBeTrue();
  });

  it('links an already posted payment with the original idempotency key', async () => {
    const result = firstValueFrom(api.confirm('due', { transaction_id: 'canonical' }, 'retry-key'));
    const call = http.expectOne('/api/v1/recurring/occurrences/due/confirm');
    expect(call.request.headers.get('Idempotency-Key')).toBe('retry-key');
    expect(call.request.body).toEqual({ transaction_id: 'canonical' });
    call.flush({ status: 'PAID', transaction_id: 'canonical' });
    expect((await result).transaction_id).toBe('canonical');
  });
});
