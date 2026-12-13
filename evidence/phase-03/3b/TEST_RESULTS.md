# Validation — Phase 3B

Android build commands ran from [`android/`](../../../android/) with JDK 17, Gradle 8.13 and SDK 36 at base `787683a1637a8ce5d9efe8ee11d183c1aa440d0e` plus uncommitted Phase 3B changes. Logs were retained locally under `android/.gradle/phase3a-toolchain/`, not checked in.

- `gradlew.bat --no-daemon --no-watch-fs --max-workers=2 --console=plain :app:dependencies --write-locks` exited 0 and resolved the app variant lock entries. The report flagged unversioned tooling on standalone `debugImplementation`, which does not inherit the variant's Compose BOM in that report.
- The first full build exited 1 at `:app:checkDebugAarMetadata`: Windows could not move a temporary cache transform. A fresh cache also failed, as did a single-worker retry with the optional Gradle instrumentation agent disabled. See `phase3b-build.log` and `phase3b-build-2.log` through `phase3b-build-3.log`.
- After Gradle stopped, finalized only the completed cache entries reported by the move failure, without modifying project files or dependencies. Reran the full check:

```powershell
./gradlew.bat --no-daemon --no-watch-fs --max-workers=1 -Dorg.gradle.internal.instrumentation.agent=false --console=plain -Pkotlin.compiler.execution.strategy=in-process :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug --write-locks
```

The rerun exited **0** ([artifact locations](ARTIFACTS.md); local log `phase3b-build-4.log)). Debug, unsigned release, and debug instrumentation APKs assembled; four JVM tests passed in each variant (zero failures or skips). Debug lint reported zero errors and 24 non-blocking warnings; release vital lint passed.

The three compiled Compose tests cover the five tabs and pending review entry points, Profile → Connected Accounts → Gmail → synchronization and back, and light/dark switching without losing the active route. `adb devices -l` found no connected devices, and no configured emulator was available. On-device navigation, theme rendering, and screenshots were **not run**. The remaining verification is `./gradlew.bat :app:connectedDebugAndroidTest` on an emulator or device.
