const renderOrigin = 'https://truespend-zez7.onrender.com';
const forwardedHeaders = [
  'accept', 'authorization', 'content-type', 'cookie', 'idempotency-key',
  'origin', 'x-canopy-session', 'x-request-id',
];

export default { fetch: proxyApi };

/** Forward API calls to Render without changing the browser's cookie origin. */
async function proxyApi(request) {
  const { pathname, search } = new URL(request.url);
  if (pathname !== '/api/v1' && !pathname.startsWith('/api/v1/')) {
    return apiError(404, 'Not found.');
  }

  const upstreamUrl = new URL(renderOrigin);
  upstreamUrl.pathname = pathname;
  upstreamUrl.search = search;

  const headers = new Headers();
  for (const name of forwardedHeaders) {
    const value = request.headers.get(name);
    if (value !== null) headers.set(name, value);
  }
  try {
    const upstream = await fetch(upstreamUrl, {
      method: request.method, headers, body: request.body, redirect: 'manual', cache: 'no-store',
    });
    // API clients use canonical paths. Never pass a redirect that can take a
    // browser off the frontend or expose its API request to another origin.
    if (upstream.status >= 300 && upstream.status < 400) {
      return apiError(502, 'Unexpected response from the API.');
    }
    const response = new Response(upstream.body, upstream);
    response.headers.set('Cache-Control', 'no-store');
    return response;
  } catch {
    return apiError(502, 'The API is temporarily unavailable.');
  }
}

function apiError(status, detail) {
  return Response.json({ detail }, { status, headers: { 'Cache-Control': 'no-store' } });
}
