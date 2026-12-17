# Phase 08B — Recurring payments, bill reminders and final integration

**Status:** Implemented and verified with PostgreSQL, Angular browser workflows and Android JVM checks. Full Phase 08 acceptance remains open: no Android device or emulator was available to run the end-to-end flow or observe notification delivery. No Phase 09 work was started.

| Acceptance area | Evidence |
| --- | --- |
| Calendar scheduling | Daily, weekly, monthly and yearly income/expense rules, UTC date boundaries and anchor-preserving month/leap handling. Schedule CRUD, pause/resume and terminal cancellation preserve history. |
| Safe processing and reconciliation | Authenticated, bounded sync materializes expectations without writing money. Owner locking, unique dates, stable occurrence IDs, and confirmation replay prevent duplicate postings. Uncertain candidate matches use the existing review flow. |
| Bills and reminders | Owner preferences and per-rule lead time; upcoming/due/overdue/paid states; unique dismissal and local notification tags. No server push or background Android delivery. |
| Integration | Existing Phase 08A budgets, goals and analytics remain authoritative. The live browser flow exercised a budget, an imported scheduled payment, a savings contribution and real category totals. PostgreSQL covered both SMS and Gmail provenance with synthetic provider inputs. |
| Device acceptance | Android debug APK built, signed and checked; no device test or OS notification claim. |

The intended user can prepare for bills without mistaking expected payments for actual spending. The implementation extends the [Phase 08A financial model](../SUMMARY.md) and the [requirements](../../../docs/REQUIREMENTS.md). See [test results](TEST_RESULTS.md) for exact checks and verification boundaries.
