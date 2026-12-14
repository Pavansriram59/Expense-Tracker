# Test results — Phase 5C

Observed December 14, 2026, on the Phase 5C working tree based on `33028b821be237f20ee7aa86336a580e7f9a0053`. Existing Android edits were not exercised. Browser checks used Chrome Headless 158; the backend used isolated PostgreSQL schemas.

| Working directory | Command | Result |
| --- | --- | --- |
| `web/` | `npm run build`, `npm run typecheck`, `npm run lint` | Exit 0 for each. An earlier lint run found an unused shell event argument; removed it and reran lint. |
| `web/` | `npm test` | 18 passed, exit 0. Includes status, authorization, completion, callback replay/mismatch/expiry, disconnect/revocation, disabled sync, 401, and versioned requests. |
| `web/` | `npm run test:e2e` with `PLAYWRIGHT_PORT=4235`, `EVIDENCE_GMAIL=1` | 5 passed, exit 0. Includes the three synthetic scenarios, no Google requests, no-new-results and import error, edit, link, reject, shared-expense placeholder and disconnect. |
| `web/` | `node node_modules/@playwright/test/cli.js test --config playwright.live.config.ts --timeout=60000` with `PLAYWRIGHT_PORT=4237` | 3 passed, exit 0. Mocked Google redirect and Gmail endpoints; real FastAPI/PostgreSQL session, ledger and review endpoints. Confirming from Angular was visible to a second HTTP client; a stale second confirmation returned 409 without double posting. |
| `backend/` | `TEST_POSTGRES=1 python -m pytest -q tests/test_email_connections.py tests/test_transactions.py --tb=short` | 18 passed, exit 0. Includes cross-user connection/ledger access, provider mock behavior, callback replay and concurrent review. |
| Repository root | `git diff --check`, `git diff --cached --check` and candidate file scan | Passed. No changed backend or staged files. |

The screenshots in [artifacts](ARTIFACTS.md) were visually inspected. No live provider authorization, email reads, production deployment, or CI run was executed.
