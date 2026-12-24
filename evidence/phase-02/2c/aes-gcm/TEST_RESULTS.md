# Test results

The enhancement chat's tool outputs establish the results. All checks exercised the worktree based on `eebe26c4ca5045ec90b7e27d8746983a8bb9ee81` with synthetic OAuth and generated fixture keys.

| Command/context | Result |
| --- | --- |
| `python -m pytest -q tests/test_aes_gcm.py --tb=no` from `backend/` before implementing AES | Exit 1. 2 failed, 12 passed and 11 errors; provider selection was missing. Some negative cases passed because AES selection itself was unsupported. |
| `python -m pytest -q tests/test_aes_gcm.py tests/test_encryption.py tests/test_config.py --tb=short` from `backend/` | Exit 0. 45 passed, 1 skipped after implementation. Final focused rerun after two further OAuth validation cases: **47 passed, 1 skipped**. |
| `python -m alembic upgrade head` and `python -m scripts.migrate_aws_kms` from `backend/` using disposable native PostgreSQL 18 | Both exited 0. Existing migrations through `0016_gmail_history` applied. Empty test database audit reported zero legacy, Google, AES and unknown fields. |
| `TEST_POSTGRES=1 python -m pytest -q tests/test_aes_gcm.py tests/test_encryption.py tests/test_config.py tests/test_email_connections.py tests/test_gmail_import.py tests/test_auth.py tests/test_core_auth.py tests/test_session_security.py tests/test_users.py --tb=short` | Exit 0. **116 passed, 1 skipped** in 185.99s. Includes AES-backed Gmail lifecycle on real PostgreSQL. Live KMS test skipped. |
| `python -m pytest -q --tb=short` from `backend/` using default SQLite fixtures | Exit 0. **207 passed, 27 skipped** in 56.28s. The skipped cases include PostgreSQL-specific tests and live KMS. The final focused run covers the additional two OAuth-validation cases. |
| PowerShell random key generation, DPAPI in-memory protect/restore and `build_encryption_provider(get_settings())` | Exit 0. DPAPI round-trip verified and printed provider class `AESGCMProvider`. No key material was printed or stored on disk. |
| Configured-database read-only audit `python -m scripts.migrate_aws_kms`, then sanitized SQLAlchemy connection diagnosis | Exited 1. Configured loopback port 5433 refused connection. Actual credential inventory remains **Not verified**; no write was performed. |
| `uv pip compile` for runtime and dev Linux targets | Exit 0. Retained all existing pins, including `cryptography==51.0.1`. Dev lock header now explicitly specifies the Linux target. |
| `ruff check` for touched Python paths; `ruff check --select E9,F63,F7,F82 backend` | Both exited 0. |
| `python -m compileall -q backend/app backend/tests backend/scripts`; `git diff --check`; `git diff --cached --check` | All exited 0 during final review. Candidate untracked files, evidence links and credential-pattern checks passed. |
| `python -m pip_audit --strict --disable-pip --no-deps -r backend/requirements.lock` | Exit 0, no known vulnerabilities reported. |

Real Google credentials, live KMS and Cloud Run secret injection, existing database inventory, provider cutover and hosted CI remain unverified.
