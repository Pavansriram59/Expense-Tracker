# Artifacts — Phase 3A

| Artifact | Location or identifier | What it shows |
| --- | --- | --- |
| Android source project | [`android/`](../../android/) and [setup guide](../../README.md#2-android-setup) | Android Studio/Gradle entry point for the Phase 3A application. |
| Gradle wrapper | [Wrapper configuration](../../android/gradle/wrapper/gradle-wrapper.properties) | Gradle 8.13 distribution pinned by SHA-256 `20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78`. The generated wrapper JAR matched Gradle's published SHA-256 `81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f`. |
| Room schema | [Exported v1 JSON](../../android/app/schemas/com.financetracker.data.local.FinanceDatabase/1.json) | Compiler-produced baseline with no application domain tables; only the required technical anchor and Room bookkeeping. |
| Debug / unsigned release APKs | Local `android/app/build/outputs/apk/debug/app-debug.apk` and `android/app/build/outputs/apk/release/app-release-unsigned.apk` | The launcher activity and both build variants package successfully. Binary build outputs are ignored and can be regenerated. |
| Unit reports and lint | Local `android/app/build/reports/tests/` and `android/app/build/reports/lint-results-debug.html` | Gradle/JUnit and Android lint outcomes, summarized in [test results](TEST_RESULTS.md). |

No emulator screenshot, device recording, CI artifact, signed release, or public deployment was produced.
