# Phase 4A — Account Management

Phase 4A establishes owner-scoped financial accounts before ledger posting. See the [requirements](../../docs/REQUIREMENTS.md) and [implemented API contract](../../docs/API_CONTRACT.md#phase-4a-implemented-contract).

- Bank, Cash, Credit Card and Digital Wallet support create, list, detail, metadata edit, and non-destructive archive.
- PostgreSQL stores exact signed decimal positions. Opening balances initialize the account and do not generate income. Card debt is distinguished from available cash.
- Android adds Accounts sign-in, forms, archival, and scoped encrypted Room caching. Cached reads are available within a signed-in session, including after a network failure. Writes require the API; no offline write queue, transaction CRUD, or transfers were added.
- Backend: 103 suite tests passed and seven account cases passed separately on PostgreSQL. The new Alembic revision applied in an isolated PostgreSQL schema. Android: both builds and the instrumentation APK assembled, eleven JVM tests passed per variant and lint reported zero errors. No connected device was available for runtime testing.
- See [validation](TEST_RESULTS.md), [artifacts](ARTIFACTS.md), [Codex usage](CODEX_USAGE.md), [model decisions](MODEL_DECISIONS.md), and [Git review](GIT_HISTORY.md). No Phase 4B work, commit, push, or deployment.
