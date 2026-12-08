# Artifacts

| Artifact | What it demonstrates |
| --- | --- |
| [Core auth tests](../../backend/tests/test_core_auth.py) | Argon2id and legacy bcrypt compatibility, valid and invalid credentials, JWT claims and signatures, bearer protection, and duplicate registration on PostgreSQL |
| [Alembic revision 0004](../../backend/alembic/versions/0004_users_email_lower.py) | Reversible enforcement of case-insensitive email uniqueness |
| [API contract](../../docs/API_CONTRACT.md) | Registration and login payloads, standard errors, and the deployment signing-key requirement |
| [Validation transcript summary](TEST_RESULTS.md) | Sanitized commands, local results, and remaining validation gaps |

The Phase 2A chat contains the command outputs. A screenshot, recorded demo, hosted CI run, and deployment URL are unavailable for this phase.
