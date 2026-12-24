import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { authInterceptor, BrowserSession } from './session';

const jwt = (nonce: number) => 'header.' + btoa(JSON.stringify({ sub: 'owner', sid: 'session', nonce })) + '.signature';

describe('browser session interceptor', () => {
  let session: BrowserSession;
  let http: HttpTestingController;
  beforeEach(() => {
    spyOnProperty(navigator, 'locks').and.returnValue(undefined as unknown as LockManager);
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting()],
    });
    session = TestBed.inject(BrowserSession);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('coalesces concurrent unauthorized responses and retries with the new in-memory token', async () => {
    const oldToken = session.refresh();
    const initial = http.expectOne('/api/v1/auth/browser/refresh');
    expect(initial.request.headers.get('X-Canopy-Session')).toBe('1');
    initial.flush({ access_token: jwt(1) });
    await oldToken;
    const client = TestBed.inject(HttpClient);
    const a = firstValueFrom(client.get('/api/v1/accounts'));
    const b = firstValueFrom(client.get('/api/v1/categories'));
    for (const endpoint of ['/api/v1/accounts', '/api/v1/categories']) {
      const request = http.expectOne(endpoint);
      expect(request.request.headers.get('Authorization')).toBe('Bearer ' + jwt(1));
      request.flush({}, { status: 401, statusText: 'Unauthorized' });
    }
    const rotation = session.refresh(jwt(1));
    http.expectOne('/api/v1/auth/browser/refresh').flush({ access_token: jwt(2) });
    await rotation;
    for (const endpoint of ['/api/v1/accounts', '/api/v1/categories']) {
      const request = http.expectOne(endpoint);
      expect(request.request.headers.get('Authorization')).toBe('Bearer ' + jwt(2));
      request.flush([]);
    }
    await Promise.all([a, b]);
  });

  it('does not attach credentials to a foreign URL', async () => {
    const request = firstValueFrom(TestBed.inject(HttpClient).get('https://example.com/api/v1/accounts'));
    const foreign = http.expectOne('https://example.com/api/v1/accounts');
    expect(foreign.request.headers.has('Authorization')).toBeFalse();
    foreign.flush([]);
    await request;
  });

  it('does not replay a delayed unauthorized write after signing in again', async () => {
    const initial = session.refresh();
    http.expectOne('/api/v1/auth/browser/refresh').flush({ access_token: jwt(1) });
    await initial;

    const path = '/api/v1/transactions';
    const result = firstValueFrom(TestBed.inject(HttpClient).post(path, {})).catch(error => error);
    const original = http.expectOne(path);
    const login = session.login({ email: 'second@example.test', password: 'synthetic-password' });
    const replacement = 'header.' + btoa(JSON.stringify({ sub: 'second', sid: 'next-session' })) + '.signature';
    http.expectOne('/api/v1/auth/browser/login').flush({ access_token: replacement });
    await new Promise<void>(resolve => setTimeout(resolve, 0));
    http.expectOne('/api/v1/users/me').flush({ id: 'second' });
    await login;

    original.flush({}, { status: 401, statusText: 'Unauthorized' });
    await Promise.resolve();
    http.expectNone(path);
    expect((await result).status).toBe(401);
    expect(session.token()).toBe(replacement);
  });
});
