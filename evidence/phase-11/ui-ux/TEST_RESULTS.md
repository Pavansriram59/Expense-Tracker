# Validation — Android UI/UX

Working directory: `android/`. Local SDK Platform 36, JDK 17, and cached Gradle 8.13 were available in the workspace. The original wrapper was not changed. All implementation checks were local against the uncommitted work based on `dd9dadf27e2f710726991cd4f7e7672e10837382`.

| Run | Command and result |
| --- | --- |
| Initial regression check | `gradle.bat --offline :app:testDebugUnitTest :app:assembleDebug` started before edits. Kotlin's home-directory daemon write was denied; Gradle fell back and exited 0. The initial JVM report showed 37 passed. An independently isolated pristine checkout was not tested. |
| First compile attempt | An unquoted dotted PowerShell `-P` argument was split and Gradle exited 1 before compilation. Quoted the argument on subsequent runs. |
| Compile rerun | `gradle.bat --offline '-Pkotlin.compiler.execution.strategy=in-process' --max-workers=2 --console=plain :app:compileDebugKotlin` found a missing `dp` import and exited 1. Added the import. |
| Build and suite | The complete command below passed for the initial implementation and again after the final sheet, navigation, and review adjustments. The final run exited 0 (4m 17s) with debug, release and instrumentation APKs, **43 passed in Debug and 43 passed in Release**, and no failures, errors, or skips in either JVM suite. Android lint reported **0 errors, 23 warnings, 1 hint**. |
| APK checks | `apksigner.bat verify --verbose` exited 0 for the debug APK and debug instrumentation APK; both verified with APK Signature Scheme v2. Generated release BuildConfig contains `https://truespend-zez7.onrender.com/api/v1/`. Release remains unsigned. |
| Git checks | `git diff --check`, `git diff --cached --check`, and the candidate untracked-file whitespace check passed. No project code was staged. |

```powershell
gradle.bat --offline '-Pkotlin.compiler.execution.strategy=in-process' --max-workers=2 --console=plain :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug
```

New JVM regressions verify both palettes' text/status contrast, the original amount and combined source labels after a draft edit, native registration without implicitly opening a session, and display-only chart scaling. The full JVM suites also exercised the existing account, ledger, split, SMS, Gmail-state, recurring-payment and offline-sync tests.

`adb devices -l` returned no connected device before and after the work. No emulator executable was installed in the SDK. Navigation, theme switching, and personal/shared confirmation instrumentation compiled but was **not run**. Visual theme verification, screenshot capture, keyboard and TalkBack acceptance, and live registration, OAuth, SMS and synchronization are **Not verified**. No device was provisioned and no production requests were made for validation. The next useful check is to run the compiled instrumentation and capture a sanitized review and split flow in both themes on a device or emulator.
