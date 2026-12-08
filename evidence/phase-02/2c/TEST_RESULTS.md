# Test results

The Phase 2C Codex chat contains the command outputs. Checks exercised the Phase 2C worktree based on `a6370f353c433e50669cc5d928dfe7d751412278`. Google and AWS operations used synthetic inputs and mock responses.

| Command and directory | Result |
| --- | --- |
| `python -m pytest -q tests/test_email_connections.py --tb=short` from `backend/`, before implementation | Exit 1. The expected OAuth route was absent from OpenAPI. |
| Same focused command from `backend/`, after implementation | Exit 0. Ten passed and one PostgreSQL test skipped in the focused SQLite run before the KMS adapter test was added. |
| `python -m alembic upgrade head`, `downgrade 0005_auth_sessions`, `upgrade head`, and `current` from `backend/` | Exit 0 on native PostgreSQL 18.6. Confirmed `0006_email_connections (head)` and inspected the live foreign keys and uniqueness constraints via `pg_constraint`. |
| `TEST_POSTGRES=1 python -m pytest -q --tb=short` from `backend/` | Exit 0. **101 passed**, including concurrent OAuth callback consumption, refresh, revocation retry, cross-user checks, and encryption context. |
| `python -m pytest -q --tb=short` from `backend/` with SQLite fixtures | Exit 0. **96 passed, 5 skipped**. PostgreSQL-only cases were skipped. |
| `ruff check` on touched Python files, `ruff check --select E9,F63,F7,F82 backend`, and `python -m compileall -q backend/app backend/tests backend/alembic` from the repository root | Exit 0. |
| `python -m pip_audit --strict --disable-pip --no-deps -r backend/requirements.lock` from the repository root | Exit 0. No known vulnerabilities in the locked runtime dependencies. |

Pending verification includes live Google OAuth, a live AWS KMS key, hosted CI, and deployment with PostgreSQL 16.
