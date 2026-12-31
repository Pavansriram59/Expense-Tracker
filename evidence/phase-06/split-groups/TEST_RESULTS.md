# Test Results — Phase 13 (Split Groups)

All checks below ran against the uncommitted working tree on top of `bb970c11a0f22c8602d60de0e2400a5e08c0152d`.

## Chronological Validation Log

1. **Backend TDD red step**
   - Command: `.\backend\.venv\Scripts\pytest.exe backend/tests/test_split_groups.py -q`
   - Outcome: **Exit 1 (expected failure)** — `ModuleNotFoundError: No module named 'app.modules.split_expenses.groups'`.
2. **Backend unit tests + lint (after implementation)**
   - Command: `.\backend\.venv\Scripts\pytest.exe backend/tests/test_split_groups.py backend/tests/test_split_allocation.py backend/tests/test_split_ledger.py -v`
   - Outcome: **Exit 0 — `8 passed, 6 skipped in 0.26s`** (PostgreSQL integration tests skipped because `TEST_POSTGRES != 1`).
   - Command: `.\backend\.venv\Scripts\ruff.exe check backend/app/modules/split_expenses backend/app/api/v1/router.py backend/alembic/versions/0018_split_groups.py backend/tests/test_split_groups.py`
   - Outcome: **Exit 0 — `All checks passed!`**
3. **Web static checks + production build**
   - Command: `Set-Location "web"; npm run typecheck; npm run lint; npm run build`
   - Outcome: **Exit 0** — `tsc` (app + spec), `eslint`, and `ng build` succeeded (`Initial total 715.15 kB`, lazy `splits` chunk `35.55 kB`).
4. **Web unit test (`split-api.spec.ts`)**
   - First attempt (sandboxed): `Cannot start ChromeHeadless` (exit 1).
   - Rerun (outside sandbox): `Set-Location "web"; npx ng test --watch=false --browsers=ChromeHeadless --include="src/app/core/api/split-api.spec.ts"`
   - Outcome: **Exit 0 — `TOTAL: 3 SUCCESS`** (`Chrome Headless 159.0.0.0`).
5. **Android unit test (`SplitsViewModelTest`)**
   - First attempt (sandboxed): Gradle wrapper lock access denied outside sandbox (exit 1).
   - Second attempt (outside sandbox, incremental Kotlin): failed on unresolved references at `SplitsScreen.kt` import lines (stale incremental Kotlin cache).
   - Rerun (outside sandbox with `"-Pkotlin.incremental=false"`): `Set-Location "android"; .\gradlew.bat :app:testDebugUnitTest --tests "com.financetracker.presentation.splits.SplitsViewModelTest" --offline "-Pkotlin.incremental=false"`
   - Outcome: **Exit 0 — `BUILD SUCCESSFUL in 1m 10s`** (`31 actionable tasks: 10 executed, 21 up-to-date`).
6. **Android Option 3 redesign verification (`com.financetracker.presentation.splits.*`)**
   - First attempt (outside sandbox): **Exit 1** — `Unresolved reference 'MoreHoriz'` in `SplitsBentoComponents.kt` (`MoreHoriz` is not in `material-icons-core`).
   - Fix: Added `MoreHorizontalIcon` in `FinanceIcons.kt` and replaced the import/usage.
   - Rerun: `Set-Location "android"; .\gradlew.bat :app:testDebugUnitTest --tests "com.financetracker.presentation.splits.*" --offline "-Pkotlin.incremental=false"`
   - Outcome: **Exit 0 — `BUILD SUCCESSFUL in 59s`** (`31 actionable tasks: 10 executed, 21 up-to-date`). Includes `SplitsViewModelTest` and `SplitDisplayHelpersTest`.
7. **Friend Details + Group Chat → Group Details flow & guarded Delete endpoints**
   - Backend: `pytest backend/tests/test_split_groups.py backend/tests/test_split_allocation.py backend/tests/test_split_ledger.py -v` → **Exit 0 — `8 passed, 7 skipped in 0.22s`**; `ruff check` → **Exit 0 — `All checks passed!`**.
   - Web: `npm run typecheck; npm run lint; npm run build` → **Exit 0** (`splits` lazy chunk `36.56 kB`); `npx ng test --watch=false --browsers=ChromeHeadless --include="src/app/core/api/split-api.spec.ts"` → **Exit 0 — `TOTAL: 4 SUCCESS`**.
   - Android: `.\gradlew.bat :app:testDebugUnitTest --tests "com.financetracker.presentation.splits.*" --offline "-Pkotlin.incremental=false"` → **Exit 0 — `BUILD SUCCESSFUL in 47s`** (`31 actionable tasks: 16 executed, 15 up-to-date`).
8. **Combined Friends Rail + Polished Friends Sheet**
   - Android: `.\gradlew.bat :app:testDebugUnitTest --tests "com.financetracker.presentation.splits.*" --offline "-Pkotlin.incremental=false"` → **Exit 0 — `BUILD SUCCESSFUL in 32s`** (`31 actionable tasks: 13 executed, 18 up-to-date`). Includes `shouldShowAllFriendsButton` unit tests.

## Not Run / Pending

- PostgreSQL integration tests (`TEST_POSTGRES=1 pytest backend/tests/test_split_groups.py backend/tests/test_split_ledger.py`) — **Not verified** (PostgreSQL test DB not started in this session).
- Alembic migration upgrade/downgrade rehearsal on PostgreSQL — **Not verified**.
- Playwright E2E and physical Android device UI walkthrough — **Not verified**.
