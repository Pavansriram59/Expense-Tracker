# UI/UX Phase 11 — TrueSpend Android

**Status:** Implemented locally. See [validation](TEST_RESULTS.md) for build and test results. Emulator/device acceptance and Git approval are open.

- Adapted the existing TrueSpend [Angular tokens](../../../web/src/tokens.css) and the maintainer's local design reference into Material 3 palettes, type, surfaces and reusable layouts. The app follows the system theme by default and also saves explicit Light and Dark selections.
- Modernized the Android dashboard, profile sign-in and registration, transaction list and search, accounts, import review, splits and settlements, budgets, analytics, savings goals, recurring payments, Gmail and sync settings. Phones use a bottom bar and wider windows use a navigation rail. Editors use keyboard-aware pages and sheets; amounts remain readable as exact text.
- The dashboard uses the existing financial projections and the first pending-review page. Analytics uses Compose bars and selectable months because this Android module had no chart renderer. Values, splits and posted balances are still calculated by the backend.
- Imported payment reviews keep the original SMS/Gmail amount separate from the editable draft. Confirming a shared payment starts the existing split workflow. TrueSpend keeps the whole payment in the ledger; only the user's allocation counts as personal spending after a split is saved. Friends' allocations are tracked separately as receivables. Manual expenses remain offline-capable and can be split once posted.
- There were no backend, Angular, Room schema, or financial-rule changes. The Android release variant defaults to the specified production URL; local debug remains independently configurable. No release, deployment, commit, or push was performed.

The user problem is distinguishing cash paid at the merchant from actual personal spending when friends share a bill. Source attribution and the original payment stay visible while the split and settlement views explain the two amounts. No market-first claim is made.

Lifecycle work: repository and screen audit, implementation, build/test/debug, and a scoped Git review. See [Codex activities](CODEX_USAGE.md), [model provenance](MODEL_DECISIONS.md), [Git](GIT_HISTORY.md), and [artifacts](ARTIFACTS.md).
