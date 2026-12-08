# Artifacts

| Artifact | What it demonstrates |
| --- | --- |
| [Mocked OAuth and KMS tests](../../../backend/tests/test_email_connections.py) | Google consent exchange, invalid and replayed state, credential refresh and revocation, ownership and duplicates, AWS KMS request context |
| [Migration 0006](../../../backend/alembic/versions/0006_email_connections.py) | Connected account storage and short-lived OAuth state constraints |
| [API contract](../../../docs/API_CONTRACT.md) | Redirect, completion, status, disconnect, and deferred sync behavior |
| [Validation record](TEST_RESULTS.md) | Sanitized commands and results for the local verification |

The Codex chat contains the local test and migration outputs. Live provider captures and a deployment URL are unavailable.
