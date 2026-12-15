# Phase 07 test and build results

[Phase 07A original results](7a/TEST_RESULTS.md) retain the detailed first-pass work. Phase 07B ran locally on Windows at baseline `cd41599fac38983fcade65962ef5f06701cc59cb`, then against the uncommitted 07B worktree. The two pre-existing local changes were excluded from the proposal. Source: recorded tool results in Codex session `cce624fa-07ab-4b14-bce7-5784d5d17886`.

## Baseline before implementation

- `backend/`: `TEST_POSTGRES=1 python -m pytest -q tests/test_ingestion.py tests/test_email_connections.py tests/test_gmail_import.py tests/test_gmail_parsing.py tests/test_transactions.py tests/test_split_ledger.py --tb=short` — **55 passed**, exit 0.
- `android/`: cached Gradle 8.13, JDK 17 and SDK 36, `:app:testDebugUnitTest --rerun` — exit 0. The existing 22-test suite reran without using the edited wrapper URL.

## Phase 07B backend and migration

- `backend/`: `python -m pytest -q tests/test_reconciliation_rules.py --tb=short` initially failed to collect because the new reconciliation module did not exist. This was the expected test-first result.
- `backend/`: `TEST_POSTGRES=1 python -m pytest -q --tb=short` initially produced **167 passed, 1 failed**. A legacy ingestion test used the default local PostgreSQL schema, which lacked the new reconciliation columns. The test now applies all revisions in a disposable PostgreSQL schema, leaving the developer database schema unchanged.
- The same full PostgreSQL command reran with **169 passed**, exit 0, in 125.78 seconds, including the isolated Alembic upgrade through revision 0012. The later two-session revision to the workflow test briefly failed at login fixture registration because the address validator rejects `example.test`. Using `example.com` matches the other synthetic HTTP fixtures.
- Final `TEST_POSTGRES=1 python -m pytest -q tests/test_unified_reconciliation.py --tb=short` — **5 passed**, exit 0, in 14.10 seconds. Two independently authenticated sessions for the same synthetic account observed the same canonical posting and empty pending queue after confirmation; this ran through HTTP, not two installed clients.
- Targeted Ruff checks on the changed ingestion, transaction and OAuth modules, migration and tests passed. No new dependencies were introduced.

| Synthetic result | Observable test evidence |
| --- | --- |
| ₹250 Gmail-only and ₹800 SMS-only; malformed alerts and repeated deliveries | [Existing ingestion integration](../../backend/tests/test_gmail_import.py) and [shared parser fixtures](../../android/app/src/test/resources/ingestion_cases.json) |
| ₹1,200 pair, concurrent sources and confirmations, one ledger debit, versioned retries, two source references and the Phase 06 split | [Unified integration](../../backend/tests/test_unified_reconciliation.py) |
| Two separate ₹200 payments, different references, and unchanged refund/reversal provenance | [Unified integration](../../backend/tests/test_unified_reconciliation.py) and [rule table](../../backend/tests/test_reconciliation_rules.py) |
| Explicit linking or separate posting when a reference is missing, late Gmail attribution, and foreign batch/candidate denial | [Unified integration](../../backend/tests/test_unified_reconciliation.py) |

## Phase 07B Android

Run from `android/` using the cached Gradle 8.13 executable and JDK 17:

```text
gradle.bat --offline --no-daemon --no-watch-fs --max-workers=1 -Dorg.gradle.internal.instrumentation.agent=false -Pkotlin.compiler.execution.strategy=in-process --console=plain :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lintDebug
```

Exit **0**: debug, unsigned release and instrumentation APKs built; debug lint reported **0 errors, 14 warnings**. Both unit variants reran after the final combined-attribution assertion: **22 tests in each variant**, zero failures or skips. `adb devices -l` showed no attached device. Instrumentation and physical SMS behavior were not run.

## Phase 07B Angular

Run from `web/` with VS Code's bundled Node runtime: `tsc --noEmit -p tsconfig.app.json`, `tsc --noEmit -p tsconfig.spec.json`, `eslint 'src/**/*.ts'`, and `ng build --configuration production` all exited **0**. `playwright test --config playwright.live.config.ts --list` discovered four specs; it did not run them.

`ng test --watch=false --browsers=ChromeHeadless` successfully built the Jasmine bundle, then exited **1** because Chrome's GPU process could not start in the sandbox. The proposed escalated browser run was declined. No Jasmine assertions or Playwright browser flows were executed. The PostgreSQL HTTP tests are not a claim of browser/physical-device connectivity.

## Still unverified

Live Gmail, Google restricted-scope verification/security assessment, physical Android SMS permissions, device instrumentation, and a browser-to-device synchronization run. No screenshots, real financial input or deployment were used.
