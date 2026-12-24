# Phase 08A test and build results

Source: Codex session `463d9616-24e5-4a97-8b70-3b8a6d6e717f`. Commands ran on the uncommitted Phase 08A worktree over `a32eecbe970bff7f1dfa55db01796d7edd23c98a`. Test data and provider responses were synthetic.

## Backend — `backend/`

- `TEST_POSTGRES=1 python -m pytest -q tests/test_finance_planning.py --tb=short` initially produced **3 failed** (expected `404` for the not-yet-implemented budget and goal routes). After implementation it produced **3 passed**, exit 0.
- `TEST_POSTGRES=1 python -m pytest -q --tb=short` produced **172 passed** after implementation, then **173 passed** in 138.55 seconds after adding the exact-threshold and multi-currency regression. The full suite includes the migration through 0013 in an isolated PostgreSQL schema and existing ingestion, review, ledger and settlement flows. The new report test confirms a matched Gmail/SMS payment and a Gmail-only payment without double counting or including pending, rejected or voided records.
- `python -m compileall -q app alembic` and targeted Ruff checks for the planning/analytics modules, shared ledger projection, migration and test file exited **0**. The first sandboxed Python invocation could not spawn the existing interpreter; the observed runs used tool-approved execution.

## Angular — `web/`

- `tsc --noEmit -p tsconfig.app.json`, `tsc --noEmit -p tsconfig.spec.json`, `eslint 'src/**/*.ts'` and `ng build --configuration production` passed. The production build was rerun after the final date-filter fix.
- `ng test --watch=false --browsers=ChromeHeadless` generated the Jasmine bundle but sandboxed Chrome could not start its GPU process; no assertions ran on that first attempt. A loopback Karma run with browser auto-launch disabled, connected to the integrated Electron browser, reported **24 of 24 passed**, including all three new adapter tests.
- Playwright discovery (`playwright test --config playwright.live.config.ts planning.spec.ts --list`) found **one** test. The standalone Playwright browser run outside the shell sandbox was declined. The same workflow was exercised through the integrated browser using local Angular and the repository's isolated FastAPI/PostgreSQL preview server: posted a synthetic manual expense, created/edited/deleted a budget and saw the threshold and overage, created a goal and checked contribution history, verified completion after editing the target, deleted the goal, and verified date-range totals, category spending, budget comparisons, goal snapshot and chart rendering.
- The first interactive report check found that a default response could overwrite dates typed while it was loading. Date input state was separated from server response state and the interaction passed on rerun.

## Android — `android/`

- Initial Gradle validation caught a session-expiry callback signature mismatch; the callback was corrected to pass the exact expired session. A rerun compiled the debug Kotlin and Java sources, then hit missing pinned AndroidX artifacts in the default offline cache.
- Final Gradle 8.13 run with JDK 17 and SDK 36, allowing resolution of the existing pinned AndroidX jars:

  ```text
  gradle.bat --no-daemon --no-watch-fs --max-workers=1 -Dorg.gradle.internal.instrumentation.agent=false -Pkotlin.compiler.execution.strategy=in-process --console=plain :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lintDebug
  ```

  **Exit 0** in 7m 27s. Debug and release XML reports each had **25 tests passed**, zero failures, errors or skips, and included the new planning suite. Debug APK, unsigned release APK and instrumentation APK were built. Android lint reported **0 errors, 25 warnings** (dependency/tool version and existing app configuration guidance).

## Not run

- Android device/emulator instrumentation: `adb devices -l` returned no connected device. No live Google mailbox, physical SMS capture, deployment, signed Android distribution, or CI run is claimed.
