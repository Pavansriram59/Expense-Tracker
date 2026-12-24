# Test results

The Phase 2B tool transcript is the source. The tested tree included the uncommitted Phase 2A baseline on `76633706324cde8992199979e31783ec2a594f5c`. PostgreSQL and API fixtures used synthetic identities and credentials.

| Order | Command and context | Result |
| --- | --- | --- |
| 1 | `python -m pytest -q tests/test_session_security.py --tb=no` from `backend/` before implementation | Exit 1. Seven failed, four passed, and one PostgreSQL-only race was skipped. Failures covered replay and logout, JWT refresh, profile validation, cross-user authorization, and rate limiting. |
| 2 | `python -m pytest -q --tb=short` from `backend/` using SQLite test fixtures | Exit 0. 85 passed and four PostgreSQL-only tests were skipped. |
| 3 | `python -m alembic upgrade 0004_users_email_lower`, `upgrade head`, `downgrade 0004_users_email_lower`, `upgrade head`, and `current`, invoked from an inline `python -` script in `backend/` | Exit 0 on native PostgreSQL 18.6. Seeded one valid opaque family and one ambiguous family before upgrading. The latter was revoked. Downgrade kept family revocations in legacy token rows. The final head was `0005_auth_sessions`. |
| 4 | Inline HTTPX ASGI smoke against the PostgreSQL database at revision `0005` | Passed. A valid legacy refresh token exchanged for JWTs and retained its prior deadline. An ambiguous legacy refresh was rejected. Replaying the consumed legacy credential revoked access by the replacement JWT. |
| 5 | `TEST_POSTGRES=1 python -m pytest -q --tb=short` from `backend/` | Exit 0. **89 passed**, including concurrent refresh, current-device logout, replay, ownership checks, and rate limiting. |
| 6 | `ruff check` on Phase 2B Python paths, `ruff check --select E9,F63,F7,F82 backend`, and Git whitespace checks from the repository root | Exit 0. |

PostgreSQL 16 via Docker Compose, hosted CI, and deployment remain pending. Local validation used native PostgreSQL 18.6.
