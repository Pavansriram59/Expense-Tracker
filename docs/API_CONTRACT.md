# REST API Contract & Specification

> **Project:** Personal Finance Tracker  
> **Status:** Approved Architecture Blueprint  
> **Last Updated:** 2026-12-08<br>
> **Base URL:** `https://api.financetracker.local/v1`  
> **Format:** JSON (`application/json`)  
> **Auth:** Bearer JWT in `Authorization` header

---

## 1. Global Conventions & Protocols

### 1.1 Headers
| Header | Required | Description |
|---|---|---|
| `Authorization` | Yes (for protected endpoints) | `Bearer <access_token>` |
| `Content-Type` | Yes (for POST/PATCH) | `application/json` |
| `X-Request-ID` | Recommended | Client-generated UUID for distributed request tracing |
| `X-Client-Version` | Recommended | e.g. `android-1.0.0` or `web-1.0.0` |

### 1.2 Data Formatting Standards
- **Identifiers:** Standard lowercase UUID strings. The backend generates version 4 UUIDs for user accounts. Synchronized entities use version 7 UUIDs.
- **Monetary Values:** Fixed-point strings with exactly 2 decimal places (e.g. `"1499.50"`). Never floating-point numbers.
- **Timestamps:** ISO 8601 formatted in UTC with trailing `Z` (e.g. `"2026-11-16T14:30:00Z"`).
- **Dates:** ISO 8601 calendar date (e.g. `"2026-11-16"`).

### 1.3 Standard Error Envelope (RFC 7807 Inspired)
All 4xx and 5xx responses conform strictly to this structure:
```json
{
  "code": "RESOURCE_NOT_FOUND",
  "detail": "Transaction with id 018d42b1-6a9c-7000-8000-000000000001 was not found.",
  "errors": [
    {
      "field": "transaction_id",
      "message": "Invalid UUID format or resource does not exist"
    }
  ],
  "request_id": "c56a4180-65aa-42ec-a945-5fd21dec0538"
}
```

---

## 2. Authentication & Profile Endpoints

The backend serves these paths under `/api/v1` and its existing `/v1` alias. Interactive OpenAPI documentation is available at `/docs`.

### `POST /auth/register`
Create an active account with an unverified email address. The server trims and lowercases the email before storage and trims the display name. Passwords must contain 8 to 128 characters and are used exactly as supplied. The display name must contain 1 to 150 characters. `base_currency` defaults to `INR` and accepts a three-letter ASCII currency code, normalized to uppercase.

**Request**
```json
{
  "email": "user@example.com",
  "password": "SecurePassword123!",
  "full_name": "Sriram Kumar",
  "base_currency": "INR"
}
```
**Response `201 Created`**
```json
{
  "id": "b549366c-b99d-4abf-a741-119aa8b5132c",
  "email": "user@example.com",
  "full_name": "Sriram Kumar",
  "base_currency": "INR",
  "is_active": true,
  "is_verified": false,
  "created_at": "2026-12-08T14:30:00Z",
  "updated_at": "2026-12-08T14:30:00Z"
}
```

Duplicate email registrations return `409 EMAIL_ALREADY_EXISTS` with a generic message. Invalid fields return `422 VALIDATION_ERROR` in the standard error envelope.

---

### `POST /auth/login`
Authenticate with a normalized email and password. Each login opens an independent session and returns a signed HS256 bearer access token and a signed refresh token. The access token has a UUID subject and a default lifetime of 900 seconds.

**Request**
```json
{
  "email": "user@example.com",
  "password": "SecurePassword123!"
}
```
**Response `200 OK`**
```json
{
  "access_token": "eyJhbGciOiJIUzI1NiIsIn...",
  "refresh_token": "<signed-refresh-jwt>",
  "token_type": "bearer",
  "expires_in": 900
}
```

Unknown emails and incorrect passwords return the same `401 INVALID_CREDENTIALS` message. Correct credentials for a deactivated account return `403 USER_DEACTIVATED`. Invalid fields return `422 VALIDATION_ERROR`. Error responses omit submitted values, passwords, and hashes.

Protected routes require the bearer access token. Missing, invalid, and expired credentials return `401` with `WWW-Authenticate: Bearer`. A token for a deactivated account returns `403 USER_INACTIVE`. Use the `SECRET_KEY` environment variable to configure a randomly generated signing key of at least 32 bytes. `ACCESS_TOKEN_EXPIRE_MINUTES` accepts 1 to 15 minutes.

---

### `POST /auth/refresh`
Exchange one refresh token for a new token pair in the same session. Submit it in the JSON body over HTTPS. Login and refresh responses carry `Cache-Control: no-store`.

**Request**
```json
{
  "refresh_token": "<current-refresh-jwt>"
}
```
**Response `200 OK`** (Returns new pair, invalidating the old refresh token)
```json
{
  "access_token": "eyJhbGciOiJIUzI1NiIsIn...",
  "refresh_token": "<replacement-refresh-jwt>",
  "token_type": "bearer",
  "expires_in": 900
}
```

Each login session expires seven days after creation by default. Rotation keeps the original deadline and consumes the submitted token. Replaying a consumed token revokes the entire session, including its access tokens. Concurrent refreshes for the same token can yield one successful exchange followed by a replay response that invalidates the resulting pair. Android and Angular clients should serialize refresh per session and sign in again when the session is revoked or expired.

Refresh failures use `401 INVALID_REFRESH_TOKEN`, `REFRESH_TOKEN_EXPIRED`, `REFRESH_TOKEN_REVOKED`, `TOKEN_REUSE_DETECTED`, or `USER_INACTIVE`. The migration preserves an unambiguous active legacy opaque session at its existing deadline. Its next exchange issues JWTs. Existing access tokens without a session claim remain valid until their original expiration.

---

### `POST /auth/logout` 🔒
Revoke the session identified by the access token immediately. An optional JSON `refresh_token` must belong to the same session and user. An unknown token or a token for a different session returns `404 RESOURCE_NOT_FOUND`. Legacy access tokens without a session claim require their session's refresh token. Other devices stay signed in.

**Response `204 No Content`**

---

### `GET /users/me` 🔒
Retrieve profile and preferences of the authenticated user.

**Response `200 OK`**
```json
{
  "id": "018d42b1-6a9c-7000-8000-000000000001",
  "email": "user@example.com",
  "full_name": "Sriram Kumar",
  "base_currency": "INR",
  "created_at": "2026-11-16T14:30:00Z"
}
```

The authenticated account supplies the identity. The response includes `is_active`, `is_verified`, and `updated_at`.

### `PATCH /users/me` 🔒

Update `full_name`, `base_currency`, or both for the authenticated account. Names are trimmed and must have 1 to 150 characters. Currency must contain three ASCII letters and is normalized to uppercase. Omitted fields keep their current values. Invalid values, explicit nulls, and other fields return `422 VALIDATION_ERROR`. A successful response returns the same profile representation as `GET /users/me`.

### Authentication rate limits

Limits share state across backend instances and apply per client address, across both route prefixes. Registration allows 10 requests per 10 minutes. Login allows 12 requests per minute. Refresh allows 60 requests per minute. Logout allows 30 requests per minute. Excess requests return `429 RATE_LIMITED` with `Retry-After` in seconds. When deployed behind a reverse proxy, configure trusted forwarded addresses at the server boundary.

---

## 3. Account Endpoints

### Phase 4A implemented contract

This contract supersedes the planning examples below. All five operations require a bearer token and scope queries to its user. Unknown IDs and other users' IDs both return `404 ACCOUNT_NOT_FOUND`.

| Method and path | Request and response |
| --- | --- |
| `POST /accounts` | Accepts `name`, `account_type`, optional `currency` (defaults to INR), optional `opening_balance` (defaults to `"0.00"`), and optional `account_number_suffix`. Returns `201` with a server-generated UUIDv4 and a complete account. |
| `GET /accounts` | Returns all owned accounts, including archived accounts, in creation order. |
| `GET /accounts/{id}` | Returns the owned account, including if archived. |
| `PATCH /accounts/{id}` | Accepts `name` and/or `account_number_suffix` (nullable to clear). Returns the updated account; archived accounts return `409 ACCOUNT_ARCHIVED`. Type, currency and opening balance are immutable to preserve interpretation of historical amounts. |
| `POST /accounts/{id}/archive` | Sets `archived_at`, preserving balance and history. Returns the complete account. Repeating the request returns the same archived state. |

Responses include `id`, `user_id`, `name`, `account_type`, `currency`, `opening_balance`, `current_balance`, `account_number_suffix`, `created_at`, `updated_at`, and `archived_at`. Names are trimmed and 1–100 characters. Types are `BANK`, `CASH`, `CREDIT_CARD`, and `UPI_WALLET` (displayed as Digital Wallet). Currency accepts three ASCII letters and is normalized to uppercase. The reference accepts exactly four ASCII digits, never a full account number. Amounts are decimal strings with up to 12 integer digits and at most two fractional digits. Opening positions must be nonnegative for assets and nonpositive for cards. Invalid requests return `422 VALIDATION_ERROR`. Current balance starts at opening balance; requests cannot set current balance directly.

For implemented ledger postings and transfers, see the [Phase 4B contract](#phase-4b-implemented-contract). Income increases asset balances; expenses decrease asset balances or increase card debt (more negative); transfers change both positions atomically without recording income or expense. Paying a card reduces cash and increases its signed position toward zero. Opening positions never count as income.

### Earlier planning examples (not Phase 4A contracts)

### `GET /accounts` 🔒
List all active financial accounts for the authenticated user.

**Response `200 OK`**
```json
[
  {
    "id": "018d42b1-7b00-7000-8000-000000000002",
    "name": "HDFC Salary Account",
    "account_type": "BANK",
    "institution_name": "HDFC Bank",
    "account_number_suffix": "4912",
    "currency": "INR",
    "current_balance": "45250.75",
    "credit_limit": null,
    "billing_cycle_day": null,
    "payment_due_day": null,
    "color_hex": "#2563EB",
    "icon_name": "account_balance",
    "is_archived": false,
    "updated_at": "2026-11-16T14:30:00Z"
  },
  {
    "id": "018d42b1-7b00-7000-8000-000000000003",
    "name": "Amazon Pay ICICI Card",
    "account_type": "CREDIT_CARD",
    "institution_name": "ICICI Bank",
    "account_number_suffix": "8821",
    "currency": "INR",
    "current_balance": "-12400.00",
    "credit_limit": "200000.00",
    "billing_cycle_day": 12,
    "payment_due_day": 2,
    "color_hex": "#DC2626",
    "icon_name": "credit_card",
    "is_archived": false,
    "updated_at": "2026-11-16T14:30:00Z"
  }
]
```

---

### `POST /accounts` 🔒
Create a new financial account. Client supplies UUIDv7.

**Request**
```json
{
  "id": "018d42b1-7b00-7000-8000-000000000004",
  "name": "Cash Wallet",
  "account_type": "CASH",
  "currency": "INR",
  "initial_balance": "3500.00",
  "color_hex": "#10B981",
  "icon_name": "payments"
}
```
**Response `201 Created`**

---

### `POST /accounts/transfer` 🔒
Atomically transfer funds between two accounts. Creates a single `TRANSFER` transaction that updates both balances.

**Request**
```json
{
  "id": "018d42b1-7b00-7000-8000-000000000005",
  "from_account_id": "018d42b1-7b00-7000-8000-000000000002",
  "to_account_id": "018d42b1-7b00-7000-8000-000000000004",
  "amount": "2000.00",
  "transaction_date": "2026-11-16T15:00:00Z",
  "note": "ATM Cash Withdrawal"
}
```
**Response `201 Created`**

---

## 4. Category Endpoints

The example below is an earlier proposal, not the implemented schema. See [Phase 5B](#11-phase-5b-angular-integration) for the live contract.

### `GET /categories` 🔒
Fetch all system-default and user-custom categories.

**Response `200 OK`**
```json
[
  {
    "id": "018d42b1-8c00-7000-8000-000000000010",
    "name": "Food & Dining",
    "parent_id": null,
    "category_type": "EXPENSE",
    "icon_name": "restaurant",
    "color_hex": "#F97316",
    "is_system": true,
    "subcategories": [
      {
        "id": "018d42b1-8c00-7000-8000-000000000011",
        "name": "Restaurants",
        "parent_id": "018d42b1-8c00-7000-8000-000000000010",
        "category_type": "EXPENSE",
        "icon_name": "dining",
        "color_hex": "#F97316",
        "is_system": true
      }
    ]
  }
]
```

---

## 5. Transaction Endpoints

### Implemented transaction contract (Phase 4B and Phase 09A)

All routes below use bearer authentication, owner scoping, and the existing error envelope. Unknown or foreign resource IDs return 404. Earlier example payloads below are planning material and do not apply to these endpoints.

| Route | Request and behavior |
| --- | --- |
| `POST /transactions` | `Idempotency-Key` header (1–128 safe ASCII characters), plus a transaction draft (INCOME or EXPENSE). Returns 201 and the posted transaction. |
| `POST /accounts/transfer` | Same header and draft with `transaction_type: "TRANSFER"` and `to_account_id`. Returns 201. |
| `GET /transactions` | Returns `{"items":[],"page":1,"limit":25,"has_more":false}`. Query: `page`, `limit` (max 100), `q` (description/notes), `account_id` (either transfer leg), `category` (case-insensitive exact label), `type`, inclusive UTC `date_from`/`date_to`, inclusive `min_amount`/`max_amount`, and optional `include_voided` (default false). Sort: transaction date then ID, descending. |
| `GET /transactions/{id}` | Returns the owned transaction including sources and audit history, even after void. |
| `PATCH /transactions/{id}` | Accepts `{"version":1,"draft":{...}}` to replace editable posting details and recalculate the net effect, including both legs of a transfer. Optional `Idempotency-Key` uses the same header format as create; older clients may omit it. A fresh request with a stale version returns `409 VERSION_CONFLICT`. Kind and currency are immutable. |
| `DELETE /transactions/{id}` | Voids once, reverses effects, and returns the retained transaction. A repeat is a no-op. |
| `POST /transaction-candidates` | Accepts `source` (MANUAL, SMS, GMAIL), `namespace`, `message_id`, optional `import_batch_id`, decimal-string `confidence` (0–1), and the existing structured `facts` object. No raw message bodies, provider calls or account credentials. Replay with the same source scope and normalized facts returns the same candidate and retains the first batch; changed facts return 409. Legacy `/manual` delivery remains supported. |
| `GET /transaction-candidates` | Returns the same page envelope, with optional `status` (default PENDING) and `page`/`limit`. Candidates include original normalized `facts`, editable `draft` (nullable), `version`, status, source, scope/message and batch IDs, and timestamps. |
| `PATCH /transaction-candidates/{id}` | Saves `{"version":1,"draft":{...}}`; pending only, no balance effect. |
| `POST /transaction-candidates/{id}/decisions` | `{"version":1,"action":"CONFIRM"}` posts the saved draft; optional `draft` overrides it atomically. `REJECT` posts nothing. `DUPLICATE` requires `transaction_id` of an owned confirmed compatible posting and adds provenance only. Returns the updated candidate. Exact repeat is a no-op; stale or conflicting decisions return 409. |

A draft includes `transaction_type`, `account_id`, positive exact `amount` (decimal string, at most 12 integer and two fractional digits), `currency` (three ASCII letters), and an offset-aware `transaction_date`. Optional: `category` (a bounded label until category management ships), `description` (merchant or description), `notes`, `payment_method`, and for transfers `to_account_id`. Transfers cannot carry a category. Responses add `id`, `user_id`, `original_amount`, `status` (CONFIRMED or VOIDED), `created_at`, `updated_at`, `version`, and `sources`. Source records retain original facts and opaque delivery metadata. Imported original amounts are retained even when reviewed amounts differ. Audit revisions record creation, edit, void, and source attachment.

Income credits the selected position; expense debits it. Transfers debit and credit distinct owned active accounts atomically, require the same currency, and cannot originate from a credit card. Posting or editing cannot newly overdraw or worsen a negative asset position; credit-card expenses can increase debt, and a card payment can create a credit. Voids always reverse the original effect, including on archived accounts, and may reveal a negative asset balance if the original proceeds were already spent. Bounds of the exact account balance representation apply to all operations. Transfers, pending/rejected candidates, and voided entries are not income or expense analytics. Identical posting keys are scoped by owner and return the existing posting; a changed payload produces 409. Nothing automatically merges candidates based on amount or time.

#### Android offline delivery (Phase 09A)

- Generate a distinct UUID mutation key for each create (including transfer) and edit. Persist it with the immutable request before submitting. An exact create replay returns the same server-assigned transaction ID and its **current** state. Its original applied revision was always 1, even if the server now returns a later version.
- An exact keyed edit replay returns the posting snapshot at the **applied revision**, even if the current ledger is newer or voided; later audit revisions are not included. Check replay before checking the current version. An edit key binds to the owner, target ID, expected revision and normalized draft. Reusing it with changed input returns `409 IDEMPOTENCY_CONFLICT`. Create and edit key namespaces are independent.
- A fresh edit never rebases itself. On `VERSION_CONFLICT`, read `GET /transactions/{id}` to compare with the retained local draft; submitting a resolution requires a new key and the reviewed server version. Void, locked split payment changes, and missing transactions can prevent applying the local changes. Existing balance, split, recurring-payment, and validation rules still apply.
- An amount or account edit must keep a linked recurring payment compatible with its occurrence. Otherwise the edit returns `409 RECURRING_PAYMENT_LOCKED` without changing the posting. Voiding a payment still reopens the occurrence, subject to existing split and balance rules.
- Keys only acknowledge successful writes. A rejected request makes no ledger changes. Use the existing error envelope: pause on expired authentication, retry ambiguous transport failures with the **same** key, and surface permanent validation or business failures for user action. There is no new delta endpoint in this phase.

### `GET /transactions` 🔒
Query transactions with rich filtering and pagination.

**Query Parameters:**
- `account_id` (UUID, optional)
- `category_id` (UUID, optional)
- `type` (`EXPENSE`, `INCOME`, `TRANSFER`, optional)
- `status` (`CONFIRMED`, `PENDING_REVIEW`, optional)
- `is_split` (boolean, optional)
- `date_from` (ISO date, optional)
- `date_to` (ISO date, optional)
- `search` (string, optional: matches merchant or note)
- `skip` (integer, default `0`)
- `limit` (integer, default `20`, max `100`)

| `DELETE /transactions/{id}` | Void a single posting without erasing it. |
| `DELETE /transactions` | **Testing reset:** Permanently delete all of the authenticated owner's transactions, pending/linked candidates, split bills/settlements referencing them, and transaction audit/receipt records, and reset all owned accounts' `current_balance` back to `opening_balance`. Returns `200` with `{"deleted_transactions": int, "deleted_candidates": int}`. Accounts, categories, friends, groups, budgets, goals, and login are preserved. |

`amount` is always the gross canonical payment amount so account balances remain accurate. `personal_amount` is a fixed-point decimal string (from `split_bills.personal_amount`) when the transaction is linked to a split bill, and `null` otherwise. `needs_check` is `true` when an auto-posted imported transaction had `LOW_CONFIDENCE` parsing metadata so the client can show a subtle **Check** badge for quick review/edit.

**Response `200 OK`**
```json
{
  "total": 342,
  "skip": 0,
  "limit": 20,
  "items": [
    {
      "id": "018d42b1-9d00-7000-8000-000000000020",
      "account_id": "018d42b1-7b00-7000-8000-000000000002",
      "to_account_id": null,
      "category_id": "018d42b1-8c00-7000-8000-000000000011",
      "transaction_type": "EXPENSE",
      "amount": "2000.00",
      "personal_amount": "500.00",
      "currency": "INR",
      "transaction_date": "2026-11-16T19:30:00Z",
      "status": "CONFIRMED",
      "merchant_name": "Toscano Restaurant",
      "is_split": true,
      "note": "Team dinner",
      "tags": ["dining", "friends"],
      "reference_number": "UPI/1234567890",
      "source_sms_hash": "a1b2c3d4...",
      "created_at": "2026-11-16T19:35:00Z",
      "updated_at": "2026-11-16T19:40:00Z"
    }
  ]
}
```

---

### `POST /transactions` 🔒
Record a new confirmed or draft transaction. Client supplies UUIDv7.

**Request**
```json
{
  "id": "018d42b1-9d00-7000-8000-000000000021",
  "account_id": "018d42b1-7b00-7000-8000-000000000002",
  "category_id": "018d42b1-8c00-7000-8000-000000000011",
  "transaction_type": "EXPENSE",
  "amount": "450.00",
  "personal_amount": "450.00",
  "currency": "INR",
  "transaction_date": "2026-11-16T12:15:00Z",
  "status": "CONFIRMED",
  "merchant_name": "Starbucks Coffee",
  "is_split": false,
  "note": "Morning cappuccino"
}
```
**Response `201 Created`**

---

### `PATCH /transactions/{id}` 🔒
Partially update transaction properties (e.g. adjust category or notes).

**Response `200 OK`**

---

### `DELETE /transactions/{id}` 🔒
Soft-delete transaction (marks `is_deleted = true`). Reverts account balance.

**Response `204 No Content`**

---

## 6. Split Expenses & Friends Endpoints

### `GET /friends` 🔒
List all friends and their net balance owed to or by the user.

**Response `200 OK`**
```json
[
  {
    "id": "018d42b1-ae00-7000-8000-000000000030",
    "name": "Rahul Sharma",
    "phone_number": "+919876543210",
    "email": "rahul@example.com",
    "net_balance": "1500.00",
    "is_active": true
  }
]
```
*(Note: positive `net_balance` means friend owes user; negative means user owes friend)*

---

### `POST /splits` 🔒
Create an expense split allocation linked to an existing transaction.

**Request**
```json
{
  "id": "018d42b1-bf00-7000-8000-000000000040",
  "transaction_id": "018d42b1-9d00-7000-8000-000000000020",
  "split_strategy": "EQUAL",
  "user_share_amount": "500.00",
  "members": [
    {
      "id": "018d42b1-bf00-7000-8000-000000000041",
      "friend_id": "018d42b1-ae00-7000-8000-000000000030",
      "owed_amount": "500.00"
    },
    {
      "id": "018d42b1-bf00-7000-8000-000000000042",
      "friend_id": "018d42b1-ae00-7000-8000-000000000031",
      "owed_amount": "1000.00"
    }
  ],
  "notes": "Dinner split"
}
```
**Response `201 Created`**

---

### `POST /settlements` 🔒
Record a debt settlement between the user and a friend.

**Request**
```json
{
  "id": "018d42b1-cf00-7000-8000-000000000050",
  "friend_id": "018d42b1-ae00-7000-8000-000000000030",
  "account_id": "018d42b1-7b00-7000-8000-000000000002",
  "amount": "500.00",
  "settlement_type": "RECEIVED_FROM_FRIEND",
  "settlement_date": "2026-11-17T10:00:00Z",
  "notes": "GPay settlement for Toscano dinner"
}
```
**Response `201 Created`**

---

## 7. Budgets & Goals Endpoints (Phase 08A)

The following authenticated `/api/v1` endpoints are available.
Amounts are positive decimal strings with at most 12 integral and two fractional digits on input,
and fixed-point strings on output. IDs are UUIDs; foreign and unknown IDs return `404`.

| Method and path | Contract |
| --- | --- |
| `GET /budgets?month=YYYY-MM` | List owned active budgets for the selected IST month (current if omitted; `00:00–23:59 IST`), including standing budgets carried forward from `month <= target` (with exact non-standing monthly rows taking precedence) and budgets in previously used base currencies. |
| `POST /budgets` | Create (`201`) with `month`, `category` (trimmed ledger category label, 1–80 characters; normalized to `"Total budget"` when `is_total = true`), `limit_amount`, optional `threshold_percent` (integer 1–100, default 80; null disables the warning), optional `is_standing` (boolean, default `false`), and optional `is_total` (boolean, default `false`). Currency is the owner's base currency at creation. Duplicate active standing budgets for the same `(owner, currency, is_total, category)` return `409`. |
| `GET /budgets/{id}` | Read an owned budget and current progress. |
| `PUT /budgets/{id}` | Replace month, category, limit, threshold, `is_standing`, and `is_total`, retaining currency. Updates standing budgets in place without creating duplicate month rows. Duplicate owner/currency/month/category or standing budget returns `409`. |
| `DELETE /budgets/{id}` | Delete the limit (`204`), never affecting the ledger. |
| `GET /savings-goals` | List owned goals with current progress across goal currencies. |
| `POST /savings-goals` | Create (`201`) with `name` (trimmed, 1–100 characters), `target_amount` and optional `target_date` (`YYYY-MM-DD` or null). Currency is fixed at creation from the owner's base currency. |
| `GET /savings-goals/{id}` | Read one goal and current progress. |
| `PUT /savings-goals/{id}` | Replace name, target and optional date, retaining currency and contributions. |
| `DELETE /savings-goals/{id}` | Delete the goal and its contribution history (`204`), without changing account or ledger balances. |
| `GET /savings-goals/{id}/contributions` | Contribution history, newest first, with `id`, `amount`, and UTC `created_at`. |
| `POST /savings-goals/{id}/contributions` | Record `{amount}` (`201`); requires `Idempotency-Key` of length 1–128. An identical key and normalized amount within the same goal replay the contribution; changed amounts return `409`. |

Budget views add `id`, `currency`, `spent`, `remaining`, `overspent_amount`, `utilization_percent` (fixed-point percentage string),
`threshold_reached` and `overspent`, plus `is_standing` and `is_total` (both defaulting to `false` for legacy records).
When `is_total` is `true`, `spent` equals total confirmed personal expenses across all categories in the period.
When `is_standing` is `true`, the budget carries forward automatically into subsequent months (`effective month <= target month`)
until edited or deleted; an exact non-standing monthly row overrides a standing budget for that single month only.
Remaining never goes below zero; spending equal to the limit is not overspending.
Threshold comparisons use exact amounts before percentage rounding. Alerts are in-app status, not push notifications.
Budget categories match the exact historical ledger label; renaming catalog entries does not rewrite prior postings or budgets.
Goal views add `id`, `currency`, `contributed`, `remaining`, `progress_percent` (fixed-point percentage string) and `completed`.
Contributions can exceed the target; they represent allocations only, not expenses, income, or account movements.

## 8. Analytics & Dashboard Endpoints

**Phase 08A:** `GET /api/v1/analytics/report?date_from=YYYY-MM-DD&date_to=YYYY-MM-DD`
returns `currency`, `date_from`, `date_to`, `income`, `expenses`, `savings`, `categories`, `trend`, `budgets`,
and `goals`. Dates are inclusive IST calendar dates (`00:00–23:59 IST`), supplied together or omitted together (latest six calendar
months including the current IST month). The range can touch at most 24 calendar months and must use years 1900–9998.
The trend includes zero-activity months and contains the selected portion of each month. Budget comparisons show
the full monthly limit against spending in the requested date range (partial months can differ from budget-list progress).
Savings goals are current snapshots, not historical reconstructions. Analytics and dashboard use the caller's base currency;
other currencies are not converted. The existing dashboard API retains its response and month selector.

Every financial projection reads confirmed canonical income and expense postings once. Multiple SMS/Gmail observations
do not multiply money; unposted candidates, transfers, voided entries, and settlement receipts/reversals are excluded.
For a split, use its current personal share (already reduced by recorded merchant refunds), attributed to the original
payment date. A pending refund/reversal observation alone does not adjust totals.

The example below is an earlier proposal, not the implemented schema. See [Phase 5B](#11-phase-5b-angular-integration) for the live contract.

### `GET /analytics/dashboard` 🔒
Consolidated payload powering the primary app dashboard.

**Query Parameters:**
- `month` (e.g. `2026-11`)

**Response `200 OK`**
```json
{
  "summary": {
    "net_worth": "235800.00",
    "total_liquid_cash": "185800.00",
    "total_credit_debt": "12400.00",
    "total_money_owed_by_friends": "4500.00",
    "total_money_owed_to_friends": "0.00"
  },
  "current_month": {
    "total_income": "120000.00",
    "total_gross_expense": "48500.00",
    "total_personal_expense": "42500.00",
    "net_savings": "77500.00",
    "savings_rate_percent": 64.58
  },
  "category_breakdown": [
    {
      "category_id": "018d42b1-8c00-7000-8000-000000000010",
      "category_name": "Food & Dining",
      "spent_amount": "12400.00",
      "percentage_of_total": 29.17
    }
  ],
  "recent_transactions": [ ... ]
}
```

---

## 9. Offline Delta Synchronization Endpoints

### `POST /sync/push` 🔒
Batch upload offline mutations (creates, updates, deletes) recorded on client.

**Request**
```json
{
  "client_sync_time": "2026-11-16T20:00:00Z",
  "mutations": {
    "accounts": [ ... ],
    "categories": [ ... ],
    "transactions": [
      {
        "id": "018d42b1-9d00-7000-8000-000000000021",
        "account_id": "018d42b1-7b00-7000-8000-000000000002",
        "amount": "450.00",
        "personal_amount": "450.00",
        "transaction_date": "2026-11-16T12:15:00Z",
        "status": "CONFIRMED",
        "updated_at": "2026-11-16T12:15:00Z",
        "is_deleted": false
      }
    ],
    "splits": [ ... ],
    "settlements": [ ... ]
  }
}
```
**Response `200 OK`**
```json
{
  "status": "SUCCESS",
  "accepted_ids": ["018d42b1-9d00-7000-8000-000000000021"],
  "conflicts": [],
  "server_sync_time": "2026-11-16T20:01:05Z"
}
```

---

### `GET /sync/pull` 🔒
Download remote changes modified since the high-watermark timestamp.

**Query Parameters:**
- `since`: ISO 8601 UTC timestamp (e.g. `2026-11-16T18:00:00Z`)

**Response `200 OK`**
```json
{
  "server_sync_time": "2026-11-16T20:01:10Z",
  "changes": {
    "accounts": [ ... ],
    "categories": [ ... ],
    "transactions": [ ... ],
    "splits": [ ... ],
    "settlements": [ ... ],
    "tombstones": [
      {
        "entity_type": "transactions",
        "entity_id": "018d42b1-9d00-7000-8000-000000000099",
        "deleted_at": "2026-11-16T19:55:00Z"
      }
    ]
  }
}
```

## Operational health probes

`GET /health` reports API liveness. `GET /health/db` checks PostgreSQL with a three-second query budget and returns 503 with `error: "Database unavailable"` when the connection check fails or times out. Both endpoints are unauthenticated and use root paths.

## 10. Email Connections, Imports, and Review

### Phase 2C Gmail connection

These paths use `/api/v1` and its `/v1` alias. All require an application bearer token except Google's callback. Connecting Gmail does not create or change an application login.

| Method and path | Contract |
| --- | --- |
| `POST /email-connections/gmail/authorize` | Accept `{"platform":"angular"}` or `{"platform":"android"}`. Return `200` with `flow_id`, `authorization_url`, and `expires_at`. A new attempt supersedes prior unfinished attempts for this account. |
| `GET /email-connections/gmail/callback` | Consume Google's single-use `state` only while the initiating app session is active. Redirect with `303` to the configured client return URL. The fragment contains `flow_id`, `status`, and an opaque `result` for successful consent. Denied consent returns `status=denied`. Other provider authorization errors return `status=provider_error`. Invalid, expired or replayed state and inactive initiating sessions return `400 INVALID_OAUTH_STATE` without redirecting. |
| `POST /email-connections/gmail/complete` | Accept `flow_id` and the opaque `result` in JSON from the same app login session. Exchange the code on the server and return the connection status. Invalid or replayed results return `404`. A provider identity already linked to another app account returns `409 GMAIL_ACCOUNT_UNAVAILABLE`. |
| `GET /email-connections/gmail/status` | Return `200` with `status` (`disconnected`, `connected`, `reauthorization_required`, or `revocation_pending`), `provider`, and `scopes`. Only the caller's connection is visible. |
| `DELETE /email-connections/gmail/disconnect` | Cancel unfinished linking and disable access immediately. Return `204` after revocation or when already disconnected. Return `202` with status `revocation_pending` if an encrypted revocation credential is retained for retry. Repeat this request to retry. |
| `POST /email-connections/gmail/sync` | Start or resume a historical import as specified in Phase 07A below. |

Use the existing error envelope. Missing or revoked authorization returns `409 PROVIDER_REAUTH_REQUIRED` when applicable. Code rejection returns `400 OAUTH_CODE_REJECTED`. Temporary provider or key-service failures return `503 PROVIDER_UNAVAILABLE`. Deployment must explicitly enable the feature. Linking uses PKCE S256 and a ten-minute state and completion window. Google credentials stay on the backend. Use a fresh authorization attempt after a failed code exchange.

### Phase 07A historical Gmail import and Android SMS submission

Both use the existing authenticated API prefixes. Imported observations flow through the unified reconciliation pipeline (see automatic deduplication and posting rules below).

| Method and path | Contract |
| --- | --- |
| `POST /email-connections/gmail/sync` | Start or advance a historical import by one bounded page (at most five Gmail messages). Send a stable client UUID as `batch_id`, and optionally both `date_from` (inclusive) and `date_to` (exclusive) as IST calendar dates, at most 90 days apart. With neither date, a new batch scans seven IST calendar days including today. The body is optional for older clients; no body starts a new default batch. Repeat with the returned `batch_id` (omit dates or send the exact originals) until terminal. Reusing a batch ID with a different range returns `409 GMAIL_BATCH_RANGE_CONFLICT`. |
| `GET /email-connections/gmail/sync/{batch_id}` | Read the caller's durable batch without contacting Google; unknown or foreign IDs return 404. |
| `POST /transaction-candidates` | Android continues to use this existing endpoint with `source: "SMS"`, an opaque install namespace and stable opaque message ID, decimal confidence, and normalized `facts`. No raw SMS fields are accepted. Gmail imports stage through the same candidate service and reserve the `gmail:` namespace prefix for server-managed observations. |

Import responses return `200` with `batch_id`, `date_from`, `date_to`, `status`, `staged`, `duplicates`, `skipped`, `failed`, `error_code`, `retry_at`, `created_at`, and `updated_at`. Status is `running` (more work), `retry_wait` (repeat at or after `retry_at`), `reauthorization_required` (reconnect the same mailbox before repeating), `completed`, `completed_with_errors`, or `failed` (new batch needed). Terminal replays return the existing batch without provider reads. A missing grant before batch creation returns `409 PROVIDER_REAUTH_REQUIRED`; a batch cannot resume against a different mailbox. Sync writes require both `GMAIL_OAUTH_ENABLED` and `GMAIL_IMPORT_ENABLED`; the latter defaults off and returns `503 GMAIL_IMPORT_DISABLED` until explicitly enabled. All responses omit tokens, cursor, subject digest, and raw message data.

Imported facts use a positive decimal string, an explicit currency code, `debit`/`credit` direction when known, a UTC timestamp when known, and `kind` (`payment`, `refund`, `reversal`). Missing time, direction or optional hints are null, not fabricated. Only the last four digits of an account/card identifier are submitted. Missing or ambiguous monetary amounts cannot form a candidate; recognizable but incomplete observations with usable money remain pending. Historical and manually entered facts without `kind` are interpreted as `payment`. Imported adjustments cannot be confirmed or attached as ordinary ledger entries in this phase; review can reject them. A normal payment missing direction cannot be attached, but can be explicitly confirmed with a complete draft.

### Phase 09B Gmail synchronization

- `POST /email-connections/gmail/sync` accepts optional `mode: "historical" | "incremental"` with the existing `batch_id`. New requests without a mode retain historical behavior. On resume, omit the mode or send its original value. Incremental requests do not accept dates. New incremental requests for a mailbox with an unfinished incremental batch advance and return that existing batch (its returned ID is authoritative); historical windows are independently resumable. All provider work remains serialized per owner.
- Incremental sync that has no checkpoint runs a seven-IST-day bootstrap. An expired history ID runs the same bounded recovery with a possible coverage gap. Both capture a new history watermark before the scan, then replay additions since that watermark. The server commits the final history ID only with the successful final slice; retry/reauthorization preserves prior committed checkpoints. Batch responses never expose Gmail history IDs, page tokens, or provider credentials.
- Batch responses also include `mode`, `stage` (`historical`, `bootstrap`, `recovery` or `history`), `pages_processed`, and `coverage_gap` (true after expiry recovery, including after catch-up). Dates in history-mode responses describe the batch's scan range or invocation day, not a filter for incremental additions. A temporary error returns `retry_wait` with the next permitted UTC retry; `failed` incremental runs retain the old committed cursor and can be restarted with a fresh key.
- `GET /email-connections/gmail/status` adds `last_successful_sync_at`, the most recent clean completion for the currently linked mailbox (nullable, including after disconnect). Clients refresh the **Transactions** ledger and its **Needs review** filter when returning from synchronization.

### Phase 07B unified review and automatic posting

- `GET /email-connections/gmail/sync` lists the caller's latest 10 batch statuses/results, newest first, without contacting Google. Existing `POST /sync` and `GET /sync/{batch_id}` still start, advance and read the same durable batch. Counts describe observations, not ledger entries.
- When a newly imported Gmail or Android SMS observation is staged via `stage_observation()`:
  - **High-confidence cross-source duplicate (`HIGH_CONFIDENCE`):** Automatically attaches the new observation as provenance (`DUPLICATE`) on the single matched candidate or confirmed posting regardless of arrival order (SMS-first or Gmail-first), without creating a second transaction.
  - **Independent, structurally valid payment:** Automatically posts directly to the canonical ledger (`CONFIRMED`, `reconciliation.method = "AUTOMATIC"`, `reasons = ["AUTO_POSTED"]`) when `kind == "payment"`, `direction` is `debit` or `credit`, `amount > 0`, `currency` and `timestamp` are present, `account_reference` maps unambiguously to a single active (non-archived) owned account with matching currency (auto-creating a zero-balance account once for a new valid 4-digit numeric suffix in both SMS and Gmail flows), and no potential duplicate or ambiguous recurring match exists. If `parse_confidence < AUTO_POST_MIN_CONFIDENCE` (default `0.80`), the transaction still auto-posts with `reasons = ["AUTO_POSTED", "LOW_CONFIDENCE"]` so clients surface a subtle `Check` badge (`needs_check: true`). Categories are assigned server-side via the 3-tier waterfall: **user-learned payee/VPA rule → shared keyword rule → `null` (Uncategorized)**. A single strong unpaid recurring occurrence on the same IST date is linked automatically.
  - **Exceptions (`PENDING`):** `POTENTIAL` duplicates, merchant conflicts, `refund`/`reversal` observations, missing timestamps/directions, ambiguous or unmapped accounts, and ambiguous recurring matches remain `PENDING` and appear in the **Needs review** filter inside the **Transactions** screen on both Web and Android. They remain excluded from balances, budgets, and analytics until explicitly confirmed.
- `GET /transaction-candidates` and mutation responses add `sources` (all linked observations, with their original facts), `primary_candidate_id` and `reconciliation` (method and reason codes on a linked or auto-posted observation). A high-confidence pair awaiting review produces one `PENDING` entry. Its secondary observation remains accessible as `DUPLICATE`.
- `GET /transaction-candidates/{id}/matches` returns up to 25 owner-private potential matches for a pending primary observation; each contains `candidate_id`, optional `transaction_id`, original source, merchant, timestamp and reason codes. A foreign candidate ID returns 404. No raw provider data is returned.
- `POST /transaction-candidates/{id}/decisions` retains `CONFIRM`, `REJECT`, and `DUPLICATE` (link to a posted `transaction_id`). Add `LINK_CANDIDATE` with `other_candidate_id` to join two currently suggested pending observations without posting; the selected target retains its draft. To post an unresolved possible duplicate separately, explicitly confirm with `allow_separate: true`; otherwise the server returns `409 POTENTIAL_DUPLICATE`. An exact decision replay is safe. A shared-expense review confirms once, then passes the returned transaction ID to the existing Phase 06 split editor; canceling allocation leaves the confirmed expense intact.

Only SMS/Gmail payments with identical amount, currency and known direction are compared. Automatic matching also requires a server-imported Gmail observation, an exact normalized reference (at least six characters) and four-digit masked account, timestamps within the strict tolerance, no merchant conflict, and exactly one eligible opposite-source target with no observation of the incoming source. A reference or a nearby time plus matching account can support review when full proof is missing. Conflicting known references/accounts, out-of-window timestamps and amount alone do not match. Adjustments remain separate. Configure `RECONCILIATION_HIGH_SECONDS` and `RECONCILIATION_REVIEW_SECONDS` (defaults 300 and 1,800 seconds; effective review tolerance is at least the strict tolerance).

If strong original observations match but the reviewed or posted amount was corrected, the match remains visible as `POSTING_AMOUNT_DIFFERS`. It cannot auto-link and ordinary confirmation still returns `409 POTENTIAL_DUPLICATE`. Explicitly attaching to that compatible posting records the late source without changing its amount or balance. The server revalidates the corroboration at attachment time.

### Planned import and review extensions

Application authentication applies to these routes under the existing API prefix, except the provider callback. Gmail authorization grants mailbox access only, with no effect on the application login session.

| Method and path | Contract |
| --- | --- |
| `GET /email-connections` | List the user's connections with provider, minimized display label, granted scope names, state, last successful sync, and any required user action. |
| `POST /email-connections/{id}/imports` | Queue an incremental sync or bounded historical import with a client idempotency key. Return `202` and the batch ID. |
| `GET /email-connections/{id}/imports/{batch_id}` | Return batch status, counts, progress, coverage gaps, and sanitized errors. |
| `POST /email-connections/{id}/imports/{batch_id}/cancel` | Request cancellation without discarding already committed results. |
| `DELETE /email-connections/{id}` | Disable imports immediately and initiate or complete revocation. Return `202` if revocation is pending and `204` on completion. Connection status reports revocation failure where applicable. |
| `DELETE /email-connections/{id}/import-data` | Delete retained email import data for a disconnected mailbox under the retention policy. Preserve confirmed ledger entries and show the deletion status. |
| `GET /transaction-candidates` | Return paginated review entries with normalized facts, source type, parse confidence, review status, and possible duplicate references. Exclude provider tokens and raw message data. |
| `POST /transaction-candidates/{id}/decisions` | Accept confirm, match, or dismiss with the expected candidate version and an idempotency key. Confirm accepts edits and optional split shares. Match requires an existing authorized transaction ID and adds provenance without a second posting. Return the terminal status and ledger ID when available. |

Use the existing error envelope. Planned codes include `PROVIDER_REAUTH_REQUIRED`, `PROVIDER_UNAVAILABLE`, and `STALE_CANDIDATE`. A stale or competing review decision returns `409`. All connection, import, and candidate reads and writes are scoped to the authenticated owner. Android syncs minimized SMS candidate data through a versioned extension of the existing delta-sync contract. Manual entry retains `POST /transactions` and explicit confirmation. Existing transaction and split invariants apply to every confirmed expense.

### Phase 01 candidate submission

Authenticated clients can stage a manual draft with `POST /api/v1/transaction-candidates/manual`. Send `delivery_id` (a stable client-generated ID) and `facts` containing amount as a decimal string, currency, debit/credit direction, timezone-aware timestamp, and optional account reference, merchant and external reference. The API returns 200 with `candidate_id` and `status: "pending_review"`. Identical retries return the same ID. Reusing an ID for different facts returns 409. Only structured data is accepted. Other source adapters are internal Phase 01 contracts.

## 11. Phase 5B Angular integration

Use a same-origin HTTPS reverse proxy for `/api/v1` (Angular's dev server proxies it to loopback FastAPI). Existing bearer endpoints remain unchanged for native clients. The web-only endpoints are:

| Method and path | Contract |
| --- | --- |
| POST /auth/browser/login | Existing login payload and rate limit; returns `{access_token, token_type, expires_in}`, no refresh token in JSON. Sets a host-only Secure, HttpOnly, SameSite=Strict session refresh cookie. |
| POST /auth/browser/refresh | No body; rotates the cookie with existing token family rules and returns the same access response. Invalid or expired refresh returns 401. |
| POST /auth/browser/logout | Bearer access required; revokes the authenticated session and clears the cookie; returns 204. |

Browser session endpoints require `X-Canopy-Session: 1` and a matching Origin. A separately hosted same-origin proxy may send the backend's Host upstream; in that case configure the one exact HTTPS `BROWSER_SESSION_ORIGIN`. Without that setting, the Origin must match the request host; only loopback origins may use HTTP in development. Auth responses are not cacheable. Angular holds the access token in memory and restores from the cookie on a new load, serializing rotations in the tab and across tabs using Web Locks. Production hosting must not cache authenticated responses. CORS permits only explicitly configured HTTPS origins in production and does not replace this browser session check.

| Method and path | Contract |
| --- | --- |
| GET /categories | Bearer; returns immutable defaults plus the caller's custom categories as `{id, name, direction, built_in}[]`. Direction: INCOME or EXPENSE. |
| POST /categories | Bearer; body `{name,direction}`; 201 with created category. Names are trimmed, 1–80 characters, unique per direction for an owner including defaults (case-insensitive). Duplicate → 409. |
| PATCH /categories/{id} | Bearer; body `{name}`; renames an owned custom category. Default edits → 409; foreign/unknown ID → 404. |
| GET /analytics/dashboard?month=YYYY-MM | Bearer; defaults to current IST month. Aggregates in the profile base currency only. Returns `month, currency, total_balance, income, expenses, savings, categories [{name,amount}], trend [{month,income,expenses}], recent_transactions [TransactionView], pending_count`. Money is fixed-point strings. |

Transaction history also supports the optional `source=MANUAL|SMS|GMAIL` filter against linked provenance. Both Web and Android surface pending exceptions (`GET /transaction-candidates?status=PENDING`) inside the **Transactions** screen via a **Needs review** filter rather than a dedicated Pending Review page.

Dashboard includes archived accounts in total balance because archiving does not zero their balances; it excludes other currencies (no implicit exchange). Monthly totals and expense breakdown are confirmed non-transfer ledger entries in the selected IST month (`00:00–23:59 IST`); trend contains six consecutive IST calendar months ending in that month. Recent activity includes up to five confirmed entries (including transfers) in the base currency; pending count is owner-wide and separate from all totals. The category assignment field remains the existing ledger label string for backwards compatibility. Renaming a category only changes future choices; it does not rewrite prior postings or audits. Currency conversion, password reset, budget integration and split settlement integration are outside this phase.

## 12. Phase 5C Gmail UI and pending review

Angular uses the existing [Phase 2C Gmail contract](#phase-2c-gmail-connection), with the web return URL configured to the application origin at `/settings/gmail`. Angular accepts only the Google HTTPS consent endpoint, remembers the nonsecret flow ID and expiry in tab storage, strips the callback fragment before routing, and submits its one-time result only for a matching attempt. The backend authenticates each operation, binds completion to the initiating app session, and retains provider credentials server-side.

The live status contract does not return the mailbox address, last successful sync, import history, or import counts. The UI identifies the linked mailbox without assuming the app login address is the Gmail address. Its Phase 5C Import now action calls `POST /email-connections/gmail/sync`; a batch-progress workflow is not part of Phase 07A. The synthetic demo does not request mailbox data.

Angular review uses the existing paginated `GET /transaction-candidates?status=PENDING`, versioned `PATCH /transaction-candidates/{id}` and decision endpoints. The UI shows normalized original source/confidence, and applies corrections only in the draft. Its duplicate hint compares the visible page, while explicit matching queries confirmed transactions from the observation's UTC date with the same type and amount (up to 100 results), checks currency, and requires a selected posting. The backend makes the final compatibility, ownership and version checks. `DUPLICATE` does not post again. A shared expense confirmation posts once and opens a Phase 6 placeholder; no split is persisted.

Synthetic Gmail UI and review are deliberately separate from live API state. They simulate three Gmail candidates, one related SMS candidate, empty results and a provider failure. No Android or FastAPI endpoints were changed.


## 13. Phase 06: Split allocation and settlement engine

These authenticated routes supersede the planning examples in Section 6. IDs are UUIDs and money is a fixed-point decimal string with two fractional digits in responses. Only the authenticated owner can read or mutate records; foreign IDs return 404. Currency comes from the linked expense, with no currency conversion.

| Route | Request and response |
| --- | --- |
| GET /friends | Friend records: `id`, `name`, `archived`, and `balances` (currency to outstanding amount). Archived friends remain visible in history. |
| POST /friends | `{name}` creates a friend (201). |
| PATCH /friends/{id} | `{name?, archived?}` renames, archives, or restores a friend; returns the friend. |
| DELETE /friends/{id} | Returns `204` when the friend has no split bills, settlements, or group memberships; otherwise `409 FRIEND_IN_USE` (archive instead). Foreign/unknown IDs return `404 FRIEND_NOT_FOUND`. |
| GET /splits | All owned active and voided split views. |
| POST /splits | `{transaction_id, version, allocation}` (201). Version is the observed transaction version. Only active expenses without a split are eligible. |
| PATCH /splits/{id} | `{version, allocation}` replaces the allocation against the current net gross; version is the observed split version. |
| GET /settlements | Owned cash event history in chronological order with `id, split_id, friend_id, account_id, currency, amount, kind, reverses_id, created_at`. |
| POST /settlements | `{split_id, friend_id, account_id, amount}` (201). Partial/full receipt limited to the remaining share. |
| POST /settlements/{id}/reverse | No body (201). Appends one compensating receipt reversal; retries never subtract cash twice. |
| POST /splits/{id}/refunds | `{version, amount}` (201). Applies merchant refund to the original expense account; returns the refund cash event. |

`allocation` contains `strategy` (EQUAL, EXACT, PERCENTAGE), `members` (1–100 `{friend_id, value?}` in remainder tie-break order), and optional `personal_value`. Equal accepts no values. Exact requires all amounts including the owner's and an exact sum. Percentage requires all values including the owner's and a sum of 100.00. Equal and percentage apportion whole cents by largest remainder, owner first then members in payload order for ties. Individual zeros are supported for rounding; at least one friend must receive a nonzero share to create or edit a split.

Split views return `id, transaction_id, description, currency, gross_amount, refunded_amount, personal_amount, strategy, version, voided, shares`; shares contain `friend_id, amount, settled_amount, outstanding_amount`. Gross is the canonical posted amount when split (distinct from any pre-existing source observation amount). The owner and friend shares always add up to gross less merchant refunds. Refunds proportionally reduce the current shares using largest remainder, with deterministic ties (owner first, then friend UUID); reject refunds and allocation corrections that would reduce a friend share below their net receipts. Reverse the affected receipt first when correcting a mistaken settlement. Refunds restate that payment's personal spending in its original month; they are not income.

Settlement and refund creation require `Idempotency-Key` (1–128 characters); same key and request replays the same event, differently scoped payloads return 409. Reversals have natural idempotency by original event ID. Receipts require an active owned same-currency account. Linked expense amount/account/date cannot be changed directly. Voiding a linked expense cancels remaining receivables only if there are no net receipts or merchant refunds; voided splits are historical. Wrong kinds, invalid allocations and currency mismatches return 422; stale versions, competing writes, and financial conflicts return 409.

The dashboard reports personal expense in monthly totals, trend and categories, plus `receivables` in its base currency. Cash receipts/refunds and their compensations affect cash positions but not income.

### Split groups extension

Authenticated, owner-scoped endpoints allow organizing friends and split bills into groups while keeping existing ungrouped splits unchanged.

| Route | Request and response |
| --- | --- |
| `GET /split-groups` | List all owned groups (including archived) with server-computed `id, name, description, archived, version, member_ids, bill_ids, total_gross, total_outstanding, status, settled_at, created_at, updated_at`. |
| `POST /split-groups` | `{name, description?, member_ids?}` (201). Validates all member friends belong to the caller and are not archived. Returns the created group view. |
| `PATCH /split-groups/{id}` | `{version, name?, description?, archived?}` (200). Uses optimistic concurrency (`409 VERSION_CONFLICT` on stale version). Description accepts `null` to clear. |
| `POST /split-groups/{id}/members` | `{friend_id}` (200). Adds an owned active friend to the group (idempotent if already present). |
| `DELETE /split-groups/{id}/members/{friend_id}` | Removes a member (200). Returns `409 GROUP_MEMBER_HAS_DEBT` if the friend still owes money on a non-voided bill in that group. |
| `DELETE /split-groups/{id}` | Deletes an empty group (including its membership rows) and returns `204`. Returns `409 GROUP_HAS_BILLS` if any active or voided split bill references the group; foreign/unknown IDs return `404 GROUP_NOT_FOUND`. |

`POST /splits` and `PATCH /splits/{id}` accept an optional `group_id` (UUID or `null`). Omitting `group_id` on `PATCH /splits/{id}` preserves the existing assignment; sending `null` ungroups the bill. Assigning a group validates ownership (`404 GROUP_NOT_FOUND`), blocks archived groups for newly assigned bills (`409 GROUP_ARCHIVED`), and requires every allocated friend to be a member of that group (`422 MEMBER_NOT_IN_GROUP`). `SplitView` adds `group_id: UUID | null`.

Group status is server-computed:
- `empty`: no linked non-voided bills.
- `active`: at least one linked non-voided bill has positive outstanding friend shares.
- `settled`: at least one linked non-voided bill and zero total outstanding across all linked non-voided bills. Reversing a receipt reopens the debt and transitions the group back to `active`.

`total_gross` (sum of `gross_amount - refunded_amount`) and `total_outstanding` (sum of friend outstanding shares) are currency-keyed maps of fixed-point decimal strings. `settled_at` is the UTC timestamp of the latest active receipt or refund on the group's non-voided bills when `status` is `settled`, otherwise `null`.

## 14. Phase 08B recurring payments and bill reminders

All routes are authenticated and scoped to the current owner; unknown/foreign IDs return 404.

| Method and route (under /api/v1) | Contract |
| --- | --- |
| GET /recurring | List schedules, including paused/cancelled history. |
| POST /recurring | Create an active schedule (201). |
| GET /recurring/{id} | Read one schedule. |
| PUT /recurring/{id} | Replace schedule settings using the returned version. Existing due or confirmed occurrences retain their original terms. |
| POST /recurring/{id}/state | Accept {version, status} where status is ACTIVE, PAUSED, or CANCELLED. Cancellation is terminal. Paused schedules catch up when resumed. |
| DELETE /recurring/{id}?version=N | Cancel without deleting history. Returns the schedule. |
| POST /recurring/sync | Process up to 120 calendar occurrences per active schedule through today plus 30 UTC days; return {schedules, upcoming, preferences, more_due}. Repeats continue any backlog without reposting. |
| GET /recurring/upcoming | Read the processed outstanding window (including overdue items), without posting or generating anything. |
| GET /recurring/{id}/history?offset=0 | Read up to 100 processed occurrences from newest to oldest; increment offset to continue. |
| GET /recurring/occurrences/{id}/matches | List up to 25 compatible confirmed ledger entries the owner can explicitly attach. |
| GET /recurring/occurrences/{id}/attempts?offset=0 | List up to 100 explicit confirmation attempts newest first, with sequence, UTC timestamp, outcome, error code and any resulting transaction ID. |
| POST /recurring/occurrences/{id}/confirm | Accept either {payment_date} to record a real payment on that UTC date or {transaction_id} to link an existing one. Late payments use their actual dates. Uses Idempotency-Key scoped to the occurrence. A known business failure returns the still-unpaid occurrence with attempt count, failure code and user-facing failure detail. Retry after resolving it. |
| POST /recurring/occurrences/{id}/dismiss | Dismiss this bill reminder without changing payment status. |
| GET /recurring/preferences | Read {enabled, lead_days}; defaults to true and 3 days. |
| PUT /recurring/preferences | Replace reminder preferences; lead_days is 0-30. |

Schedule input: name, account_id, transaction_type (INCOME or EXPENSE), amount (positive exact decimal string), frequency (DAILY, WEEKLY, MONTHLY or YEARLY), start_date, optional end_date (inclusive), optional category (existing ledger label), and nullable reminder_days (0-30, null inherits defaults). Currency comes from the owned account. Views add id, currency, status, version, and next_due_date. Dates use YYYY-MM-DD UTC; monthly and yearly rules clip to the last day of short months and return to their original anchor when possible.

Occurrence views include id, schedule_id, name, transaction_type, amount, currency, due_date, status (UPCOMING, DUE, OVERDUE, PAID, CANCELLED), transaction_id, reminder_at, reminder_visible, dismissed, attempts, last_error and last_error_detail. Only confirmed canonical transactions affect analytics; a void reopens its occurrence unless cancelled. Only payable expense reminders are shown. Reminders are in-app; Android can additionally display a local notification during a successful foreground sync with user permission. No server push or background Android delivery is provided.

Normalized imports reuse candidate review. Exact amount, currency, direction, known account suffix, normalized merchant and matching due date are needed for unique automatic association of a confirmed import. Nearby compatible occurrences and existing postings are shown as review choices. Candidate confirmation accepts optional occurrence_id for explicit reconciliation; ambiguous suggestions can be linked or expressly confirmed separately. Manually posted payments use the same occurrence link when uniquely confirmed on the due date; a possible duplicate already linked to that occurrence returns 409 unless allow_separate=true is explicitly specified on POST /transactions. A schedule never executes a bank payment.
