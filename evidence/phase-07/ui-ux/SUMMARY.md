# UI/UX Phase 07 — Spartan tooltip and dropdown interactions

TrueSpend filters and finance editors share one Select. A missing outside-dismiss option in that shared component caused lists to stay open or overlap other menus. The shell also passed only a content class to Brain Tooltip, leaving its built-in SVG arrow unpositioned.

- Applied one token-aware Helm skin to Spartan tooltips in the top bar and compact sidebar. It keeps the Brain portal and resolved side, adds click/Escape dismissal, and removes the browser-title fallback on these triggers.
- Enabled Brain Popover outside-pointer dismissal. The installed trigger's `open()` does not reopen a Popover that is closing; a repeated trigger click therefore closes it without a custom outside-click listener. Router navigation also closes the shared Select and persistent shell profile menu.
- Audited Dashboard, Transactions, Split expenses and the shared editors (Accounts, Budgets, Categories, Transactions, Pending review, Split expenses, and Recurring payments). Found no standalone Spartan Combobox or Dropdown Menu in use; the profile menu uses Angular CDK Menu. Sidebar Sheet and chart data tooltips are separate and were preserved.
- `web/DESIGN.md` is absent; the previously documented, owner-supplied `design_md.txt` is unchanged. No API, dependency, icon or chart changes.

See [validation](TEST_RESULTS.md) for browser coverage and limits. Implementation is local; commit and push are not approved.
