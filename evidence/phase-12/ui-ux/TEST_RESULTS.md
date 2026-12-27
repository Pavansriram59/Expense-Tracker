# Validation — Smart Wallet launcher icon

Checks used the dirty worktree on `dd9dadf27e2f710726991cd4f7e7672e10837382`. The Android build and test also included the existing, uncommitted UI redesign; results do not represent a separately built icon-only revision.

| Check | Observed result |
| --- | --- |
| Static shape and XML check | Parsed the master and all six regular/round launcher resources. Matched the mark in the master, adaptive foreground, monochrome and legacy fallback resources. Counted four mask definitions in the preview. Conservative mark radius: 32.02 units of the 33-unit safe radius. Flat mint on emerald: approximately 10.25:1 luminance contrast. |
| Android build and JVM test | From `android/`, using workspace-local Gradle 8.13, SDK 36 and JDK 17, the command below exited 0. Debug and unsigned release APKs built; 43 debug JVM tests passed, none failed or skipped. |
| Packaged resource verification | `aapt2 dump badging` found TrueSpend and the existing debug/release package IDs. `aapt2 dump resources` found both launcher resources and the API 33 variants. `aapt2 dump xmltree` confirmed regular and round manifest references and the background, foreground and monochrome layers of each API 33 icon. AAPT elided the unreachable unqualified legacy entries under the current minSdk 28. |
| Debug signing | `apksigner.bat verify` exited 0. Existing build signing configuration was not edited. |
| Device/visual verification | `adb devices -l` found no attached devices and the selected SDK had no emulator binary. The local preview opened by title; browser inspection did not return the page. The mask sheet and geometry check are not device validation. OEM masks, system wallpaper tint and splash appearance in a live launcher were not run. |

```powershell
gradle.bat --offline '-Pkotlin.compiler.execution.strategy=in-process' --max-workers=2 --console=plain :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest
```

The local app outputs are `android/app/build/outputs/apk/debug/app-debug.apk` and `android/app/build/outputs/apk/release/app-release-unsigned.apk`.
