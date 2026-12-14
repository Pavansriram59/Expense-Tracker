# Validation — Phase 5B

Observed December 14, 2026, on the Phase 5B working tree based on `6d2e2ef9c2aa68f2a699edea0278248d198f322b`. Backend tests used isolated PostgreSQL schemas and did not exercise the unrelated Android edit.

| Working directory | Command | Result |
| --- | --- | --- |
| `backend/` | `TEST_POSTGRES=1 python -m pytest -q tests/test_web_integration.py tests/test_accounts.py tests/test_transactions.py tests/test_session_security.py tests/test_modules_scaffold.py --tb=short` | 39 passed, exit 0. |
| `backend/` | `python -m alembic upgrade head --sql` | Generated SQL applied to disposable PostgreSQL schema; revision `0009_category_catalog` and the empty category table verified. |
| `backend/` | `ruff check` against changed feature modules, migration and web tests | Passed. |
| `web/` | `npm run build`, `npm run typecheck`, `npm run lint` | Passed. |
| `web/` | `npm test` | 10 passed in Chrome Headless. |
| `web/` | `npm run test:e2e:live -- --timeout=60000` | 1 end-to-end scenario passed against loopback FastAPI and PostgreSQL. |
| `web/` | `npm run test:e2e` | Final Playwright run status passed after restoring the demo profile success label. |

Live browser coverage: unauthenticated route guard, registration, secure cookie, client storage, reload restoration, empty states, account CRUD with archive, default/custom categories, transaction creation/edit/void/search, transfer, server dashboard, sign-out and sign-in. HTTP/unit tests cover concurrent 401 refresh, credential scope, transfer shape, server balance authority, and error/retry/loading.

Failures resolved: red-first API checks hit missing routes and an incorrect transfer test path; corrected against the existing route. FastAPI scaffold exports and strict Angular typing required integration fixes. First live run hit the fixture's database transaction wrapper; rerun passed after matching the request-session commit behavior.

Not run: CI, production deployment, or full backend suite.
