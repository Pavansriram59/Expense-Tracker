# Validation — TrueSpend Workers

Source: tool results in Codex session `11266227-2187-4077-8e1d-2f49aed5a84c`. Commands exercised the Phase 11 working tree over `94e8097a0dfc9ddbb78618ea19b6e67a86030fb0`, with the unrelated design file excluded.

| Check | Observed result |
| --- | --- |
| Web: `npm run workers:preview -- --port 8792` on Windows | Production build and local Wrangler startup passed; output was `dist/finance/browser`. |
| Web source copy in Ubuntu (WSL) with Node 22.23.4: `npm ci --no-audit --no-fund`, `npm run build -- --configuration production`, `node --test tests/api-proxy.test.mjs`, `npx --yes wrangler@4.177.0 deploy --dry-run --outdir <temp>` | All exited 0. Generated `index.html` and `manifest.webmanifest`, no Pages routing file. Wrangler read 50 assets and exited without deployment. Existing dependency deprecation warnings did not block the build. |
| Web: `npm run typecheck`, `npm run lint`, `npm test`, `node --test tests/api-proxy.test.mjs` | Passed, including 31 Chrome/Karma cases and 3 Worker proxy cases. |
| Web: `npm run test:e2e` | 6 passed (synthetic demo, Gmail, financial workflow, icons/charts and responsive layout). |
| Web: `npm run test:e2e:live` with `python -m tests.web_preview_server` and loopback disposable PostgreSQL | 7 passed: real FastAPI browser session via the local development proxy, financial workflows and mocked Gmail. No real Google call. |
| Browser and HTTP on the local Wrangler preview | Deep navigation and refresh, CSS, Font Awesome, TrueSpend metadata and manifest, and the signed-out guard (synthetic 401) passed. Public `GET /api/v1/auth/status` forwarded to Render and returned JSON with `no-store`, including with a navigation request header. No authenticated requests went to hosted Render. |
| Backend: `python -m pytest -q tests/test_config.py tests/test_deployment_config.py tests/test_email_connections.py`, SQLite | 29 passed, 2 skipped. Local CORS preflights accepted the configured exact synthetic HTTPS origin and rejected a different origin. |
| Git and output review | Tracked/staged whitespace, untracked whitespace, and scoped credential-pattern and localhost API URL checks passed. |

Not run: hosted Worker deploy, hosted sign-in, actual production origin configuration, live Gmail OAuth, and Android builds (Android source was unchanged). The hosted origin, Cloudflare account settings, and quota behavior have not been verified against an actual deployment.
