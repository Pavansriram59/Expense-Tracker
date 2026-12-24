# Phase 5B — Angular and FastAPI API Integration

Implemented and verified locally against PostgreSQL. Angular uses the real API by default and preserves the Phase 5A demo as a separate configuration.

- Browser registration, sign-in, sign-out, profile, protected routes, refresh and reload restoration. The refresh credential is an HttpOnly cookie; the access token remains in memory.
- Live account listing, details, creation, metadata edits and archival; paginated ledger with search, filters, details, edits, voids, two-legged transfers and explicit pending review.
- Default and private custom category choices, and server-computed balances, historical trends and spending breakdowns. Pending imports do not affect posted totals.
- Explicitly not connected: password reset, Gmail/provider access, budgets and split settlements. Category renames do not rewrite historical ledger labels.

See [validation](TEST_RESULTS.md), [browser evidence](ARTIFACTS.md), and the [API contract](../../../docs/API_CONTRACT.md#11-phase-5b-angular-integration).
