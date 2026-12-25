# Validation — UI/UX Phase 09

Commands ran from `web/` in the dirty worktree based on `8e004a23293e5f3cf073d0966192226c71d1a887`, including the preceding Phase 07/08 changes.

| Check | Observed result |
| --- | --- |
| `npm.cmd run build`, `npm.cmd run typecheck`, `npm.cmd run lint` | Production build, typecheck and lint passed (exit 0; `946f3d`, `459213`, `e3f30b`). |
| `node .angular/run-review-unit.mjs` | 32 of 32 Karma/Jasmine tests succeeded using the local Chrome capture harness (exit 0; `988768`); the browser disconnected as Karma shut down. |
| `node .angular/run-review-browser.mjs` | Final demo run: **14 passed**, exit 0 (`17718e)). Checked mouse and keyboard dismissal, focus restoration, detail/edit/review workflows, empty-filter results and reset, both themes, 320px ledger fit and heading return links. Broader route sweep covered 320/768/1440px. |
| `node .angular/run-ledger-api.mjs transactions-contract.spec.ts` | API-mode Playwright fixture passed (exit 0; `d5d30d`), using Angular development mode and synthetic intercepted responses. Verified the loading state, paging with a retained filter, clear back to page one, UTC calendar day in a Los Angeles browser, transfer display, cancellation without a DELETE, explicit void, read-only voided actions, and the live-mode return link. |
| `node .angular/capture-transactions.mjs` | Captured and inspected desktop dark and mobile light synthetic states (exit 0; `3ddf92`). See [artifacts](ARTIFACTS.md). |
| `git diff --check`; `git diff --cached --check` | Both passed. The index was empty. |

The first demo run passed 13 tests and reported an obsolete row-action selector in the older dashboard-to-review regression (`bb9244`). Updated the regression to open the ellipsis menu and select Review.

Not run: the database-backed live suite, physical devices, other browser engines, formal screen-reader audits, hosted CI, or deployment.
