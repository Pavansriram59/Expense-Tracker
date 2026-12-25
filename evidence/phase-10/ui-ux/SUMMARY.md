# UI/UX Phase 10 — Accounts workspace

The Accounts view made current positions compete visually with repeated controls. The redesign uses Spartan Helm Card and Skeleton slots, a responsive balance-first grid, clear Font Awesome account-type icons, and masked suffixes when available. The overview presents active asset balances and signed card debt separately by currency, excluding archived positions and card credits from assets. Source balances and posting rules are unchanged.

Existing view, create, edit, and archive workflows are preserved. Row actions now use the shared Dropdown Menu, and Archive opens an Alert Dialog that starts on Cancel. The empty state points directly to account creation. Accounts is a top-level route, so it does not need a back arrow.

The established design attachment was used because `web/DESIGN.md` remains absent. See [validation](TEST_RESULTS.md) for scope and limits. Nothing was published.
