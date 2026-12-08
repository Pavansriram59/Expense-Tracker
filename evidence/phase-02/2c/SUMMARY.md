# Phase 2C Gmail OAuth and Connected Account Management

Users can authorize a Gmail account for the future bank-alert importer while keeping their existing application login. Connection management is independent of the ledger and exposes neither the Google account identifier nor provider credentials to clients. [API contract](../../../docs/API_CONTRACT.md) · [Architecture and configuration](../../../docs/ARCHITECTURE.md#92-google-authorization-and-release-gates)

| Acceptance criterion | Outcome |
| --- | --- |
| Official Google OAuth and PKCE | A backend OAuth client uses S256, hashed single-use state, fixed return URLs, and completion bound to the initiating app session. |
| Secure storage and refresh | PostgreSQL stores AWS KMS ciphertext. Expired access can be refreshed and rejected grants require reauthorization. |
| Ownership and revocation | Subject uniqueness prevents duplicate cross-account linking. Disconnect disables local access before attempting remote revocation and retains an encrypted retry credential only when needed. |
| Provider boundary and sync | A provider protocol separates authorization from the connection store. Manual sync returns HTTP 501 for a usable connection. Gmail ingestion is scheduled for Phase 7. |
| Verification | 101 backend tests passed on native PostgreSQL 18.6. Revision `0006_email_connections` passed upgrade, downgrade, and re-upgrade. |
| Publication and release | Git approval pending. Live Google OAuth, live AWS KMS, and public Gmail approval remain unverified. The integration defaults to disabled. |

Deploying with live access requires an authorized Google project, a workload role scoped to the KMS key, configured HTTPS return routes, and completion of the applicable Google verification and assessment gates. [Validation](TEST_RESULTS.md) · [Git review](GIT_HISTORY.md)
