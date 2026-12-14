# Test results — Phase 5A

Observed December 14, 2026 in the dirty Phase 5A worktree based on `c276c5180eaada4010c647a3c9400688bb717b2c`. Web runs did not exercise the unrelated Android change. Runtime: Node 22.16.0, npm 10.9.2, Chrome 158 on Windows. The commands below use standard npm notation; in this session npm ran via its downloaded CLI because Node/npm were not on the initial PATH.

| Check | Working directory | Observed result |
| --- | --- | --- |
| `npm install --no-audit --no-fund` | [web](../../web) | Exit 0; 713 packages installed and lockfile generated. npm emitted dependency deprecation notices. |
| `npm run build` | [web](../../web) | Final exit 0; production bundle emitted, with a separate lazy ECharts chunk. Compiled CSS includes Tailwind utilities. |
| `npm run typecheck` | [web](../../web) | Final exit 0; strict application and test TypeScript checks. |
| `npm run lint` | [web](../../web) | Final exit 0; ESLint passed. |
| `npm test` | [web](../../web) | Final unit command passed: **5/5** Jasmine specs in Chrome Headless. Covers exact paise, import exclusion, gross/payment preservation and settlement behavior. |
| `npm run test:e2e` | [web](../../web) | Final exit 0: **4/4** Playwright scenarios, 22 seconds. Set `PLAYWRIGHT_PORT=4220`, `CHROME_BIN` to installed Chrome, and `EVIDENCE_SCREENSHOTS=1`. |
| `git diff --check`, `git diff --cached --check` | Repository root | Passed, with working-copy LF/CRLF notices. No staged changes. |

Playwright exercised the protected dashboard route, charts, review and posting, account creation/edit, category creation, mobile navigation, dark theme and horizontal fit at 390px, budget creation, equal split preview, custom split save and settlement, registration, profile editing, reset preview, and transaction validation, search, source filtering, edit and details. Both [screenshots](ARTIFACTS.md) were visually inspected.

### Failures and recovery

1. Node/npm were absent from PATH and sandbox network access failed. An approved registry operation installed Node/npm in ignored local tooling and produced the npm lockfile; the validation PATH was corrected to the runtime's `bin` directory.
2. The first static/build runs found an ES2023-only array method under ES2022, an unused import and a template arrow function. Replaced them with an immutable copy/sort, a cleaned import and a valid signal setter.
3. Sandboxed Karma could not start Chrome's GPU process. The approved local browser run passed all five specs.
4. Earlier Playwright runs found a mobile Material select label intercepting pointer input and a reset test racing lazy navigation. Fixed the select labeling and synchronized the reset flow. Earlier browser servers also caused port conflicts; a fresh configurable port was used for the final passing run.

Not run: cross-browser or physical device tests, a full accessibility audit, dependency audit, CI, backend/Android suites and live integration tests. No red-first execution was captured for the new unit tests.
