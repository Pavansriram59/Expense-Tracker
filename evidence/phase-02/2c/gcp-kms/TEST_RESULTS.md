# Test results

Tool outputs in the enhancement chat are the source. Tests exercised the worktree based on `35f164fbdd700b5504eef0932690764f3390e8f6`. Cloud operations used synthetic credentials or mocks.

| Command and context | Observed result |
| --- | --- |
| Read-only encrypted field counts against configured DB with SQLAlchemy from `backend/` | Initial sandbox executable failed to spawn. Authorized rerun exited 1 with `ConnectionRefusedError` on configured local port 5433. Alternate 5432 returned `InvalidCatalogNameError`. Actual legacy ciphertext inventory remains **Not verified**. |
| `python -m pytest -q tests/test_encryption.py tests/test_email_connections.py tests/test_gmail_import.py --tb=short` from `backend/` | Exit 0. 22 passed, 2 skipped, before further encryption cases were added. The new provider test file preceded implementation; no pre-implementation red run was completed. |
| `python -m alembic upgrade head` from `backend/`, disposable native PostgreSQL 18 | Exit 0. All existing migrations through `0016_gmail_history` applied. No new migration is required. |
| `python -m scripts.migrate_aws_kms` on that migrated disposable DB | Exit 0. Zero legacy, Google and unknown ciphertext fields. This checks the audit command on an empty fixture, not the configured deployment. |
| `TEST_POSTGRES=1 python -m pytest -q --tb=short` from `backend/` | Exit 0. **202 passed, 1 skipped** in 227.57s. Checked PostgreSQL-backed auth, Gmail lifecycle, ingestion and synchronization with mocks. Live KMS test was skipped. This run started before four final additional decrypt-error and integrity cases. |
| `python -m pytest -q --tb=short` from `backend/`, SQLite fixtures | Exit 0. Initially 177 passed, 26 skipped. Final rerun after the four additional cases reported **181 passed, 26 skipped**. Database-specific tests and live KMS test were skipped in this run. |
| `ruff check` on changed Python code and `ruff check --select E9,F63,F7,F82 backend` | Exit 0, including the final rerun. |
| `python -m pip_audit --strict --disable-pip --no-deps -r backend/requirements.lock` and the same audit against `backend/requirements-aws-migration.lock` | Both exited 0, no known vulnerabilities reported. |

Live Google Cloud KMS, a real AWS re-encryption, a real deployment inventory, and hosted CI remain unverified. The optional live test is gated by `TEST_GCP_KMS_KEY_NAME` and uses synthetic plaintext. No real credentials were migrated or exposed.
