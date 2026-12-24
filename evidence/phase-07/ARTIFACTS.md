# Artifacts — Phase 07

| Evidence | What it demonstrates |
| --- | --- |
| [07A artifacts](7a/ARTIFACTS.md) and [shared synthetic examples](../../android/app/src/test/resources/ingestion_cases.json) | Existing parser coverage and original local build outputs. |
| [Unified PostgreSQL workflow tests](../../backend/tests/test_unified_reconciliation.py) | Concurrent source imports and review decisions; a single debit with two origins; late provenance; ownership boundaries; explicit resolution and Phase 06 split allocation. |
| [Angular HTTP tests](../../web/src/app/core/api/gmail-api.spec.ts) and [mocked browser scenario](../../web/e2e-live/gmail.spec.ts) | Batch start/resume, grouped sources and versioned decisions in source. Test execution limitations are in [the validation record](TEST_RESULTS.md). |
| [Android review tests](../../android/app/src/test/java/com/financetracker/presentation/transactions/LedgerViewModelTest.kt) and [split handoff test](../../android/app/src/test/java/com/financetracker/presentation/splits/SplitsViewModelTest.kt) | JVM review, permission fallback and canonical payment selection. |
| Local `android/app/build/outputs/apk/`, `android/app/build/test-results/` and `web/dist/finance/` | Build and test outputs are local and not committed. See [results](TEST_RESULTS.md) for verified tasks. |

No screenshots, live provider mailbox, SMS device capture, or CI deployment was produced or verified in Phase 07B.
