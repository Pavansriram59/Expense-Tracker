# Assistant Usage — Phase 13 (Split Groups)

> Note: This session ran in **Antigravity** (not Codex CLI). Per evidence honesty rules, assistant tool usage is attributed strictly to verified session actions.

| Lifecycle stage | Activity & tool usage | Outcome |
| --- | --- | --- |
| Inspection & design | Read `AGENTS.md`, `docs/API_CONTRACT.md`, `docs/DATABASE_SCHEMA.md`, `DEVELOPMENT_LOG.md`, and existing split modules across `backend/`, `web/`, and `android/`. | Mapped exact file boundaries, naming conventions (`user_id`, `split_bills`, `GUID`), and migration chain (`0017_standing_budgets` -> `0018_split_groups`). |
| Contract-first docs | Edited `docs/DATABASE_SCHEMA.md` and `docs/API_CONTRACT.md`. | Documented additive tables, endpoints, error codes, and server-computed status rules before implementation. |
| TDD backend tests | Wrote `backend/tests/test_split_groups.py` and ran `pytest` before creating `groups.py`. | Observed expected `ModuleNotFoundError` red failure before implementing `groups.py`. |
| Backend implementation | Created `0018_split_groups.py` and `groups.py`; updated `models.py`, `schemas.py`, `queries.py`, `service.py`, `router.py`, and `api/v1/router.py`. | Clean ruff check and passing pure unit tests for status transitions. |
| Web implementation | Updated `split-api.ts`, `split-api.spec.ts`, `splits.ts`, `splits.html`, `splits.css`. | Passed `typecheck`, `lint`, `ng build`, and Karma `split-api.spec.ts` (`3/3`). |
| Android implementation | Updated `SplitLedger.kt`, `SplitApi.kt`, `RoomSplitRepository.kt`, `SplitsScreen.kt`, and `SplitsViewModelTest.kt`. | Initial incremental Kotlin compile failed due to stale incremental cache; rerun with `-Pkotlin.incremental=false` passed `BUILD SUCCESSFUL`. |
| Evidence & dev log | Updated `DEVELOPMENT_LOG.md`, `evidence/phase-13/*`, and `evidence/README.md`. | Prepared complete evidence package awaiting explicit Git approval. |
