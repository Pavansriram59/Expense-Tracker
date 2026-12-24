import assert from 'node:assert/strict';
import test from 'node:test';
import { onRequest } from '../functions/api/v1/[[path]].js';

const page = 'https://frontend.example.test';
const api = 'https://truespend-zez7.onrender.com';

test('proxies browser login and forwards the first-party session cookie without caching', async (t) => {
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(url.href, api + '/api/v1/auth/browser/login?source=web');
    assert.equal(options.method, 'POST');
    assert.equal(options.redirect, 'manual');
    assert.equal(options.cache, 'no-store');
    assert.equal(options.headers.get('origin'), page);
    assert.equal(options.headers.get('x-canopy-session'), '1');
    assert.equal(options.headers.get('x-forwarded-host'), null);
    assert.equal(await new Response(options.body).text(), '{}');
    return new Response('{}', {
      headers: { 'Set-Cookie': '__Host-canopy-refresh=synthetic; Path=/; Secure; HttpOnly; SameSite=Strict' },
    });
  });
  const response = await onRequest({
    request: new Request(page + '/api/v1/auth/browser/login?source=web', {
      method: 'POST', body: '{}', headers: {
        Origin: page, 'X-Canopy-Session': '1', 'X-Forwarded-Host': 'untrusted.example.test',
      },
    }),
  });
  assert.equal(response.status, 200);
  assert.match(response.headers.get('set-cookie'), /HttpOnly; SameSite=Strict/);
  assert.equal(response.headers.get('cache-control'), 'no-store');
});

test('preserves bearer, cookie, and idempotency headers and an empty backend response', async (t) => {
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(url.origin, api);
    assert.equal(options.headers.get('authorization'), 'Bearer synthetic');
    assert.equal(options.headers.get('cookie'), '__Host-canopy-refresh=synthetic');
    assert.equal(options.headers.get('idempotency-key'), 'test-key');
    return new Response(null, { status: 204 });
  });
  const response = await onRequest({
    request: new Request(page + '/api/v1/auth/browser/logout', {
      method: 'POST', headers: {
        Authorization: 'Bearer synthetic', Cookie: '__Host-canopy-refresh=synthetic',
        'Idempotency-Key': 'test-key',
      },
    }),
  });
  assert.equal(response.status, 204);
  assert.equal(await response.text(), '');
});

test('rejects non-API paths and does not expose upstream redirects or errors', async (t) => {
  const fetchMock = t.mock.method(globalThis, 'fetch', async () =>
    Response.redirect('https://untrusted.example.test', 307));
  assert.equal((await onRequest({ request: new Request(page + '/settings/gmail') })).status, 404);
  assert.equal(fetchMock.mock.callCount(), 0);

  const request = new Request(page + '/api/v1/users/me');
  const redirect = await onRequest({ request });
  assert.equal(redirect.status, 502);
  assert.equal(redirect.headers.get('location'), null);
  fetchMock.mock.mockImplementation(async () => { throw new Error('synthetic private detail'); });
  const unavailable = await onRequest({ request });
  assert.equal(unavailable.status, 502);
  assert.doesNotMatch(await unavailable.text(), /private detail/);
});
