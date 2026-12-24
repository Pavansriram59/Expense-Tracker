# Validation — UI/UX Phase 03

Baseline `05f08279e041dc6e0de44c20d6ac49e5f9e226e3` on `develop`; final checks ran on the uncommitted Phase 3 workspace. Commands ran in `web/` with Node 24.19.0 and Chrome Headless 159. Execution references are terminal sessions in Codex session `3ebcceff-195e-44a1-95e6-36290d2b9c36`.

| Check | Final observed result |
| --- | --- |
| `npm.cmd run typecheck` and `npm.cmd run lint` | Both exited 0 (session `89591`). |
| `npm.cmd run build` | Angular production build, exit 0 (session `89591`). |
| `npm.cmd run test` | **31 passed**, exit 0, including three financial chart option cases (session `89591`). |
| `npm.cmd run test:e2e` | **6 passed** in 28.5s, exit 0. Demo account, ledger, split, Gmail review, settings, theme, and keyboard/focus coverage (session `89591`, port 4293). |
| `npm.cmd run test:e2e:live -- --reporter=line` | **7 passed** in 43.5s, exit 0 (session `54586`, port 4294). Real local FastAPI ledger, auth, planner, recurring, split, and pending flows using synthetic accounts; Gmail provider mocked. |
| `node node_modules/@angular/cli/bin/ng.js serve --configuration demo --host 127.0.0.1 --port 4290` plus inline Playwright audit via `node -` | Actual baseline and final site captures. At each revision, all **17 named routes/variants** checked at 320, 768 and 1440 px (51 checks), with zero final document overflow and no uncaught page errors. Populated analytics, goals and recurring used intercepted API fixtures; demo Gmail used the existing synthetic import. Also captured the light overview (latest tool run `3987b3`). |
| Repository-root `git diff --check` and staged equivalent | Passed; the design input SHA-256 remained `C006B5813E964CB7E2A3841BC6BCC28C6287692D78EBA8F66BCCC5C61E3EDCA0`. No changes to backend files, routes or package pins. |

**Failures and reruns:** Initial checks found a missing icon import (typecheck) and a self-closing native progress element (Angular template compilation, which also blocked the first live server start). Both were fixed. The first complete visual audit found overflow in Savings goals at all three widths; constrained the visually hidden native progress element and verified the route matrix again. The demo suite initially had an ambiguous budget link after adding the overview shortcut; scoped navigation and reran. The first live suite reached 6/7: the old combined legend text locator no longer matched the separate category label and amount. Updated the assertion to the named semantic list and reran all seven.

**Accessibility evidence:** Mobile navigation and dialog Escape focus restoration asserted in Playwright. Compact ledger semantics checked using roles; viewports checked without page-wide scrolling. Sampled token contrast against dark cards: muted text 12.92:1, subtle text 5.81:1; dark focus on lifted surfaces 5.89:1. Light subtle text on white 5.92:1. These are targeted checks, not a formal WCAG conformance or assistive-technology audit. Chrome only; no real provider access.
