# Deploy TrueSpend Angular to Cloudflare Workers

TrueSpend is an Angular 20 client-rendered SPA, with no SSR, authenticated-page prerendering, or service worker. Deploy the built client through **Workers Static Assets** on Workers Free. The Worker forwards only the existing API prefix to Render; it does not serve application HTML or connect to PostgreSQL.

## Build, preview, and deploy manually

| Setting | Value |
| --- | --- |
| Worker name | `truespend` |
| Repository root for Workers Builds | `web` |
| Wrangler config and API entry point | `web/wrangler.toml` and `web/worker/index.mjs` |
| Static output, relative to the Worker root | `dist/finance/browser` (contains the generated `index.html`, hashed assets and TrueSpend web manifest) |
| SPA fallback | `not_found_handling = "single-page-application"` |
| Paths handled first by the Worker | `/api/v1` and `/api/v1/*` |
| Build tools | npm and a supported Node version: 22.12+ on the 22.x line, or 24.x. Verified with 22.23.4 on Linux. |

From the repository root:

```sh
cd web
npm ci
npm run build -- --configuration production
node --test tests/api-proxy.test.mjs
npx --yes wrangler@4.177.0 deploy --dry-run
```

`npm run workers:preview` builds and launches Wrangler on loopback. This previews the production assets and API routing; the proxy still targets Render. Use public read-only API checks in preview, or use `npm start` with the existing local FastAPI server for signed-in development. Do not relax production origin validation to admit localhost or preview domains.

For the first release, choose the correct Cloudflare account on the Free plan and the canonical HTTPS frontend hostname: the account's production `workers.dev` hostname or an approved custom domain. Configure Render and Google as below. Only after approval, from `web/`, run `npx --yes wrangler@4.177.0 login` and `npm run workers:deploy`. That script builds and runs `wrangler deploy`. Preview URLs are disabled in the checked-in configuration. Publishing to Git does not itself require enabling Workers Builds.

The manifest declares **TrueSpend** as both name and short name. Installability and offline caching are not part of this change; no install icons or service worker were added.

## Render and Google settings

The browser still calls **`/api/v1` on the frontend origin**. The [Worker proxy](../web/worker/index.mjs) sends requests to **`https://truespend-zez7.onrender.com`** without changing the API prefix. It preserves the origin, session marker, cookie, bearer, and idempotency headers. It does not cache or follow upstream redirects. Calling Render directly from a different browser origin would break the existing `Secure`, `HttpOnly`, `SameSite=Strict` refresh-cookie flow. No Supabase credentials, signing keys, OAuth secrets, or encryption keys belong in the Worker or Angular bundle.

| Setting on Render | Value |
| --- | --- |
| `BROWSER_SESSION_ORIGIN` | The exact canonical Worker frontend HTTPS origin, with no trailing slash or path. The browser session requires this origin. |
| `CORS_ORIGINS` | Include the exact Worker HTTPS origin if allowing direct cross-origin API requests, preserving other approved origins as needed. Normal first-party proxy calls do not require CORS. No wildcards, localhost, or preview origins in production. CORS alone does not enable cross-site refresh cookies. |
| `GOOGLE_OAUTH_REDIRECT_URI` | `https://truespend-zez7.onrender.com/api/v1/email-connections/gmail/callback` |
| `GMAIL_ANGULAR_RETURN_URL` | Canonical frontend HTTPS origin followed by `/settings/gmail`. This must match the browser session origin. |
| `GMAIL_ANDROID_RETURN_URL` | Keep the existing Android App Link URL. |

Register the **same exact Render callback URI** under **Authorized redirect URIs** on the existing Google **Web application** OAuth client. Do not register the Worker return route as the Google callback. Keep Gmail scopes and secrets unchanged. If migrating from another hostname, sign in and start a fresh Gmail attempt on the new canonical hostname; cookies and in-flight consent state do not transfer between hosts.

## Optional GitHub automation

[Workers Builds](https://developers.cloudflare.com/workers/ci-cd/builds/configuration/) can connect the GitHub repository after the manual rollout is verified and automatic deployment is approved. In the dashboard select Worker `truespend`, root `web`, and the approved production branch (`develop` only if that is the release branch). Disable non-production branch builds and previews against this backend.

| Workers Builds field | Value |
| --- | --- |
| Build variables | `NODE_VERSION=22.23.4`, `SKIP_DEPENDENCY_INSTALL=1` |
| Build command | `npm ci && npm run build -- --configuration production` |
| Deploy command | `npx --yes wrangler@4.177.0 deploy` |

Use Cloudflare's build-managed API token or scoped secrets in the CI environment, not in source. The deploy command above promotes a production version automatically; leave the Git integration disconnected until approval (or use `npx --yes wrangler@4.177.0 versions upload` for version uploads without promotion). Do not set up both Workers Builds and a competing GitHub Actions deployment. Supabase remains the database default; Neon and Android configuration are unchanged.

## Smoke checks and limits

- Verify Render `/health`. At the Worker hostname, verify a deep link such as `/settings/gmail`, hashed assets, the manifest, and JSON from `/api/v1/auth/status`. If the API returns HTML, check the deployed Wrangler config and Worker-first patterns.
- Verify register/login, reload, logout, and the signed-out guard with an authorized test account. A 403 on browser auth can mean a mismatched Render `BROWSER_SESSION_ORIGIN`. If switching custom domains, confirm the browser remains on the canonical origin.
- For authorized Gmail testing, verify the exact Google callback and the frontend return path, then try connect, sync, and disconnect. Hosted sign-in and live Google OAuth were not verified during preparation.
- See [Workers Static Assets billing and limits](https://developers.cloudflare.com/workers/static-assets/billing-and-limitations/). Static assets are served without invoking the Worker for ordinary navigation and asset requests. API paths consume Worker quota and may return HTTP 429 if it is exhausted. Render can still cold start. Do not enable caching for `/api/v1/*` or retry financial writes blindly.
- If migrating an existing Pages project, disable its Git auto-deploy before switching. Do not remove any previously live frontend until the Worker domain, sign-in, and Gmail return path have been verified.
