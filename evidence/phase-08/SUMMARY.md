# Phase 08A — Budgets, savings goals and analytics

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
