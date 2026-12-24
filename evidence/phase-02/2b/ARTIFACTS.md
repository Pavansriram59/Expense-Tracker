# Artifacts

| Artifact | What it demonstrates |
| --- | --- |
| [Session security tests](../../../backend/tests/test_session_security.py) | Rotation, expiration, replay, concurrent refresh, logout isolation, authenticated profile updates, and rate limiting |
| [Session migration](../../../backend/alembic/versions/0005_auth_sessions.py) | Backfill of legacy token families, revocation-preserving downgrade, and shared authentication counters |
| [API contract](../../../docs/API_CONTRACT.md) | Client refresh and logout behavior, profile contract, session policy, and rate limits |
| [Local validation record](TEST_RESULTS.md) | Sanitized outcomes for runtime checks and migrations |

The Codex chat contains the local test and migration outputs. A published demo, hosted CI run, and deployment URL remain unavailable.
