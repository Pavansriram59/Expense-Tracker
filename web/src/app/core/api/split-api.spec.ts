import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { Allocation, SplitApi } from './split-api';

describe('SplitApi', () => {
  let api: SplitApi;
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(SplitApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('sends versioned percentage rules and keeps the authoritative personal share', async () => {
    const allocation: Allocation = {
      strategy: 'PERCENTAGE', personal_value: '66.67', members: [{ friend_id: 'friend', value: '33.33' }],
    };
    const result = firstValueFrom(api.edit('split', 3, allocation));
    const request = http.expectOne('/api/v1/splits/split');
    expect(request.request.method).toBe('PATCH');
    expect(request.request.body).toEqual({ version: 3, allocation });
    request.flush({ personal_amount: '6.67' });
    expect((await result).personal_amount).toBe('6.67');
  });

  it('sends exact receipt amounts and forwards the caller’s retry key', async () => {
    const result = firstValueFrom(api.receive('bill', 'friend', 'bank', '0.01', 'retry-key'));
    const request = http.expectOne('/api/v1/settlements');
    expect(request.request.headers.get('Idempotency-Key')).toBe('retry-key');
    expect(request.request.body).toEqual({ split_id: 'bill', friend_id: 'friend', account_id: 'bank', amount: '0.01' });
    request.flush({ id: 'receipt' });
    expect((await result).id).toBe('receipt');
  });
});
