# Artifacts — Phase 07A

| Artifact | What it demonstrates |
| --- | --- |
| [Shared synthetic alert cases](../../../android/app/src/test/resources/ingestion_cases.json) | Reusable bank, UPI, card, refund, reversal, malformed and non-transaction inputs for both runtimes. |
| [Mocked Gmail integration tests](../../../backend/tests/test_gmail_import.py) | Owner-scoped import, pagination, recovery, exact monetary observations and no ledger posting. |
| [Room revision 4 schema](../../../android/app/schemas/com.financetracker.data.local.FinanceDatabase/4.json) | Generated additive local queue schema and owner/delivery identity. |
| Local Gradle outputs under `android/app/build/outputs/apk/` | Debug, unsigned release and debug instrumentation APKs were built. They are local outputs, not committed or claimed as install/device verification. |
| Local XML under `android/app/build/test-results/` and debug lint under `android/app/build/reports/` | Test counts and lint results reported in [validation](TEST_RESULTS.md). |

No screenshots, live Gmail demo, device recordings or CI runs were produced or verified in this phase.
