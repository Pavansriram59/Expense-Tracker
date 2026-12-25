# Validation — UI/UX Phase 08

Commands ran from `web/` on the dirty worktree based on `8e004a23293e5f3cf073d0966192226c71d1a887`, with the preceding Phase 07 overlay changes present.

| Command | Observed result |
| --- | --- |
| `npm.cmd run build` | Production build passed, exit 0 (`0e27f3`). |
| `npm.cmd run typecheck`; `npm.cmd run lint` | Both passed, exit 0 (`76e312`, `6e80a2`). |
| `node .angular/run-review-browser.mjs gmail-review.spec.ts` | Focused synthetic review workflow passed, exit 0 (`48022a`). |
| `node .angular/run-review-browser.mjs` | All **13** Playwright regressions passed, exit 0 (`0d0950`). Temporary local harness ran Angular's demo configuration and cleaned up the child server. Verified the ignored JUnit report at `web/.angular/.angular/review-playwright.xml`: 13 tests, zero failures or skips. |
| `node .angular/capture-review.mjs` | Captured and inspected dark desktop and light mobile with the review dropdown open. See [local artifacts](ARTIFACTS.md). |
| `npm.cmd test` | Chrome GPU process failed before unit tests could run in the managed sandbox (`179f00`). A temporary alternate Karma GPU configuration also failed before execution (`771d46`). |
| `node .angular/run-review-unit.mjs` | The first manual-capture attempts used unsupported Angular CLI port/browser flags (`1bc71d`, `db7702`). Moved port and the empty launcher list to a temporary Karma config, then connected the working Playwright-controlled Chrome to Karma. **32 of 32** succeeded, exit 0 (`f1c747`); Chrome disconnected as Karma shut down. No tracked configuration changes. |
| Git and evidence checks | Tracked and staged diff whitespace checks exited 0; all six phase evidence files exist, with resolving relative links. |

The initial focused test covered source and warning badges, the then-visible confidence meter, amount alignment, sticky desktop headers, long-merchant truncation and tooltip dismissal, keyboard menu navigation, outside/trigger/action/Escape dismissal, Cancel's initial focus, focus restoration, and edit/confirm/reject/link/shared-expense actions.

## Five-column follow-up

- Production build, typecheck, and lint exited 0 (`28c5aa`, `ee9c67`, `860b14`); all 32 unit tests succeeded in the local Chrome capture harness (`839cd7`).
- The full 13-test Playwright suite passed on the final layout, exit 0 (`6af20a`). The focused workflow asserts exactly five headers, no badge for an unflagged payment, contextual warnings, compact flagged desktop rows, confidence revealed by keyboard focus, and reachable actions without horizontal overflow at 320px. The route sweep also checks 320/768/1440px in both themes.
- `node .angular/capture-review-compact.mjs` used a synthetic unassigned row to check missing account, direction and date labels (`6a0a49`, exit 0). Both final captures were inspected; see [artifacts](ARTIFACTS.md).

Not run: live API browser specs (selectors updated for the new UI), other browser engines, physical devices, formal screen-reader testing, or hosted CI.
