# Artifacts — Phase 3B

- [Preview source](../../../android/app/src/main/java/com/financetracker/presentation/screens/FinanceScreens.kt): light and dark Dashboard with a synthetic balance, compact large-text Pending Transactions, and reusable component states.
- [Compose test source](../../../android/app/src/androidTest/java/com/financetracker/presentation/FinanceNavigationTest.kt): coverage for top-level and detail routes, back navigation, and retaining the current route when the theme changes.
- Local APKs under `android/app/build/outputs/apk/`: `debug/app-debug.apk`, `release/app-release-unsigned.apk`, and `androidTest/debug/app-debug-androidTest.apk`. These demonstrate assembly of the two app variants and the instrumentation test package, not device execution.
- See [test results](TEST_RESULTS.md) for local reports and logs. APKs and logs are not committed.
- No screenshots or recording captured; no connected Android device or configured emulator was found.
