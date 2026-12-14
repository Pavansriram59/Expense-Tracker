import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { GmailApi } from './gmail-api';
import { FinanceApi } from './finance-api';
import { googleConsentUrl, parseGmailReturn, rememberGmailFlow } from './gmail-return';

const base = '/api/v1/email-connections/gmail';
const flow = '0301beef-8c5b-4fb5-9d61-7e70753c119a';
const result = 'x'.repeat(43);
const connected = { provider: 'gmail', status: 'connected', scopes: [] };

describe('Gmail connection API', () => {
  let api: GmailApi;
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(GmailApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('loads the shared connection status and surfaces session expiry', async () => {
    const request = firstValueFrom(api.status());
    http.expectOne(base + '/status').flush(connected);
    expect((await request).status).toBe('connected');
    const expired = firstValueFrom(api.status());
    http.expectOne(base + '/status').flush({}, { status: 401, statusText: 'Unauthorized' });
    await expectAsync(expired).toBeRejectedWith(jasmine.objectContaining({ status: 401 }));
  });

  it('starts an Angular flow and completes with only the opaque callback proof', async () => {
    const authorization = firstValueFrom(api.authorize());
    const request = http.expectOne(base + '/authorize');
    expect(request.request.body).toEqual({ platform: 'angular' });
    request.flush({ flow_id: flow });
    expect((await authorization).flow_id).toBe(flow);
    const completed = firstValueFrom(api.complete(flow, result));
    const exchange = http.expectOne(base + '/complete');
    expect(exchange.request.body).toEqual({ flow_id: flow, result });
    exchange.flush(connected);
    expect((await completed).status).toBe('connected');
  });

  it('preserves the revocation-pending response and supports 204 disconnection', async () => {
    const pending = firstValueFrom(api.disconnect());
    http.expectOne({ url: base + '/disconnect', method: 'DELETE' }).flush(
      { provider: 'gmail', status: 'revocation_pending', scopes: [] }, { status: 202, statusText: 'Accepted' },
    );
    expect((await pending).status).toBe('revocation_pending');
    const disconnected = firstValueFrom(api.disconnect());
    http.expectOne(base + '/disconnect').flush(null, { status: 204, statusText: 'No Content' });
    expect((await disconnected).status).toBe('disconnected');
  });

  it('requests server sync without fabricating a result from the Phase 7 gap', async () => {
    const request = firstValueFrom(api.sync());
    http.expectOne({ url: base + '/sync', method: 'POST' }).flush(
      { code: 'GMAIL_SYNC_NOT_IMPLEMENTED' }, { status: 501, statusText: 'Not Implemented' },
    );
    await expectAsync(request).toBeRejectedWith(jasmine.objectContaining({
      status: 501, error: { code: 'GMAIL_SYNC_NOT_IMPLEMENTED' },
    }));
  });

  it('loads normalized candidate facts and uses versioned rejection and linking', async () => {
    const finance = TestBed.inject(FinanceApi);
    const page = firstValueFrom(finance.pending(1));
    http.expectOne('/api/v1/transaction-candidates?page=1&status=PENDING').flush({ items: [{
      id: 'candidate', version: 2, source: 'SMS', draft: null,
      facts: { amount: '1200.00', currency: 'INR', direction: 'debit',
        timestamp: '2026-12-14T00:00:00Z', merchant: 'Synthetic cafe', account_reference: '0421', parse_confidence: '0.93' },
    }] });
    expect((await page).items[0]).toEqual(jasmine.objectContaining({
      source: 'SMS', amount: 120000, confidence: 0.93, reference: '0421',
    }));
    for (const [decision, body] of [
      [finance.reject('candidate', 2), { version: 2, action: 'REJECT' }],
      [finance.linkDuplicate('candidate', 2, 'posted'), { version: 2, action: 'DUPLICATE', transaction_id: 'posted' }],
    ] as const) {
      const answer = firstValueFrom(decision);
      const request = http.expectOne('/api/v1/transaction-candidates/candidate/decisions');
      expect(request.request.body).toEqual(body);
      request.flush({});
      await answer;
    }
  });
});

describe('Gmail callback validation', () => {
  let storage: Storage;
  beforeEach(() => {
    const content = new Map<string, string>();
    storage = {
      getItem: key => content.get(key) ?? null, setItem: (key, value) => { content.set(key, value); },
      removeItem: key => { content.delete(key); }, clear: () => content.clear(),
      key: index => [...content.keys()][index] ?? null, get length() { return content.size; },
    };
  });

  it('accepts the matching callback once and never persists the proof', () => {
    rememberGmailFlow(flow, new Date(Date.now() + 60_000).toISOString(), storage);
    const fragment = 'flow_id=' + flow + '&status=authorized&result=' + result;
    expect(parseGmailReturn(fragment, storage)).toEqual({ kind: 'authorized', flowId: flow, result });
    expect(storage.length).toBe(0);
    expect(parseGmailReturn(fragment, storage)).toEqual({ kind: 'invalid' });
  });

  it('handles cancellation and rejects stale and mismatched attempts', () => {
    const deadline = Date.now() + 60_000;
    rememberGmailFlow(flow, new Date(deadline).toISOString(), storage);
    expect(parseGmailReturn('flow_id=another&status=denied', storage).kind).toBe('invalid');
    expect(parseGmailReturn('flow_id=' + flow + '&status=denied', storage).kind).toBe('denied');
    rememberGmailFlow(flow, new Date(deadline).toISOString(), storage);
    expect(parseGmailReturn('flow_id=' + flow + '&status=denied', storage, deadline).kind).toBe('invalid');
  });

  it('allows only the exact Google consent origin and path', () => {
    expect(googleConsentUrl('https://accounts.google.com/o/oauth2/v2/auth?state=fixture').hostname).toBe('accounts.google.com');
    expect(() => googleConsentUrl('https://accounts.google.com.example.test/o/oauth2/v2/auth')).toThrow();
    expect(() => googleConsentUrl('https://accounts.google.com/other')).toThrow();
  });
});
