# Codex usage — UI/UX Phase 07

| Activity | Action and outcome | Source |
| --- | --- | --- |
| Audit and diagnosis | Traced Select trigger, dialog outside-pointer handling, and tooltip arrow rendering in installed Brain alpha.707; checked official Tooltip docs and Helm directive for the composition pattern. | Session source inspection; [Spartan Tooltip](https://www.spartan.ng/components/tooltip); [upstream Helm implementation](https://github.com/spartan-ng/spartan/blob/main/libs/helm/tooltip/src/lib/hlm-tooltip.ts) |
| Implementation | Reused the portal, outside-pointer dispatcher and CDK menu instead of implementing new document click handlers. | [Select](../../../web/src/app/shared/helm-select.html), [Tooltip](../../../web/src/app/shared/helm-tooltip.ts), [Shell](../../../web/src/app/core/shell.ts) |
| Regression and review | Used Playwright to exercise desktop/touch dismissal, focus, value retention, tooltip appearance and workspace routes; ran the Angular build and unit suite. | [Overlay regression](../../../web/e2e/overlays.spec.ts), [route sweep](../../../web/e2e/route-audit.spec.ts), [results](TEST_RESULTS.md) |
| Evidence collection | Used the repository evidence-collector skill to separate verified local results from unrun or unapproved actions. | [Evidence index](../../README.md) |
