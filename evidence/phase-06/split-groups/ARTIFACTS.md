# Artifacts — Phase 13 (Split Groups)

| Artifact | Path / Source | What it demonstrates |
| --- | --- | --- |
| API & schema specs | `docs/API_CONTRACT.md`, `docs/DATABASE_SCHEMA.md` | Contract-first split groups design and invariants |
| Alembic migration | `backend/alembic/versions/0018_split_groups.py` | Additive tables, nullable `split_bills.group_id`, downgrade guard |
| Backend split tests | `backend/tests/test_split_groups.py` | Pure status transition unit tests and PostgreSQL integration test suite |
| Web Karma test | `web/src/app/core/api/split-api.spec.ts` | Verified HTTP contracts for group CRUD, membership, and explicit `group_id: null` |
| Android ViewModel test | `android/app/src/test/java/com/financetracker/presentation/splits/SplitsViewModelTest.kt` | Verified idempotent cash key retention, group workspace state, and sign-out clearing |
| Screenshots / live demos | **Not verified** | No live browser or Android device screenshots captured in this phase |
