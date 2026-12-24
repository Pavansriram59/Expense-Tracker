# Visual evidence — Phase 5A

Actual Playwright screenshots of the synthetic Angular workspace in Chrome:

| Artifact | Viewport | What it demonstrates |
| --- | --- | --- |
| [Desktop dashboard, light theme](dashboard-light.png) | 1440 × 1000 | Desktop navigation, balance cards, bar chart, category donut, and recent transactions. |
| [Mobile dashboard, dark theme](dashboard-mobile-dark.png) | 390 × 844 | Responsive header, stacked cards and charts, dark colors, and the narrow transaction panel. |

Screenshots are full-page captures containing synthetic data only. To refresh them, set `EVIDENCE_SCREENSHOTS=1` and run `npm run test:e2e` from [web](../../web). No CI or deployed preview was created.
