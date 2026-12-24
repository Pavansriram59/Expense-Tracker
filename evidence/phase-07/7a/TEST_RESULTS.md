# Test results — Phase 07A

Runs were local on Windows, against dirty Phase 07A work based on `7fbdb7e60c20a8b17fc8d7fa6332623b16cb7f90`. The prior [repository instructions](../../../AGENTS.md) and [Gradle wrapper edit](../../../android/gradle/wrapper/gradle-wrapper.properties) were left in place and excluded from the proposed commit. Android used the repository's committed Gradle version (8.13) via the cached binary, not the edited wrapper URL. Sources: recorded tool results in Codex session `cce624fa-07ab-4b14-bce7-5784d5d17886`, plus the local reports listed in [artifacts](ARTIFACTS.md).

## Backend — working directory `backend/`

- The first focused `python -m pytest -q tests/test_gmail_parsing.py --tb=short` could not start the uv launcher in the sandbox. Outside it, collection failed as expected because the Gmail parser did not exist yet. After implementing the parser and shared contract, `TEST_POSTGRES=1 python -m pytest -q tests/test_gmail_parsing.py tests/test_ingestion.py --tb=short` passed **29**, exit 0.
- The first full run including the Gmail HTTP tests failed during collection because a test imported its existing OAuth fixture without the package prefix. After the import fix, `TEST_POSTGRES=1 python -m pytest -q --tb=short` passed **148**, exit 0, using isolated schemas on PostgreSQL 18. The focused Gmail/OAuth rerun passed **33**, exit 0. A subsequent full suite reported **148 passed, 1 failed**, because the malformed-HTML test assumed a specific Python patch-version HTML parsing error. The test now injects the parser error directly to verify the sanitization path.
- **Final full run:** `TEST_POSTGRES=1 python -m pytest -q --tb=short` passed **149 tests**, exit 0, in 83.08 seconds.
- Targeted Ruff check on ingestion, email connection and transaction modules, the new tests and migration passed after fixing a test fixture import alias.
- The first PostgreSQL migration check was blocked by Windows PowerShell command-line quoting. The stdin rerun rendered `alembic upgrade head --sql`, applied revisions 0001–0011 to a disposable PostgreSQL schema and verified both `alembic_version` and the new batch table before dropping only that schema. Exit **0**.

## Android — working directory `android/`

JDK 17, SDK 36 and cached Gradle 8.13:

```text
gradle.bat --offline --no-daemon --no-watch-fs --max-workers=1 -Dorg.gradle.internal.instrumentation.agent=false -Pkotlin.compiler.execution.strategy=in-process --console=plain :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lintDebug
```

- First run failed in `MainActivity`: the existing split view model's expiration callback did not accept the expired session. Aligned it with the existing account/ledger callback. Full rerun exited **0**; **22 JVM tests per variant**, no failures or skips; debug, unsigned release and instrumentation APKs built; debug lint reported **0 errors and 14 warnings**.
- A later instrumentation compile exposed incorrect resource closing syntax in the new Room integration check. After explicit cleanup, `:app:assembleDebugAndroidTest :app:lintDebug` passed using the same Gradle options. Device execution remains **not run**: `adb devices -l` found no device or emulator.

## Angular compatibility — working directory `web/`

- `tsc --noEmit -p tsconfig.app.json`, `tsc --noEmit -p tsconfig.spec.json`, `eslint 'src/**/*.ts'` and `ng build` exited **0** using the available VS Code Node 24.22.3 runtime. This validates the existing reader's compatibility with unknown dates and adjustment kinds; no interface was redesigned.
- `ng test --watch=false --browsers=ChromeHeadless` bundled successfully but could not start Chrome's GPU process in the sandbox. The proposed escalated rerun was declined. No Jasmine assertions ran.

## Not run / not verified

Real Gmail reads, Google restricted-scope verification and security assessment, Play SMS permission eligibility, Android on-device inbox and Room instrumentation, and deployment/CI are not verified. All provider inputs were synthetic or mocked.
