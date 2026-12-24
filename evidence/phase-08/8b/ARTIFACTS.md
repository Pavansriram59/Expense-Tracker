# Phase 08B artifacts

| Artifact | What it demonstrates |
| --- | --- |
| [Recurring PostgreSQL tests](../../../backend/tests/test_recurring.py) | Real owner locking, replay, leap/month-end dates, synthetic SMS/Gmail/manual reconciliation and Phase 08A ledger effects. |
| [Angular browser scenario](../../../web/e2e-live/recurring.spec.ts) and [adapter tests](../../../web/src/app/core/api/recurring-api.spec.ts) | Reproducible expected/actual browser workflow and wire contract. See test results to distinguish discovery from interactive validation. |
| [Android JVM contract tests](../../../android/app/src/test/java/com/financetracker/presentation/planning/RecurringContractTest.kt) | Exact server-derived reminder state through cache serialization and link-only payment request encoding. |
| [Local debug APK](../../../android/app/build/outputs/apk/debug/app-debug.apk) | Built and signature-verified locally. It is ignored by Git and is not claimed to have run on a device. |

No production inputs, screenshots, real-provider tokens or live delivery were used as evidence.
