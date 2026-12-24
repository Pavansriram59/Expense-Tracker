# Deploy TrueSpend Angular to Cloudflare Pages

TrueSpend is an Angular 20 client-rendered SPA. The existing build uses no SSR, server entry point, or authenticated-page prerendering. Pages serves static files; a single Pages Function forwards only the API path to the existing Render service. No deployment has been performed as part of this preparation.

## 1. Configure the Pages project

In Cloudflare, create a **Pages** project using GitHub integration and connect the TrueSpend repository. Use the approved release branch. For a deployment from the current integration branch, explicitly select `develop`; do not assume Cloudflare's default branch is the intended one.

| Field | Value |
| --- | --- |
| Framework preset | None (custom build) |
| Root directory | `web` |
| Package manager | npm, using the committed lockfile |
| Build environment | Node 22 (22.12.0 or newer on the 22.x line; Node 24 also supported). Set `NODE_VERSION=22.23.4` for a reproducible Pages build. |
| Build environment variable | `SKIP_DEPENDENCY_INSTALL=1` (the build command installs explicitly) |
| Build command | `npm ci && npm run build -- --configuration production` |
| Build output directory (relative to root) | `dist/finance/browser` |
| Production deployment and previews | Do not enable automatic follow-up deployments until verified; disable preview builds against production. Publish the first release manually when configuration is ready. |

Use the Git integration so Pages compiles the repository's `web/functions` directory as well as uploading the static output. Uploading only the Angular build directory will not install the API proxy. Configure the project and backend origin before inviting users; if project creation starts an initial build, restrict access until smoke checks pass.

The output contains root `index.html`, hashed CSS/JS, and the generated copy of `_routes.json`. Cloudflare's [SPA fallback](https://developers.cloudflare.com/pages/configuration/serving-pages/#single-page-application-spa-rendering) serves the root app for client routes when there is no top-level `404.html`. No `_redirects` file is needed. Angular handles unknown paths and protected routes; do not add a static rule that overrides the Gmail return or API route. Query parameters and the browser-only OAuth fragment are handled by the existing router and callback code.

## 2. Keep browser requests same-origin

The Angular API root remains **`/api/v1`**. During local development Angular's existing dev proxy forwards to `http://127.0.0.1:8000`. In Pages, the [API-only Function](../web/functions/api/v1/%5B%5Bpath%5D%5D.js) forwards to **`https://truespend-zez7.onrender.com`**, preserving the prefix, query, method, body, and the headers needed for authorization, rotation and idempotency. It does not follow upstream redirects or cache API responses. No database or OAuth secrets belong in Pages build settings or bundles.

The Function is necessary: an external redirect is not a reverse proxy, and direct browser requests from Pages to Render do not retain the existing first-party `Secure`, `HttpOnly`, `SameSite=Strict` refresh cookie. Angular still holds only the access token in memory, authenticates through FastAPI, restores the cookie session on reload, and signs out via the existing route. FastAPI checks the exact browser origin and its existing session marker. No auth, CORS, or database code changed.

Pages Functions requests consume the applicable Cloudflare quota; the Angular shell and assets do not use the Function. In Pages, choose **fail closed** for Functions if the quota is reached so API URLs do not fall through to the HTML shell. Do not configure CDN cache rules for `/api/v1/*`.

## 3. Configure Render and Google

After Pages assigns the HTTPS frontend origin, set these values **on Render**, using the exact assigned origin or an explicitly approved custom domain. The placeholders below are not deployment URLs.

| Render setting | Value |
| --- | --- |
| `BROWSER_SESSION_ORIGIN` | The one canonical frontend HTTPS origin, with no trailing slash, path, or fragment. |
| `CORS_ORIGINS` | Same-origin Pages requests do not require browser CORS. If allowing direct browser API requests, list only the exact approved HTTPS origins. Keep other needed origins; never allow a wildcard or all Pages previews. This does not enable cross-site cookie auth. |
| `PROJECT_NAME` | Optional: `TrueSpend` for backend public metadata. |
| `GOOGLE_OAUTH_REDIRECT_URI` | `https://truespend-zez7.onrender.com/api/v1/email-connections/gmail/callback` |
| `GMAIL_ANGULAR_RETURN_URL` | The canonical frontend HTTPS origin followed by `/settings/gmail`. |
| `GMAIL_ANDROID_RETURN_URL` | Preserve the existing Android App Link URL. |

In Google Cloud Console, use the existing **Web application** OAuth client and register the exact Render callback URI above under **Authorized redirect URIs**. Do not register the Pages return route as Google's callback or add a browser OAuth client. If needed, update the consent screen's display name to **TrueSpend** through the existing verification process. Keep the existing Gmail scopes, client secret, PKCE/state handling and encrypted provider tokens. The backend sends the browser to the tab's configured Pages return URL after Google consent. Changing frontend hosts does not transfer a browser cookie or an in-progress OAuth attempt; sign in and start a new Gmail connection attempt on the canonical hostname.

Verify `/health` and `/health/db` on Render. Then in the deployed frontend, open a nested route, confirm the guard redirects when signed out, sign in, reload and confirm session restoration, and sign out. Check browser devtools: requests should address the Pages origin at `/api/v1/…`, with API JSON rather than the SPA shell. If Gmail is approved and enabled, verify connect, return, status, import/sync and disconnect with an authorized test account. Hosted OAuth has not been verified by this preparation.

## 4. Android and troubleshooting

The launcher label and Accounts sign-in copy now show **TrueSpend**. The Android application ID `com.financetracker`, the `.debug` suffix, Kotlin namespace, signing setup, and Gmail App Link are unchanged. For a Render-backed Android release, keep using `FINANCE_RELEASE_API_BASE_URL=https://truespend-zez7.onrender.com/api/v1/`. See the [validation record](../evidence/phase-11/truespend-pages/TEST_RESULTS.md) for the Android build outcome.

| Symptom | Check |
| --- | --- |
| Cloudflare build fails | Check root `web`, Node version, npm lockfile and the exact build command. |
| Deep links 404 or CSS/icons/charts fail to load | Publish `dist/finance/browser`, not its parent. Confirm `index.html` and hashed JS/CSS are present, and no root `404.html` disables fallback. |
| API returns HTML, calls localhost, or receives 502 | Confirm Pages compiled the Function, deployed `_routes.json`, and is not rewriting API paths to HTML. Check Render's liveness and allow for a Free-tier cold start; re-check server state before retrying writes. |
| CORS, 403, or sign-in works only until reload | Check the exact canonical Render `BROWSER_SESSION_ORIGIN`, same-origin Pages requests, cookie attributes and lack of API caching. Do not point Angular directly at Render or broadly allow preview origins. |
| Gmail `redirect_uri_mismatch` or wrong return host | Use the identical Render callback in Google and Render settings, and the canonical Pages `/settings/gmail` return. Retry from the tab that started a fresh flow. |
