# Artifacts — Phase 09A

| Artifact | What it demonstrates |
| --- | --- |
| Local debug, unsigned release and instrumentation APKs | Android build outputs under `android/app/build/outputs/apk/`. The final debug APK signature was verified (v2). SHA-256: `3B6A1FE337F56AE30D23A2DD9A560559C03F9FA81C4C15B419129D74D58C7FBD`. The instrumentation binary contains synthetic Room restart/ordering coverage and the existing navigation checks. Compiling these APKs does not demonstrate on-device execution. |
| Local JVM test XML and lint report | `android/app/build/test-results/` and `android/app/build/reports/lint-results-debug.html`; counts and build results are recorded in [TEST_RESULTS.md](TEST_RESULTS.md). |
| [Exported Room schema v5](../../android/app/schemas/com.financetracker.data.local.FinanceDatabase/5.json) | Additive, inspectable mutation and acknowledgement storage layout; existing account, transaction page and SMS cache tables remain. |
| [Backend regression tests](../../backend/tests/test_transaction_sync.py) | Repeated and concurrent submissions, stale edits, authentication recovery and split-accounting assertions against synthetic PostgreSQL fixtures. |

No screenshots, recorded demo, connected-device run or CI run were observed. There is no new APK or generated build output committed to Git.
