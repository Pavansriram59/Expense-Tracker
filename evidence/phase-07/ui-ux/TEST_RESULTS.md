# Validation — UI/UX Phase 07

Web commands ran from `web/` on the dirty worktree over `8e004a23293e5f3cf073d0966192226c71d1a887`. Installed Chrome was selected with `CHROME_BIN`. The available Node 26.15.0 is outside the declared Node range; no manifests changed.

| Command | Observed result |
| --- | --- |
| `npm.cmd run build` | Initial compile found the CDK trigger export and Brain tooltip method-visibility mismatches. Corrected both in the shared integration. Production bundle then built successfully (exit 0, run `1a0351`). |
| `npm.cmd run typecheck`; `npm.cmd run lint` | Both passed (exit 0, runs `1f4a37` and `9b2b48`). |
| `npm.cmd test` | In-sandbox Chrome failed to start its GPU process; the approved rerun passed all **32** Karma/Jasmine tests (exit 0, run `ff2a24`). |
| `npm.cmd run test:e2e -- --output=.angular/overlay-verified --reporter=list,junit` | All 13 tests succeeded, but the Windows runner stalled shutting down its managed server (session `4730`). |
| `npm.cmd run test:e2e -- --config=.angular/overlay-reuse.config.ts --output=.angular/overlay-reuse --reporter=list,junit` | **13 passed**, exit 0 (run `8c5d75`). Used the same demo server on port 4225 with a temporary test config that omits Playwright's managed server. Verified local JUnit output `.angular/overlay-reuse.xml` (13 tests, zero failures or skips), then stopped the test processes and servers. |
| `git diff --check`; `git diff --cached --check` | Both passed; index was empty. New phase files passed whitespace checks, and phase evidence links resolved. |

Earlier browser attempts identified a Playwright worker-scope option, role locators that excluded background controls while a CDK dialog was open, a tooltip assertion tied to an animating sidebar container, and a touch sequence that tapped a trigger under an expanded list. The final tests use a touch-context configuration, locate intentionally background controls explicitly, measure the tooltip against its anchor, and tap an unobstructed dropdown to test switching.

Coverage: desktop and touch checks exercise the dashboard month control, transaction filters and account form, including trigger re-click, outside pointer, unrelated overlay, option selection, Escape and route/query navigation. The full suite also exercises keyboard form submission, mailbox review, account/category editors, budgets, splits and manual transactions. The route sweep checks all 17 explicit routes at 320/768/1440px in both themes and profile-menu toggling at 320/1440px on workspace routes. Tooltip checks cover both themes, bottom arrow geometry, sidebar portal clipping, hover leave, blur, click, Escape and absence of a native title.

Not run: live API E2E, physical-device tests, other browser engines, formal screen-reader testing or hosted CI.
