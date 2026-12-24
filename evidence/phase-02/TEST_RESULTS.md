# Test results

Run date was 2026-12-08. Checks used the Phase 2A worktree based on `76633706324cde8992199979e31783ec2a594f5c`. The Codex chat's tool results are the source. The database and HTTP smoke check used synthetic credentials.

## Validation history

| Order | Command and directory | Result |
| --- | --- | --- |
| 1 | `python -m pytest -q tests/test_core_auth.py --tb=no` from `backend/` against the existing implementation | Exit 1. 18 failed, six passed, and one PostgreSQL test skipped. |
| 2 | `uv --no-cache pip install --python .venv/Scripts/python.exe 'argon2-cffi>=25.1.0,<26.0.0' ruff==0.15.0 pip-audit==2.10.0` from `backend/` | The sandbox could not resolve PyPI. Retried with network access and installed the locked dependencies. The Linux lock was generated with `uv --no-cache pip compile backend/requirements.txt -o backend/requirements.lock --python-version 3.12 --python-platform linux`. |
| 3 | `python -m pytest -q tests/test_core_auth.py --tb=short` from `backend/` | Exit 0. 24 passed and the PostgreSQL test skipped in this focused run. |
| 4 | `python -m alembic upgrade head` from `backend/` | The first connection was refused because PostgreSQL stopped when its launcher exited. Reran the database and migration in the same shell session. |
| 5 | `python -m alembic upgrade head`, `python -m alembic downgrade 0003_pending_candidates`, `python -m alembic upgrade head`, and `python -m alembic current` from `backend/` | All exited 0 on native PostgreSQL 18.6. Applied revisions `0001`–`0004`, reversed and reapplied `0004`, and confirmed `0004_users_email_lower (head)`. |
| 6 | `TEST_POSTGRES=1 python -m pytest -q --tb=short` from `backend/` | Exit 1. 75 passed and the live readiness test failed after the new race test left pooled connections on its closed event loop. Added teardown of the application DB pool in the race test. |
| 7 | `python -m pytest -q --tb=no` from `backend/` | Exit 0. 73 passed and the three PostgreSQL checks skipped in this SQLite run. |
| 8 | `TEST_POSTGRES=1 python -m pytest -q --tb=no` from `backend/` | Exit 0. **76 passed** against PostgreSQL 18.6, including the HTTP API concurrency test on the migrated schema. |
| 9 | `python -` from `backend/` with an inline Uvicorn and HTTPX smoke script | Exit 0. Over HTTP on loopback, confirmed register `201`, login `200`, authenticated protected route `200`, duplicate `409`, invalid credentials and missing bearer `401`, and the OpenAPI bearer scheme. |
| 10 | `ruff check` on touched Python files, `ruff check --select E9,F63,F7,F82 backend`, and `python -m pip_audit --strict --disable-pip --no-deps -r backend/requirements.lock` from the repository root | Exit 0. Fixed an unused import from the touched user service and reran Ruff. The audit reported no known vulnerabilities in the locked runtime dependencies. |
| 11 | `python -m compileall -q backend/app backend/tests backend/alembic`, `git diff --check`, and `git diff --cached --check` from the repository root | Exit 0 in final review. Fixed trailing whitespace in a changed API contract line. The candidate files also passed whitespace and credential-pattern checks. |

## Pending checks

Hosted CI, PostgreSQL 16 via Docker Compose, and deployment were outside the local verification. Docker was unavailable on this Windows host. Local PostgreSQL coverage ran against the installed PostgreSQL 18.6.
