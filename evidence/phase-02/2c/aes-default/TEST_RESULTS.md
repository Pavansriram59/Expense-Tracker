# Test results

The Phase 2C default update chat contains the command results. Checks exercised the worktree based on `2959881f4b84ab2b8ac8ed1515f10095777fea59`. OAuth operations used mocks and generated synthetic keys.

| Command/context | Observed result |
| --- | --- |
| `python -m pytest -q tests/test_aes_gcm.py -k 'test_default_provider_is_aes_gcm or test_disabled_gmail_does_not_generate_keys_or_fall_back or test_default_missing_keyring_prevents_backend_startup' --tb=no` from `backend/`, before default change | Exit 1. 3 failed, 27 deselected, as expected against the old implicit KMS selection. |
| `python -m pytest -q --tb=short` from `backend/` using isolated SQLite fixtures | Exit 0. **211 passed, 27 skipped** in 50.55s. The skipped cases include PostgreSQL-specific tests and live KMS. |
| `python -m alembic upgrade head` and read-only `python -m scripts.migrate_aws_kms` from `backend/` against disposable PostgreSQL 18 | Exit 0. Existing migrations through `0016_gmail_history` applied; its empty fixture counted zero legacy, Google, AES or unknown ciphertext. |
| `TEST_POSTGRES=1 python -m pytest -q tests/test_aes_gcm.py tests/test_encryption.py tests/test_config.py tests/test_email_connections.py tests/test_gmail_import.py tests/test_auth.py tests/test_core_auth.py tests/test_session_security.py tests/test_users.py --tb=short` from `backend/` | Exit 0. **120 passed, 1 skipped** in 164.44s. The Gmail AES lifecycle used the implicit provider on real PostgreSQL. The live KMS test was skipped. |
| Read-only `python -m scripts.migrate_aws_kms` from `backend/` using configured database, followed by sanitized connection diagnosis | Both exited 1. The configured loopback port 5433 returned `ConnectionRefusedError`. Existing ciphertext inventory remains **Not verified**. No changes to the configured database or its data were attempted. |
| `ruff check` on changed Python paths, `ruff check --select E9,F63,F7,F82 backend`, `python -m compileall -q backend/app backend/tests` | All exited 0. |
| `git diff --check` and `git diff --cached --check` during final review | Both exited 0; candidate untracked files, credential-pattern and evidence-link checks passed. |

The existing `cryptography==51.0.1` lock and direct requirement constraint remain intact; the dependency comment was updated without package changes. Live GCP, Gmail and Cloud Run deployment, production credential migration and hosted CI remain unverified.
