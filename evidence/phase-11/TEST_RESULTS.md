# Validation — Phase 11

Source: shell and test tool results in Codex session `11266227-2187-4077-8e1d-2f49aed5a84c`. Commands below refer to the repository's Python 3.12 virtual environment. Tested state: phase changes in the working tree over `34253901f84cc4bea7b9e1dac7a517a68dd15ee0`; no commit or production environment was used.

## Passed

| Directory | Command or procedure | Observed outcome |
| --- | --- | --- |
| `backend/` | `python -m pytest -q`, `TEST_POSTGRES=0`, Gmail flags explicitly off | **232 passed, 27 skipped**, exit 0; PostgreSQL-only cases were not eligible in this run. |
| `backend/` | `python -m pytest -q`, `TEST_POSTGRES=1`, disposable PostgreSQL 18.6, Gmail flags explicitly off | **258 passed, 1 skipped**, exit 0. Includes PostgreSQL-backed auth, account, transaction, Gmail (mock Google), and readiness tests. The live Cloud KMS opt-in was not set. |
| `backend/` | `python -m alembic heads`, `python -m alembic upgrade head`, `python -m alembic current` | Exit 0 against a fresh loopback PostgreSQL data directory. All 16 revisions were applied; head is `0016_gmail_history`. |
| `backend/` | `python -m alembic current --check-heads`, `ENVIRONMENT=production` | Exit 0 over verified TLS to the same disposable cluster, using the direct migration DSN, without a JWT key and with an intentionally invalid application URL. |
| `backend/` | One-off `python -` smoke test using Uvicorn and a disposable PostgreSQL TLS certificate | Exit 0. Uvicorn started in production mode on a non-default port; liveness passed; TLS was established and the wrong certificate hostname was rejected. The test terminated an idle pool connection, then verified readiness recovered. Registered a synthetic account; login and refresh through the expected frontend-origin headers succeeded and another origin got 403. Graceful server shutdown disposed the pool. Browser handling of a hosted proxy was not exercised. |
| `backend/` | `python -m ruff check --select E9,F63,F7,F82 .` | Exit 0, repository CI lint rules passed. |
| `web/` | `npm.cmd run build` | Exit 0; Angular production assets generated with local Node 26.15.0. Node emitted a toolchain deprecation warning; the deployment runbook specifies the package's supported Node range. |
| Root | Static Node/js-yaml check of both Compose files and the Dockerfile command | Exit 0. Both Compose contexts resolve the existing Dockerfile and retain their local health checks. Dockerfile exec-form CMD and access-log settings parsed. It is not a substitute for Docker Compose or image validation. |
| Root | `git diff --check`, `git diff --cached --check`; reviewed new files for whitespace and phase additions for credentials | Exit 0. Heuristic credential patterns and manual scope review found no real secrets or generated artifacts in the proposed paths. |

## Failed attempts and corrections

- Initial Python execution was blocked by the sandbox's interpreter trampoline. Approved execution enabled testing. The baseline SQLite run inherited local Gmail configuration and produced 1 failure, 222 passes and 27 skips; controlled reruns set the existing Gmail feature flags explicitly to their defaults.
- The new configuration regression tests could not collect before implementation. The first focused implementation also exposed an eager import cycle; the next focused run passed 55 tests with one PostgreSQL-dependent skip. The first full PostgreSQL run exposed a removed package-level service alias (1 failure, 256 passes, 1 skip); lazy exports restored compatibility and the full suites passed.
- The first production startup smoke reached TLS/readiness but used a synthetic email on a domain rejected by input validation (422). The rerun used a reserved example domain accepted by the application and passed. The first attempt to issue the production Alembic read-only check contained a PowerShell invocation typo; the corrected command passed.
- Windows `pg_ctl start` could not create a restricted token in the sandbox; the disposable `postgres.exe` foreground process ran successfully on loopback.

## Not run or not verified

- `docker build -t finance-backend:deployment-check ./backend`: Docker CLI not installed/available; there was no image build, container startup, image layer inspection or Compose runtime check.
- No hosted Neon TLS/pooler test, Render deploy/health check, hosted Angular proxy browser test, Android device/App Link acceptance, public OAuth assessment, or live Gmail request.
- The local TLS test exercised actual certificate and hostname verification and pool reconnect, not Neon wake-up timing or the managed pooler's behavior.
