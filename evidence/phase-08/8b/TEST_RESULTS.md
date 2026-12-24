# Phase 08B validation

Source: Phase 08B workspace session `463d9616-24e5-4a97-8b70-3b8a6d6e717f`, uncommitted implementation over `065e34666540e879f1489484aa9033711cb6398f`. Fixtures and browser input were synthetic.

## Backend

- In `backend/`, test-first `python -m pytest -q tests/test_recurring.py` failed to collect with the expected missing recurrence module. After implementing the core, `TEST_POSTGRES=1 python -m pytest -q tests/test_recurring.py tests/test_unified_reconciliation.py tests/test_finance_planning.py --tb=short` passed **16** tests.
- `TEST_POSTGRES=1 python -m pytest -q --tb=short` passed **184** tests in 157.73s, including Phase 08A and the migration/ingestion regressions. After adding the ambiguous-choice regression, the focused recurring suite passed **12** tests in 16.03s. The final implementation removed an unnecessary seven-day payment cutoff, and the full PostgreSQL suite passed **185** tests in 153.63s; `python -m compileall -q app alembic` and targeted Ruff also passed.
- The recurrence suite exercised concurrent sync/confirmation, failed attempt and safe retry, yearly leap/month-end anchors, preference/dismissal and state transitions, exact financial totals, and one posting for synthetic manual, SMS and Gmail paths. Ambiguous schedules required explicit selection.

## Angular

- In `web/`, `ng build --configuration production` and `eslint 'src/**/*.ts'` exited 0. `ng test --watch=true --karma-config <local config>` with browser auto-launch disabled reported **26 successful tests** after connecting the integrated Electron browser.
- `playwright test --config playwright.live.config.ts recurring.spec.ts --list` discovered one registered scenario; the standalone Playwright CLI scenario was not executed. In the integrated browser against the Angular dev server and `python -m tests.web_preview_server` (a disposable PostgreSQL schema), created a real schedule and saw a due reminder, created a budget with zero actual spending, staged and confirmed a synthetic SMS through Pending review, verified 30% budget usage, observed PAID on the same occurrence and a single ledger transaction, recorded a savings contribution and checked the category/goal analytics, and explicitly confirmed a separate actual recurring payment in the UI. Live Gmail was not used in the browser; mocked Gmail is covered by PostgreSQL tests.

## Android

- In `android/`, cached Gradle 8.13 with JDK 17 and SDK 36: `gradle.bat --offline --no-daemon --no-watch-fs --max-workers=1 -Dorg.gradle.internal.instrumentation.agent=false -Pkotlin.compiler.execution.strategy=in-process --console=plain :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`. Gradle reported **BUILD SUCCESSFUL**; XML results show **27 tests**, zero failures, including both new contract tests. Lint reported zero errors, 16 warnings and one hint.
- The initial signature check guessed Build Tools 36.0.0, which was absent. The installed `35.0.0/apksigner.bat verify --verbose app/build/outputs/apk/debug/app-debug.apk` reported **Verifies** (v2, one signer). SHA-256: `C16DD2D6B77A49DFB75CF081A7937806C8333552615474FAF3E5733BBFF0E3F0`.
- `adb devices -l` returned an empty device list. Android end-to-end and actual OS notification delivery remain **not run**, not passed. Foreground notification implementation does not imply push or background timing.
