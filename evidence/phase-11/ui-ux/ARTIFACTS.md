# Local artifacts — Android UI/UX

| Artifact | What it demonstrates | Location |
| --- | --- | --- |
| Debug APK | Signature-verified native app package using the independent debug API setting | `android/app/build/outputs/apk/debug/app-debug.apk` |
| Release APK (unsigned) | Production build with the specified TrueSpend HTTPS base URL in generated BuildConfig | `android/app/build/outputs/apk/release/app-release-unsigned.apk` |
| Debug instrumentation APK | Signature-verified package containing compiled navigation, theme-switch and shared/personal review tests; not executed on a device | `android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` |
| Gradle reports | Per-suite JVM results and Android lint diagnostics | `android/app/build/test-results/`; `android/app/build/reports/lint-results-debug.html` |

These generated files are local and excluded from the commit. No APK was uploaded, distributed, or deployed.

**Screenshots and recording:** None. `adb devices -l` showed no connected device, and the SDK had no emulator executable. Before/after captures, visual acceptance, and live provider demos are **Not verified**. No production account or provider data was used.
