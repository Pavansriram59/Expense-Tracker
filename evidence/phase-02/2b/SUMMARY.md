# Phase 2B Token Lifecycle, Authorization and User Profiles

The personal finance tracker needs durable sign-in across Android and Angular, with independent sessions and account-scoped financial access. Phase 2B adds signed refresh JWTs over the existing JSON API and ties newly issued access tokens to database session state. [API contract](../../../docs/API_CONTRACT.md) · [Architecture](../../../docs/ARCHITECTURE.md)

| Acceptance criterion | Outcome |
| --- | --- |
| Refresh security | Uses a purpose-specific signing key, audience, token type, and stored SHA-256 digest. Rotation preserves the session deadline. |
| Concurrency and replay | PostgreSQL serializes refresh and logout on the session row. A duplicate concurrent request can issue at most one replacement. Replay invalidates the affected session's access and refresh tokens. |
| Independent sessions | Each login opens its own session. Logout checks session ownership and leaves other sessions usable. |
| Profiles and abuse controls | GET and PATCH use the authenticated account. PATCH rejects account fields, invalid values, and explicit nulls. Authentication routes enforce shared per-address limits. |
| Legacy migration | Revision `0005` preserves an unambiguous opaque session at its prior deadline. Ambiguous families are revoked. Pre-upgrade access JWTs without a session claim retain their original short lifetime. |
| Verification and publication | 89 backend tests passed on PostgreSQL 18.6. The migration and seeded legacy exchange passed through upgrade, downgrade, and re-upgrade. Commit and push approval are pending. |

Docker Compose on PostgreSQL 16, hosted CI, and deployment remain unverified. [Test results](TEST_RESULTS.md) · [Git review](GIT_HISTORY.md)
