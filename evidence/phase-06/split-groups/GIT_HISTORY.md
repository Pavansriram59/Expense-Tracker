# Git History — Phase 13 (Split Groups)

- **Comparison base commit:** `bb970c11a0f22c8602d60de0e2400a5e08c0152d` (`Categories and Budgets screens UI changes`)
- **Commit / Push status:** Uncommitted — awaiting explicit user approval before any `git commit` or `git push`.
- **Pull request:** None / **Not verified**.

## Phase 13 Changed Files (Uncommitted)

### Docs
- `docs/API_CONTRACT.md`
- `docs/DATABASE_SCHEMA.md`
- `DEVELOPMENT_LOG.md`
- `evidence/README.md`
- `evidence/phase-13/{SUMMARY,CODEX_USAGE,MODEL_DECISIONS,TEST_RESULTS,GIT_HISTORY,ARTIFACTS}.md`

### Backend
- `backend/alembic/versions/0018_split_groups.py` (new)
- `backend/app/modules/split_expenses/groups.py` (new)
- `backend/app/modules/split_expenses/models.py`
- `backend/app/modules/split_expenses/schemas.py`
- `backend/app/modules/split_expenses/queries.py`
- `backend/app/modules/split_expenses/service.py`
- `backend/app/modules/split_expenses/router.py`
- `backend/app/api/v1/router.py`
- `backend/tests/test_split_groups.py` (new)

### Web
- `web/src/app/core/api/split-api.ts`
- `web/src/app/core/api/split-api.spec.ts`
- `web/src/app/features/splits/splits.ts`
- `web/src/app/features/splits/splits.html`
- `web/src/app/features/splits/splits.css`

### Android
- `android/app/src/main/java/com/financetracker/domain/splits/SplitLedger.kt`
- `android/app/src/main/java/com/financetracker/data/splits/SplitApi.kt`
- `android/app/src/main/java/com/financetracker/data/splits/RoomSplitRepository.kt`
- `android/app/src/main/java/com/financetracker/presentation/splits/SplitsScreen.kt`
- `android/app/src/test/java/com/financetracker/presentation/splits/SplitsViewModelTest.kt`

## Pre-Existing Unrelated Uncommitted Files (Not Modified by Phase 13)
- `android/app/src/main/java/com/financetracker/data/planning/RoomPlanningRepository.kt`
- `android/app/src/main/java/com/financetracker/presentation/planning/BudgetsScreen.kt`
- `android/app/src/main/java/com/financetracker/presentation/theme/FinanceTheme.kt`
- `android/app/src/main/java/com/financetracker/presentation/theme/FinanceTypography.kt`
- `android/app/src/main/res/font/`
- `android/app/src/main/res/values/strings.xml`
- `android/app/src/test/java/com/financetracker/presentation/theme/FinanceThemeTest.kt`
