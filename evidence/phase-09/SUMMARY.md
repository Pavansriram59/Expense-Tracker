# Phase 09A — Android Offline Synchronization

**Status:** Implemented and verified locally with PostgreSQL, Android JVM tests, APK builds and a desktop SQLite migration comparison. Android device acceptance is open.

A lost response or offline restart should not require users to reconstruct a transaction, risk posting it twice, or overwrite a newer edit. Phase 09A reuses the canonical FastAPI ledger and the existing Android transaction editor rather than introducing a second ledger or duplicating an ingestion engine.

| Acceptance area | Implementation and verification |
| --- | --- |
| Persist offline creates, transfers and edits | Encrypted, owner-scoped Room outbox, ordered by insertion; saves and the cached editor do not wait on the network. ViewModel behavior is JVM-tested. The additive Room SQL was checked against the exported schema; the device reopen test was built but not run. |
| Restore connectivity, retry and resume | Connected WorkManager jobs, exponential retry and a periodic recovery job. JVM simulations exercise network unavailable/restored, lost and cancelled delivery, and rejected authentication. OS scheduling and genuine process-death recovery remain unverified on device. |
| Prevent duplicates and stale overwrites | PostgreSQL API tests exercise edit and create replay, competing edits, auth recovery, exact revision acknowledgements and final balances. Android retains terminal failures, exposes manual retry, and uses a reviewed snapshot for conflict resolution. |
| Preserve split accounting | A PostgreSQL test verifies that replayed metadata and rejected edits to locked split terms preserve personal attribution, settlement, receivables and cash totals. |
| Status and lifecycle | Pending, Synchronizing, Synchronized, Failed and Conflict appear in the existing transaction/synchronization UI. Planning, code generation, test-first reproduction, review and closeout are recorded. No Phase 09B, Phase 10, deployment or CI work. |

See the [architecture](../../docs/ARCHITECTURE.md#51-phase-09a-durable-android-transaction-writes), [API contract](../../docs/API_CONTRACT.md#android-offline-delivery-phase-09a), and [validation record](TEST_RESULTS.md). Remaining check: run the instrumentation APK and a synthetic airplane-mode/reconnect scenario on an Android device.
