# Phase 2A Core Authentication

Registration and login give each user a stable identity for protected personal finance records. Phase 2A hardened those entry points in the existing FastAPI backend. [Requirements](../../docs/REQUIREMENTS.md) · [Architecture](../../docs/ARCHITECTURE.md)

| Acceptance criterion | Outcome |
| --- | --- |
| User model and migration | Reused the UUID user table, timestamps, name, and account status from revision `0002`. Added revision `0004` for database-enforced case-insensitive email uniqueness. |
| Password storage and credential verification | New registrations use Argon2id. Successful login upgrades eligible existing bcrypt hashes. Password operations use bounded background workers. |
| JWT and protected routes | Login issues a short-lived HS256 access token from an environment-supplied key. The bearer dependency validates it and checks account status. |
| Schemas, errors, and documentation | Pydantic normalizes email and validates credentials. Duplicate registrations, invalid credentials, and malformed payloads use the existing error envelope. OpenAPI documents both operations and the JWT bearer scheme. |
| Local verification | See [test results](TEST_RESULTS.md) for migrations, API requests, and the backend suite. |
| Publication | Git review completed. Commit and push approval pending. |

The existing refresh token in the login response preserves client compatibility. Phase 2A did not add refresh, logout, profile, or provider features. Phase 2B remains unopened. Hosted CI and deployment remain pending. [API contract](../../docs/API_CONTRACT.md) · [Development log](../../DEVELOPMENT_LOG.md) · [Git status](GIT_HISTORY.md)
