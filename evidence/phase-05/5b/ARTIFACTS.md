# Artifacts — Phase 5B

[Live desktop dashboard](dashboard-api.png) — actual Chrome screenshot from the passing Playwright flow. Shows a confirmed synthetic expense and transfer loaded from FastAPI, with the transfer excluded from monthly spending. The PostgreSQL test database used an isolated schema. No real user data or authentication credentials appear in the screenshot.

Reproduce with the [live browser test](../../../web/e2e-live/integration.spec.ts) and the [README](../../../README.md#web-application). No deployed preview or CI run was recorded.
