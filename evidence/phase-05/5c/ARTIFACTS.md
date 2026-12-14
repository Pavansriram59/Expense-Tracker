# Visual evidence — Phase 5C

Captured from a passing Chrome Playwright scenario using synthetic inputs:

| Screenshot | What it shows |
| --- | --- |
| [Connected accounts demo](gmail-demo.png) | Fictional mailbox, permission notice, last simulated sync and three imported Gmail candidates. |
| [Pending review demo](pending-review-demo.png) | ₹250 example, ₹1,200 Gmail/SMS pair with possible duplicate indicators, and a low-confidence false positive. |

Set `EVIDENCE_GMAIL=1` and run `npm run test:e2e` in [web](../../../web) to recapture. No real mailbox data, OAuth credentials, deployed preview or production CI artifacts are included.
