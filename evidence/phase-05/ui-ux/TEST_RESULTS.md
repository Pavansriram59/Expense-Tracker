# Validation — UI/UX Phase 05

Run on 2026-12-24 from [web](../../../web), on the uncommitted sidebar changes based on `e162809a7276758041a8f8a5cbbb32e481a0ccaf`. Node 26.15.0 was the available local runtime; the project's declared Node range was not changed.

| Command | Observed result |
| --- | --- |
| `npm.cmd run build`, then `npm.cmd run build -- --configuration production` | Both passed (exit 0). The final build reported 700.13 kB initial raw size. |
| `npm.cmd run typecheck` and `npm.cmd run lint` | Both passed (exit 0). |
| `npm.cmd run test` with installed Chrome via `CHROME_BIN` | Sandboxed Chrome could not start its GPU process. The approved rerun passed all **32** Jasmine/Karma tests (exit 0). |
| `npm.cmd run test:e2e` | The initial run caught a test-local declaration order and a changed brand accessible name. Fixed the test setup and restored the existing accessible name. A retry on the original port was blocked by the prior server; the next port run passed both sidebar cases but reported one failure in the existing Spartan controls case and did not complete cleanup. |
| `npm.cmd run test:e2e -- --retries=1 --output=.angular/sidebar-playwright` | Fresh port 4223, installed Chrome via `CHROME_BIN`; all **8** demo cases passed on their first attempt (exit 0). |

Browser coverage: expanded navigation and visible Font Awesome icons; icon-only mode, keyboard-triggered tooltips and active-route ARIA; saved preference through refresh and breakpoint changes; canvas enlargement and restoration without horizontal overflow at 1024px; light and dark themes; off-canvas entry, close-button and Escape focus return, and focus to main after navigation at 320–390px. Both existing sidebar/navigation smoke flows and broader demo workflows ran.

Sources: session tool output (final production build/typecheck/lint session 4097, Karma rerun chunk `d0c1be`, final Playwright session 7779), and [test source](../../../web/e2e/design-system.spec.ts). Live API browser tests, physical-device testing, and CI were not run in this local sidebar closeout.
