# Validation — TrueSpend and Cloudflare Pages

Source: shell and browser outputs in Codex session `11266227-2187-4077-8e1d-2f49aed5a84c`; tested the Phase 11 changes in the working tree over `3b3c624b6397620eb7f46fee57e0828106e7f01f`.

| Check | Result |
| --- | --- |
| Windows `npm run build -- --configuration production` from the web directory | Passed. CSR output at `dist/finance/browser`, including `index.html`, hashed JS/CSS, and `_routes.json`. |
| Ubuntu (WSL), Node 22.23.4, `npm ci --no-audit --no-fund`, production build from a temporary copy of the web sources | Passed; clean lockfile install and same output paths. Existing npm deprecation warnings did not block the build. |
| `npm run typecheck`, `npm run lint`, `npm test` | Passed; 31 Karma tests in Chrome. |
| `node --test tests/api-proxy.test.mjs` | 3 passed; checks fixed Render target, session and idempotency headers, no cache, no external redirects, and sanitized failure. |
| `npm run test:e2e` | 6 passed, browser demos. Two earlier runs each passed five and failed one because the assertion expected desktop sidebar branding in the intentionally brand-free mobile shell. The final test checks desktop branding and sign-in branding on both sizes. |
| `npm run test:e2e:live` with `python -m tests.web_preview_server` and loopback disposable PostgreSQL | 7 passed; real FastAPI register/login, cookie renewal, ledger operations, planning, splits and review. Gmail consent, completion and sync use synthetic browser responses, not Google. |
| `npx --yes wrangler pages functions build functions --outdir <temp>` and local `wrangler pages dev` | Passed; the Function compiled. Chrome verified the built SPA's nested routing, guard (mock 401), query persistence, history, CSS and Font Awesome. |
| Read-only Render check | Public `/health` responded OK. Via local Pages, public `GET /api/v1/auth/status` returned HTTP 200 JSON with `Cache-Control: no-store`. No hosted accounts were created and no hosted credentials were used. |
| Android XML and Git comparison | Launcher resource resolves to TrueSpend; manifest, App Link, Gradle app identity and backend sources are unchanged. `gradlew.bat :app:assembleDebug` stopped before Gradle ran: `JAVA_HOME` unset and no JDK found in the checked paths. APK build/device checks remain unverified. |
| Git review | Staged/unstaged whitespace and scoped new-content secret pattern checks completed without findings. Unrelated design material and generated caches are excluded. |

Not run: hosted Pages deployment, a real sign-in across the live Pages/Render pair, hosted CORS for an assigned Pages domain, live Google OAuth, and Android device testing. No backend code changed; backend behavior was exercised through the seven local browser integration cases.
