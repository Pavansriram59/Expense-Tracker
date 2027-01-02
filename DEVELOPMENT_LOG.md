# Development Log

> Reverse-chronological log of significant changes, decisions, and milestones.  
> Add an entry for every PR or notable session.

---

## 2027-01-02 — Opt-in SMS Auto-Scan, Hardened OTP/Sensitive Filtering & Settings Rescan Row

**Scope:** docs, android, backend

- **Play-policy & manifest (`AndroidManifest.xml`):** Declared `<uses-feature android:name="android.hardware.telephony" android:required="false" />`, `READ_SMS`, `RECEIVE_SMS`, and exported `SmsAlertReceiver` protected by `android.permission.BROADCAST_SMS` for `android.provider.Telephony.SMS_RECEIVED`, with an inline Google Play restricted-permission policy note recommending a flavor/manifest overlay for Play Store builds without SMS policy approval.
- **Opt-in preferences & permission UX (`SmsIngestionPreferences.kt`, `SmsPermissionFlow.kt`, `strings.xml`, `LedgerScreen.kt`, `MainActivity.kt`):** Added private `SharedPreferences("sms_ingestion")` tracking `auto_scan_enabled` (default `false`), `disclosure_accepted`, and `last_scan_submitted` with a `StateFlow` change listener so `LedgerScreen` and `ProfilePreferences` stay in sync. Added `rememberSmsPermissionRequester` with an explicit privacy disclosure dialog, `RequestMultiplePermissions` (`READ_SMS` + `RECEIVE_SMS`), permanent-denial **Open Settings** redirect dialog, and `Lifecycle.Event.ON_RESUME` permission refresh.
- **Profile Settings (`ProfilePreferences.kt`, `ProfileSettingsTest.kt`, `LedgerViewModel.kt`):** Added `SettingsGroupDivider` + **Rescan SMS inbox** row (`InboxTrayIcon`, status pill for `Scanning` / `Permission off`, subtitle for signed-out / scanning / permission off / last scan summary) directly under **Gmail connection**, plus an **Auto-scan incoming SMS** `Switch` row below it. Tracked `smsScanning` and `smsLastSummary` on `LedgerState` without changing `LedgerViewModel`'s constructor.
- **Real-time receiver, sender pre-filter & unified dedupe (`SmsAlertReceiver.kt`, `SmsInbox.kt`, `SmsCandidateIngestion.kt`, `DailyIngestionSyncWorker.kt`):**
  - Added pure `isLikelyTransactionalSender(address)` filtering out obvious 10+ digit/E.164 personal phone numbers while preserving alphanumeric bank/UPI headers and short numeric codes (including emulator shortcodes). Queried `ADDRESS` ephemerally in memory only.
  - Added pure `assembleMultipartMessages(parts)` (per-sender PDU concatenation), `processIncomingSmsParts(...)` (guarded on opt-in, permission, and active session), and `@AndroidEntryPoint SmsAlertReceiver` using `goAsync()` on `Dispatchers.IO` with zero raw SMS or sender logging.
  - Added `canonicalSmsFingerprint(...)` so real-time `SMS_RECEIVED`, daily 7-day backfill, and manual **Import SMS** / **Rescan SMS inbox** deduplicate to the same `cached_sms_candidates` row.
  - Gated `DailyIngestionSyncRunner`'s SMS sync on `smsPreferences.isAutoScanEnabled()`.
- **Hardened sensitive-info filtering (`SmsAlertParser.kt`, `gmail_parser.py`, `ingestion_cases.json`):** Expanded `Skip`/`_SKIP` regex in lockstep across Android and backend to reject `passcode`, `login code`, `security code`, `auth(entication|orization) code`, `secret code`, `2FA`, `two-factor`, `MPIN`, `TPIN`, `UPI PIN`, `ATM PIN`, `card PIN`, `CVV`, `CVC`, and `do not share (this|your) (otp|code|pin|password)`. Added 17 synthetic skip fixtures (verified failing before the regex change, then passing) plus full account/card masking assertion in `SmsAlertParserTest.kt`.
- **Verification:**
  - Backend: `backend\.venv\Scripts\pytest.exe backend/tests/test_gmail_parsing.py -q` (`56 passed in 0.15s`); `ruff check` (`All checks passed!`).
  - Android: `.\gradlew.bat :app:testDebugUnitTest --offline --no-daemon "-Pkotlin.incremental=false"` (`BUILD SUCCESSFUL in 1m 37s`). Physical-device / emulator live SMS broadcast & Play Store policy approval are not verified in this environment.

## 2027-01-02 — Tighter Merchant Extraction & Delete-All Transactions Testing Reset

**Scope:** docs, backend, web, android

- **Merchant extraction (`gmail_parser.py`, `SmsAlertParser.kt`, `ingestion_cases.json`):** Added `under`/`through` stop words and trailing `(?:under|via|through) upi` stripping so `"INTRCITY under UPI"` resolves to `"INTRCITY"`; expanded `_NOT_PARTY`/`NotParty` to reject email footer/support copy (`"support you in every step of the way"`, `"help you"`, `"customer care"`, `"disclaimer"`, `"unsubscribe"`, etc.). Added synthetic test cases covering both patterns.
- **Delete-all transactions reset (`API_CONTRACT.md`, `service.py`, `router.py`, tests):** Added owner-scoped `DELETE /api/v1/transactions` clearing the caller's transactions, candidates (primary/secondary self-FK safe), linked split bills/members/revisions/settlements, clearing recurring occurrence/attempt links, deleting edit receipts/revisions, and resetting owned accounts' `current_balance` to `opening_balance`. Returns `{"deleted_transactions": int, "deleted_candidates": int}`. Preserves accounts, categories, friends, split groups, budgets, goals, learned rules, and other users' data. Added `backend/tests/test_delete_all_transactions.py`.
- **Web (`finance-api.ts`, `transactions.ts`, `transactions.html`):** Added `Delete all` button (live mode only) with destructive confirmation dialog.
- **Android (`Ledger.kt`, `LedgerApi.kt`, `RoomLedgerRepository.kt`, `LedgerViewModel.kt`, `LedgerScreen.kt`, `LedgerViewModelTest.kt`):** Added `Delete all transactions` in the `Transactions` overflow menu with confirmation dialog; refreshes cached ledger and candidate pages after deletion.
- **Verification:** Backend `pytest` (`51 passed, 3 skipped in 7.93s`) & `ruff check` (`All checks passed!`); Web `typecheck`, `lint`, `build` (`0` errors); Android `testDebugUnitTest` (`BUILD SUCCESSFUL in 1m 23s`).

## 2027-01-02 — Fix Gmail/SMS Transaction Date Parsing & Remove Import-Time Fallback

**Scope:** backend, android

- **Root cause:** (1) `WireCandidate.toDomain()` in Android `LedgerApi.kt` fell back to `createdAt` (Gmail sync time) whenever `facts.timestamp` was `null`, stamping all undated rows with the exact import timestamp (`JAN 1, 2027 · 10:59 PM`). (2) `gmail_parser.py` and `SmsAlertParser.kt` required an explicit `HH:MM IST` suffix, leaving real bank alerts like HDFC's `on 29-12-26` or `on 29-12-26 at 14:35:00` with `timestamp = null`.
- **Backend & Android parser fix (`gmail_parser.py`, `SmsAlertParser.kt`, `ingestion_cases.json`):** Made the `IST` suffix optional on date+time patterns and added `on`/`date`-prefixed date-only parsing (midnight IST → UTC) in both parsers while keeping invalid times (e.g., `13:30 PM`) returning `null`. Added cases for `on 29-12-26 at 14:35:00` and `on 29 Dec 2026`.
- **Android display fix (`LedgerApi.kt`, `CandidatePresentationTest.kt`):** Removed the `createdAt` fallback so candidates without an observed transaction date stay blank (`""`) and group cleanly under `UNDATED` instead of displaying the import sync timestamp.
- **Test update (`test_gmail_import.py`):** Updated `test_gmail_sync_creates_unique_accounts_and_uses_upi_payee_name` to verify the two date-bearing UPI emails now auto-post to `/transactions` with their real `2026-12-28T18:30:00Z` date while the dateless card alert remains `PENDING`.
- **Verification:** Backend `pytest backend/tests/test_gmail_parsing.py backend/tests/test_gmail_import.py -q` (`44 passed, 1 skipped in 4.91s`), `ruff check` (`All checks passed!`); Android ingestion/data/presentation transaction unit tests (`BUILD SUCCESSFUL in 55s`).

## 2027-01-02 — Shared Suffix Account Mapping, Low-Confidence Auto-Post & 3-Tier UPI Categorization

**Scope:** docs, backend, web, android

- **Policy & docs:** Updated `AGENTS.md` §10, `docs/API_CONTRACT.md`, and `docs/DATABASE_SCHEMA.md` for shared SMS/Gmail suffix account auto-creation, low-confidence auto-posting with `LOW_CONFIDENCE` / `needs_check = true`, server-side 3-tier categorization, and the `merchant_category_rules` table (`0019_merchant_category_rules`).
- **Backend:**
  - Added `MerchantCategoryRule` in `backend/app/modules/transactions/models.py` and additive migration `backend/alembic/versions/0019_merchant_category_rules.py` (unique on `(user_id, direction, normalized_payee)`, direction check constraint).
  - Added `backend/app/modules/transactions/categorization.py` implementing `normalize_payee()` (preserving `@handle`), keyword rules ported from Android's `TransactionCategorizer`, `resolve_category()` (learned rule → keyword rule → `None`), and `learn_category_rule()` (zero PII logged).
  - Extracted `ensure_suffix_account()` in `backend/app/modules/accounts/service.py` and reused it from both `gmail_import.py` and `reconciliation.py` so SMS-first and Gmail-first imports produce the exact same account and canonical posting.
  - Updated `_maybe_auto_post()` in `reconciliation.py` to auto-post structurally valid independent payments even when `parse_confidence < AUTO_POST_MIN_CONFIDENCE` (attaching `"LOW_CONFIDENCE"` to `reconciliation.reasons`) and assign categories via `resolve_category()`. Unpostable alerts (`refund`/`reversal`, missing `direction`/`timestamp`, missing/archived/ambiguous account) and `POTENTIAL` duplicates remain `PENDING`.
  - Updated `TransactionService._apply_edit()` in `service.py` to upsert a learned rule whenever a user changes a non-transfer transaction's category to a non-empty value.
  - Added `needs_check: bool = False` on `TransactionView` (`schemas.py`), derived from linked source `reconciliation.reasons` in `queries.py` (zero extra DB queries).
  - Added `backend/tests/test_smart_auto_import.py` (SMS-first, Gmail-first, low-confidence `needs_check`, and 3-tier categorization/learning override); updated `test_auto_post.py`, `test_finance_planning.py`, and `test_unified_reconciliation.py` for the updated contract.
- **Web (Angular):**
  - Added `needs_check?: boolean` / `needsCheck?: boolean` in `finance-api.ts` and displayed a compact `Check` warning badge in `transactions.html` for low-confidence auto-posted rows.
- **Android (Kotlin / Compose):**
  - Added trailing optional `needsCheck: Boolean = false` on `Posting` (`Ledger.kt`) and `WirePosting` (`LedgerApi.kt`) — zero Room schema migration needed.
  - Displayed a compact `FinanceBadge("Check", financeColors.warning)` in `CompactTransactionRow` (`LedgerScreen.kt`) for low-confidence auto-posted rows.
- **Verification:**
  - Backend: `pytest backend/tests -q` (`277 passed, 31 skipped in 37.82s`); `ruff check` (`All checks passed!`).
  - Web: `npm --prefix web run typecheck`, `lint`, and `build` (`0` errors).
  - Android: `.\gradlew.bat testDebugUnitTest --no-daemon --offline` (`BUILD SUCCESSFUL in 1m 14s`).

## 2027-01-02 — Split Indicator Icon & Personal Share on Transaction Rows (Option A)

**Scope:** docs, backend, web, android

- **API contract:** Clarified `personal_amount` on `GET /transactions` in `docs/API_CONTRACT.md`: fixed-point decimal string from `split_bills.personal_amount` when linked to a split bill, `null` otherwise, while `amount` remains the gross payment amount.
- **Backend (`schemas.py`, `queries.py`, tests):**
  - Added `personal_amount: Decimal | None = None` to `TransactionView` in `backend/app/modules/transactions/schemas.py` with fixed-point serialization preserving `null`.
  - Added batched owner-scoped `personal_amounts_for(db, owner, ids)` helper in `backend/app/modules/transactions/queries.py` (no N+1 queries) and populated `personal_amount` in both `list_transactions()` and `transaction_view()`.
  - Added `backend/tests/test_split_personal_amount.py` verifying `null` for non-split postings, exact `personal_amount` alongside gross `amount` on list/detail endpoints, and updated share after a split refund.
- **Web (Angular):**
  - Added `personal_amount?: string | null` on `WireTransaction` and `personalAmount?: number | null` on `LedgerRow` in `web/src/app/core/api/finance-api.ts`.
  - Updated `transactions.{ts,html,css}` to display `icons.splits` (`faUsers`) and `· Your share <amount>` subtly **only** when the transaction is linked to a split bill (both live and demo modes), and included `Your share` in live transaction details.
- **Android (Kotlin / Compose):**
  - Added trailing optional `personalAmountMinor: Long? = null` on `Posting` (`Ledger.kt`) and `@SerialName("personal_amount") val personalAmount: String? = null` at the end of `WirePosting` (`LedgerApi.kt`) — zero Room schema migration needed since cached pages are JSON-serialized and existing entries default safely to `null`.
  - Updated `CompactTransactionRow` and `PostingDetails` in `LedgerScreen.kt` to show `SplitBranchIcon` (`14.dp`, primary tint, `"Split transaction"` content description) and `Your share: <amount>` **only** when `posting.personalAmountMinor != null`.
  - Added `android/app/src/test/java/com/financetracker/data/transactions/PostingSplitShareTest.kt` verifying `null`, split `"500.00"`, and legacy cached JSON without `personal_amount`.
- **Verification:**
  - Backend: `pytest backend/tests/test_split_personal_amount.py backend/tests/test_transactions.py -q` (`5 passed, 2 skipped in 2.26s`); `ruff check` (`All checks passed!`).
  - Web: `npm --prefix web run typecheck`, `lint`, and `build` (`0` errors).
  - Android: `.\gradlew.bat testDebugUnitTest --no-daemon --offline` (`BUILD SUCCESSFUL in 1m 13s`).

## 2027-01-01 — Automatic Import Deduplication, Auto-Posting & Unified Needs Review Filter

**Scope:** docs, backend, web, android

- **Policy & contract:** Updated `AGENTS.md` §10 and `docs/API_CONTRACT.md` (§10–§11) to reflect automatic linking of `HIGH_CONFIDENCE` cross-source duplicates as provenance, automatic posting of complete/unambiguous/high-confidence independent imported payments (`AUTO_POST_MIN_CONFIDENCE`, default `0.80`), and unified **Needs review** filtering inside **Transactions** on both Web and Android.
- **Backend (`config.py`, `reconciliation.py`, tests):**
  - Added `AUTO_POST_MIN_CONFIDENCE: float = 0.80` setting in `backend/app/core/config.py`.
  - Extended `stage_observation()` in `backend/app/modules/transactions/reconciliation.py` with `_resolve_auto_post_account()` and `_maybe_auto_post()` so independent imported `payment` observations with known direction, positive amount, timestamp, confidence ≥ threshold, unambiguous active owned account matching suffix + currency, and no ambiguous recurring match auto-post as `CONFIRMED` (`reconciliation: {"method": "AUTOMATIC", "reasons": ["AUTO_POSTED"]}`). High-confidence cross-source duplicates auto-link as `DUPLICATE` provenance (no second transaction created). Potential duplicates, refunds/reversals, low-confidence parses, archived/unmapped/ambiguous accounts, and missing fields remain `PENDING`.
  - Added TDD tests in `backend/tests/test_auto_post.py` covering auto-post + idempotency, Gmail ↔ auto-posted SMS linking, potential duplicate retention, incomplete/adjustment/unmapped/archived/low-confidence retention, and ambiguous account suffixes. Updated `test_equal_amounts_and_adjustments_remain_independent` in `backend/tests/test_unified_reconciliation.py` for the new auto-post contract.
- **Web (Angular):**
  - Deleted `web/src/app/features/review/pending-review.{ts,html,css}` and redirected `transactions/review` and `transactions/review/demo` in `app.routes.ts` to `/transactions?status=needs_review`.
  - Removed the `Pending review` link from `core/shell.ts` and updated links in `dashboard.html`, `connected-accounts.ts`, and `connected-accounts.html` to target `/transactions?status=needs_review`.
  - Added `web/src/app/features/transactions/review-actions.ts` and integrated the **Needs review** status filter, warning badges, and inline actions (`Confirm`, `Edit`, `Find match`, `Confirm shared expense`, `Reject`) into `transactions.{ts,html,css}` for both live API and synthetic demo modes.
- **Android (Kotlin / Compose):**
  - Removed `PendingTransactions` from `Destinations.kt` and `composable<PendingTransactions>` from `FinanceNavigation.kt`; converted `Transactions` to `data class Transactions(val needsReviewOnly: Boolean = false)` so all pending entry points navigate straight to **Transactions** with the **Needs review** filter active.
  - Added inline `Confirmed` / `Needs review` `FilterChip` controls inside `LedgerScreen.kt`, removed the `Pending Transactions` overflow menu action, reused `PendingReviewContent` inline for `Needs review`, updated strings in `strings.xml`, and updated `FinanceNavigationTest.kt`.
- **Verification:**
  - Backend: `pytest backend/tests -q` (`272 passed, 31 skipped in 43.23s`); `ruff check` on changed files (`All checks passed!`).
  - Web: `npm --prefix web run build` (`0` errors); `typecheck` and `lint` (`0` errors).
  - Android: `.\gradlew.bat testDebugUnitTest --no-daemon --offline` (`BUILD SUCCESSFUL in 1m 35s`). Android instrumentation tests (`FinanceNavigationTest`, `PaymentReviewTest`) were updated in source; execution requires an emulator/device (not verified).

## 2027-01-01 — Accounts Click Bug Fix, Option A Account Sheets & Deck Header Action

**Scope:** android

- **Bug fix (all account cards flashing on single tap):** Root cause was `AccountsViewModel.openEdit(id)` setting global `state.busy = true` while refreshing account details, combined with `FinanceCard(..., enabled = !state.busy)` on every card in `AccountList` and no `key(account.id)`. Wrapped each card in `key(account.id)`, removed `enabled = !state.busy` on list cards, and guarded `openEdit` against duplicate taps when `state.value.editor != null`.
- **Option A Account sheets (`AccountsScreen.kt`, `DashboardAccountsSummary.kt`, `FinanceIcons.kt`, `strings.xml`):** Added live gradient mini card preview (`Preview` / `Current`), 4-option icon type chips (`Bank`, `Cash`, `Card`, `Wallet`), paired `Account name` + `Last 4` and `Currency` + `Opening balance` with inline currency symbol prefix, amber `Credit card` negative-balance hint, full-width destructive `Archive account` button with `ArchiveBoxIcon`, balanced `Cancel` / `Save account` footer, and type-specific icons (`BankAccountIcon`, `CashNoteIcon`, `CreditCardIcon`, `WalletIcon`) in `AccountList`.
- **Dashboard savings deck header (`DashboardAccountDecks.kt`, `MainActivity.kt`):** Replaced **`+ Add`** above `SavingsAccountsDeck` with **`View all`** navigating to `Accounts` (keeping `+ Add` on the empty-state card).
- Verified `.\gradlew.bat :app:testDebugUnitTest --tests "com.financetracker.presentation.accounts.*" --tests "com.financetracker.presentation.screens.*" --tests "com.financetracker.presentation.planning.*" --offline "-Pkotlin.incremental=false"` (`BUILD SUCCESSFUL in 49s`).

## 2027-01-01 — Simplify Dashboard Budget Card (Option 2) & Polish Labels

**Scope:** android

- Replaced `MonthlyCashflowCard` (inline ring + 4 duplicate cashflow rows) with ultra-minimal `MonthlyBudgetCard` in `AnalyticsScreen.kt`: `Spent of Budget`, right-aligned `%`, rounded horizontal progress bar, status caption (`remaining` / `Over by` / `No budget set`), and `View insights & trends` CTA.
- Added `remainingText` to `OverallBudgetProgress` and removed unused `CompactBudgetProgressRing` in `SpendingCharts.kt`.
- Added pure `formatMonthChipLabel(monthKey)` (`"2027-01"` → `"Jan 2027"`) for the Dashboard month picker chip while preserving `"YYYY-MM"` internally for queries and the picker sheet.
- Removed `ManageAllAccountsCard` (and unused `onViewAllAccounts` parameter / `manage_all_accounts_prompt` string) from `DashboardAccountDecks.kt` and `MainActivity.kt`.
- Shortened `RecentTransactionsCard` footer button text to **`View all`** in `FinanceScreens.kt` while keeping the descriptive chevron `contentDescription`.
- Added unit tests in `SpendingChartsTest.kt` and `InsightsLogicTest.kt`; verified `.\gradlew.bat :app:testDebugUnitTest --tests "com.financetracker.presentation.screens.*" --tests "com.financetracker.presentation.accounts.*" --tests "com.financetracker.presentation.planning.*" --offline "-Pkotlin.incremental=false"` (`BUILD SUCCESSFUL in 54s`).

## 2027-01-01 — Android Dashboard Redesign (Savings Deck, Cashflow Card, Pending & Upcoming, Credit Cards Deck)

**Scope:** android

- Added pure helper `DashboardAccountsSummary.kt` (`summarizeDashboardAccounts`, `formatCurrencyTotals`, `formatMaskedAccountSubtitle`) separating active liquid accounts (`BANK`, `CASH`, `UPI_WALLET`) from `CREDIT_CARD` accounts with currency-safe rollups, excluding archived accounts and ensuring positive card credit balances do not count as dues or offset other card debt.
- Added modular `DashboardAccountDecks.kt` with `HorizontalPager` carousels and tappable indicator dots: `SavingsAccountsDeck` (Slide 0 `Total savings balance` excluding credit + individual liquid account cards) and `CreditCardsDeck` at the end of the Dashboard screen (empty-state card when none exist, card count pill, `Due` total, and `Manage all accounts & cards` footer). No credit limit, utilization bar, or due date fields were fabricated because the current `Account` model does not store them.
- Added `CompactBudgetProgressRing` in `SpendingCharts.kt` and `MonthlyCashflowCard` in `AnalyticsScreen.kt` (month picker chip, inline `% used` ring with `Spent`/`Income`/`Expenses`/`Net savings`, responsive stacked fallback for narrow screens/large font scales, and `View insights & trends` CTA).
- Reordered `DashboardScreen` in `FinanceScreens.kt` and wired in `MainActivity.kt`: **Savings accounts deck → Monthly cashflow → Recent transactions → Pending & upcoming (renamed from Activity & Insights) → Credit cards deck**.
- Extended `AccountEditor.Create(initialType)` in `AccountsViewModel.kt` and `AccountsScreen.kt` so **+ Add card** pre-selects `Credit card`. Added localized strings/plurals in `strings.xml` and unit tests in `DashboardAccountsSummaryTest.kt`.
- Verified `.\gradlew.bat :app:testDebugUnitTest --tests "com.financetracker.presentation.screens.*" --tests "com.financetracker.presentation.accounts.*" --tests "com.financetracker.presentation.planning.*" --offline "-Pkotlin.incremental=false"` (`BUILD SUCCESSFUL in 1m 26s`).

## 2027-01-01 — Combined Friends Rail + Polished Friends Sheet

**Scope:** android

- Added pure `shouldShowAllFriendsButton(friends, threshold = 5)` helper in `SplitDisplayHelpers.kt` (plus unit tests in `SplitDisplayHelpersTest.kt`) so the `All` button in `FriendsRail` only shows when archived friends exist or active friends reach 5+.
- Replaced the legacy card-based `FriendManagementContent` popup with a polished `Friends` bottom sheet (`+ Add` tonal pill header, `ACTIVE` / `ARCHIVED` sections, sleek `38.dp` avatar rows with balance/badge and chevron `>`). Tapping any row closes the sheet and navigates straight to `FriendDetail(friend.id)`.
- Verified `.\gradlew.bat :app:testDebugUnitTest --tests "com.financetracker.presentation.splits.*" --offline "-Pkotlin.incremental=false"` (`BUILD SUCCESSFUL in 32s`).

## 2027-01-01 — Friend Details (Concept 2), Group Chat → Group Details Flow, and Guarded Delete Endpoints

**Scope:** docs, backend, android, web

- Updated `docs/API_CONTRACT.md` with guarded `DELETE /friends/{id}` (`204`, `409 FRIEND_IN_USE`) and `DELETE /split-groups/{id}` (`204`, `409 GROUP_HAS_BILLS`). No database migration required.
- Implemented `FriendService.delete`, `SplitGroupService.delete`, and both `DELETE` routes in `backend/app/modules/split_expenses/`; added PostgreSQL guard test `test_delete_friend_and_group_guards` in `backend/tests/test_split_groups.py`.
- Added `SplitChange.DeleteFriend` / `SplitChange.DeleteGroup`, Retrofit `Response<Unit>` delete calls with `ensureSuccess` error mapping, crisp line icons (`EditPencilIcon`, `ArchiveBoxIcon`, `TrashDeleteIcon`, `CloseSmallIcon`), and typed routes `FriendDetail`, `GroupChat`, `GroupDetails`.
- Streamlined `SplitGroupCard` (removed `Members` and `View group` buttons; tapping the card navigates to `GroupChat`).
- Added `SplitDetailScreens.kt`: Concept 2 `FriendDetailRoute` (centered hero, `Edit`/`Archive`/`Delete` tiles, `Shared activity`), Updated Concept 1 `GroupChatRoute` (tappable profile header navigating to `GroupDetails`, clean timeline with no bottom action bar), and `GroupDetailsRoute` (centered hero, `Add`/`Edit`/`Archive`/`Delete` tiles, `Members` card with `×` remove, `Transactions & settlements` card), plus confirmation `AlertDialog`s for deletes.
- Added web delete parity in `split-api.ts`, `split-api.spec.ts`, `splits.ts`, and `splits.html`.
- Verified: backend `pytest` (`8 passed, 7 skipped`) & `ruff check` passed; web `typecheck`, `lint`, `ng build`, & `split-api.spec.ts` (`4/4 SUCCESS`) passed; Android `com.financetracker.presentation.splits.*` (`BUILD SUCCESSFUL in 47s`) passed.

## 2027-01-01 — Android Split Expenses Redesign (Option 3: Bento & People Rail + Split Groups)

**Scope:** android

- Redesigned `SplitsScreen.kt` using modular sibling components in `SplitsBentoComponents.kt` and pure helpers in `SplitDisplayHelpers.kt`.
- Added side-by-side **Owed to you** (exact per-currency `BigDecimal` rollup from `Friend.balances`, soft emerald tint) and **You owe** (`₹0.00` placeholder state, soft neutral tint) bento tiles.
- Replaced the stacked friend list with a horizontal `LazyRow` **Friends** rail featuring a dashed `+ Add` button, circular initial avatars with balance subtext and active-debt indicator dot, and a trailing `All` management sheet for Edit/Archive/Restore.
- Upgraded **Split groups** with a `+ New group` tonal pill button, rounded `20.dp` group cards (status pill, member/bill counts, overflow menu for Edit/Archive, `Members` action, and `View group ›` bottom sheet with linked bills, allocations, settlements, refunds, and cash history).
- Removed the always-visible **Split a posted expense** card and pagination controls from the main screen while keeping the `transactionId` handoff from individual transaction details and import review intact.
- Preserved ungrouped active bills and expandable settled group summary cards in **Settlement history**, plus a compact empty-state card (`No settlements recorded yet`) with full bottom scroll padding.
- Added line icons (`ArrowDownLeftIcon`, `ArrowUpRightIcon`, `UsersGroupIcon`, `PersonAddIcon`, `CheckCircleOutlineIcon`, `MoreHorizontalIcon`) in `FinanceIcons.kt` with zero new dependencies.
- Added unit tests in `SplitDisplayHelpersTest.kt`; verified `:app:testDebugUnitTest --tests "com.financetracker.presentation.splits.*" --offline "-Pkotlin.incremental=false"` (`BUILD SUCCESSFUL`).

## 2026-12-31 — Split Groups across Backend, Web, and Android

**Scope:** docs, backend, web, android

- Updated `docs/DATABASE_SCHEMA.md` and `docs/API_CONTRACT.md` first for additive `split_groups`, `split_group_members`, and nullable `split_bills.group_id`.
- Added Alembic migration `backend/alembic/versions/0018_split_groups.py` (`down_revision = "0017_standing_budgets"`) with downgrade guard against dropping linked groups, without modifying existing ungrouped split data.
- Added SQLAlchemy models (`SplitGroup`, `SplitGroupMember`, nullable `SplitBill.group_id`), Pydantic v2 schemas, `SplitGroupService` + pure `compute_group_summary` (`backend/app/modules/split_expenses/groups.py`), and owner-scoped `/api/v1/split-groups` routes. Server dynamically computes `empty`/`active`/`settled` status, currency-keyed totals, and `settled_at`; blocks member removal when outstanding debt exists; and handles omitted vs explicit `null` `group_id` on `PATCH /splits/{id}`.
- Wired split groups into Angular (`web/src/app/core/api/split-api.ts`, `web/src/app/features/splits/{splits.ts,splits.html,splits.css}`) with group creation/editing/archival/membership management, optional group selector in split allocation, group badges on bills, and expandable **settled group summary cards** inside **Settlement history**.
- Wired split groups into Android (`SplitLedger.kt`, `SplitApi.kt`, `RoomSplitRepository.kt`, `SplitsScreen.kt`) with backward-compatible encrypted Room cache defaults (`groups = emptyList()`, `groupId = null`, `ignoreUnknownKeys = true`), `JsonObject` requests preserving omitted vs explicit `null` `group_id`, group/member dialogs, optional group chips in `AllocationDialog`, group badges, and expandable settled group cards inside **Settlement history**.
- Verified: backend `pytest` unit tests (`8 passed, 6 skipped` — PostgreSQL tests skipped without `TEST_POSTGRES=1`) and `ruff check` passed; web `typecheck`, `lint`, `ng build`, and `split-api.spec.ts` (`3/3 SUCCESS`) passed; Android `SplitsViewModelTest` (`BUILD SUCCESSFUL` with `-Pkotlin.incremental=false`) passed. See [Phase 06 split groups evidence](evidence/phase-06/split-groups/SUMMARY.md).

## 2026-12-31 — Standing Total & Category Budgets + Budgets Screen Redesign (Option 2)

**Scope:** docs, backend, android

- Updated `docs/DATABASE_SCHEMA.md` and `docs/API_CONTRACT.md` first for additive `is_standing` and `is_total` fields on `budgets`.
- Added Alembic migration `backend/alembic/versions/0017_standing_budgets.py` (no dropped columns) and extended `Budget` model, `BudgetInput`/`BudgetView` schemas (backward-compatible `false` defaults), and `BudgetService` (`resolve_effective_budgets`, standing carry-forward from `month <= target`, exact monthly overrides, total spending aggregation across all categories, in-place standing updates, and `409 BUDGET_EXISTS` duplicate protection).
- Extended Android `Budget`/`BudgetInput` (`Planning.kt`) and updated `SpendingCharts.kt` (`authoritativeTotalBudget`) so explicit `isTotal` budgets are used without double-counting category limits across the Dashboard ring, Insights donut, and category bar scaling.
- Redesigned `BudgetsScreen.kt` to Option 2: removed the manual Month input box, added a compact `Goals ›` pill in the top bar, separated **Total** (circular progress ring, `Edit total budget`, `Allocated / Unallocated` summary) and **Categories** (color-matched category icon cards + `Add category budget`) into a 2-tab segmented control, and saved new budgets as standing limits without month pickers.
- Added backend test in `backend/tests/test_finance_planning.py` and Android unit tests in `SpendingChartsTest.kt`.

## 2026-12-31 — Matched category colors, budget-% donut legend, and Category Transactions drill-down

**Scope:** android

- Added deterministic per-category chart color mapping (`categoryColorKey`, `categoryChartColor`) in `SpendingCharts.kt` so each category shares the exact same color across donut slices, legend pills, horizontal bars, and the drill-down header.
- Updated `SpendingDonutChart` with `buildCategoryBudgetBreakdown` to calculate percentages against total configured budget (showing a `Remaining budget` row and `used` center label), falling back cleanly to share of total spending when no budget is set.
- Removed percentages from `CategoryBars` rows so percentages appear only in the donut legend section; added trailing chevrons and `onCategoryClick` on both rows and donut slices (`hitTestDonutSlice` polar tap testing) + legend pills.
- Added `CategoryTransactions(category, start, end)` route (`Destinations.kt`, `FinanceNavigation.kt`, `MainActivity.kt`) and `CategoryTransactionsScreen.kt` filtering expense postings for the selected category and range (handling `Uncategorized` `NULL`/blank labels client-side and excluding voided/non-expense entries) without mutating the main `Transactions` tab filter.
- Added unit tests in `SpendingChartsTest.kt` and `CategoryCatalogTest.kt` and localized strings in `strings.xml`.

## 2026-12-31 — Replace manual date and month text inputs with pickers

**Scope:** android

- Created reusable UTC-safe Material 3 picker components in `android/app/src/main/java/com/financetracker/presentation/components/FinanceDatePickers.kt` (`FinanceDateField`, `FinanceMonthField`, `FinanceMonthPickerContent`, and pure conversion helpers) with no new dependencies.
- Replaced all 3 `YYYY-MM` text inputs with the year-stepper + 4×3 month grid picker across Dashboard `Reporting month` (`AnalyticsScreen.kt`), Budgets month filter, and Create/Edit budget (`BudgetsScreen.kt`).
- Replaced all 8 date/timestamp text inputs with `DatePickerDialog` across Insights custom UTC range (`AnalyticsScreen.kt`), Savings goals optional target date (`GoalsScreen.kt`, clearable), Recurring rule start/end dates (optional end clearable) and actual payment date (`RecurringScreen.kt`), Transaction editor date (`LedgerForm.kt`, preserving hidden timestamp via `replaceDateKeepingTime`), and Transaction filters `From`/`To` (`LedgerForm.kt`, clearable and emitting UTC start/end-of-day ISO timestamps).
- Added localized strings in `strings.xml` and unit tests in `FinanceDatePickersTest.kt`.

## 2026-12-31 — Recent transactions category picker and Option 3 Edit transaction redesign

**Scope:** android

- Enabled tappable category icons on the Dashboard **Recent transactions** card (`FinanceScreens.kt`, `MainActivity.kt`) opening `CategoryPickerSheet` directly on Dashboard and updating via `ledgerViewModel.updateCategory(...)`, overlaying pending local edits immediately without navigating away.
- Redesigned `LedgerEditor` (`LedgerForm.kt`) to Option 3: live `EditorPreviewBanner` mirroring a transaction row, 1-tap `Quick category` chip strip (`CategoryCatalog.quickCategoriesFor`) with `All categories ›` sheet trigger (removing the duplicate category text input and standalone currency label), grouped `FinanceCard` with side-by-side `Amount` (inline currency prefix) and `Date` (stacking on narrow/large-font layouts), full-width `Account` dropdown, collapsible `Method & notes`, and full-width `Cancel` / `Save changes` actions.
- Added `hideNavigationBar` / `shouldShowNavigation` in `FinanceNavigation.kt` and wired `ledgerState.panel is LedgerPanel.Editor` from `MainActivity.kt` so both bottom navigation bar and navigation rail hide while editing a transaction.
- Added unit tests in `CategoryCatalogTest.kt` and `FinanceNavigationSelectionTest.kt`.

## 2026-12-31 — Transaction category icons, auto-categorization, picker sheet, and notice auto-dismiss

**Scope:** android

- Added `clearNotice()` to `LedgerViewModel.kt` and a cancellable `LaunchedEffect(state.notice)` auto-dismiss timer (`3.5s`) plus tap-to-dismiss in `LedgerScreen.kt` so transient notices like `"Transaction saved."` disappear automatically while error messages remain persistent.
- Added `CategoryCatalog` and deterministic on-device `TransactionCategorizer` in `android/app/src/main/java/com/financetracker/domain/transactions/CategoryCatalog.kt` covering built-in debit/expense categories (Food & dining, Groceries, Shopping, Transport, Travel, Housing, Bills & utilities, Subscriptions, Health, Entertainment, Education, Other) and credit/income categories (Salary, Freelance, Refund, Cashback & rewards, Interest & dividends, Reimbursement, Other income), aligned with backend defaults.
- Added custom rounded line-stroke icons for every debit/credit category and a red exclamation `UncategorizedAlertIcon` in `FinanceIcons.kt` (reusing `material-icons-core` without new dependencies). Blank or `"Uncategorized"` debit/credit rows display the red exclamation alert; transfers remain uncategorized with `TransferArrowIcon`.
- Prefilled imported candidate categories on review open via `TransactionCategorizer.applyIfUncategorized` without overriding user-entered categories.
- Added `CategoryGlyphBadge` and `CategoryPickerSheet` in `CategoryUi.kt`, wired tappable category icons (48dp touch target, `Role.Button`) on both `Transactions` rows and `PostingDetails` plus a quick picker trigger in `LedgerForm.kt`. Selecting a category persists via `LedgerViewModel.updateCategory` and the existing `ledger.edit` / `PATCH /api/v1/transactions/{id}` flow.
- Added unit tests in `CategoryCatalogTest.kt` and expanded `LedgerViewModelTest.kt`.

## 2026-12-31 — Unify Android Trends, Categories, and Analytics into Insights

**Scope:** android

- Replaced the Dashboard hero card's two segmented pill buttons (`DashboardInsightsSegmentBar`) with a single full-width navigation row (`View trends & analytics →`) in `AnalyticsScreen.kt`, and removed the duplicate **Analytics** row from `ActivityAndInsightsCard` in `FinanceScreens.kt` (retaining **Import review** and **Recurring payments**).
- Unified `DashboardTrends`, `DashboardCategories`, and `Analytics` into one `Insights(val month: String? = null)` route in `Destinations.kt`, `FinanceNavigation.kt`, and `MainActivity.kt` while keeping `Dashboard` highlighted in the bottom navigation bar.
- Built `InsightsRoute` with a compact date-range chip in the header opening a `FinanceSheet` with quick presets (`1M`, `3M`, `6M`, `1Y`) and validated `Custom UTC` inputs, defaulting to the backend's 6-month `PlanningQuery.Report(null, null)` query so `DashboardTrendChart` renders real multi-month data instead of always falling back to `"Sample chart"`.
- Added a 2-tab segmented control (`Trends` | `Categories` only) below the range KPI summary card, plus an always-visible **`Budgets & goals`** card below the tab content that summarizes live budget/goal counts and switches cleanly to the top-level `Budgets` bottom-navigation tab.
- Removed unused `CashFlowChart`, `DashboardTrendsRoute`, `DashboardCategoriesRoute`, and `AnalyticsRoute` composables; added localized strings and plurals in `android/app/src/main/res/values/strings.xml` and unit tests in `InsightsLogicTest.kt`.

---

## 2026-12-29 — Populate missing dates when reviewing Gmail imports

**Scope:** android, backend

- Extended `backend/app/modules/ingestion/gmail_parser.py` and `android/app/src/main/java/com/financetracker/domain/ingestion/SmsAlertParser.kt` to parse additional timezone-qualified `IST` alert timestamps (`at` separator, 2-digit years, month names, ISO date with `IST`, and 12-hour `AM`/`PM`), with shared synthetic cases in `android/app/src/test/resources/ingestion_cases.json`. Local-only/date-only strings remain `null` in immutable `facts.timestamp` to preserve reconciliation and recurring-matching contracts.
- Updated Android candidate mapping (`LedgerApi.kt`, `Ledger.kt`, `LedgerViewModel.kt`, `LedgerForm.kt`) to deserialize `created_at`, normalize timestamps to UTC `Z`, prefill `Date and time (UTC)` from import time when an alert lacks a full timestamp (falling back to current UTC time only for pre-refresh local caches missing `created_at`), and display a helper note indicating the date can be adjusted before posting.
- Added shared Android timestamp helpers (`LedgerTimestamps.kt`) so the transaction review/edit form displays only the `YYYY-MM-DD` date input while keeping the time (`h:mm AM/PM`) preserved in state (hidden from the form), and displays `YYYY-MM-DD · h:mm AM/PM` across transaction summaries, details, pending cards, and import search results.
- Updated `gmail_parser.py` and `SmsAlertParser.kt` to extract UPI payee display names (or UPI IDs when no display name is present) and ignore bank sender names such as `HDFC Bank`.
- Updated `gmail_import.py` to automatically create unique zero-balance `BANK`/`CREDIT_CARD` accounts per `(currency, 4-digit suffix)` when Gmail transactions are fetched, and updated Android (`LedgerApi.kt`, `Ledger.kt`, `LedgerForm.kt`, `GmailSyncViewModel.kt`) to refresh accounts after sync and auto-select the matching account in the review dropdown.
- Allowed editing `opening_balance` on active accounts (`PATCH /api/v1/accounts/{id}`) with automatic recomputation of `current_balance` from all confirmed (non-voided) transactions under the owner lock, and removed the `INSUFFICIENT_FUNDS` overdraft block in `postings.py`. Updated Android (`Accounts.kt`, `AccountApi.kt`, `RoomAccountRepository.kt`, `AccountsScreen.kt`) and Web (`finance-api.ts`, `accounts.ts`) account edit forms to edit opening balance anytime.
- Left `web/` review queue untouched so its explicit `Date unknown` review cue and unit test behavior remain unchanged.

## 2026-12-28 — Android debug APK default Render API URL

**Scope:** android, docs

- Updated the Android `debug` default `API_BASE_URL` in `android/app/build.gradle.kts` to `https://truespend-zez7.onrender.com/api/v1/` (local HTTP overrides via `FINANCE_DEBUG_API_BASE_URL` remain supported).
- Increased OkHttp timeouts in `NetworkModule.kt` (30s connect, 60s read/write) to accommodate Render free-tier cold starts.
- Restored `android/gradle/wrapper/gradle-wrapper.properties` from Gradle 9.7.1 back to Gradle 8.13 to restore compatibility with AGP 8.11.1 (`InternalProblems` sync failure).
- Configured default `FINANCE_GMAIL_ANDROID_HOST` to `truespend.pavansriram08.workers.dev` and added `web/src/.well-known/assetlinks.json` (served via `web/angular.json`) for the debug APK's Android App Link.
- Added an unguarded `/gmail` return-to-app bridge page in `web/src/app/features/auth/gmail-return.*` (preserving the OAuth proof fragment via an Android `intent://` extra) and navigated Android back to `Dashboard` automatically after Gmail connects.
- Switched the `/gmail` bridge button to the `truespend://gmail#...` return scheme (with matching Android intent filter) to avoid Chrome redirecting `intent://` HTTPS links to Google Play Store ("Item not found") and support both debug and release package IDs.

## 2026-12-27 — Local development quick start

**Scope:** docs

- Updated the setup guide for Windows PowerShell and macOS/Linux, including local credentials, PostgreSQL readiness, migrations, and starting the web and Android clients. No application code changed.

## Format

```
## YYYY-MM-DD — <Short Title>
**Author:** <name or alias>
**Scope:** android | backend | web | docs | infra | all

### What changed
- Bullet points describing what was done.

### Decisions made
- Any architectural or design decisions taken and the reasoning.

### Next steps
- What comes next.
```

---

## 2026-12-25 — UI/UX Phase 10: Accounts workspace

- Redesigned Accounts with Spartan Card and Skeleton slots, responsive account cards, type icons, masked suffixes and balance-first typography.
- Separated active asset balances and card liabilities by currency without changing any source balance, account API, or balance calculation. Archived accounts retain their balance and history.
- Moved details, edit, and archive into the existing Spartan Dropdown Menu; archive uses an Alert Dialog with Cancel focused first. See [phase verification](evidence/phase-10/ui-ux/TEST_RESULTS.md).

## 2026-12-25 — UI/UX Phase 09: Transactions ledger and back navigation

- Reworked the Transactions ledger using the existing Spartan Helm Table, Badge, and Dropdown Menu, with compact filters, readable calendar dates, signed amounts, and a stacked narrow layout.
- Preserved filtering, API paging, and transaction actions. Void now opens a Spartan Alert Dialog with Cancel initially focused. Replaced existing return links with a shared Font Awesome back arrow that uses the same route destinations.
- See [phase verification](evidence/phase-09/ui-ux/TEST_RESULTS.md). No backend, financial calculation, API contract, or chart changes.

## 2026-12-25 — UI/UX Phase 08: Pending review queue

- Reworked the queue with Spartan Helm Table and Badge slots, right-aligned amounts, a sticky desktop header and stacked rows on narrow screens. Removed the dedicated Review column: only flagged payments show a warning badge; parse confidence remains available in the payment tooltip.
- Moved secondary decisions into a Font Awesome ellipsis and Spartan Dropdown Menu. Reject now uses Spartan Alert Dialog defaults, focusing Cancel before any destructive action.
- Preserved draft editing, confirmation, duplicate linking and split handoff. See [phase verification](evidence/phase-08/ui-ux/TEST_RESULTS.md).

## 2026-12-25 — UI/UX Phase 07: Spartan tooltip and dropdown interactions

- Applied one shared Helm tooltip skin to the top bar and compact desktop sidebar. Spartan Brain still owns the portal, focus/hover, viewport fallback and arrow side; the skin adds compact theme-aware styling and click/Escape dismissal.
- Enabled built-in outside-pointer dismissal for the shared Select Popover, including a second trigger click and switching to another dropdown. Closed Select and profile-menu overlays on router navigation without changing form, filter or API state.
- Preserved Font Awesome, ECharts/Bklit visualizations and the supplied design reference. See [overlay validation](evidence/phase-07/ui-ux/TEST_RESULTS.md) for the desktop and touch checks.

## 2026-12-24 — Phase 11 follow-up: TrueSpend on Cloudflare Workers

- Replaced Cloudflare Pages routing with Workers Static Assets, including native SPA fallback. Moved the existing Render API proxy into the Worker entry point; only API paths invoke it first, preserving first-party authentication.
- Added a TrueSpend web manifest and explicit Wrangler preview/deploy scripts. No Android, FastAPI, or database code changed and no deployment was started. See the [Workers runbook](docs/CLOUDFLARE_WORKERS_DEPLOYMENT.md).
- Verified Linux and Windows builds, a Wrangler dry run, the local Worker’s SPA fallback and Render API forwarding, and local sign-in, CORS, and mocked Gmail regressions. See [Phase 11 validation](evidence/phase-11/truespend-workers/TEST_RESULTS.md).

## 2026-12-24 — Phase 11 follow-up: TrueSpend branding and Cloudflare Pages

- Updated Angular titles, navigation, account copy, and the Android launcher and sign-in name to TrueSpend without changing application identifiers, visual assets, authentication or the Android Gmail App Link.
- Prepared the existing Angular SPA for Cloudflare Pages. An API-only Function forwards the existing relative API prefix to Render, preserving the first-party browser session and leaving static routes on Pages. FastAPI and database configuration code are unchanged.
- See the [Cloudflare Pages runbook](docs/CLOUDFLARE_PAGES_DEPLOYMENT.md) and [validation record](evidence/phase-11/truespend-pages/TEST_RESULTS.md). No hosted changes were made.

## 2026-12-24 — Phase 11 follow-up: Supabase production default

- When `DB_PROVIDER` is omitted in production, FastAPI and Alembic now select Supabase. Existing Neon deployments must explicitly set `DB_PROVIDER=neon` before deploying this change if they are not ready to switch. Local Compose is unchanged; no deployment, migration, or data transfer was performed.

## 2026-12-24 — Phase 11 enhancement: Supabase PostgreSQL alternative

- Added startup-only PostgreSQL provider selection shared by FastAPI and Alembic. Neon remains the production default; Supabase accepts direct or session endpoints with verified TLS. Local Compose explicitly selects its existing database.
- Preserved the migration chain, auth, Gmail, and financial behavior. Added configuration and outage regression tests and a [controlled cutover runbook](docs/DATABASE_PROVIDER_SWITCHING.md). No production connection, provisioning, data transfer, or switch was performed.
- Verified all 16 migrations and a local dump/restore rehearsal on disposable PostgreSQL; 269 backend tests passed (one skipped). See [enhancement evidence](evidence/phase-11/provider-switching/TEST_RESULTS.md).

## 2026-12-23 — Phase 11: Render and Neon deployment preparation

- Reused the backend image and ASGI entry point with dynamic port binding, one worker, and graceful shutdown. Local Compose was not changed by this phase.
- Added verified PostgreSQL TLS, conservative production pooling, an explicit direct Alembic connection, and production configuration checks. No schema revisions or automatic migration were added.
- Preserved Angular's first-party refresh cookie behind a separate hosting proxy, Android's build-time HTTPS configuration, and existing Gmail OAuth, token storage, and user-initiated sync.
- Verified 258 backend tests on disposable PostgreSQL (one skipped), all 16 Alembic revisions, verified TLS and stale-connection recovery, production-mode startup, and the Angular build. Docker was unavailable, so the image build remains unverified.
- See the [deployment runbook](docs/DEPLOYMENT.md) and [Phase 11 evidence](evidence/phase-11/SUMMARY.md) for rollout steps, verification, and Free-tier limits. No cloud resources were provisioned or deployed, and no production database was changed.

## 2026-12-19 — Phase 2C enhancement: AES-256-GCM default

- Made AES-GCM the default selection in settings and kept Google Cloud KMS explicitly selectable through the same HTTP and worker factory.
- Preserved the existing provider implementation and keyring validation. Gmail-enabled startup requires provisioned keys; no key is generated during startup.
- Documented explicit Cloud KMS pinning before upgrading existing deployments, controlled disconnect/reconnect, and a proposed separately authorized KMS-to-AES conversion. The configured database refused connection; no credential migration occurred. [AES-GCM guide](docs/AES_GCM.md) · [Phase evidence](evidence/phase-02/2c/aes-default/SUMMARY.md)

---

## 2026-12-19 — Phase 2C enhancement: optional AES-256-GCM

- Added an opt-in async AES-256-GCM provider using the existing factory and credential bindings. Google Cloud KMS remains the default.
- Validated secret keyrings at startup, authenticated version and key ID metadata, and supported rotation by retaining old keys. The schema, clients and Gmail business logic are unchanged.
- Updated the legacy audit to identify AES ciphertext and prevent the AWS conversion tool from treating it as legacy data. The configured database remained unreachable; no live provider switch or credential migration was attempted. [AES-GCM setup](docs/AES_GCM.md) · [Phase evidence](evidence/phase-02/2c/aes-gcm/SUMMARY.md)

---

## 2026-12-18 — Phase 2C enhancement: Google Cloud KMS

- Introduced a shared authenticated encryption interface and wired Google Cloud KMS into Gmail OAuth, token renewal, revocation and background synchronization.
- Preserved PostgreSQL columns and the public API. Versioned ciphertext retains record-specific authenticated data and verifies RPC integrity.
- Added a read-only legacy audit and an explicitly invoked, resumable AWS-to-Google re-encryption procedure. The configured local database was unreachable, so existing records remain unverified. [Setup and migration](docs/GCP_KMS.md) · [Phase evidence](evidence/phase-02/2c/gcp-kms/SUMMARY.md)

---

## 2026-12-14 — Phase 4B Transaction Management and Source Attribution

- Added owner-scoped ledger CRUD via confirmed postings, versioned edits and non-destructive voids, plus atomic transfers and idempotent posting keys.
- Extended normalized candidates with review, rejection, confirmation and explicit duplicate association. Kept original observations and amounts alongside append-only ledger revisions.
- Added Android transactions, transfers and pending review backed by Retrofit and encrypted Room pages. No provider reads, splits, offline write queue, or Phase 5 work. [Phase evidence](evidence/phase-04/4b/SUMMARY.md)

---

## 2026-12-13 — Phase 4A Account Management

- Added authenticated FastAPI account creation, listing, detail, metadata editing and idempotent archiving, with a PostgreSQL migration and owner-scoped queries.
- Added Android sign-in for Accounts, encrypted Room caching and Compose account forms. Mutations require the API; cached positions can be read after sign-in. Card balances remain separate from cash.
- Defined immutable opening positions, fixed-point money, and the expected impact of future transactions and transfers without implementing either. [Phase evidence](evidence/phase-04/SUMMARY.md)

---

## 2026-12-13 — Phase 3C Android APK Build and Verification

- Retained separate debug and release identities, public backend URL overrides, and unsigned-by-default release builds. No new app permissions or credentials were added.
- Documented local APK installation, checksum verification, and a future release-signing workflow that keeps private keys and passwords outside source control. [Phase evidence](evidence/phase-03/3c/SUMMARY.md)

---

## 2026-12-13 — Phase 3B Android UI Foundation and Navigation

- Added a shared Material 3 light/dark theme, design tokens, reusable controls and feedback states, and synthetic Compose previews.
- Added typed bottom-tab navigation and placeholder screens for the five tabs, Connected Accounts, Gmail connection, synchronization status, and Pending Transactions. No connection, import, or synchronization behavior is enabled.
- Added Compose instrumentation tests for tabs, nested navigation, back, and theme switching. [Phase evidence](evidence/phase-03/3b/SUMMARY.md)

---

## 2026-12-13 — Phase 3A Android Project Foundation

- Initialized the standalone Android Studio project with Gradle Kotlin DSL, a version catalog, JDK 17, and Android API 28–36 configuration.
- Added the lifecycle-aware Compose/StateFlow shell, Hilt-provided Room and Retrofit/OkHttp infrastructure, and on-demand WorkManager configuration. No financial features, API calls, or background jobs are included.
- Exported the Room v1 schema without domain tables or destructive fallback; SQLCipher/Keystore integration remains required before storing sensitive data. Configured debug-local HTTP and HTTPS-only release.
- Added JVM tests for the initial ViewModel state and network configuration. [Validation and phase evidence](evidence/phase-03/SUMMARY.md)

---

## 2026-12-08 — Phase 2C Gmail OAuth and Connected Account Management

- Added a backend-owned Google authorization code flow with PKCE and separate app-session-bound completion for Angular and Android browser redirects.
- Added connected account and transient authorization tables, encrypted provider credentials through AWS KMS, and implemented refresh and retryable revocation.
- Kept the integration disabled by default. The manual sync endpoint validates authorization and reports that message synchronization is scheduled for Phase 7. [Phase evidence](evidence/phase-02/2c/SUMMARY.md)

---

## 2026-12-08 — Phase 2B Token Lifecycle, Authorization and User Profiles

- Bound access and refresh JWTs to independent login sessions. Refresh rotation and logout use the same PostgreSQL row lock. Replay invalidates the affected session and its outstanding access tokens.
- Added a migration for session state and shared authentication rate counters. Unambiguous legacy refresh families can exchange their opaque credentials once for JWTs.
- Enforced session ownership and reused registration validation for profile edits. The authenticated user supplies the identity for both profile routes.
- Verified the migration with seeded legacy data and exercised lifecycle, ownership, rate limiting, and concurrent refresh against PostgreSQL. [Phase evidence](evidence/phase-02/2b/TEST_RESULTS.md)

---

## 2026-12-08 — Phase 2A Core Authentication

- Hardened the existing FastAPI registration and login flow with Argon2id, a bounded pool of password workers, and upgrades for eligible bcrypt hashes after successful login.
- Added Alembic revision `0004_users_email_lower` to enforce case-insensitive email uniqueness under concurrent registration. Reused the existing UUID user model and account status fields.
- Required an environment-supplied JWT signing key, removed email from newly issued JWT claims, and documented the bearer scheme and validation errors in OpenAPI. Existing clients retain the login response with the refresh token.
- Added API, password, token, and PostgreSQL concurrency coverage. [Phase evidence](evidence/phase-02/TEST_RESULTS.md)

---

## 2026-12-06 — Phase 01 unified ingestion foundation

- Extended the existing FastAPI and PostgreSQL application with a manual pending-candidate endpoint and shared typed adapter, normalization, reconciliation, provenance and ledger boundaries.
- Added migration 0003 for owner-scoped idempotent staging. Pinned SQLAlchemy to the requested 2.0 series and escaped percent signs in Alembic connection configuration.
- Verified the migration round trip and 49 backend tests, including PostgreSQL candidate retries and batch isolation. [Phase evidence](evidence/phase-01/TEST_RESULTS.md)

---

## 2026-12-06 — Gmail transaction import planning update

**Scope:** docs and planning evidence

- Extended the existing Android SMS and manual workflows with planned Gmail linking, historical import, and background synchronization on Android and Angular.
- Defined one review and reconciliation flow across sources. Explicit review replaces the earlier SMS auto-confirm option. The existing gross payment, personal expense, and separate receivable rules apply to every source.
- Clarified the SMS-only privacy boundary so consented Gmail processing can be assessed independently. Restricted-scope eligibility, OAuth verification, security assessment, and retention decisions are release gates.
- Preserved current application code, migration revisions, clients, and competition workflows. Implementation and working demonstrations require separate authorization.
- [Planning evidence](evidence/planning-gmail/SUMMARY.md)

---

## 2026-12-06 — Phase 01 follow-up on develop

- Added backend CI for targeted Ruff checks, runtime dependency auditing, migrations, and pytest.
- Pinned backend dependencies in lock files and excluded local environment files from Docker builds.
- Required Compose secrets from the environment and constructed PostgreSQL URLs with SQLAlchemy so URL-special password characters are escaped.
- Bounded the existing database readiness probe and replaced raw database errors with a stable public message.
- See [Phase 01 evidence](evidence/phase-01/SUMMARY.md) for verification.

---

## 2026-11-18 — Authentication & User Management Implementation

**Author:** Backend Engineer & Software Architect  
**Scope:** backend | auth | users

### What changed
- Implemented `User` model in `app/modules/users/models.py` with unique case-insensitive email indexing, bcrypt password hashing, base currency, and timestamp mixins.
- Implemented `RefreshToken` model in `app/modules/auth/models.py` supporting token family rotation (`family_id`), SHA-256 token hash storage, and explicit revocation.
- Built `app/core/security.py` with bcrypt password hashing (12 rounds), JWT access token generation (15 min lifespan), and cryptographically secure opaque refresh tokens.
- Implemented `AuthService` in `app/modules/auth/service.py` for user registration, authentication, refresh token rotation with token reuse detection, and session revocation.
- Implemented `UserService` in `app/modules/users/service.py` with email uniqueness enforcement, profile retrieval, and profile updates.
- Added OAuth2 Bearer token dependency in `app/api/deps.py` (`get_current_user`, `get_current_active_user`) providing protected endpoint authorization and cross-user data isolation.
- Built REST API endpoints for `auth` (`POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `POST /api/v1/auth/logout`) and `users` (`GET /api/v1/users/me`, `PATCH /api/v1/users/me`).
- Added Alembic migration `0002_create_users_and_refresh_tokens.py` with transactional DDL and composite indexes.
- Added 13 automated tests in `tests/test_auth.py` and `tests/test_users.py` bringing the test suite to 36 passing tests.

### Decisions made
- **Token Family Rotation & Reuse Detection:** Every refresh token exchange marks the previous token as consumed and issues a new pair sharing the same `family_id`. If an already-revoked refresh token is re-submitted (indicating token theft or replay), all tokens in that family are immediately revoked.
- **Hashed Refresh Token Storage:** Refresh tokens are generated as 48-byte URL-safe strings; only their SHA-256 hash is persisted in the database.
- **Strict Data Isolation:** Endpoints such as `/users/me` strictly resolve data for `current_user` extracted from the cryptographically verified JWT subject, preventing unauthorized access across users.

### Next steps
- Implement Account Management (Bank accounts, Credit cards, UPI wallets, Cash) with balance adjustments and transfers.

---

## 2026-11-17 — Backend Foundation & Infrastructure Scaffolding

**Author:** Backend Engineer & Software Architect  
**Scope:** backend | infra

### What changed
- Scaffolded modular monolith architecture under `backend/app/modules/` with 9 isolated domain packages: `auth`, `users`, `accounts`, `transactions`, `categories`, `split_expenses`, `settlements`, `budgets`, and `analytics`.
- Implemented centralized, environment-driven Pydantic v2 configuration in `app/core/config.py` with dynamic URL computation, connection pooling, and CORS origin list parsing.
- Implemented structured JSON logging in `app/core/logging.py` featuring a strict `PIIFilter` that redacts passwords, tokens, auth headers, and credit card numbers.
- Implemented global domain exceptions and RFC 7807-compliant HTTP exception handlers in `app/core/exceptions.py`.
- Implemented `/health` and `/health/db` health-check endpoints in `app/core/health.py` with connection latency measurement and 503 fallback handling.
- Set up SQLAlchemy 2.0 async engine and session management in `app/db/session.py` with `TimestampMixin`, `SoftDeleteMixin`, and `UUIDPrimaryKeyMixin` in `app/db/base.py`.
- Initialized Alembic with async template support, environment variable loading in `alembic/env.py`, and created `0001_initial_baseline` revision.
- Created multi-stage `backend/Dockerfile` and root/backend `docker-compose.yml` orchestrating FastAPI backend and PostgreSQL 16 Alpine.
- Built comprehensive Pytest test suite with 23 passing tests covering app startup, health endpoints, Pydantic settings, exception envelopes, and module status endpoints.

### Decisions made
- **Modular Monolith Packages (`app/modules/`):** Each module encapsulates its own router, service, schemas, and models to maintain clean separation of concerns and prevent cross-boundary leaks before domain features are added.
- **Dynamic Database Driver URLs:** `Settings.async_database_url` defaults to `asyncpg` for high-throughput async FastAPI operations, while `Settings.sync_database_url` strips the async driver for sync database tooling.
- **Strict PII Redaction at Filter Level:** Zero PII is written to console or logs by intercepting all log records through `PIIFilter` before stream formatting.

### Next steps
- Implement Milestone 1: Concrete SQLAlchemy models, schemas, and service logic for Auth (JWT token rotation) and Accounts (Bank, Credit Card, Cash, UPI).

---

## 2026-11-16 — Comprehensive Technical Architecture & Phased Blueprint

**Author:** Senior Software Architect  
**Scope:** docs | all

### What changed
- Completely revised and expanded `docs/REQUIREMENTS.md` with complete functional specifications for Axio-style SMS parsing, split expense accounting, multi-account tracking, offline-first sync, budgets, savings goals, recurring rules, and NFRs.
- Authored `docs/ARCHITECTURE.md` detailing the multi-platform topology (Android Clean Architecture/MVVM + Room SSOT, FastAPI Modular Monolith, Angular 18+ Web), end-to-end Mermaid sequence diagrams for SMS capture, split settlement, offline delta sync, and zero-PII security.
- Authored `docs/DATABASE_SCHEMA.md` with full PostgreSQL 16 table specifications, constraints, `NUMERIC(14,2)` precision, client UUIDv7 keys, indexes, tombstones, and local encrypted Room schema.
- Authored `docs/API_CONTRACT.md` specifying all v1 REST endpoints including JWT family rotation, Accounts, Transactions, Splits, Settlements, Budgets, Analytics, and Delta Sync (`/push` and `/pull`).
- Defined the phased implementation milestones (M0 through M7) with dependencies and strict acceptance criteria.
- Formulated the comprehensive testing strategy covering unit, integration, and UI testing across platforms.

### Architectural Decisions & Rationale
1. **Separation of Personal Expense vs Gross Transaction:**
   - *Problem:* Splitting a ₹2,000 bill with 3 friends often causes personal finance apps to record ₹2,000 as personal expense, or mistakenly record a friend's ₹500 repayment as "income".
   - *Decision:* Maintain the gross bank transaction intact (`amount = 2000.00`) for account balance reconciliation, but explicitly isolate `personal_amount = 500.00` for budget and expense reporting. Friend shares are ledgered as `ACCOUNTS_RECEIVABLE`. Settlements reduce debt without counting as income.
2. **On-Device Local SMS Parsing & Zero Cloud Upload:**
   - *Problem:* Uploading raw SMS text to backend servers violates privacy expectations and risks leaking sensitive OTPs or personal messages.
   - *Decision:* All SMS parsing is strictly performed on the Android device via a modular regex/heuristic engine. Only structured, user-confirmed transaction data synchronizes to the cloud. Raw SMS text never touches the network.
3. **Google Play Store Policy Decoupling:**
   - *Problem:* Google Play strictly restricts `RECEIVE_SMS` / `READ_SMS` permissions.
   - *Decision:* Ingestion is abstracted behind an `SmsIngestionSource` interface. Development and initial phases rely on a synthetic SMS test suite and manual paste / file import. If production Play Store exemptions are denied, the app gracefully falls back to an Android Notification Listener service or manual transaction capture.
4. **Offline-First Delta Synchronization with UUIDv7:**
   - *Problem:* Auto-incrementing integer IDs require server round-trips before saving offline records, causing blocking or collision bugs.
   - *Decision:* All entities use UUIDv7 generated on the client. Synchronization operates via high-watermark timestamp exchange (`/sync/push` and `/sync/pull`), utilizing soft-deletes and tombstones. Conflict resolution defaults to Last-Write-Wins (LWW) with immutable settlement logs.
5. **Monetary Precision Guarantee:**
   - *Problem:* Floating-point data types (`float`, `double`) introduce rounding drift over time.
   - *Decision:* `NUMERIC(14, 2)` enforced in PostgreSQL, `BigDecimal` in Kotlin, `Decimal` in Python, and fixed-point 2-decimal strings in REST payloads.

---

### Phased Development Roadmap

```mermaid
flowchart LR
    M0["M0: Core Scaffolding\n& Infrastructure"] --> M1["M1: Backend Core\nAuth & Accounts"]
    M1 --> M2["M2: Android Foundations\n& Room Offline SSOT"]
    M2 --> M3["M3: Transaction Mgmt\n& Split Engine"]
    M3 --> M4["M4: SMS Ingestion\n& Review Pipeline"]
    M4 --> M5["M5: Budgets, Goals\n& Analytics"]
    M5 --> M6["M6: Offline Delta Sync\nEngine"]
    M6 --> M7["M7: Web App\n(Angular 18+)"]
```

#### Milestone Details & Acceptance Criteria

| Milestone | Scope | Deliverables | Acceptance Criteria |
|---|---|---|---|
| **M0: Scaffolding & Infra** | Infra, Backend, Android | Docker Compose setup (PostgreSQL 16), Python virtualenv with FastAPI skeleton & Alembic, Android Studio project scaffold (Hilt, Compose, Room, Detekt/Ktlint). | `docker compose up` starts Postgres & healthy FastAPI; Android builds cleanly with Hilt. |
| **M1: Backend Auth & Accounts** | Backend | User auth (Argon2id/bcrypt, JWT access + refresh rotation), Account CRUD, Category endpoints, Alembic initial migration, Pytest suite. | ≥ 80% coverage on `auth` and `accounts` services; refresh token reuse triggers family revocation. |
| **M2: Android DB & Offline SSOT** | Android | Room DB schema (SQLCipher encrypted), Room DAOs, DataStore for auth tokens, Hilt DI graph, Navigation scaffolding, Accounts list & create screens. | Local account creation works 100% offline; Room migrations tested; encrypted DB unlocks via Keystore. |
| **M3: Transactions & Split Ledger** | Android & Backend | Transaction CRUD (income, expense, transfer), Friends directory, Split bill engine (Equal, Exact, Percentage), Settlements ledger. | Splitting ₹2,000 for 4 people sets personal expense to ₹500 and Rahul's receivable to ₹500; settling ₹500 does not count as income; unit tests verify zero rounding loss. |
| **M4: On-Device SMS Parser** | Android | SMS BroadcastReceiver, modular Bank Regex parser (HDFC, SBI, ICICI, Axis, UPI), deduplication engine, Pending Review queue UI & actionable notifications. | 100% pass rate on synthetic SMS test corpus (50+ diverse bank formats); raw SMS never leaves device; duplicate SMS within 15 mins rejected. |
| **M5: Budgets, Goals & Analytics** | Android & Backend | Category budget tracker with warning thresholds, Savings goals with progress contributions, Dashboard rollups (Net Worth, Burn Rate, Category charts). | Budget alerts trigger at 80% and 100%; net worth accurately calculates liquid assets minus credit debt; Compose charts render smoothly. |
| **M6: Two-Way Delta Sync** | Android & Backend | FastAPI `/sync/push` & `/sync/pull` endpoints, Android WorkManager periodic sync worker, tombstone deletion propagation, conflict resolution. | Transactions created offline sync cleanly when network reconnects; simultaneous edits resolve via LWW; deleted records propagate across clients. |
| **M7: Angular Web Application** | Web | Angular 18 standalone components, Tailwind CSS styling, JWT auth interceptor, Dashboard analytics with ECharts, Transaction and Account management. | Desktop web app displays real-time synced data from backend; responsive on mobile/desktop; passes WCAG 2.1 AA accessibility checks. |

---

### Testing Strategy

1. **Unit Testing:**
   - **Backend:** `pytest` testing services, domain calculations, JWT token lifecycle, and Pydantic validation. Target: ≥ 80% coverage.
   - **Android:** JUnit 5 + MockK testing ViewModels, Use Cases, Split calculations, and SMS parsing against a synthetic corpus of 50+ bank SMS variations.
2. **Integration Testing:**
   - **Backend:** `pytest` + `httpx.AsyncClient` executed against a live PostgreSQL 16 container (via testcontainers or docker-compose). No mocked databases.
   - **Android:** Room in-memory database tests asserting DAOs, foreign keys, cascade deletes, and migrations.
3. **End-to-End & UI Testing:**
   - **Android:** Compose UI tests using `createAndroidComposeRule` testing critical flows (create transaction ➔ split with friend ➔ settle).
   - **Web:** Jasmine/Karma unit tests + Playwright E2E smoke tests.

---

### Next Immediate Steps
1. Update `README.md` to reflect the comprehensive architecture, technology stack, and milestone roadmap.
2. Scaffold Milestone 0: Initialize Docker Compose, FastAPI project skeleton, and Android Gradle configuration.

---

## 2026-11-16 — Repository Bootstrap

**Author:** Initial Setup  
**Scope:** all

### What changed
- Initialized Git repository.
- Created monorepo folder structure: `android/`, `backend/`, `web/`, `docs/`.
- Added placeholder documentation: `REQUIREMENTS.md`, `ARCHITECTURE.md`, `DATABASE_SCHEMA.md`, `API_CONTRACT.md`.
- Added `AGENTS.md` with AI coding guidelines and project conventions.
- Added `.gitignore` for Kotlin/Android, Python/FastAPI, Angular, and IDE files.
- Added root `README.md`.

## 2026-12-14 — Phase 5A: Angular Application Setup and UI Development

- Added the standalone Angular mock workspace with a responsive navigation shell, light/dark appearance, financial dashboard, and authentication, account, transaction, category, budget, split expense and settings views.
- Added typed in-memory fixtures behind an injected repository and Signals state. Mock import review excludes unposted data from financial totals; splits preserve the gross payment and track receivables separately.
- Added focused Jasmine/Karma and Playwright checks. See [Phase 5A results](evidence/phase-05/TEST_RESULTS.md) for observed outcomes and [visual evidence](evidence/phase-05/ARTIFACTS.md) for screenshots.
- No backend, Android, API, Gmail OAuth or email access changes. Phase 5B was not started.

## 2026-12-14 — Phase 5B: Angular and FastAPI API Integration

- Connected browser sessions, profiles, accounts, ledger and source review, transfers, categories, and dashboards to FastAPI while retaining the Phase 5A demo configuration.
- Added a same-origin browser adapter around the existing token lifecycle. Rotating refresh cookies are Secure, HttpOnly and SameSite=Strict; access tokens stay in memory. The native bearer endpoints are unchanged.
- Added the owner-scoped category catalog and exact-decimal dashboard aggregate. The backend owns posted balances, excludes pending and voided entries from totals, and excludes transfers from monthly income and expenses.
- Added Angular HTTP, PostgreSQL API, and live browser integration checks. See [Phase 5B evidence](evidence/phase-05/5b/SUMMARY.md).
- No Gmail, split settlement, or Phase 5C work was started.

## 2026-12-14 — Phase 5C: Gmail Integration UI and Transaction Review

- Added connected accounts and Gmail authorization/status/disconnect UI against the existing shared backend. Browser callback handling matches an unexpired tab-owned flow and removes the opaque result from the browser URL before Angular routing.
- Added a separate synthetic import adapter for testable history, counts, success, empty results and failures. Real Gmail reads and sync history remain Phase 7 work.
- Added the unified review queue with confidence, separate draft edits, versioned confirm/reject/link decisions, and a shared-expense confirmation placeholder. Android and FastAPI code are unchanged.
- See [Phase 5C validation and UI evidence](evidence/phase-05/5c/SUMMARY.md). No real Google access or Phase 6 implementation.


## 2026-12-14 — Phase 06: Split Expense Engine and Settlements

- Implemented owner-private friends, exact equal/custom/percentage allocations, correction revisions and currency-specific receivables against the existing expense ledger.
- Recorded partial/full receipts, receipt reversals and merchant refunds as immutable cash events; used fixed-point money, version and replay checks, and the shared owner lock to preserve the original payment and keep repayments out of income.
- Connected the existing Angular split page and pending-review handoff to FastAPI; added a Compose split workflow backed by the existing encrypted Room cache. No provider work or Phase 07 work is included.
- See [Phase 06 evidence](evidence/phase-06/SUMMARY.md) for validation and remaining device coverage.

## 2026-12-15 — Phase 07A: Gmail and Android SMS Ingestion Pipelines

- Added opt-in Gmail historical import using the existing OAuth grant, with UTC date windows, durable page checkpoints, bounded retries, and per-mailbox message deduplication. An email-only ₹250 payment is covered by a synthetic integration test.
- Added a local Android SMS parser and encrypted Room queue for eligible devices. Permission denial leaves manual entry available. The existing authenticated candidate endpoint receives only normalized fields and opaque delivery metadata.
- Preserved the existing pending review and ledger boundary. Unknown facts remain unknown; refunds and reversals are classified separately and cannot be posted as ordinary income. Candidate readers tolerate missing timestamps without redesigning the workflow.
- Fixed the existing Android split-screen session-expiry callback signature to restore compilation; allocation and settlement behavior did not change.
- See [Phase 07A evidence](evidence/phase-07/7a/SUMMARY.md) for observed checks and limitations. No real Gmail mailbox, SMS permission release, cross-source reconciliation, or later phase work.

## 2026-12-15 — Phase 07B: Unified Reconciliation and Client Integration

- Added deterministic reconciliation under the existing owner lock. Only unambiguous, corroborated Gmail/SMS payments auto-link; uncertain candidates can be linked explicitly or confirmed separately. Source references, delivery idempotency and confirmation replay are preserved; a late matching delivery does not post a second expense.
- Connected Angular's existing Gmail and pending review screens to historical import progress, status/history, duplicate review and combined attribution. The live routes do not use demo data. Android can explicitly import and retry minimized SMS observations, refresh the shared review queue, and resolve potential matches.
- Both clients hand the resulting canonical expense to the Phase 06 split workflow rather than recalculating allocations. This is a separate allocation step; abandoning it does not undo a confirmed payment. Refunds and reversals remain distinct review observations.
- Reverified Phase 07A first. Added PostgreSQL integration tests for concurrent imports and confirmations, late provenance, owner isolation, uncertainty and split handoff; JVM tests cover Android retry/review behavior. See [Phase 07 validation](evidence/phase-07/TEST_RESULTS.md) for observed counts, migration results, browser test limits and APK builds.
- No live Gmail, physical-device SMS permission, on-device instrumentation, or Phase 08 work is claimed.

## 2026-12-15 — Phase 08A: Budgets, Savings Goals and Analytics

- Implemented owner-scoped monthly category budgets with exact utilization, remaining limits, configurable in-app warnings, and overspending. Added savings goal CRUD and retry-safe contribution history; virtual contributions never change account balances or ledger totals.
- Consolidated financial reads around the confirmed ledger and existing split allocations. Dashboard, budgets, and date-range analytics use the same UTC, fixed-point query. Matched SMS/Gmail observations count once; pending and rejected candidates, transfers, voids, and settlement cash events are excluded. Recorded split refunds restate the original payment month.
- Connected the Angular budget view and added savings and analytics routes using the existing dashboard, chart renderer, and reusable editor. Connected Android Compose flows using the existing session, navigation, Retrofit, Hilt, and encrypted Room cache. The browser check found and verified a fix for a date-input race during the initial report request.
- Validation: 173 backend tests passed on PostgreSQL, including the migration and ingestion regressions; Python compilation and targeted Ruff checks passed. Angular production build, typechecks, lint, 24 tests in the integrated browser, and a live synthetic planning workflow passed. Android debug and release JVM suites each passed 25 tests, all three APK variants built, and debug lint reported no errors. See [Phase 08A evidence](evidence/phase-08/TEST_RESULTS.md) for details and environment fallbacks.
- Limitations: Android planning writes require connectivity; no device was available for instrumentation. Warnings are in-app, analytics do not convert currencies, and pending imported adjustments do not post by themselves. No recurring payments, bill reminders, Phase 08B or Phase 09 work.

## 2026-12-17 — Phase 08B: Recurring Payments, Bill Reminders and Final Integration

- Added authenticated UTC recurring schedules, bounded occurrence processing, pause/resume/cancellation, immutable explicit-confirmation attempts, and owner-scoped reminder preferences and dismissals. Expected payments never affect the ledger until the user confirms them. Existing SMS/Gmail review can associate an expectation or attach evidence to the canonical payment without a second posting.
- Angular and Android use the existing planning and review flows; Android can deliver generic local notifications on foreground refresh, with stable per-occurrence deduplication and OS permission. There is no server push or scheduled background delivery.
- PostgreSQL full regression: 185 passed, including a late-payment regression and explicit ambiguous-match resolution. Angular: 26 tests, production build, and live synthetic planning/payment workflow verified. Android: 27 JVM tests, lint without errors, and a signature-verified debug APK.
- Android device end-to-end and notification delivery were not run (no connected device); full Phase 08 acceptance remains open. See [Phase 08B results](evidence/phase-08/8b/TEST_RESULTS.md). Phase 09 was not started.

## 2026-12-17 — Phase 09A: Android Offline Synchronization

- Extended the existing versioned transaction edit endpoint with owner-scoped idempotency receipts that acknowledge the exact applied audit revision. Duplicate submissions, revision checks, account effects and split guards remain in the same canonical ledger transaction.
- Added an encrypted, ordered Room outbox for Android manual transactions, transfers and edits, using connected WorkManager delivery with exponential retry and same-key recovery. Existing transaction and synchronization screens surface durable status, manual retry, and explicit version conflict resolution.
- Authenticated delivery pauses on rejected sessions and resumes the same owner's queue after sign-in. Candidate review, voids, split/settlement writes and general two-way delta synchronization were not moved into the outbox.
- Verified 189 PostgreSQL tests, 33 Android JVM tests in each variant, debug/release/instrumentation APK builds, and the Room migration schema comparison. Android device validation and screenshots were not run because no device was connected. See [Phase 09A evidence](evidence/phase-09/SUMMARY.md). No Phase 09B or Phase 10 work.

## 2026-12-17 — Phase 09B: Gmail Synchronization and Cross-Platform Consistency

- Extended the existing Gmail import batches with durable incremental history IDs, serialized/coalesced retries, recovery scans and gap reporting. Added default-off continuation of due user-started batches, preserving the restricted-scope and server-side credential boundaries.
- Updated the existing Angular and Android Gmail destinations with backend progress, authorization recovery and shared review. Android refreshes Room read snapshots without changing the Phase 09A mutation queue. The existing canonical ledger still owns all posting, split and settlement effects.
- See [Phase 09B evidence](evidence/phase-09/9b/SUMMARY.md) for validation, synthetic artifacts and open live-device checks. Phase 10 was not started.

## 2026-12-20 — Phase 10A: Security Audit and Financial Data Integrity

- Restricted production CORS to explicitly configured HTTPS origins, sanitized unexpected request failures and logs, and stopped Gmail callbacks for inactive initiating sessions. Kept the existing JWT, refresh, OAuth and AES-GCM implementations and wire formats.
- Preserved duplicate review for matching SMS/Gmail observations after a corrected amount, rejected changes that invalidate linked recurring payments, and corrected debit-form reversal classification in the shared Android/Gmail fixture. No database schema change or historical data rewrite.
- Updated Angular and charting dependencies within their existing major versions, including focused build-tool security patches. Recorded residual build-time advisories and deployment risks in the [security audit](docs/security/SECURITY_AUDIT.md).
- Affected PostgreSQL suites: 229 passed, 1 explicit live-KMS skip. Angular typecheck and production build passed, with 27 Chrome Headless tests passing and no production dependency findings. The Android SMS parser JVM test passed. See [validation evidence](evidence/phase-10/TEST_RESULTS.md) for the dependency audits and chronological runs. The [financial integrity audit](docs/security/FINANCIAL_INTEGRITY_AUDIT.md) and [handoff](docs/security/PHASE_10B_HANDOFF.md) record limits and next-phase checks. Phase 10B was not started.

## 2026-12-20 — Phase 10B: Application Stabilization and Build Verification

- Fixed Gmail retry classification for large provider error responses, database cleanup after worker failure, browser retries after an account change, and stale Android ledger overlays after void or refresh. Existing queue, canonical ledger, API and schema remain unchanged.
- Verified 249 PostgreSQL tests (1 live-KMS skip), all 16 existing migrations on disposable PostgreSQL, 28 Angular unit tests, 5 demo and 7 real API/browser flows, Angular production build, 37 Android JVM tests per variant, Android lint with no errors, and a signature-verified debug APK.
- See the [stabilization report](docs/testing/STABILIZATION_REPORT.md), [test report](docs/testing/TEST_REPORT.md) and [competition evidence](evidence/phase-10/10b/SUMMARY.md). The native bearer replay was verified against Angular and FastAPI; actual Android device synchronization, APK installation and instrumentation remain unverified. No live Gmail, dependency changes, deployment or Phase 11 work.

## 2026-12-20 — UI/UX Phase 1: Design analysis and implementation planning

**Status:** Planning and baseline audit complete; no UI implementation or dependency changes. The requested `web/DESIGN.md` was absent from this checkout. The supplied `design_md.txt` was used as the authoritative visual reference and was not edited, renamed, or added to Git. This is UI/UX Phase 1, not a reopening of Backend Phase 01. See [phase evidence](evidence/phase-01/ui-ux/SUMMARY.md).

### Design requirements and product interpretation

| Area | Reference requirement | Application interpretation |
| --- | --- | --- |
| Color and themes | Cream `#f7f4ed` canvas/surfaces, charcoal `#1c1c1c`, off-white `#fcfbf8` on dark actions, muted `#5f5f5d`; charcoal at 82–83% for secondary text, 40% for interactive boundaries, 3–4% for tints. Passive border `#eceae4`. | Use a cream-first light theme, not white cards on a green canvas. The reference gives no dark palette; preserve the existing persisted dark preference and retain its current palette until a warm dark variant is approved and checked. Define muted semantic roles for financial states without relying on color alone. |
| Typography and spacing | Camera Plain Variable with `ui-sans-serif, system-ui` fallback. Weight 400 for UI/body, 600 for emphasis, 480 for alternate display; 60/48/36px display with −1.5/−1.2/−0.9px tracking, 20px card titles, 18/16px body and 14px compact text. 8px rhythm with 10/12/16/24/32/40px working steps; larger editorial intervals up to 208px. | Use the fallback unless the licensed font is available; no asset taken from the reference site. Keep app routes compact, with 12–24px card interiors, editorial display sizes reserved for true display roles, and tabular numerals for money. |
| Layout and navigation | Center content at about 1200px; cream top navigation with left wordmark, sticky/fixed treatment, dark primary action where needed; collapse around 768px. Two- or three-column layouts collapse to one, with reduced page padding. | Keep Canopy's identity and route URLs. Group destinations in a cream desktop header; use a labeled menu/sheet on smaller widths. Avoid recreating the reference site's marketing hero, gallery, chat, or footer in the authenticated workspace. |
| Components and interactions | Border-defined cream cards (8/12/16px radii, no default shadow); 6px rectangular controls, 8px × 16px action padding, pill shapes only for pill/icon actions. Charcoal primary with the specified layered inset shadow; ghost outline and cream tertiary. Soft focus shadow, blue 2px input ring at 50%, 0.8 active opacity, subtle hover tints. | Reuse the same action hierarchy across tables, dialogs and forms. The provided pale divider is decorative (about 1.10:1 on cream); the 40% charcoal boundary and 50% blue ring alone are about 2.45:1 and 1.78:1. Keep that treatment but add a contrast-checked cue for controls/focus where needed. No reference chart timings or general motion durations are specified. |
| Responsive behavior | Reference transition bands around 600, 640, 700, 768, 1024 and 1280px; 60→48→36px display; horizontal navigation and metrics stack as space runs out. | Base density on available width; test 320/390/768/1024/1440px, zoom and long labels. Keep horizontal scroll inside labeled table regions when needed, not on the page. Protect touch hit areas independently of visual padding. |
| Financial data | Reference supplies a large-number stats treatment, not ledger, currency or chart semantics. | Use prominent metrics with period and currency context; preserve signs, exact amounts, UTC semantics, and distinctions between posted, pending, expected, settlement, and savings allocations. Keep receivables separate and keep the backend authoritative. These are fintech application requirements, not claims from the reference. |

### Existing UI audit

Read all routed components, the shell, shared UI and styles. Rendered the 17 named routes/variants in the local Angular demo; exercised the populated Gmail/review flow and rendered analytics, savings and recurring with intercepted synthetic local API responses. No real provider session was used. See [validation record](evidence/phase-01/ui-ux/TEST_RESULTS.md) for commands and limitations.

| Screen or UI | Finding and priority | Reuse or behavior to retain |
| --- | --- | --- |
| Shell, profile menu and theme | **P0:** Desktop green sidebar stays visible at 768px (collapse currently 700px). Its seven links omit review, analytics, goals and recurring; review/Gmail rely on indirect paths and demo hides some planning links. The expanded mobile menu doesn't close on Escape. Topbar repeats many page titles; Unicode icons are mixed with Material and text controls. | Keep guarded/lazy routes, skip link, active states, session/sign-out handling, and persisted `Preferences`. |
| Login, register, forgot password | **P2:** Green radial wash, heavyweight typography and Material surfaces conflict with the cream spec; reset is a preview, not a working password reset. | Preserve form labels, autocomplete, validation, announcements, auth/session integration and reset limitations. |
| Overview | **P1:** Green balance tile, busy legends and fixed-height plots compete with net cash flow and recent activity. Charts have textual equivalents but static swatches and hover-only plot data. Recent activity scrolls within the table on narrow widths; that region has no explicit keyboard focus/label. | Keep statement month, exact KPI/ledger presentation, pending count, chart wrapper and monthly figures. |
| Accounts and categories | **P2:** Plain cards and lists give comparable weight to labels, balances and actions; hierarchy and actions vary by screen. | Keep account/category editors, archive/status behavior, balances and category grouping. |
| Transactions | **P0:** The seven-column ledger measured 643px inside a 254px region at 320px; the page itself fit. Filters, amounts and row actions are separated on phones. Existing named scroll region and dialog keyboard behavior are worth preserving. | Keep filters, manual entry, transfer/edit/void, details, statuses and paging. |
| Pending review, standard and demo | **P0:** At 320px the populated demo page was 408px wide, including overflow from the no-wrap synthetic notice; the table also needed horizontal scrolling. Up to five inline actions compete with provenance, amount and duplicate warnings. | Keep separate confirm/reject/link/shared actions, explicit ambiguity, confidence text, candidate details and source identity. |
| Budgets and savings goals | **P1:** Repeated cards and native progress bars offer little hierarchy between spent/saved, remaining, target and state; secondary actions wrap. Demo budget has existing sample data; populated savings was checked with a local stub. | Keep accessible progress labels, textual overspend/remaining values, contribution history and date scope. Do not turn allocations into transfers. |
| Analytics | **P1:** Dashboard and Analytics repeat bar setup with separate hard-coded colors; Analytics tooltips do not use the dashboard's currency formatter. Category, budget and goal data are mostly text lists; comparison context and reporting dates need more prominence. | Keep date filters, exact tabular figures and authoritative report values. Do not imply full-month comparisons for an arbitrary range. |
| Recurring payments | **P1:** Reminders, expected payments and schedules share similar visual weight. State enum labels and inline actions compete with the due date; the expected-payments table scrolls and lacks an explicit keyboard-focusable region. | Keep reminder preferences, expected versus confirmed separation, matching/confirm, and schedule/history controls. |
| Split expenses | **P1:** Allocation, friends, payment states and settlement history share a long workspace; the history table scrolls without an explicit labeled keyboard region. | Preserve equal/custom/percentage allocation, receivables, settlement/refund/reversal rules and original gross expense. |
| Settings and Gmail, standard and demo | **P0** for Gmail overflow, **P2** for polish: Connected accounts with synthetic import history measured 345px at a 320px viewport. Provider consent, sync and review actions need clearer hierarchy; live history and date inputs use different patterns from the demo table. | Keep profile/theme controls, optional consent, permissions copy, explicit sync/retry/reauthorization states, import history and review deep links. |

Existing strengths: standalone architecture, reusable native and Material behavior, skip link, live status/error text, signed tabular figures and chart text alternatives. Keep these through the migration. Existing global styling mixes an Angular Material theme, Tailwind utilities, fixed chart colors and feature CSS. Several earlier components still use inline templates or lack CSS companions; split their files when touched rather than converting unrelated code in bulk.

### Compatibility and adoption decisions

| Technology | Verified finding | Decision for later phases |
| --- | --- | --- |
| Installed app stack | Angular core/common/forms/router **20.3.36**, CLI/build **20.3.43**, Material/CDK **20.2.0**, TypeScript **5.9.3**, Tailwind and its PostCSS integration **4.1.14**, ECharts **6.1.0**. Confirmed against installed manifests and [package configuration](web/package.json). | Keep Angular, Tailwind PostCSS, CDK/Material and ECharts as the baseline. Do not add a new framework or chart engine. |
| Spartan UI | [Architecture/catalog](https://www.spartan.ng/documentation) and [installation](https://www.spartan.ng/documentation/installation): Brain provides headless behavior; Helm is owned Tailwind-styled component source. Tailwind v4 fits. [Stable Brain 1.11.3](https://registry.npmjs.org/@spartan-ng/brain/1.11.3) peers Angular core/common/forms/CDK `>=21 <23`; the [matching CLI](https://registry.npmjs.org/@spartan-ng/cli/1.11.3) also needs Angular 21+. [Brain alpha.707](https://registry.npmjs.org/@spartan-ng/brain/0.0.1-alpha.707) advertises `>=20 <22` peers, but a matching Helm/CLI stack was not installed or validated. | Do not install latest, force peers or make Angular 21+ an implicit redesign prerequisite. Start with tokenized native/Material primitives. Prefer stable Spartan once a separately approved Angular/CDK upgrade is validated; only consider a matched, explicitly approved prerelease spike if there is a concrete reason. Translate Helm tokens into the finance theme rather than adopting upstream defaults. |
| Font Awesome Free | [Angular guide](https://docs.fontawesome.com/web/use-with/angular) and [official compatibility matrix](https://github.com/FortAwesome/angular-fontawesome#compatibility-table) map Angular 20 to adapter **3.x**. [3.0.0 metadata](https://registry.npmjs.org/@fortawesome/angular-fontawesome/3.0.0) confirms Angular `^20.0.0` and SVG core `^7.0.0`; [Free Solid 7.3.1](https://registry.npmjs.org/@fortawesome/free-solid-svg-icons/7.3.1) was published at review time. | Pin adapter `3.0.0` with matching, verified SVG core and Free Solid 7.x releases in the lockfile during implementation. Import individual SVGs (e.g. table columns, wallet, list/check, chart, calendar, users, gear, bars, chevron, sun/moon); do not use a kit, whole library, extra icon runtime or copy proprietary assets. Use text for signs and statuses. |
| Bklit UI | [Installation](https://bklit.com/docs/installation), [Bar](https://bklit.com/docs/components/bar-chart), [Area](https://bklit.com/docs/components/area-chart), [Pie](https://bklit.com/docs/components/pie-chart), [Tooltip](https://bklit.com/docs/utility/tooltip), [Legend](https://bklit.com/docs/utility/legend) and [Theming](https://bklit.com/docs/theming). Open-source MIT React chart source uses shadcn-style distribution, D3 and Motion; docs demonstrate spring/staggered entry, grouped bars, gradients, donut center labels, crosshair/date and series tooltip rows, synced legend markers/values, and separate theme tokens. | Adapt the patterns, not executable source or dependencies. Rebuild with Angular templates and ECharts options/actions; use short, nonessential transitions only when motion is allowed, and keep chart meaning available without pointer access. |

**Spartan shortlist:** native input/label, select or combobox, checkbox/radio, and validation wrappers for reactive forms; Button, Card, Badge and Separator for surfaces; Dialog and Alert Dialog for editors and destructive confirmations; Sheet for mobile navigation, Dropdown Menu for profile/row actions, Tabs for intra-page views only, Popover for filters, Tooltip for supplemental hints, and Table for semantic ledgers. Retain RouterLink in navigation and native table markup under Helm styles. Don't introduce a data-table engine for existing server-filtered or paginated ledgers. When evaluating Helm, replace any generated alternative icons with the Font Awesome mapping.

**Bklit patterns proposed for approval:** start with the existing grouped cash-flow bar and spending donut. Share token-derived series/axis/grid colors and use formatted period/series/amount rows, a restrained axis pointer, and a viewport-constrained, nonessential tooltip. Use Angular legend buttons only if interaction adds value; synchronize highlight and selection with chart events, keep focus and touch equivalent, and derive swatches/markers from the same series model. For categories show exact amount and share in a ranked list; use donut center total only for a meaningful selected scope. Consider a restrained line/area for a comparable time series, a target marker or paired bars for budget vs. actual, and labeled progress for goals; avoid 3D, ornamental effects and inaccessible chart-only values. Resolve CSS tokens to concrete colors for canvas and update options on a theme change. Keep an inline summary and semantic tables; add chart ARIA descriptions/decals as appropriate and avoid duplicating announcements. Animate initial/data transitions briefly, not money counters, and disable canvas motion explicitly under `prefers-reduced-motion`.

### Prioritized implementation checklist (not started)

1. [ ] **P0 — Foundations:** Add a semantic token layer to the existing global stylesheet and map Tailwind utilities and Material theme overrides to it. Implement contrast-safe control/focus cues and wrapping for status text. Resolve licensed typography and dark theme decisions without removing current dark mode.
2. [ ] **P0 — Reusable primitives:** Standardize button, label/field, status, card, named table container and dialog appearance first using current components. Keep [Editor](web/src/app/shared/editor.ts), [Details](web/src/app/shared/details.ts), [RequestStatus](web/src/app/shared/request-status.ts) and [StateMessage](web/src/app/shared/state-message.ts). Move touched Angular component templates/styles to separate files. Evaluate one compatible Spartan overlay/form pilot before expanding; test focus trap, Escape, focus return, validation, scrolling and keyboard selection against the existing behavior.
3. [ ] **P0 — Icons and shell:** Add the pinned Free integration and map existing shell/feature icons centrally without recreating components. Reuse [Shell](web/src/app/core/shell.ts), [routes](web/src/app/app.routes.ts) and [Preferences](web/src/app/core/preferences.ts). Group Overview, Activity (Transactions, Review), Planning (Budgets, Savings goals, Analytics, Recurring), Accounts/Categories, Splits and Settings/Connected accounts in a compact header and accessible mobile navigation. Preserve direct URLs/demo boundaries; add a visible dismiss action, Escape handling and appropriate focus management.
4. [ ] **P1 — Charts and metrics:** Reuse the [ECharts wrapper](web/src/app/shared/chart.ts) and existing resize/disposal. Pilot dashboard cash flow and category spend, then reuse options/presentation in Analytics. Preserve current [money helpers](web/src/app/models/money.ts), query scope and exact API values in visible tables and tooltip labels; numeric plotting conversions are for rendering only.
5. [ ] **P0/P1 — High-use and risk-sensitive screens:** Fix narrow layout and contrast in review, ledger and Gmail before adding visual polish. Refine transaction/review action hierarchy and accessible overflow; separate due/reminder/confirmed states in Recurring and original payment/receivables/settled states in Splits. Align Budgets and Goals with the metrics system. Finish Accounts, Categories, Settings and Auth with the same primitives; keep [FinanceStore](web/src/app/state/finance-store.ts), existing services and workflows.
6. [ ] **P0 acceptance throughout:** Inspect actual layouts at 320/390/768/1024/1440px, at browser zoom, in light/dark and with reduced motion. Check WCAG 2.2 AA text/non-text contrast, visible focus, order and restoration, accessible names/status, touch targets (24px minimum where applicable; aim for 44px on major mobile actions), scoped horizontal scrolling and logged-in deep links. Regression-test auth, edit/void/transfer, decimal/currency display, budgets/goals, split settlement, review reconciliation and synthetic Gmail. Verify filters, empty/loading/errors, and keyboard/touch charts against exact totals; run web typecheck, lint, build, unit and Playwright checks before accepting implementation.

Phase 1 made no changes to the application, the design input, package manifests, backend, Android, financial calculations, or API contracts. UI Phase 2 requires an explicit request.

## 2026-12-21 — UI/UX Phase 2: Angular design system and application shell

- Added [Tailwind and runtime tokens](web/src/tokens.css) for parchment/charcoal surfaces, warm dark mode, text, dividers, focus, status, spacing, radii, shadows and chart series. Shared panels, tables, badges, notifications and Material controls now use the finance theme. Typography uses the design's local font name and system fallback; no licensed font file was distributed.
- Followed Spartan's [manual Brain installation](https://www.spartan.ng/documentation/installation). Pinned **0.0.1-alpha.707**: its Angular/CDK peers include 20 and its Tailwind peer includes 4. Stable 1.11.3 requires Angular 21+. Used Brain buttons in the shell, inputs for the Gmail date fields and a tooltip on the appearance control. No framework upgrade, forced peers, CLI, or second overlay/notification stack. Existing reactive selects, profile dropdown, dialogs/confirmation and toasts remain Material; cards/tables/badges and loading placeholders are styled HTML. No unused tabs or popover fixtures were added.
- Integrated the [official Font Awesome Angular adapter](https://github.com/FortAwesome/angular-fontawesome) 3.0.0 with SVG core and Free Solid 7.3.1; [one icon map](web/src/app/shared/icons.ts) supplies the shell, auth brand and success state. Regular/Brands/Pro packs were unnecessary. Currency signs remain text.
- Modernized the existing sidebar, sticky header, profile and theme controls, including a scrollable mobile disclosure with first-link focus and Escape restoration. Exposed review and live planning destinations without changing URLs, guards, API calls or calculations. Extracted remaining inline component templates into companion files without redesigning feature pages.
- Updated the [shared ECharts renderer](web/src/app/shared/chart.ts): token-based default axes, grid and tooltip, bounded responsive canvas, reduced-motion handling and shared legend styling. Feature chart options and exact textual figures remain authoritative; no per-feature chart migration.
- [Phase 2 evidence](evidence/phase-02/ui-ux/SUMMARY.md) includes actual synthetic Chrome screenshots, check results and the live API test limitation. Phase 3 not started.

## 2026-12-23 — UI/UX Phase 2 refresh: dark-first design

- Applied the replacement design reference supplied in `design_md.txt`: a near-black canvas, four layered surfaces, restrained lavender actions, hairline dividers, 8px controls and 12px panels. [Shared Tailwind and runtime tokens](web/src/tokens.css) drive the routed workspace and existing controls. The new install default is dark; explicit light choices remain saved and use a cool light palette. System fonts remain the fallback; no proprietary assets or marketing layouts were copied.
- Reworked the Canopy shell with grouped Workspace, Planning and Preferences navigation, a 56px header, and a scrollable mobile disclosure. It restores focus on Escape and moves focus to the page after selection. Existing routes, guards, provider boundaries and finance workflows are unchanged.
- Kept the verified Angular 20, Tailwind 4, Spartan Brain and Font Awesome Free pins. Existing Spartan primitives, Material overlays and semantic HTML now share the new surfaces, controls and focus states; no dependency changes or new frameworks.
- Reused the existing ECharts wrapper and chart definitions. Replaced feature-local green colors with shared theme-aware series, axes and tooltip styling without changing chart types, values, table equivalents or calculations.
- [Refresh evidence](evidence/phase-02/ui-ux/dark-refresh/SUMMARY.md) records the current synthetic screenshots, validation and live test availability. Earlier Phase 2 results remain historical. The supplied design reference was not edited; Phase 3 was not started.

## 2026-12-23 — UI/UX Phase 3: Screen modernization and financial visualization

- Modernized the existing overview, ledger, accounts, categories, split/settlement workspace, budgets, goals, analytics, recurring payments, Gmail connection and review, sign-in/registration/reset, and settings. Reused Canopy's dark-first tokens, centralized Font Awesome Free icons, pinned Spartan inputs/actions, and existing Material dialogs and selectors.
- Added an overview budget read through the existing monthly budget API and reused the original synthetic budget display calculation. Overview values, exact balances, source labels, posted/pending status and split receipts retain their existing sources and meanings.
- Adapted [Bklit](https://bklit.com/) grouped bars, area/line trends, donut with an HTML center/legend, horizontal comparisons, sparklines and progress/radial indicators. Shared ECharts options format exact INR tooltip values from underlying decimal strings, preserve textual values, and respect reduced motion. No React code, dependencies or additional chart engine were added.
- Preserved available semantics: the contribution line charts recorded contribution amounts, not an inferred balance or cumulative savings series. No daily heatmap was added because the available ledger pages do not cover a complete daily range. The latest balance remains a snapshot.
- Converted the ledger and pending review into readable mobile rows with preserved table roles, dates, readable source badges and actions. Improved focus and status feedback, touch action size, and keyboard access to remaining scroll regions.
- See [Phase 3 evidence](evidence/phase-03/ui-ux/SUMMARY.md) for the real synthetic before/after captures, observed validation, and limits. No changes to the design attachment, Android, API contracts or live finance rules. No subsequent phase started.

## 2026-12-24 — UI/UX Phase 04: Complete Spartan UI migration

- Removed Angular Material from the web client, including its Sass theme, MDC overrides and package/lock entries. Removed the unused Angular animations runtime; retained the pinned Angular, CDK, Tailwind, Spartan Brain, Font Awesome and ECharts versions. No runtime dependency was added.
- Migrated every affected route to shared TrueSpend Helm controls and Spartan Select, Checkbox, Radio, Dialog and Sonner. Kept the semantic ledger, paging, native date/month controls, charts and responsive navigation; styled the profile menu using CDK. Existing API calls and financial calculations remain unchanged.
- Preserved the authoritative design attachment and both palettes. Added regressions for keyboard overlays, validation, toasts, real ledger pagination and all 17 routes/variants plus redirect coverage at three widths in both themes.
- The accounts view retains the server-confirmed record when an immediate list refresh is older, using existing response timestamps rather than recomputing balances. The HTTP regression covers older and newer snapshots within the same millisecond.
- On Node 24, production build, TypeScript and lint passed, as did 32 Jasmine/Karma tests, 3 Worker proxy tests, 7 demo browser cases, and 9 live browser cases against local FastAPI/PostgreSQL. The [phase evidence](evidence/phase-04/ui-ux/SUMMARY.md) records reruns, before/after screenshots and verification limits. Nothing was deployed or published.

## 2026-12-24 — UI/UX Phase 05: Responsive Spartan Sidebar

- Replaced the fixed desktop sidebar and mobile disclosure with the [official Spartan Helm Sidebar](web/src/app/core/sidebar/hlm-sidebar.ts), adapted from the matching CLI alpha.707 sources. Reused the existing Brain Sheet and Tooltip, Helm button, theme tokens, and Font Awesome icons. No dependencies were added.
- Added a header toggle, a persistent desktop icon rail, group labels and active-route styling, and mobile off-canvas navigation that closes on routing and hands focus to the destination. The workspace resizes without changes to the dashboard or chart code.
- The production build, typecheck, lint, 32 unit tests, and 8 synthetic Playwright cases passed. The [phase evidence](evidence/phase-05/ui-ux/SUMMARY.md) records reruns and verification limits. The existing design attachment is unchanged; Git approval is pending.

## 2026-12-24–25 — UI/UX Phase 06: TrueSpend route audit and decluttering

- Audited all 17 explicit Angular routes and both redirects. Removed duplicate shell page titles, generic introductions, redundant status decoration and navigation shortcuts without changing the existing routes, finance services or chart definitions.
- Used the pinned Spartan disclosures for advanced Gmail dates, secondary pending-review actions and exact chart values. Reduced form/section spacing and kept useful loading, error, empty and warning states. Only reversible synthetic Gmail disconnect skips confirmation; live revocation and finance confirmations remain.
- The [route-by-route audit](evidence/phase-06/ui-ux/AUDIT.md), [15 matched screenshot pairs](evidence/phase-06/ui-ux/ARTIFACTS.md) and [validation record](evidence/phase-06/ui-ux/TEST_RESULTS.md) document the results. The design attachment is unchanged; the earlier sidebar phase remains separate and nothing was committed or pushed.

## 2026-12-27 — UI/UX Phase 11: TrueSpend Android

- Redesigned the Android workspaces with shared Material 3 day/night colors aligned with Angular, an adaptive bottom bar and rail, keyboard-aware forms, labeled states, and a saved appearance preference. Native registration uses the existing authentication contract; Gmail and synchronization remain in Settings.
- Dashboard and analytics show exact server values with native Compose charts and planning progress. Transactions and pending reviews surface sources, cached or unsynchronized status, search, and contextual actions. No chart dependency was added.
- Imported reviews preserve the original amount separately from the draft, and shared payments hand off to the existing allocation editor. Split and settlement views show personal spending separately from what friends owe without recalculating allocations or changing the canonical ledger. Manual expenses remain offline-capable.
- The release variant uses the specified TrueSpend HTTPS endpoint. See the [phase evidence](evidence/phase-11/ui-ux/SUMMARY.md) for builds, tests and device limitations. No web or backend changes, deployment, or publication.

## 2026-12-27 — UI/UX Phase 12: TrueSpend Smart Wallet launcher identity

- Added the selected original emerald-and-mint wallet and checkmark, with regular and round adaptive icons, Android 13+ themed icons and scalable legacy resources. The app name, identifiers, signing and behavior are unchanged.
- Recorded the [branding assets](docs/branding/README.md), launcher-mask simulations and [phase evidence](evidence/phase-12/ui-ux/SUMMARY.md). No APK was published.

## 2026-12-31 — IST Display Timezone & Timezone-Label Removal

- Standardized date/time display across Web (Angular) and Android (Kotlin/Compose) on IST (`Asia/Kolkata`, UTC+05:30) while keeping canonical UTC storage, API contracts, and backend period boundaries unchanged.
- Added [date.ts](web/src/app/models/date.ts) and updated `today()` in [money.ts](web/src/app/models/money.ts) so timestamps convert cleanly in IST without slicing UTC dates first, and date-only calendar values are not shifted.
- Updated Web templates/components (`transactions`, `pending-review`, `dashboard`, `budgets`, `analytics`, `recurring`, `savings-goals`, `connected-accounts`) and Android helpers/UI (`LedgerTimestamps.kt`, `FinanceScreens.kt`, `PlanningUi.kt`, `GoalsScreen.kt`, `RecurringScreen.kt`, `LedgerForm.kt`, `Ledger.kt`, `strings.xml`) to render in IST and remove all visible `UTC` and `IST` labels.
- Added UTC-to-IST midnight-rollover tests in [date.spec.ts](web/src/app/models/date.spec.ts) and [LedgerRulesTest.kt](android/app/src/test/java/com/financetracker/domain/transactions/LedgerRulesTest.kt). Verified Web `typecheck`, `eslint`, production `ng build`, 37/37 Karma unit tests, and Android `:app:testDebugUnitTest --tests com.financetracker.domain.transactions.LedgerRulesTest` (with `-Pkotlin.incremental=false`).
- Switched backend budget months, dashboard months, and analytics report date-range calculations from UTC boundaries to IST (`00:00–23:59 IST`, UTC+05:30) while preserving canonical UTC timestamp storage. Added `IST` and `ist_midnight()` in [finance_periods.py](backend/app/modules/finance_periods.py), updated [financial_totals.py](backend/app/modules/transactions/financial_totals.py), updated docstrings and [API_CONTRACT.md](docs/API_CONTRACT.md), and adjusted [test_finance_planning.py](backend/tests/test_finance_planning.py).
- Closed all remaining date-timezone gaps across Web, Android, and Backend:
  - Web: switched `.slice(0, 10)` sites to `formatIstIsoDate` in [savings-goals.ts](web/src/app/features/savings-goals/savings-goals.ts), [splits.ts](web/src/app/features/splits/splits.ts), [splits.html](web/src/app/features/splits/splits.html), [finance-api.ts](web/src/app/core/api/finance-api.ts), and demo duplicate matching in [pending-review.ts](web/src/app/features/review/pending-review.ts).
  - Android: switched `.take(10)` sites to `formatTransactionDate` in [RoomPlanningRepository.kt](android/app/src/main/java/com/financetracker/data/planning/RoomPlanningRepository.kt), [SplitsScreen.kt](android/app/src/main/java/com/financetracker/presentation/splits/SplitsScreen.kt), and [ImportSearchScreen.kt](android/app/src/main/java/com/financetracker/presentation/transactions/ImportSearchScreen.kt).
  - Backend: renamed `today_utc()` to `today_ist()` in [calendar.py](backend/app/modules/recurring/calendar.py) (updated `confirmation.py`, `service.py`), switched recurring confirmation/matching/review match dates to `ist_midnight()` and `IST`, and switched Gmail import default 7-day scan dates and `day_epoch()` to `IST` in [gmail_api.py](backend/app/modules/ingestion/gmail_api.py) and [gmail_import.py](backend/app/modules/ingestion/gmail_import.py).
- Verified Web `typecheck`, `eslint`, production `ng build`, 37/37 Karma unit tests; Android `:app:compileDebugKotlin` and `LedgerRulesTest`; Backend [test_finance_periods.py](backend/tests/test_finance_periods.py) (4/4 passed) and `ruff check`. PostgreSQL integration suite (`TEST_POSTGRES=1`) was not run in this environment.

## 2027-01-01 — Android Recurring Payments Hybrid UI Redesign

- Redesigned the Android Recurring payments screen ([RecurringScreen.kt](android/app/src/main/java/com/financetracker/presentation/planning/RecurringScreen.kt)) in two focused stages with no backend, API contract, or domain model changes:
  - **Part 1 — Empty state & quick templates**: Added [RecurringHybridComponents.kt](android/app/src/main/java/com/financetracker/presentation/planning/RecurringHybridComponents.kt) with a hero empty-state card (`+ Create schedule`, `Set reminder preferences`), three monthly starter templates (`Rent`, `Subscription`, `Utilities`) pre-filling `ScheduleEditor`, a top-bar reminder preferences button, an account-required guard, and a bottom `Bill reminders` setup card.
  - **Part 2 — Populated overview, grouped schedules & actions bottom sheet**: Added [RecurringPopulatedComponents.kt](android/app/src/main/java/com/financetracker/presentation/planning/RecurringPopulatedComponents.kt) with a compact permission-aware `Bill reminders` banner (including visible-reminder dismiss actions), a 2-column Bento KPI row summing upcoming amounts per currency without mixing currencies, monogram `Expected payments` cards with `Due soon`/`Overdue` pills and tonal `Confirm payment` buttons, a single grouped `Schedules` card with hairline dividers, a `ModalBottomSheet` for `Payment history`, `Edit schedule`, `Pause`/`Resume`, and destructive `Cancel schedule`, and an extended `+ New schedule` FAB via an optional `floatingAction` parameter on `FinanceScreen` in [FinanceScreens.kt](android/app/src/main/java/com/financetracker/presentation/screens/FinanceScreens.kt).
- Added matching line-stroke icons (`BellOutlineIcon`, `SlidersTuneIcon`, `CalendarRepeatIcon`, `HistoryClockIcon`, `PauseCircleOutlineIcon`, `PlayCircleOutlineIcon`, `CancelCircleOutlineIcon`) in [FinanceIcons.kt](android/app/src/main/java/com/financetracker/presentation/components/FinanceIcons.kt) without adding dependencies.
- Added pure UI helper logic in [RecurringUiLogic.kt](android/app/src/main/java/com/financetracker/presentation/planning/RecurringUiLogic.kt) and unit tests in [RecurringUiLogicTest.kt](android/app/src/test/java/com/financetracker/presentation/planning/RecurringUiLogicTest.kt). Verified Android `:app:testDebugUnitTest --tests "com.financetracker.presentation.planning.*"` (offline with `android/.gradle/phase3b-verify`). Compose instrumentation UI tests were not run in this environment (no emulator/device attached).

## 2027-01-02 — Android Gmail Connection Redesign & Daily Ingestion Auto-Sync

- Streamlined the Android Gmail connection screen ([GmailSyncScreen.kt](android/app/src/main/java/com/financetracker/presentation/ingestion/GmailSyncScreen.kt)) with no backend or API contract changes:
  - Replaced the top-bar refresh icon with Material 3 pull-to-refresh (`PullToRefreshBox`) wired into optional `refreshing`/`onRefresh` parameters on `FinancePage` ([FinanceLayout.kt](android/app/src/main/java/com/financetracker/presentation/components/FinanceLayout.kt)) and `FinanceScreen` ([FinanceScreens.kt](android/app/src/main/java/com/financetracker/presentation/screens/FinanceScreens.kt)).
  - Removed the redundant `Import last 7 days` button, promoted `Sync new messages` (`mode = "incremental"`) to the single full-width primary CTA, and added a collapsed-by-default expandable `Import by date range` row with `Last 7d`, `Last 30d`, `Last month`, and `Max 90d` presets, a modal Material 3 `DateRangePicker`, live 90-day validation, and a secondary outlined CTA.
  - Added pure range/timestamp helpers in [GmailImportRange.kt](android/app/src/main/java/com/financetracker/presentation/ingestion/GmailImportRange.kt) (`formatLastSync`, `ImportRangePreset`, `validateImportRange`, `buildHistoricalSyncRequest`) and wired `startHistoricalRange` in [GmailSyncViewModel.kt](android/app/src/main/java/com/financetracker/presentation/ingestion/GmailSyncViewModel.kt) to convert inclusive UI end dates to exclusive `date_to` (`end + 1 day`). Formatted `last_successful_sync_at` concisely in local IST without timezone labels (e.g., `Last sync · Jan 2, 11:01 AM`), and added `CalendarOutlineIcon`/`ChevronDownIcon` in [FinanceIcons.kt](android/app/src/main/java/com/financetracker/presentation/components/FinanceIcons.kt).
- Added [DailyIngestionSyncWorker.kt](android/app/src/main/java/com/financetracker/data/ingestion/DailyIngestionSyncWorker.kt) (`DailyIngestionSyncScheduler`, `DailyIngestionSyncRunner`, `DailyIngestionSyncWorker`, and Hilt-backed `DailyIngestionSyncWorkerFactory` matching `TransactionSyncWorker.kt`) and registered it in [FinanceTrackerApplication.kt](android/app/src/main/java/com/financetracker/FinanceTrackerApplication.kt). Schedules unique 24-hour periodic work (`daily-ingestion-sync`) targeting the next `00:00` IST with `NetworkType.CONNECTED`, battery-not-low constraint, exponential backoff, per-source isolation between Gmail incremental sync and permitted on-device SMS sync, non-retryable handling for `GMAIL_IMPORT_DISABLED`/`GMAIL_DISABLED` and disconnected/reauth states, and retry on transient failures (including cold-start 503s). Exact midnight timing is best-effort due to Android Doze/battery optimizations.
- Added [GmailImportRangeTest.kt](android/app/src/test/java/com/financetracker/presentation/ingestion/GmailImportRangeTest.kt) and [DailyIngestionSyncTest.kt](android/app/src/test/java/com/financetracker/data/ingestion/DailyIngestionSyncTest.kt). Verified offline Android `:app:testDebugUnitTest --tests "com.financetracker.presentation.ingestion.*" --tests "com.financetracker.data.ingestion.*"` (`android/.gradle/phase3b-verify`): 16/16 passed (`DailyIngestionSyncTest` 6/6, `SmsIngestionTest` 3/3, `GmailImportRangeTest` 4/4, `GmailSyncTest` 3/3). Compose instrumentation/device tests were not run in this environment (no emulator/device attached).

## 2027-01-02 — Android Date Range Picker Bottom Sheet & Transactions Segmented Filter

- Replaced the Material 3 `DatePickerDialog` / `DateRangePicker` modal on the Gmail connection screen with a custom `ModalBottomSheet` in [GmailDateRangeSheet.kt](android/app/src/main/java/com/financetracker/presentation/ingestion/GmailDateRangeSheet.kt) (wired from [GmailSyncScreen.kt](android/app/src/main/java/com/financetracker/presentation/ingestion/GmailSyncScreen.kt)):
  - Balanced single-line 2-column `Start` → `End` summary pills with active endpoint border highlight (fixing the wrapping headline).
  - Compact single-month Sunday-first calendar grid with continuous soft-tinted range bands (`NONE`/`SINGLE`/`START`/`MIDDLE`/`END`), dimmed disabled future dates, `<`/`>` month navigation guarded at the current month, and a seamless Calendar ↔ Input mode toggle (strict `YYYY-MM-DD`, `DD/MM/YYYY`, or `MMM d, YYYY` parsing).
  - Pinned footer displaying live day-count / validation badge (`<n> days · max 90`) alongside `Cancel` and `Apply`.
- Replaced the standalone `Confirmed` / `Needs review` `FilterChip` pair in [LedgerScreen.kt](android/app/src/main/java/com/financetracker/presentation/transactions/LedgerScreen.kt) with a full-width `LedgerSegmentedFilter` (`Surface` track with equal-width `Role.Tab` segments, `44dp` min height, tonal active state, and live amber pending-count badge read from the existing Room `observePendingPreview` cache with zero extra API calls). Added `owner: String?` to `LedgerState` in [LedgerViewModel.kt](android/app/src/main/java/com/financetracker/presentation/transactions/LedgerViewModel.kt).
- Added [GmailDateRangeCalendarTest.kt](android/app/src/test/java/com/financetracker/presentation/ingestion/GmailDateRangeCalendarTest.kt) covering month grid generation, band roles, single-day/future-date handling, tap transitions, strict date parsing, and month advance guards. Verified offline Android `:app:testDebugUnitTest --tests "com.financetracker.presentation.ingestion.*" --tests "com.financetracker.presentation.transactions.*"` (`android/.gradle/phase3b-verify`): 20/20 passed (`GmailDateRangeCalendarTest` 4/4, `GmailImportRangeTest` 4/4, `GmailSyncTest` 3/3, `LedgerViewModelTest` 6/6, `PendingQueueHelpersTest` 3/3). Compose instrumentation/device tests were not run in this environment (no emulator/device attached).

## 2027-01-02 — Android Review Tabs, Sticky Profile Icon & Profile Cleanup

- Removed the redundant `Approved` (`CONFIRMED`) sub-tab from the `Needs review` status switcher in [PendingQueueScreen.kt](android/app/src/main/java/com/financetracker/presentation/transactions/PendingQueueScreen.kt). Added `PendingReviewStatusTabs` (`PENDING`, `REJECTED`) and `normalizePendingReviewStatus()` so legacy `CONFIRMED` values safely fall back to `PENDING` (and `DUPLICATE` maps to `REJECTED`) without changing backend API support.
- Extracted shared `ProfileHeaderButton` and `shouldShowTopBarProfile(hasBack, inDetailOrEditor)` in [FinanceScreens.kt](android/app/src/main/java/com/financetracker/presentation/screens/FinanceScreens.kt) and wired the sticky top-right profile button across all four primary bottom-nav tabs via [FinanceNavigation.kt](android/app/src/main/java/com/financetracker/presentation/navigation/FinanceNavigation.kt) and [MainActivity.kt](android/app/src/main/java/com/financetracker/presentation/MainActivity.kt): `Dashboard`, `Transactions` ([LedgerScreen.kt](android/app/src/main/java/com/financetracker/presentation/transactions/LedgerScreen.kt)), `Splits` ([SplitsScreen.kt](android/app/src/main/java/com/financetracker/presentation/splits/SplitsScreen.kt)), and `Budgets` ([BudgetsScreen.kt](android/app/src/main/java/com/financetracker/presentation/planning/BudgetsScreen.kt)). Verified all secondary routes (`Insights`, `CategoryTransactions`, `ManualTransaction`, `ImportSearch`, `SplitExpenses(transactionId != null)`, `FriendDetail`, `GroupChat`, `GroupDetails`, `Transactions(needsReviewOnly = true)`, `Accounts`, `SavingsGoals`, `ContributionHistory`, `RecurringPayments`, `Profile`, `GmailConnection`) pass `onBack` and hide the profile button in favor of back navigation.
- Removed the redundant `Needs review` card (`onPending`) from `ProfilePreferences` / `SettingsContent` in [ProfilePreferences.kt](android/app/src/main/java/com/financetracker/presentation/screens/ProfilePreferences.kt) and cleaned up unused `onPending` parameters in `FinanceNavigation.kt` and `MainActivity.kt`.
- Extended [PendingQueueHelpersTest.kt](android/app/src/test/java/com/financetracker/presentation/transactions/PendingQueueHelpersTest.kt) and [FinanceNavigationSelectionTest.kt](android/app/src/test/java/com/financetracker/presentation/navigation/FinanceNavigationSelectionTest.kt). Verified offline Android `:app:testDebugUnitTest --tests "com.financetracker.presentation.transactions.*" --tests "com.financetracker.presentation.navigation.*" --tests "com.financetracker.presentation.screens.*"` (`android/.gradle/phase3b-verify`): 23/23 passed (`FinanceNavigationSelectionTest` 5/5, `DashboardAccountsSummaryTest` 5/5, `ProfileSettingsTest` 3/3, `LedgerViewModelTest` 6/6, `PendingQueueHelpersTest` 4/4). Compose instrumentation/device tests were not run in this environment (no emulator/device attached).
