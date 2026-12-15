# Phase 08A artifacts

| Artifact | What it can substantiate |
| --- | --- |
| [PostgreSQL finance integration test](../../backend/tests/test_finance_planning.py) | Budget/goal mutation, threshold and overspend, exact personal spending, receipts/reversals, refunds, candidate exclusion, provider deduplication, UTC filtering and user isolation. |
| [Angular browser test](../../web/e2e-live/planning.spec.ts) and [Angular adapter tests](../../web/src/app/core/api/planning-api.spec.ts) | Browser workflow and HTTP contract. See the [run record](TEST_RESULTS.md) for which assertions executed. |
| [Android JVM planning test](../../android/app/src/test/java/com/financetracker/presentation/planning/PlanningViewModelTest.kt) | Exact response decoding, cached progress, retry and session isolation. |
| [API and schema](../../docs/API_CONTRACT.md#7-budgets--goals-endpoints-phase-08a) · [migration](../../backend/alembic/versions/0013_financial_planning.py) | Reproducible API contract and persistence definition. |

No production data, signed-release distribution, or device instrumentation is evidenced here. Build results and any browser verification limitations are recorded separately in [TEST_RESULTS.md](TEST_RESULTS.md).
