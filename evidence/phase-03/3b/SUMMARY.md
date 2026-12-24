# Phase 3B — Android UI Foundation and Navigation

Phase 3B gives users of the [offline-first finance tracker](../../../docs/REQUIREMENTS.md) a navigable Android shell without requiring accounts, financial data, or a backend connection.

- Added shared Material 3 light/dark colors, typography, spacing and shapes, plus reusable cards, buttons, fields, and empty, loading, and error states.
- Added typed navigation for Dashboard, Transactions, Accounts, Budgets, Profile, and the Connected Accounts, Gmail, sync status, and Pending Transactions details.
- Added width-constrained scrolling, system insets, semantic headings and labeled navigation. Synthetic balances appear only in Compose previews.
- Kept the lifecycle-aware startup StateFlow. No Gmail consent, SMS reads, transaction writes, or synchronization jobs were introduced.

Debug, unsigned release, and instrumentation APKs built. Four JVM tests passed per variant and lint reported zero errors. The Compose tests were compiled, but device execution and screenshots are outstanding because no device or configured emulator was available.

See [validation](TEST_RESULTS.md), [Codex usage](CODEX_USAGE.md), [model decisions](MODEL_DECISIONS.md), [artifacts](ARTIFACTS.md), and [Git review](GIT_HISTORY.md). No commit or push was made. Phase 3C has not started.
