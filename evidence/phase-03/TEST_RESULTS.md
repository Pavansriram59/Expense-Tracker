# Validation — Phase 3A

Runs were performed on 2026-12-13 from [`android/`](../../android/), at base `d01aab23a6c187b79cfe4026513c67877223b044` plus uncommitted Phase 3A files. The local verification environment used Windows, JDK 17.0.21.1, Android SDK Platform 36, Build-Tools 35.0.0, and Gradle 8.13.

## Build and test history

The full task set was `:app:assembleDebug :app:assembleRelease :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug`.

| Run | Command | Observed result |
| --- | --- | --- |
| Wrapper | Cached `gradle.bat -p .gradle/wrapper-bootstrap --offline --no-daemon wrapper --gradle-version 8.13 --gradle-distribution-sha256-sum <published SHA-256>` | Passed; compared the generated wrapper JAR's SHA-256 to Gradle's published value. See [artifacts](ARTIFACTS.md). |
| 1 | `gradlew.bat --console=plain --max-workers=4 <full task set> --write-locks` | Exit 1 before compilation. An offline `:app:tasks --stacktrace` probe identified competing `ANDROID_USER_HOME` and `ANDROID_PREFS_ROOT` settings. Kept only `ANDROID_USER_HOME`. Local logs: `phase3a-build-1.log`, `phase3a-config-1.log`. |
| 2 | Same as Run 1, with corrected environment | Exit 1 at debug AAR metadata, when Windows could not move two temporary Gradle transforms. Switched to a fresh Gradle user home, reused downloaded dependencies without locked files, and reduced concurrency. Local log: `phase3a-build-2.log`. |
| 3 | `gradlew.bat --no-daemon --no-watch-fs --console=plain --max-workers=2 <full task set> --write-locks --stacktrace` | Both APKs assembled and all four tests in each variant passed (0 failures, 0 skips). Overall exit 1: lint found three debug network security XML errors because exact-host exceptions did not explicitly declare `includeSubdomains`. Set it to `false` on each exception; also reused a single JSON format to resolve a Kotlin warning. Local log: `phase3a-build-3.log`. |
| 4 | `gradlew.bat --offline --no-daemon --no-watch-fs --console=plain --max-workers=2 <full task set> --write-locks` | Exit 0. Both APKs assembled, both unit suites ran (four tests each), and debug lint and release vital lint passed. Gradle wrote the [app dependency lockfile](../../android/app/gradle.lockfile). Local log: `phase3a-build-4.log`. |
| 5 | `gradlew.bat --offline --no-daemon --no-watch-fs --console=plain --max-workers=2 :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest --rerun :app:testReleaseUnitTest --rerun :app:lintDebug` | Exit 0 with dependency locking enforced. Four tests passed per variant; 0 failures, 0 errors, 0 skipped. Debug lint reported 0 errors and 23 non-blocking warnings (dependency upgrade suggestions, generic launcher icon, and Android 12+ backup rules); release vital lint passed. Kotlin used its non-daemon compilation fallback when the sandbox process could not connect to its compiler daemon. Local log: `phase3a-build-5.log`. |

The local log basenames refer to files under `android/.gradle/phase3a-toolchain/`. Build outputs and local logs are intentionally not committed. Source for the run results is also available in Codex turn `01a26f6f-048b-7253-b2ca-a9b85c2fe3d3`.

## Configuration and packaging checks

- `gradlew.bat --offline --no-watch-fs --console=plain --max-workers=2 --project-cache-dir .gradle/url-check :app:help` with a `-PFINANCE_DEBUG_API_BASE_URL` or `-PFINANCE_RELEASE_API_BASE_URL` override: four expected exit-1 checks (release HTTP, non-local debug HTTP, embedded user info, missing trailing slash). Valid debug loopback and release HTTPS overrides in the same invocation exited 0.
- A local Gradle Tooling API probe retrieved `BasicAndroidProject` and `AndroidDsl` for `:app`. It verified the application ID, debug and release variants, SDK 36, and min API 28 / target API 36. The first probe failed when reading an optional enum through its scratch client classloader; the corrected probe read the application ID directly and exited 0. No Android Studio GUI launch was tested.
- SDK `aapt2 dump badging`, `dump resources`, and `dump xmltree` confirmed both launchers, API levels, the Hilt application, and removal of the WorkManager initializer while retaining AndroidX Startup. The packaged debug policy has exactly three local exceptions with no subdomains; release has none. The probe initially assumed the same resource path in both APKs; resolving the release APK's optimized path from its resource table fixed the check. The exported Room schema was also verified to contain only the v1 anchor.
- The JUnit suites exercised the initial ready state, variant URL and shared client, HTTP/HTTPS policy, and tolerance of unknown JSON fields. No tests require a server or send network traffic.

Device or emulator execution, instrumentation tests, live-backend flows, signed release, and CI are **not run**.
