# Database Schema & Data Models

> **Project:** Personal Finance Tracker  
> **Status:** Approved Architecture Blueprint  
> **Last Updated:** 2026-12-08<br>
> **Primary Engine:** PostgreSQL 16 (Server) & Room / SQLite 3.35+ (Android Client)

---

## 1. Entity-Relationship Diagram (ERD)

```mermaid
erDiagram
    users ||--o{ refresh_tokens : has
    users ||--o{ accounts : owns
    users ||--o{ categories : customizes
    users ||--o{ transactions : logs
    users ||--o{ friends : maintains
    users ||--o{ settlements : records
    users ||--o{ budgets : sets
    users ||--o{ savings_goals : tracks
    users ||--o{ recurring_rules : schedules
    users ||--o{ sync_tombstones : tracks

    accounts ||--o{ transactions : "source account"
    accounts ||--o{ transactions : "destination (transfer)"
    accounts ||--o{ settlements : "received/paid via"
    accounts ||--o{ recurring_rules : executes_via

    categories ||--o{ categories : "parent category"
    categories ||--o{ transactions : categorizes
    categories ||--o{ budgets : applies_to
    categories ||--o{ recurring_rules : assigns

    transactions ||--o| split_bills : "split details"
    transactions ||--o{ savings_contributions : "links to goal"

    split_bills ||--o{ split_bill_members : allocates
    friends ||--o{ split_bill_members : participates
    friends ||--o{ settlements : settles_with

    savings_goals ||--o{ savings_contributions : receives
```

---

## 2. Global Design Conventions & Constraints

1. **Primary Keys:** Synchronized entities use a client-generated **UUIDv7** (stored as `UUID` in PostgreSQL and `String` or 16-byte `ByteArray` in SQLite). UUIDv7 provides natural time-ordering. User accounts use a server-generated **UUIDv4**.
2. **Monetary Precision:** All amounts are defined as **`NUMERIC(14, 2)`** with explicit `CHECK (amount >= 0)` constraints. Floating-point arithmetic (`FLOAT`, `DOUBLE`) is strictly prohibited.
3. **Auditing & Sync Fields:** Every synchronized table includes:
   - `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`
   - `updated_at TIMESTAMPTZ NOT NULL DEFAULT now()`
   - `is_deleted BOOLEAN NOT NULL DEFAULT FALSE`
   - `deleted_at TIMESTAMPTZ NULL`
4. **Foreign Key Integrity:** All multi-tenant tables enforce an explicit `user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE`.

---

## 3. PostgreSQL Table Definitions

### 3.1 `users`
Core user identity and application preferences.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Server-generated user UUID (v4) |
| `email` | `VARCHAR(255)` | `UNIQUE NOT NULL` | Login email, stored lowercase for registrations |
| `hashed_password` | `VARCHAR(255)` | `NOT NULL` | Argon2id password hash with legacy bcrypt verification |
| `full_name` | `VARCHAR(150)` | `NOT NULL` | Display name |
| `base_currency` | `CHAR(3)` | `NOT NULL DEFAULT 'INR'` | ISO-4217 Currency Code |
| `is_active` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | Active account flag |
| `is_verified` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Email verified flag |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Record creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

Revision `0004_users_email_lower` adds the unique index `uq_users_email_lower` on `lower(email)`. If manually imported accounts already differ only by email case, reconcile those accounts before applying the revision. The migration leaves existing rows intact.

---

### 3.2 `refresh_tokens`
Stores refresh token digests and their consumption state. The session row controls family-wide revocation and expiration.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Token record UUID |
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Owner user |
| `token_hash` | `VARCHAR(64)` | `UNIQUE NOT NULL` | SHA-256 digest of the complete refresh credential |
| `family_id` | `UUID` | `NOT NULL REFERENCES auth_sessions(id) ON DELETE CASCADE` | Login session for rotation and replay detection |
| `expires_at` | `TIMESTAMPTZ` | `NOT NULL` | Expiration timestamp |
| `revoked` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Whether this individual token was consumed or revoked before the session migration |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Issue timestamp |

#### `auth_sessions`

Each login creates a session serialized by its PostgreSQL row lock during refresh and logout.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Session identifier included in new JWTs |

#### `merchant_category_rules` (migration `0019_merchant_category_rules`)

Owner-scoped learned rules mapping a normalized payee/VPA and direction (`EXPENSE` / `INCOME`) to a user-confirmed category label. Updated automatically whenever a user edits a non-transfer transaction's category.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Rule UUID |
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Owner user |
| `direction` | `VARCHAR(8)` | `NOT NULL` | `INCOME` or `EXPENSE` |
| `normalized_payee` | `VARCHAR(200)` | `NOT NULL` | Normalized merchant name or UPI VPA (preserves `@handle`) |
| `category` | `VARCHAR(80)` | `NOT NULL` | User-chosen category label |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` | First learned timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL` | Last updated timestamp |

Unique constraint: `uq_merchant_category_rule` on `(user_id, direction, normalized_payee)`.
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Session owner |
| `expires_at` | `TIMESTAMPTZ` | `NOT NULL` | Fixed session deadline |
| `revocation_reason` | `VARCHAR(16)` | Nullable | Logout, reuse, inactive account, or an ambiguous legacy family |

Revision `0005_auth_sessions` backfills existing families. A family with exactly one unrevoked token inherits that token's deadline. Other families are treated as revoked. Downgrading copies family-wide revocations back into legacy token rows.

#### `auth_rate_buckets`

The primary key is an HMAC of the route action, client address, and window. Each bucket stores the attempt count and UTC Unix expiry time. The expiry index supports pruning old buckets.

---

### 3.3 `accounts`

**Phase 4A physical schema (revision `0007_financial_accounts`):** UUIDv4 `id`, indexed owner `user_id` referencing `users`, `name`, `account_type` (four values listed below), three-letter `currency`, optional four-digit `account_number_suffix`, `opening_balance` and `current_balance` as `NUMERIC(14, 2)`, UTC `created_at` and `updated_at`, and nullable UTC `archived_at`. Unlisted presentation and credit-limit fields in the blueprint below are not implemented. The database constrains the type and opening balance sign. Current balance is initialized from opening balance, with card debt stored as a negative position; future postings will update current balance independently. Archive retains the row.
Financial containers representing real-world bank accounts, cards, and wallets.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Account UUIDv7 |
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Account owner |
| `name` | `VARCHAR(100)` | `NOT NULL` | e.g., "HDFC Salary Account", "Amazon Pay ICICI" |
| `account_type` | `VARCHAR(20)` | `NOT NULL CHECK (account_type IN ('BANK', 'CREDIT_CARD', 'CASH', 'UPI_WALLET'))` | Asset/Liability type |
| `institution_name` | `VARCHAR(100)` | `NULL` | Bank or issuer name (e.g., "HDFC Bank") |
| `account_number_suffix` | `VARCHAR(6)` | `NULL` | Last 4 digits (used for SMS pattern matching) |
| `currency` | `CHAR(3)` | `NOT NULL DEFAULT 'INR'` | ISO-4217 Currency Code |
| `current_balance` | `NUMERIC(14, 2)` | `NOT NULL DEFAULT 0.00` | Reconciled current balance |
| `credit_limit` | `NUMERIC(14, 2)` | `NULL CHECK (credit_limit >= 0)` | Total credit limit (for credit cards) |
| `billing_cycle_day` | `SMALLINT` | `NULL CHECK (billing_cycle_day BETWEEN 1 AND 31)` | Day of month statement is generated |
| `payment_due_day` | `SMALLINT` | `NULL CHECK (payment_due_day BETWEEN 1 AND 31)` | Day of month payment is due |
| `color_hex` | `CHAR(7)` | `NOT NULL DEFAULT '#2563EB'` | UI branding color hex (e.g., `#2563EB`) |
| `icon_name` | `VARCHAR(50)` | `NOT NULL DEFAULT 'account_balance'` | Material icon identifier |
| `is_archived` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Hidden from daily views |
| `is_deleted` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Soft delete marker |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

---

### 3.4 `categories`
Hierarchical spending and income categories.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Category UUIDv7 |
| `user_id` | `UUID` | `NULL REFERENCES users(id) ON DELETE CASCADE` | NULL = System Default; User UUID = Custom |
| `parent_id` | `UUID` | `NULL REFERENCES categories(id) ON DELETE SET NULL` | Self-referencing FK for subcategories |
| `name` | `VARCHAR(100)` | `NOT NULL` | e.g., "Food & Dining", "Groceries", "Salary" |
| `category_type` | `VARCHAR(10)` | `NOT NULL CHECK (category_type IN ('EXPENSE', 'INCOME', 'TRANSFER'))` | High-level ledger type |
| `icon_name` | `VARCHAR(50)` | `NOT NULL DEFAULT 'category'` | Material symbol icon identifier |
| `color_hex` | `CHAR(7)` | `NOT NULL DEFAULT '#64748B'` | UI color hex |
| `is_system` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | System immutable category flag |
| `is_deleted` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Soft delete marker |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

---

### 3.5 `transactions`

**Phase 4B physical schema (revision `0008_transaction_ledger`):** `transactions` uses a server UUIDv4, owner UUID, required account and optional destination account, kind, currency, `NUMERIC(14,2)` amount and immutable original amount, date, category label, description, notes, payment method, timestamps, version, and nullable void timestamp. The table constrains positive amounts and valid transfer legs. The owner/date index supports listing; the unique owner/request key plus request fingerprint makes manual posts and transfers idempotent.

`transaction_revisions` stores append-only snapshots and operation timestamps keyed by transaction UUID and revision. Future splits can reference the same canonical UUID without editing the original amount. Phase 4B does not store splits.

**Phase 09A (revision `0015_transaction_edit_receipts`):** `transaction_edit_receipts` stores the owner and mutation key (composite primary key), normalized edit fingerprint, and the canonical transaction ID and applied version (indexed composite foreign key to `transaction_revisions`). The receipt, audit, posting and balance effects commit under the existing owner lock in one transaction. A successful replay reads the immutable revision instead of returning the ledger's newer state. Existing transactions, revisions and creation keys are unchanged.

The existing `transaction_candidates` table now also acts as provenance. Original normalized facts, delivery scope/identifier and optional batch remain intact. Added: nullable canonical transaction UUID, review status and version, reviewed draft, last decision fingerprint and timestamps. Legacy rows remain PENDING; their creation/modification timestamps are initialized at migration time because Phase 01 did not store those timestamps. One transaction can have multiple linked observations. No raw SMS or email bodies are stored. The older table description below is the planning blueprint, not the Phase 4B physical schema.
Core financial journal storing income, expense, and transfer movements.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Transaction UUIDv7 |
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Transaction owner |
| `account_id` | `UUID` | `NOT NULL REFERENCES accounts(id) ON DELETE RESTRICT` | Primary / source account debited or credited |
| `to_account_id` | `UUID` | `NULL REFERENCES accounts(id) ON DELETE RESTRICT` | Destination account (only for `TRANSFER`) |
| `category_id` | `UUID` | `NULL REFERENCES categories(id) ON DELETE SET NULL` | Assigned spending or income category |
| `transaction_type` | `VARCHAR(10)` | `NOT NULL CHECK (transaction_type IN ('EXPENSE', 'INCOME', 'TRANSFER'))` | Direction of funds |
| `amount` | `NUMERIC(14, 2)` | `NOT NULL CHECK (amount > 0)` | **Gross** bank transaction amount |
| `personal_amount` | `NUMERIC(14, 2)` | `NOT NULL CHECK (personal_amount >= 0)` | **Net personal share** (Gross minus friends' split) |
| `currency` | `CHAR(3)` | `NOT NULL DEFAULT 'INR'` | Currency code |
| `transaction_date` | `TIMESTAMPTZ` | `NOT NULL` | Real-world date & time of transaction |
| `status` | `VARCHAR(20)` | `NOT NULL DEFAULT 'CONFIRMED' CHECK (status IN ('CONFIRMED', 'PENDING_REVIEW', 'DRAFT'))` | Confirmation state |
| `merchant_name` | `VARCHAR(150)` | `NULL` | Extracted or entered merchant/payee |
| `is_split` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Indicates linked row in `split_bills` |
| `note` | `TEXT` | `NULL` | User personal notes |
| `tags` | `VARCHAR(50)[]` | `NOT NULL DEFAULT '{}'` | Searchable tag array (e.g. `['trip', 'reimbursable']`) |
| `reference_number` | `VARCHAR(100)` | `NULL` | Bank UTR, card auth code, or UPI Ref ID |
| `source_sms_hash` | `VARCHAR(64)` | `NULL` | Deduplication hash if generated via SMS |
| `is_deleted` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Soft delete marker |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

---

### 3.6 `friends`
Local directory of contacts for expense sharing.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Friend UUIDv7 |
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Owner user |
| `name` | `VARCHAR(150)` | `NOT NULL` | Friend name |
| `phone_number` | `VARCHAR(20)` | `NULL` | Optional phone for identification |
| `email` | `VARCHAR(255)` | `NULL` | Optional email |
| `is_active` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | Active contact status |
| `is_deleted` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Soft delete marker |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

---

### 3.7 `split_bills` & `split_bill_members`
Normalizes group expense distribution without modifying original account debits.

#### `split_bills`
| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Split Bill UUIDv7 |
| `transaction_id` | `UUID` | `UNIQUE NOT NULL REFERENCES transactions(id) ON DELETE CASCADE` | 1-to-1 link with parent transaction |
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Split owner |
| `total_amount` | `NUMERIC(14, 2)` | `NOT NULL CHECK (total_amount > 0)` | Equal to `transaction.amount` |
| `user_share_amount` | `NUMERIC(14, 2)` | `NOT NULL CHECK (user_share_amount >= 0)` | Equal to `transaction.personal_amount` |
| `split_strategy` | `VARCHAR(20)` | `NOT NULL CHECK (split_strategy IN ('EQUAL', 'EXACT', 'PERCENTAGE', 'SHARES'))` | Strategy used |
| `notes` | `VARCHAR(255)` | `NULL` | Split description (e.g. "Goa Dinner") |
| `is_deleted` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Soft delete marker |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

#### `split_bill_members`
| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Member Allocation UUIDv7 |
| `split_bill_id` | `UUID` | `NOT NULL REFERENCES split_bills(id) ON DELETE CASCADE` | Parent split bill |
| `friend_id` | `UUID` | `NOT NULL REFERENCES friends(id) ON DELETE RESTRICT` | Friend who owes money |
| `owed_amount` | `NUMERIC(14, 2)` | `NOT NULL CHECK (owed_amount > 0)` | Amount friend is obligated to repay |
| `settled_amount` | `NUMERIC(14, 2)` | `NOT NULL DEFAULT 0.00 CHECK (settled_amount >= 0)` | Amount repaid so far |
| `settlement_status` | `VARCHAR(20)` | `NOT NULL DEFAULT 'UNPAID' CHECK (settlement_status IN ('UNPAID', 'PARTIALLY_PAID', 'SETTLED'))` | Debt status |
| `is_deleted` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Soft delete marker |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

---

### 3.8 `settlements`
Immutable ledger records of money returned by or paid to friends.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Settlement UUIDv7 |
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | User receiving or paying settlement |
| `friend_id` | `UUID` | `NOT NULL REFERENCES friends(id) ON DELETE RESTRICT` | Friend involved in settlement |
| `account_id` | `UUID` | `NOT NULL REFERENCES accounts(id) ON DELETE RESTRICT` | Bank/Cash account where funds were received |
| `amount` | `NUMERIC(14, 2)` | `NOT NULL CHECK (amount > 0)` | Amount settled |
| `settlement_type` | `VARCHAR(20)` | `NOT NULL CHECK (settlement_type IN ('RECEIVED_FROM_FRIEND', 'PAID_TO_FRIEND'))` | Direction of settlement |
| `settlement_date` | `TIMESTAMPTZ` | `NOT NULL` | Date money transferred |
| `notes` | `VARCHAR(255)` | `NULL` | e.g. "GPay settlement for dinner" |
| `is_deleted` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Soft delete marker |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

---

### 3.9 `budgets`

**Phase 08A physical schema (revision `0013_financial_planning`, extended in `0017_standing_budgets`):** UUID, owner FK,
UTC calendar month (`YYYY-MM`, acting as the effective start month for standing budgets), historical ledger category label,
fixed currency, positive `NUMERIC(14,2)` limit, nullable integer threshold (1–100), additive `is_standing`
(`BOOLEAN NOT NULL DEFAULT false`) and `is_total` (`BOOLEAN NOT NULL DEFAULT false`) flags, and UTC timestamps. An owner can
hold at most one budget for a given month, currency, and category label, and at most one standing total budget per currency
(and one standing budget per currency/category). Progress and overspending are computed from canonical entries on read;
neither is persisted. The blueprint below includes future budget types and fields not implemented in Phase 08A.
Spending ceiling targets evaluated against personal expenses.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Budget UUIDv7 |
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Budget owner |
| `category_id` | `UUID` | `NOT NULL REFERENCES categories(id) ON DELETE CASCADE` | Tracked category |
| `amount` | `NUMERIC(14, 2)` | `NOT NULL CHECK (amount > 0)` | Spending limit |
| `period` | `VARCHAR(10)` | `NOT NULL CHECK (period IN ('WEEKLY', 'MONTHLY', 'YEARLY'))` | Target period |
| `start_date` | `DATE` | `NOT NULL` | Budget effective start date |
| `end_date` | `DATE` | `NULL` | Optional expiry date |
| `alert_threshold_percent` | `SMALLINT` | `NOT NULL DEFAULT 80 CHECK (alert_threshold_percent BETWEEN 1 AND 100)` | Warning alert threshold |
| `is_active` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | Active monitoring status |
| `is_deleted` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Soft delete marker |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

---

### 3.10 `savings_goals` & `savings_contributions`

**Phase 08A physical schema:** `savings_goals` stores UUID, owner FK, name, fixed currency,
positive `NUMERIC(14,2)` target, nullable target date, and UTC timestamps.
`savings_contributions` stores UUID, goal FK with cascade delete, positive `NUMERIC(14,2)` amount,
UTC creation time, and a key unique within that goal. A contribution does not reference a ledger
transaction or mutate balances. Totals, completion, and progress are derived on read. The blueprint
below includes additional fields not implemented in Phase 08A.
Long-term savings target tracking with allocated contribution history.

#### `savings_goals`
| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Goal UUIDv7 |
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Goal owner |
| `name` | `VARCHAR(150)` | `NOT NULL` | e.g., "Emergency Fund", "Japan Trip" |
| `target_amount` | `NUMERIC(14, 2)` | `NOT NULL CHECK (target_amount > 0)` | Target amount |
| `current_amount` | `NUMERIC(14, 2)` | `NOT NULL DEFAULT 0.00 CHECK (current_amount >= 0)` | Current accumulated funds |
| `target_date` | `DATE` | `NULL` | Target completion date |
| `color_hex` | `CHAR(7)` | `NOT NULL DEFAULT '#10B981'` | UI accent color |
| `status` | `VARCHAR(20)` | `NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'COMPLETED', 'ARCHIVED'))` | Goal state |
| `is_deleted` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Soft delete marker |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

#### `savings_contributions`
| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Contribution UUIDv7 |
| `goal_id` | `UUID` | `NOT NULL REFERENCES savings_goals(id) ON DELETE CASCADE` | Linked goal |
| `transaction_id` | `UUID` | `NULL REFERENCES transactions(id) ON DELETE SET NULL` | Linked transfer transaction (optional) |
| `amount` | `NUMERIC(14, 2)` | `NOT NULL CHECK (amount > 0)` | Contribution amount |
| `contribution_date` | `TIMESTAMPTZ` | `NOT NULL` | Date credited |
| `notes` | `VARCHAR(255)` | `NULL` | Notes |
| `is_deleted` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Soft delete marker |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

---

### 3.11 `recurring_rules`
Schedules for recurring bills, loans, and subscriptions.

**Phase 08B physical schema (revision `0014_recurring_finance`):** The following replaces the
planning blueprint below for the implemented recurrence model.

| Table | Stored data and invariants |
| --- | --- |
| `recurring_schedules` | Owner/account foreign keys, currency, validated JSON schedule terms, status, version, anchored effective date and generation cursor. |
| `recurring_occurrences` | Owner and schedule, stable ID, unique schedule/date, issued payment terms, dismissal and failure summary, and nullable unique FK to the existing transaction ledger. |
| `recurring_confirmation_attempts` | Append-only sequence per occurrence; UTC time, scoped retry key and payload fingerprint, outcome code and optional canonical transaction FK. |
| `recurring_reminder_preferences` | Owner primary key, enabled flag and integer lead days. Defaults are resolved in the service when no row exists. |

Expected occurrences are not accounting entries. No automatic cash movement, duplicate ledger table,
or provider data is added.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Rule UUIDv7 |
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Rule owner |
| `account_id` | `UUID` | `NOT NULL REFERENCES accounts(id) ON DELETE RESTRICT` | Default debit account |
| `category_id` | `UUID` | `NOT NULL REFERENCES categories(id) ON DELETE RESTRICT` | Assigned category |
| `merchant_name` | `VARCHAR(150)` | `NOT NULL` | e.g., "Netflix", "Airtel Broadband" |
| `amount` | `NUMERIC(14, 2)` | `NOT NULL CHECK (amount > 0)` | Expected recurring amount |
| `frequency` | `VARCHAR(20)` | `NOT NULL CHECK (frequency IN ('DAILY', 'WEEKLY', 'MONTHLY', 'QUARTERLY', 'YEARLY'))` | Recurrence pattern |
| `next_due_date` | `DATE` | `NOT NULL` | Upcoming payment date |
| `auto_confirm` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Auto-post vs prompt notification |
| `is_active` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | Active schedule status |
| `is_deleted` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Soft delete marker |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Last update timestamp |

---

### 3.12 `sync_tombstones`
Tracks entity deletions so offline devices can synchronize deletions regardless of how long they were offline.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Tombstone UUID |
| `user_id` | `UUID` | `NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Entity owner |
| `entity_type` | `VARCHAR(50)` | `NOT NULL` | Table name (e.g. `'transactions'`) |
| `entity_id` | `UUID` | `NOT NULL` | Deleted entity UUID |
| `deleted_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT now()` | Timestamp of deletion |

---

## 4. Local Android Schema

Phase 4B adds `cached_ledger_pages(owner TEXT, id TEXT, ciphertext BLOB)` with key `(owner, id)` in Room v3. Page keys distinguish pending-state pages from transaction-query pages; query parameters are hashed into keys rather than stored in plaintext. The payload uses the existing Android Keystore AES-GCM cipher and is read only under the active owner. This is a cache of complete server pages, not a second ledger or an offline write queue.

**Phase 09A (Room v5):** The additive v4 → v5 migration preserves the existing cache and adds `transaction_mutations` (autoincrement sequence, owner, local posting ID, unique mutation ID, optional server ID, state, error code and encrypted request) and `transaction_acknowledgements` (owner/local ID primary key, unique owner/server ID, encrypted latest acknowledged snapshot). Only ordering and routing metadata is stored outside ciphertext. The owner and mutation/local ID are bound as associated data. Acknowledgement, binding dependent rows to the server transaction, and removing the completed head are one Room transaction; unknown and rejected outcomes retain the encrypted draft. These tables do not store split state or substitute for the canonical ledger.

Phase 4A adds `cached_accounts(owner TEXT, id TEXT, ciphertext BLOB)` with primary key `(owner, id)` in [Room schema version 2](../android/app/schemas/com.financetracker.data.local.FinanceDatabase/2.json). The additive migration keeps the v1 schema anchor. The AES-GCM payload contains the account metadata and exact decimal strings; Android converts these to signed minor units when reading. An Android Keystore key encrypts the payload and authenticates it against the owner and account identifiers. No login or refresh token is stored in Room. Android 12+ extraction rules exclude database files from cloud backup and device transfer.

In [Room schema version 1](../android/app/schemas/com.financetracker.data.local.FinanceDatabase/1.json), the only application table was the empty `schema_anchor` table. The shell did not open the database or store data. Version 2 retains platform SQLite and encrypts account payloads as described above; it does not implement the planned whole-database SQLCipher configuration. Destructive fallback is not enabled.

### Planned `sms_inbox_logs` table (device-only)
This table exists **exclusively on the Android client** in the encrypted Room database to support parser audits, synthetic test validation, and duplicate rejection.

| Column | Type | Description |
|---|---|---|
| `id` | `TEXT PRIMARY KEY` | Local UUID |
| `sms_fingerprint_hash` | `TEXT UNIQUE NOT NULL` | SHA-256 of `(sender, amount, date_window, ref)` |
| `sender_address` | `TEXT NOT NULL` | Sender tag (e.g. `VK-HDFCBK`) |
| `received_timestamp` | `INTEGER NOT NULL` | Epoch milliseconds |
| `parsed_amount` | `TEXT NULL` | Extracted amount string |
| `parsed_merchant` | `TEXT NULL` | Extracted merchant / VPA |
| `parsed_account_suffix` | `TEXT NULL` | Extracted last 4 digits |
| `parsed_type` | `TEXT NULL` | DEBIT, CREDIT, or REFUND |
| `status` | `TEXT NOT NULL` | `PENDING_REVIEW`, `CONFIRMED`, `IGNORED`, `DUPLICATE` |
| `linked_transaction_id` | `TEXT NULL` | FK to local `transactions.id` upon confirmation |

---

## 5. Performance Indexes & Query Optimization

```sql
-- Fast Multi-Tenant Filtering by User
CREATE INDEX idx_accounts_user_id ON accounts(user_id) WHERE is_deleted = FALSE;
CREATE INDEX idx_categories_user_id ON categories(user_id) WHERE is_deleted = FALSE;
CREATE INDEX idx_friends_user_id ON friends(user_id) WHERE is_deleted = FALSE;

-- High-Performance Timeline & Analytics Queries
CREATE INDEX idx_transactions_user_date ON transactions(user_id, transaction_date DESC) WHERE is_deleted = FALSE;
CREATE INDEX idx_transactions_user_cat ON transactions(user_id, category_id, transaction_date DESC) WHERE is_deleted = FALSE;
CREATE INDEX idx_transactions_user_account ON transactions(user_id, account_id, transaction_date DESC) WHERE is_deleted = FALSE;
CREATE INDEX idx_transactions_sms_hash ON transactions(source_sms_hash) WHERE source_sms_hash IS NOT NULL;

-- High-Watermark Delta Sync Queries
CREATE INDEX idx_sync_transactions ON transactions(user_id, updated_at);
CREATE INDEX idx_sync_accounts ON accounts(user_id, updated_at);
CREATE INDEX idx_sync_categories ON categories(user_id, updated_at);
CREATE INDEX idx_sync_split_bills ON split_bills(user_id, updated_at);
CREATE INDEX idx_sync_settlements ON settlements(user_id, updated_at);
CREATE INDEX idx_sync_tombstones ON sync_tombstones(user_id, deleted_at);

-- Split Member Lookups
CREATE INDEX idx_split_members_bill ON split_bill_members(split_bill_id);
CREATE INDEX idx_split_members_friend ON split_bill_members(friend_id);
```

---

## 6. Alembic Migration Strategy

1. **Reversible Migrations:** Every migration must provide robust `upgrade()` and `downgrade()` functions.
2. **Safe Schema Evolutions:**
   - Never rename or drop columns in a live release.
   - New columns must be added as `NULL` or provide a default value.
   - Deprecate columns in Phase N, make redundant in Phase N+1, drop in Phase N+2.
3. **Automated CI Validation:** GitHub Actions executes `alembic upgrade head` against a transient PostgreSQL container on every Pull Request before running integration test suites.

## 7. Planned Ingestion and Provider Records

These are logical entities for a future additive migration. Existing tables, migration history, and ledger accounting remain authoritative.

| Entity | Planned fields and invariants |
| --- | --- |
| Email connection metadata | Extend the Phase 2C connection with consent version, minimized display label, and sync timestamps when those features are added. |
| `ingestion_sources` and `source_observations` | User-owned source namespace (`MANUAL`, `ANDROID_SMS`, `EMAIL`), device or connection scope, opaque external ID, parser version, first-seen time, batch, and optional candidate or canonical transaction link. Unique source delivery key per owner and namespace. No raw content. |
| `import_batches` and `sync_cursors` | Connection, bounded date range, historical or incremental mode, state, counts, timestamps and errors. Keep one durable incremental checkpoint per connection and cursor type. Keep backfill pagination state independent. |
| `transaction_candidates` | Normalized decimal amount and currency, direction, time, optional account and reference hints, parser version and confidence, review state and version. States include pending, confirmed, matched, and dismissed. |
| `reconciliation_matches` | Candidate, possible ledger or candidate match, reason codes and confidence, match state, and resolution. User-scoped indexes for normalized references and reconciliation lookup. Similarity alone must not be a uniqueness constraint. |
| `pending_transaction_decisions` | Candidate, actor, accepted edits, action, idempotency key, expected version, timestamp, and canonical transaction reference for a confirmed or matched decision. Enforce one terminal decision per candidate and record provenance atomically. |

`transactions` remains the canonical ledger. Observations can converge on one row without multiplying balance changes. Preserve gross amount and original payment evidence, and retain separate split receivables and settlements. All candidate, provenance, and decision relationships enforce user ownership. Backfill legacy `source_sms_hash` into provenance where safe and retain it for compatibility until a separately reviewed deprecation. Mailbox or import-data deletion removes or detaches email provenance according to the retention policy while retaining confirmed financial records.

### Phase 01 physical schema

Revision `0003_pending_candidates` introduces `transaction_candidates` for unposted observations. Columns store the candidate UUID, owning user, source, namespace, stable delivery ID, optional first import batch UUID, and canonical facts as validated JSON. Money and confidence serialize as decimal strings and timestamps use UTC. A unique constraint covers owner, source, namespace and delivery ID. Membership in this staging table represents pending review. Ledger IDs and review transitions remain part of the planned ledger design above.

### Phase 2C physical schema

The encryption enhancements keep the existing binary ciphertext columns. Cloud KMS stores ASCII `gcp-kms:v1:<base64>` bytes. Optional AES-256-GCM stores ASCII `aes-gcm:v1:<key-id>:<base64>` bytes. Both authenticate the record and purpose. Untagged legacy AWS values or a provider change require the controlled transition described in [Cloud KMS provisioning and migration](GCP_KMS.md) and [AES-GCM configuration](AES_GCM.md).

Revision `0006_email_connections` adds two tables. Disconnect grants before a production downgrade that would remove the stored revocation credentials.

| Table | Data and constraints |
| --- | --- |
| `connected_email_accounts` | UUID, owning application user, provider, Google subject digest, connection status, encrypted access and refresh credentials, and UTC expirations. Unique on owner/provider and on provider/subject digest. Successful disconnect clears the credentials and subject digest. |
| `email_oauth_flows` | UUID, owning user, application session, provider, client platform, state digest, completion digest, encrypted authorization code, and UTC expiration. At most one flow per owner and provider. A valid callback clears the unique state digest. Completion deletes the flow. |

### Phase 5B custom category catalog

The additive `categories` table stores owner-scoped UUIDs, names, case-folded name keys, direction and timestamps. A unique constraint on owner, direction and normalized key prevents duplicate custom names. Default categories are a read-only application catalog. The existing ledger's nullable category label remains an historical snapshot rather than being rewritten or made a foreign key.


## 8. Phase 06 physical split ledger

Alembic revision `0010_split_ledger` adds the following tables after the category catalog. This is the implemented schema, superseding the earlier planning tables in Sections 3.6–3.8. Existing ledger and provenance columns are unchanged; historical unsplit expenses still count at their posted amount.

| Table | Persisted fields and invariants |
| --- | --- |
| `friends` | UUID, owner FK, name, archived flag, and timestamps. Archival retains history and blocks adding the contact to new allocations. |
| `split_bills` | UUID, owner FK, unique canonical transaction FK, gross, refunded and personal amounts, strategy, version, and timestamps. Combined refunds and personal amount cannot exceed gross. |
| `split_bill_members` | Composite key (split ID, friend ID), share amount and net settled amount. A database check enforces `0 <= settled_amount <= amount`. |
| `split_revisions` | Composite key (split ID, version), JSON snapshot after creation, correction, or refund. Receipts and reversals are audited separately by immutable cash events. |
| `settlements` | UUID, owner, split, optional friend, account, currency, positive amount, event kind (RECEIPT, REFUND, REVERSAL), unique reversal link, owner-scoped unique request key, request fingerprint, and timestamps. Reversals are negative account effects but keep a positive amount in history. |

All stored money uses `NUMERIC(14,2)`; allocation and apportionment use integer cents. The per-owner ledger lock serializes writes across splits, settlements, refunds and canonical ledger edits. The service checks all foreign references against that owner and applies cash changes and reconciliation in the same database transaction. A rollback migration refuses to discard recorded cash events, since deleting them would orphan their balance effects.

Android uses the existing encrypted, owner-keyed Room ledger cache for confirmed split snapshots; no Room schema change is needed.

### Split groups extension (revision `0018_split_groups`)

Revision `0018_split_groups` adds optional group organization for split bills without altering existing ungrouped split rows or historical ledger semantics.

| Table / Column | Persisted fields and invariants |
| --- | --- |
| `split_groups` | UUID PK, `user_id` FK (`users.id`, cascade delete, indexed), `name` (`VARCHAR(150)`, not null), nullable `description` (`VARCHAR(500)`), `archived` (`BOOLEAN`, default `false`), `version` (`INTEGER`, default `1`), and UTC timestamps. |
| `split_group_members` | Composite PK (`group_id`, `friend_id`) referencing `split_groups.id` (cascade delete) and `friends.id` (indexed). All members must belong to the group owner. |
| `split_bills.group_id` | Additive nullable UUID FK referencing `split_groups.id` (indexed). Existing ungrouped bills remain `NULL`. |

Group status (`empty`, `active`, `settled`), per-currency gross and outstanding totals, and `settled_at` are computed dynamically on the server from non-voided linked `split_bills` and active `settlements` (excluding reversed receipts). Removing a friend from a group is blocked while that friend has outstanding debt on a non-voided bill in that group. A downgrade migration refuses to drop group tables if any split bill references a group.

## 9. Phase 07A ingestion progress

Revision `0011_gmail_import_batches` creates `gmail_import_batches`, keyed by owner UUID and client batch UUID. It stores the server-only mailbox digest, immutable UTC delivery dates, provider pagination checkpoint, unprocessed opaque IDs for one page, retry state, counters and timestamps. No OAuth credentials or message bodies are stored there. Existing `transaction_candidates` retains its owner/source/namespace/delivery uniqueness and first-import UUID; its JSON facts add optional `kind` (legacy default `payment`) and permit unknown imported timestamp/direction. Existing ledger tables are unchanged.

Phase 09B revision `0016_gmail_history` adds mode, stage, page counts, coverage-gap flag, and private start/target history IDs to Gmail batches. Previous batches retain historical behavior. `gmail_history_checkpoints` stores the last committed Gmail history ID by owner and mailbox digest. `gmail_sync_aliases` maps coalesced owner/request UUIDs to the same canonical batch, including for terminal replays. Provider results and cursor changes are persisted in the same PostgreSQL transaction as candidate staging. No Room schema or ledger schema changes are required.

Room migration 3→4 adds `cached_sms_candidates`, keyed by owner and opaque local delivery key. It stores encrypted normalized payloads and an optional backend candidate receipt. The insert ignores an existing local key; a lost backend response can be retried with the original delivery UUID. No raw SMS, sender or plaintext transaction facts are persisted.

## 10. Phase 07B source grouping

Revision `0012_candidate_reconciliation` adds nullable `primary_candidate_id` (indexed self-reference) and `reconciliation` (method and reason codes) to `transaction_candidates`. Existing observations remain independent until new reconciliation or a user decision. All group lookups are owner-scoped. Linking moves references, not amounts or balances; versions advance with review decisions and canonical source attachments. A confirmed group's secondary observations retain their individual delivery identity and also reference the single canonical transaction. The Room and ledger schemas are unchanged.
