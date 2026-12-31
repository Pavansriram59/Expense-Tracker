# Phase 13 — Split Groups Summary

- **Phase:** 13 — Full Split Groups (Backend, Web, Android)
- **Base revision:** `bb970c11a0f22c8602d60de0e2400a5e08c0152d` (uncommitted working tree; unrelated pre-existing modifications exist in `BudgetsScreen.kt`, `RoomPlanningRepository.kt`, `FinanceTheme.kt`, `FinanceTypography.kt`, `res/font/`, `strings.xml`, `FinanceThemeTest.kt`)
- **Status:** Implemented and locally verified (unit tests, lint, typecheck, web build, Android debug unit test); live PostgreSQL integration tests and device/browser E2E acceptance remain open.

## Problem & Differentiator

Previously, the split ledger only supported flat, individual `SplitBill` records linked to friends. Users organizing trips or shared households could not group expenses, track per-group status, or see completed groups summarized as cards in Settlement history. This phase adds full owner-scoped split groups while keeping FastAPI authoritative for every balance and status calculation, preserving ungrouped splits with zero breaking changes, and keeping contacts strictly manual (no `READ_CONTACTS` permission).

## Implemented Functionality

1. **Contract-first documentation:** Updated `docs/DATABASE_SCHEMA.md` and `docs/API_CONTRACT.md` before code changes.
2. **Backend (FastAPI + Alembic):**
   - Additive migration `backend/alembic/versions/0018_split_groups.py` (`split_groups`, `split_group_members`, nullable `split_bills.group_id`).
   - Models, Pydantic v2 schemas, pure `compute_group_summary` helper, `SplitGroupService`, and `/api/v1/split-groups` router.
   - Server-computed `empty` / `active` / `settled` status, currency-keyed `total_gross` and `total_outstanding`, and `settled_at`.
   - Optimistic concurrency (`version`), owner isolation, archived-group guard, `MEMBER_NOT_IN_GROUP` validation, `GROUP_MEMBER_HAS_DEBT` removal guard, and omitted-vs-explicit-`null` `group_id` handling on `PATCH /splits/{id}`.
3. **Web (Angular 20 standalone):** Typed `SplitGroup` API client, active group management UI, optional group filter in allocation editor, group badges on bills, and expandable `<details>` settled group cards in Settlement history.
4. **Android (Kotlin / Compose / Hilt / Room):** Backward-compatible domain/wire models (`groups` default empty list, `ignoreUnknownKeys = true`), `JsonObject` requests preserving omitted vs explicit `null`, group/member sheets, optional group chips in `AllocationDialog`, group badges, and expandable settled group cards in Settlement history.

## Unresolved / Open Work

- Live PostgreSQL execution of `test_group_lifecycle_ownership_and_guards`, `test_omitting_group_id_on_edit_preserves_existing_group`, and `test_delete_friend_and_group_guards` (`TEST_POSTGRES=1`), plus `alembic upgrade head` / `downgrade` rehearsal on PostgreSQL.
- `web/DESIGN.md` does not exist in this repository; existing CSS/Spartan conventions were reused without creating a replacement design file.
- Visual/interactive browser and physical Android device acceptance of the Option 3 Splits screen, Friend Details (Concept 2), Group Chat timeline, Group Details screen, and delete confirmation dialogs.
- Git commit and push await explicit user approval.
