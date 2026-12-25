# Artifacts — UI/UX Phase 08

- Local ignored `web/.angular/review-desktop-dark.png`: inspected synthetic desktop capture at 1440px showing the initial Phase 08 table, before the follow-up removed the Review column.
- Local ignored `web/.angular/review-mobile-light.png`: inspected synthetic 390px capture of the initial stacked rows and ellipsis dropdown, also before the follow-up.
- Local ignored `web/.angular/review-compact-desktop-dark.png` and `web/.angular/review-compact-mobile-light.png`: inspected final five-column desktop and stacked mobile layouts. The desktop synthetic fixture includes highlighted missing account/date/direction; the mobile capture shows the ellipsis dropdown in the updated layout.
- [Browser regression](../../../web/e2e/gmail-review.spec.ts) reproduces the imported synthetic fixtures and tests the UI. Local captures and JUnit results are not part of the proposed commit; no hosted preview or CI link was created.
