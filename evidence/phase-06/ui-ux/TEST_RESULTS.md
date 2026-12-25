# Validation — UI/UX Phase 06

Web commands ran from `web/` on December 24–25, 2026, on the dirty worktree over `e162809a7276758041a8f8a5cbbb32e481a0ccaf` with the preceding sidebar work present. The local runtime was Node 26.15.0 (outside the project's declared Node range); installed Chrome was selected through `CHROME_BIN`. No manifests were changed.

| Check | Observed result |
| --- | --- |
| `npm.cmd run test:e2e -- e2e/route-audit.spec.ts --output=.angular/declutter-before` | Before edits: **1 passed**, exit 0; `UI_AUDIT_CAPTURE` saved 15 synthetic desktop screenshots (session 85778). |
| `npm.cmd run test:e2e -- --output=.angular/declutter-after` | After edits: saved 15 matched captures. First run passed seven tests and found two obsolete workspace selectors (session 34332). The final synthetic disconnect change does not alter any captured resting state. |
| `npm.cmd run build -- --configuration production`, `npm.cmd run typecheck`, `npm.cmd run lint` | Final source build and checks **passed**, exit 0 (session 58274). |
| `npm.cmd test` | **32 passed**, exit 0 (session 34332), before the final synthetic disconnect adjustment; the final demo workflow covers that adjustment directly. |
| `npm.cmd run test:e2e -- --output=.angular/declutter-verified` | **9 passed**, exit 0, on the final application code (session 18523). Includes both themes, responsive shell, saved sidebar choice, keyboard disclosure, chart figures, demo edit/confirm/reject/link and one-step synthetic disconnect with preserved history. |
| `npm.cmd run test:e2e:live -- --output=.angular/declutter-live-verified` | **9 passed**, exit 0 (session 62397). Angular dev server on port 4243, local FastAPI and newly migrated, isolated PostgreSQL 18. Provider responses were mocked; no Google mailbox was accessed. Confirmed custom dates still reach the request after the disclosure closes, live consent and disconnect flow, candidate review, ledger pagination, budgets, savings, recurring payment confirmation, split settlement and auth. |
| Route layouts | Demo sweep checked all 17 explicit routes at 320/768/1440px in dark/light and both redirects. The final live route sweep passed all 114 route-width-theme checks, including redirects, with no uncaught page errors. |
| Git and design checks | `git diff --check` and `git diff --cached --check` passed. The index was empty. The supplied design attachment was untouched and matched the previously recorded SHA-256 `C006B5813E964CB7E2A3841BC6BCC28C6287692D78EBA8F66BCCC5C61E3EDCA0`. |

Earlier runs and recovery:

1. After captures, the demo suite found an obsolete status assertion and an ambiguous Transactions test selector. Updated both. A run overlapping a source edit then lost the in-memory demo route during reload; the subsequent stable run passed all nine.
2. The first local API attempt used the test environment, which correctly rejected browser HTTP login on loopback under the existing origin rule. Switched only the disposable server to supported development mode; the repository's auth policy was not modified.
3. The next live run passed five tests and found four obsolete selectors for a disclosed action, two removed shortcut links and a renamed income label. Updated the workflow tests to follow the visible UI and verify the disclosed data. The final live run passed all nine and stopped the temporary services.

Not run: production deployment, hosted CI, real Gmail data, alternate browser engines and a formal screen-reader audit. See the [screenshots](ARTIFACTS.md) and [route audit](AUDIT.md) for evidence boundaries.
