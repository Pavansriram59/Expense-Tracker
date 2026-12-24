# Validation — Phase 3C

Runs from [`android/`](../../../android/) on Windows used JDK 17, Gradle 8.13, SDK Platform 36 and Build-Tools 35.0.0. Application source corresponds to `210350965aa4396291354c7d49d0ee57f3bceb32`; Phase 3C changes are documentation only. Local logs are under `android/.gradle/phase3a-toolchain/`.

```powershell
./gradlew.bat --offline --no-daemon --no-watch-fs --max-workers=1 -Dorg.gradle.internal.instrumentation.agent=false -Pkotlin.compiler.execution.strategy=in-process --console=plain assembleDebug :app:assembleRelease :app:testDebugUnitTest --rerun :app:testReleaseUnitTest --rerun :app:lintDebug
```

The extra flags reuse the local dependency cache and avoid the Windows Gradle transform and compiler-daemon issues encountered in prior phases. The normal build command remains `./gradlew assembleDebug` (`./gradlew.bat assembleDebug` on Windows).

The check exited **0** (local log: `phase3c-build.log`). Debug assembly was up to date; the unsigned release APK was packaged. Four JVM tests per variant ran and passed, with zero failures, errors or skips. Debug lint reported zero errors and 24 warnings; release vital lint passed.

- Reran the same Gradle options with `:app:packageDebug --rerun assembleDebug` to produce a fresh APK instead of only reusing the Phase 3B file. Exit **0**, with `:app:packageDebug` executed (local log: `phase3c-package.log`).
- Verified both packages and declared launcher with `aapt2 dump badging`. `aapt2 dump permissions` showed manifest-declared Internet access and dependency-provided wake lock, network state, boot, foreground service, and app-specific receiver permissions. No SMS, contacts, or storage permissions were present.
- The debug signature verified and SHA-256 was computed with `Get-FileHash -Algorithm SHA256`. The APK entry-name and DEX checks found no keystore or environment payloads or matching common credential patterns. The embedded URLs were the expected loopback emulator development URL and the reserved `.invalid` release placeholder, respectively. These targeted checks are not a general secret audit.

`adb devices -l` completed but listed no devices. No emulator binary or configured AVD was found in the SDK and Android user directories checked. Install, launch, placeholder interaction, on-device instrumentation, and screenshots were **not run**, not failed. Unsigned release packaging does not verify future production signing.
