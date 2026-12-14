# Validation — Phase 4B

Source: Codex turn `01a27269-2d6a-7f52-8935-4c7e46bb48e8`. Checked the Phase 4B worktree based on `e9ef9bb50a9aa31cb89a1bc4edcda677fa523d5a`. The unrelated local wrapper edit was not used by the build.

## Backend

From `backend/` using the configured Python 3.12 virtual environment:

- `python -m pytest tests/test_transactions.py -x -q` before implementing the routes: exit 1 at test import; corrected the test module path. No red financial assertion ran on the scaffold.
- The first focused implementation run passed the ledger and transfer tests but failed exact pending-decision replay: SQLite loaded the same timestamp without its timezone suffix. Normalized outgoing timestamps to UTC; subsequent suites passed.
- Final `python -m pytest -q`: exit 0, 107 passed and 7 skipped using the default SQLite fixture.
- Final `TEST_POSTGRES=1 python -m pytest tests/test_transactions.py tests/test_accounts.py -q` (environment variable set separately on Windows): exit 0, 13 passed with isolated real PostgreSQL schemas. Coverage includes edits with stale revisions, same-key posting races and concurrent competing transfers.
- The standalone Alembic migration probe first failed on the PowerShell inline Python quotation and did not access the database. The stdin retry applied the Phase 01 candidate table and Phase 4A account table, seeded an observation, applied revision 0008 in a disposable PostgreSQL schema and observed the original facts unchanged with PENDING default state. Exit 0; no application schema was migrated.
- `ruff check app/modules/transactions app/modules/ingestion/repository.py tests/test_transactions.py alembic/versions/0008_transaction_ledger.py`: exit 0 after formatting.

## Android

From `android/` with JDK 17, SDK 36, and the cached Gradle 8.13 distribution pinned by the repository. The initial PowerShell invocation split an unquoted -D argument (exit 1; `phase4b-android-1.log`); retried with quoted arguments. Logs remain in the ignored `android/.gradle/phase3a-toolchain/` directory.

```powershell
& $gradle --offline --no-daemon --no-watch-fs --max-workers=1 '-Dorg.gradle.internal.instrumentation.agent=false' '-Pkotlin.compiler.execution.strategy=in-process' --console=plain assembleDebug assembleRelease assembleDebugAndroidTest testDebugUnitTest testReleaseUnitTest lintDebug
```

The retry exited 0 (`phase4b-android-2.log`): debug, unsigned release and instrumentation APKs assembled; 17 JVM tests passed in each variant, with zero failures, errors or skips. Debug lint reported zero errors and 24 non-blocking warnings. Room emitted schema v3. `adb devices -l` found no connected device; instrumentation execution, navigation, Keystore runtime and end-to-end Android/API behavior remain unverified on-device.
