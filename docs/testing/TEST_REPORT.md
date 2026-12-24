# Phase 10B test and build report

Baseline: Phase 10A commit `b3f4efe229cb04073f27860953cc25d2fe5097c5`. Final runs used the dirty Phase 10B diff. All identities, bank alerts and financial records were synthetic; Google provider operations were mocked. The existing finance database was not used. No dependencies changed, so Phase 10A dependency audits were not repeated.

## Backend — `backend/`

| Command | Result |
| --- | --- |
| `python -m alembic upgrade head`; `python -m alembic current` | Fresh PostgreSQL 18 cluster migrated from empty to `0016_gmail_history` (head), exit 0. No new migration. |
| `python -m pytest -q -rs --tb=short`, with `TEST_POSTGRES=1` | Baseline 247 passed; intermediate 248 passed; **final 249 passed, 1 skipped**, exit 0. Explicit live Cloud KMS test was the only skip. All Phase 10A regressions were included. |
| `python -m ruff check --select E9,F63,F7,F82 app tests` | Repository CI rule subset passed, exit 0. |
| `python -m tests.web_preview_server`, loopback; GET `/health/db` | API startup and PostgreSQL readiness verified; browser E2E operated against a disposable schema. |

The focused runs `python -m pytest -q tests/test_gmail_import.py -k large_gmail_outage --tb=short` and `python -m pytest -q tests/test_startup.py -k disposes_database --tb=short` each first failed with exit 1, for terminal batch state and missed engine disposal respectively. Both passed in the final full run. The backend suite also exercised OAuth failures, incremental history expiry and recovery, retry, duplicate delivery, PostgreSQL isolation/concurrency, split/refund/reversal, recurring payments, budgets, savings and analytics.

## Angular — `web/`

| Command | Final result |
| --- | --- |
| `npm run typecheck`; `npm run lint` | Both passed, exits 0. |
| `npm test` | **28 passed**, exit 0. Baseline: 27 passed. The added delayed-401 test first failed in the focused `npm test -- --include src/app/core/api/session.spec.ts` run (2 passed, 1 failed; exit 1). |
| `npm run build` | Production build passed, exit 0; output `web/dist/finance`. Production is the default build configuration. |
| `npm run test:e2e` | **5 passed**, exit 0, using the synthetic demo UI, including desktop/mobile screens. |
| `npm run test:e2e:live -- --reporter=line` | Baseline 6 passed. Intermediate: 6 passed, 1 failed on planning registration navigation exceeding its assertion timeout during concurrent local build/test work (exit 1; cause not established). Serial web rerun: **7 passed**, exit 0, without changing timeouts or assertions. |

The browser runs exercised form validation, guard redirect, session restore/logout, ledger create/edit/void, review, mocked Gmail import progress, split settlement, planning and recurring confirmation. The new replay test used keyboard activation for sign-in, transaction navigation, and the void confirmation. These checks do not constitute a full accessibility audit.

## Android — `android/`

Gradle 8.13 was invoked from the existing cache using JDK 17 and SDK 36; the unrelated wrapper edit was not used. The initial debug JVM/lint and app/instrumentation APK tasks passed. Focused `gradle --offline :app:testDebugUnitTest --tests com.financetracker.data.transactions.PostingCacheTest` runs reproduced both missing void suppression and stale acknowledgement reinsertion (exit 1 before each fix).

- `gradle --offline :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest`: **exit 0**, 37 JVM tests passed in each variant (0 failed, 0 skipped). Debug lint XML recorded 0 errors, 21 warnings and one hint. The instrumented tests were compiled and packaged but not executed.
- Debug APK: [app-debug.apk](../../android/app/build/outputs/apk/debug/app-debug.apk), 32,886,502 bytes. `apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk`: exit 0, APK Signature Scheme v2, one signer.
- Instrumentation APK: [app-debug-androidTest.apk](../../android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk), 2,383,590 bytes. Both paths are local generated files, not source artifacts.
- `adb devices` reported no attached device, and no emulator was present in the selected SDK. Installation, smoke tests, Room migration instrumented execution, accessibility on Android and Android/Angular device-to-device parity remain **not verified**.

## Cross-platform financial verification

| Scenario | Verified | Not verified |
| --- | --- | --- |
| Manual writes and network retry | Independent native bearer session submitted the same create mutation key twice to FastAPI; PostgreSQL-backed API returned the same ID. Angular showed one row and the exact resulting balance, then voided it and the independent API read returned the restored balance. Android JVM tests simulated dropped responses, retries with unchanged keys, expiry, conflicts and cancellation. | Actual Android/Angular device-to-device sync, Android process termination and reconnection, and WorkManager scheduling under OS constraints. |
| SMS/Gmail review and deduplication | Shared fixture parsing on JVM and backend, synthetic provider HTTP tests, review and correction, owner isolation, transactional reconciliation and browser review. | Live Gmail, App Links and physical SMS permissions/delivery. |
| Split, settlement, refund, reversal | PostgreSQL/API calculation and concurrency regressions reused from prior phases; Angular settlement displayed separately from personal spending. | The same user's calculation displayed on a real Android device at the same time. |
| Balances, budgets, goals and analytics | Browser/PostgreSQL-backed integration plus JVM wire/money checks. | Deployed environments and simultaneous end-to-end Android presentation parity. |

Hosted proxy/cookie behavior, production logs, live credentials and deployment, and the Phase 10A outstanding operational checks remain unverified. No environment-blocked check was treated as a passing result.
