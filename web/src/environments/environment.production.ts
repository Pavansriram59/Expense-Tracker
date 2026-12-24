// The Cloudflare Worker forwards this same-origin path to Render for first-party cookies.
export const environment = { production: true, dataMode: 'api' as 'api' | 'mock', apiRoot: '/api/v1' } as const;
