# Phase 01 on develop

The backend on develop already contained the FastAPI modular monolith, PostgreSQL settings, Alembic revisions, health routes, and pytest. This follow-up adds backend CI, pinned dependencies, Compose credential handling, Docker context exclusions, and a bounded readiness probe with sanitized errors. The existing application modules and migrations are retained.

[Verification](TEST_RESULTS.md) · [Git history](GIT_HISTORY.md)

## Unified ingestion extension

On develop at `266b30f`, the backend gained an authenticated manual staging API, typed source and ledger contracts, SQLAlchemy candidate persistence, scoped retry handling, batch provenance and a reversible Alembic migration. Synthetic Android SMS and Gmail observations use the same contract. Ledger posting and inbox integration remain future work. [Tests](TEST_RESULTS.md)
