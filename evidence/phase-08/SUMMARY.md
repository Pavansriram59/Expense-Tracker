# Phase 08 — Financial planning and recurring payments

- **08A:** Budgets, savings goals and analytics were verified locally and published on `develop` in `065e34666540e879f1489484aa9033711cb6398f`. See the original [08A validation](TEST_RESULTS.md).
- **08B:** [Recurring payments and reminders](8b/SUMMARY.md), with [validation](8b/TEST_RESULTS.md), [Codex use](8b/CODEX_USAGE.md), [model decisions](8b/MODEL_DECISIONS.md), [Git history](8b/GIT_HISTORY.md) and [artifacts](8b/ARTIFACTS.md).

Full Phase 08 acceptance is still open pending Android device end-to-end and notification verification.

## Original Phase 08A closeout

Phase 08A extends the [confirmed ledger and import reconciliation](../phase-07/SUMMARY.md) into financial planning. It addresses the Budget Conscious persona in the [requirements](../../docs/REQUIREMENTS.md): users should see what they personally spent, not what they paid on behalf of friends or how many bank alerts the payment generated.

**Status:** Implemented and locally verified with PostgreSQL, an integrated browser and Android JVM tests/builds. Device instrumentation was not run.

| Acceptance area | Implementation and evidence |
| --- | --- |
| Monthly budgets | Owner-scoped CRUD; exact ledger category and currency; utilization, remaining limit, optional threshold, overspending. [Contract](../../docs/API_CONTRACT.md#7-budgets--goals-endpoints-phase-08a) · [PostgreSQL workflow](../../backend/tests/test_finance_planning.py) |
| Savings goals | Owner-scoped CRUD, optional due date, retry-safe contributions with history, remaining target and completion; no account or expense movement. [Implementation](../../backend/app/modules/savings_goals/service.py) |
| Analytics | One canonical UTC query supplies dashboard, spending and budget totals. The report compares months and categories and includes budget and current goal snapshots. [Canonical query](../../backend/app/modules/transactions/financial_totals.py) |
| Clients | The live Angular budget route uses FastAPI; dashboard links to date-range analytics using the existing chart renderer. Android uses existing sessions, Retrofit/Hilt and the owner-keyed encrypted Room cache; it displays backend progress and totals. [Architecture](../../docs/ARCHITECTURE.md#97-phase-08a-financial-projections-and-planning) |
| Verification | See [observed results and remaining gaps](TEST_RESULTS.md). No live mailbox or real financial data was used. |

**Boundaries:** In-app warnings only; no push notifications. No implicit currency conversion. Android requires connectivity to modify plans. Pending refund and reversal observations still require the existing ledger handling; a recorded split refund restates the original month. Recurring payments, bill reminders, Phase 08B and Phase 09 were not started. Deployment and Git publication are not included in implementation verification.
