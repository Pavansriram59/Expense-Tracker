# Phase 4B — Transaction Management and Source Attribution

The tracker now has one balance-bearing ledger for manual income, expenses and transfers, and a separate review queue for normalized observations. See the [implemented contract](../../../docs/API_CONTRACT.md#phase-4b-implemented-contract) and [database schema](../../../docs/DATABASE_SCHEMA.md).

- Ledger writes use exact decimals, owner-scoped request keys, ordered account locks, version checks, and append-only revisions. Edits apply a net delta, voids reverse exactly once, and transfers never create income/expense entries.
- Manual, SMS and Gmail attribution preserves original facts and amounts. Pending, rejected and duplicate observations do not post; only explicit confirmation creates a new entry. Explicit matching can link multiple source observations to one entry.
- Android provides paged list/search/filtering, forms, detail/edit/void, transfers, and pending review with source badges. Retrofit writes are server-first; encrypted Room pages support cached reads within the shared signed-in session. No Gmail or SMS access, provider calls, offline write queue, or split calculations were added.
- Backend: 107 tests passed, with 7 skipped, and 13 ledger/account tests passed separately against PostgreSQL. The migration preserved a legacy observation in a disposable PostgreSQL schema. Android: debug, release and instrumentation APKs built; 17 JVM tests passed per variant and lint reported zero errors. Device smoke testing remains outstanding.

See [validation](TEST_RESULTS.md), [Codex usage](CODEX_USAGE.md), [model decisions](MODEL_DECISIONS.md), [artifacts](ARTIFACTS.md) and [Git status](GIT_HISTORY.md). No Phase 5 work started.
