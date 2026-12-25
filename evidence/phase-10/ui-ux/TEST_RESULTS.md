# Validation — UI/UX Phase 10

Commands ran from `web/` in the dirty worktree based on `8e004a23293e5f3cf073d0966192226c71d1a887`, with Phases 07–09 already present.

| Command | Observed result |
| --- | --- |
| `npm.cmd run build`, `npm.cmd run typecheck`, `npm.cmd run lint` | Production build, typecheck and lint passed (exit 0; `afc0ef`, `ff15a1`, `880de8`). The build includes the final single-card grid refinements. |
| `node .angular/run-review-unit.mjs` | **34** Karma/Jasmine tests passed (exit 0; `3aaac6`), including exact signed totals, currency separation, card credits and archived-account exclusions. The local Chrome session disconnected on shutdown after reporting success. |
| `node .angular/run-review-browser.mjs` | **15** demo browser tests passed on the final grid (exit 0; `2d319c`). Verified account-type labels, debt styling, four/two/one-column behavior at 1440/768/320px, light and dark layouts, form and dropdown interactions, and restored keyboard focus. |
| `node .angular/run-ledger-api.mjs accounts-contract.spec.ts transactions-contract.spec.ts` | **2** API-mode browser tests passed (exit 0; `d60a5a)). Verified skeletons, empty state, creation payload, masked suffix, details, edit payload, cancellation without an archive request, archival without changing the current balance, and read-only archived actions. Confirmed one card keeps a sensible desktop width. |
| `node .angular/capture-accounts.mjs` | Captured and visually inspected synthetic 1440px dark desktop and 390px light mobile states (`013664`). See [artifacts](ARTIFACTS.md). |
| `git diff --check`; `git diff --cached --check` | Both exited 0; the index was empty. The established design reference hash remained unchanged. |

Not run: the database-backed live suite, formal screen-reader review, physical devices, other browser engines, hosted CI, or deployment.
