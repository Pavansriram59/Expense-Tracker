# Validation — Phase 4A

Source: Codex turn `01a27027-48bf-7a73-9b42-48fbd200320a`. Checks ran with the uncommitted Phase 4A changes on top of `471ab2951617aed3a3ad91c284d4ed0928a26dc9`.

## Backend

From `backend/` using the configured Python 3.12 virtual environment:

- `python -m pytest tests/test_accounts.py -x -q` before implementation: exit 1 because the sandbox denied the virtual environment's Python child process. No functional baseline assertion ran.
- `python -m pytest -q` outside the sandbox: exit 0, 103 passed, 5 skipped. Shared default fixture used SQLite.
- `TEST_POSTGRES=1 python -m pytest tests/test_accounts.py -q` (PowerShell environment variable set separately): exit 0, seven passed with real local PostgreSQL and temporary fixture schemas.
- `python -m alembic upgrade 0006_email_connections:head --sql`: exit 0; rendered the new PostgreSQL table, constraints, owner index and revision update. This did not apply DDL to a persistent database.
- A separate Python probe used Alembic `Operations.context` to apply the new revision in an isolated local PostgreSQL schema, inspect balance and archive columns, and drop that temporary schema. Exit 0; the application schema was not migrated.
- `ruff check app/modules/accounts tests/test_accounts.py alembic/versions/0007_financial_accounts.py`: exit 0.

## Android

From `android/` with JDK 17, SDK 36 and Gradle 8.13. The initial debug build, test package assembly, JVM checks and lint passed (local log: `phase4a-build.log`). It preceded compilation of the expanded Android account tests. The first full run with the new test dependency hit the known Windows cache transform rename issue (local log: `phase4a-final.log`).

After Gradle released the cache, the failed transforms' completed entries were finalized and the following command was retried:

```powershell
./gradlew.bat --offline --no-daemon --no-watch-fs --max-workers=1 -Dorg.gradle.internal.instrumentation.agent=false --console=plain -Pkotlin.compiler.execution.strategy=in-process assembleDebug assembleRelease assembleDebugAndroidTest testDebugUnitTest testReleaseUnitTest lintDebug --write-locks
```

The retry exited **0** (local log: `phase4a-final-2.log`). Both variants and the instrumentation APK built; eleven JVM tests passed per variant (zero failures, errors, or skips). Debug lint found zero errors and 26 warnings. Removed the two obsolete account-placeholder strings and explicitly excluded the local database from Android 12+ backup and device extraction.

The final check repeated the full command without `--write-locks`, enforcing the committed-candidate dependency lock. Exit **0** (local log: `phase4a-locked.log`): debug, unsigned release, and instrumentation APKs assembled, eleven JVM tests passed per variant with no failures or skips, and debug lint reported zero errors and 24 non-blocking warnings.

`adb devices -l` found no device. Device installation, Android Keystore runtime behavior, and on-device navigation were not verified.
