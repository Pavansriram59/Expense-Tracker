# Validation — Phase 11 provider enhancement

Source: session `11266227-2187-4077-8e1d-2f49aed5a84c`, working tree over `bb44adc69070f3652f8c022613acc95813c81d0b`.

- Backend `python -m pytest -q` with SQLite and Gmail integration flags disabled: 243 passed, 27 skipped, exit 0. Initially a process-wide provider override affected production tests (9 failures); once removed, one fixture still inherited the SQLite DSN. Explicitly isolating that fixture resolved the failure.
- Backend `python -m ruff check --select E9,F63,F7,F82 .`: passed. `python -m alembic heads`: one head, `0016_gmail_history`.
- Disposable PostgreSQL 18.6: `python -m alembic upgrade head` applied all 16 revisions, and `python -m alembic current --check-heads` exited 0. Two earlier loopback ports were denied; the alternate local-only test port worked.
- Backend `python -m pytest -q` with `TEST_POSTGRES=1` on the disposable PostgreSQL cluster: 269 passed, 1 skipped, exit 0. Financial and synthetic Gmail integration regressions ran; the live Cloud KMS opt-in was not enabled.
- Disposable PostgreSQL: `pg_dump --format=custom --schema=public` and `pg_restore --use-list … --single-transaction --exit-on-error` into a fresh local database passed; querying the restored `alembic_version` returned `0016_gmail_history`. This was a schema/revision rehearsal, not a production data reconciliation.
- Docker/Render and live Neon/Supabase connectivity were not exercised. No production credentials or data were used.
- Git diff whitespace, untracked whitespace, and targeted changed-content credential pattern checks passed. The unrelated untracked file was not included.
