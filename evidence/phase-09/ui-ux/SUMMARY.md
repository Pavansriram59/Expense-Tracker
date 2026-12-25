# UI/UX Phase 09 — Transactions ledger and back navigation

The Transactions page previously repeated row actions and gave search and filters a full labelled toolbar. The redesigned ledger reuses Spartan Helm Table and Badge slots, an ellipsis menu per row, compact accessible filters and a reset action, and stacked rows for narrow containers. Dates preserve their original day and the live ledger's UTC convention. Signed amounts distinguish incoming and outgoing entries; transfers show both accounts without treating the amount as income or spending.

Row actions remain status-aware. The existing void operation uses Alert Dialog presentation, initially focusing Cancel, and continues to call the same API after explicit confirmation. Search, pagination, import review, transfers, and validation still use the existing logic.

Added a shared accessible back link for Pending Review, Connected Accounts, registration and password reset. No destination changed. The established owner-supplied `design_md.txt` remained unchanged because `web/DESIGN.md` is absent. See [validation](TEST_RESULTS.md) for limits. No publication was performed.
