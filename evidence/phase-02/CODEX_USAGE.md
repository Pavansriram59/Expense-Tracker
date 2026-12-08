# Codex usage

The Phase 2A Codex chat and its tool outputs are the attribution source for these activities.

| Stage | Codex action and outcome |
| --- | --- |
| Planning | Read the repository conventions, API and database contracts, and pre-existing authentication code. Updated the contract before editing the backend and retained the existing client-facing login response. [API contract](../../docs/API_CONTRACT.md) |
| Test-driven development | Added failing tests against the baseline for Argon2id, duplicate registration, token handling, sanitized errors, and OpenAPI. Implemented the behavior and reran the tests. [Tests](../../backend/tests/test_core_auth.py) · [Test results](TEST_RESULTS.md) |
| Implementation | Added a database uniqueness guarantee and moved costly password operations to bounded AnyIO workers. Kept legacy bcrypt verification so existing account holders can still sign in. [Security utilities](../../backend/app/core/security.py) · [Migration](../../backend/alembic/versions/0004_users_email_lower.py) |
| Debugging | Ran migrations on a disposable native PostgreSQL instance. Diagnosed and fixed closed-loop connections left by the new concurrency test. [Test results](TEST_RESULTS.md) |
| Review and evidence | Used `codex-evidence-collector` to record attributable results and `git-commit-push` to review scope, candidate files, and the destination before requesting approval. [Evidence index](../README.md) · [Git history](GIT_HISTORY.md) |

Official references checked during implementation. [Argon2 password hashing](https://argon2-cffi.readthedocs.io/en/25.1.0/howto.html) · [PyJWT API](https://pyjwt.readthedocs.io/en/stable/api.html)
