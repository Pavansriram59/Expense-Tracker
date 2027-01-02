# System Architecture & Technical Design

Phase 10A records confirmed findings, tested safeguards and operational gaps in the
[security audit](security/SECURITY_AUDIT.md) and [financial integrity audit](security/FINANCIAL_INTEGRITY_AUDIT.md).
The separate [Phase 10B handoff](security/PHASE_10B_HANDOFF.md) lists deferred cross-platform verification.

> **Project:** Personal Finance Tracker  
> **Status:** Approved Architecture Blueprint  
> **Last Updated:** 2026-11-16  

---

## 1. High-Level System Overview

The system is designed as an **offline-first, multi-platform personal finance ecosystem** anchored by a central stateless **FastAPI backend**, an **Android client** acting as the primary transactional ingestion point, and a responsive **Angular web client** for desktop review and analytics.

```mermaid
flowchart TD
    subgraph Android["Android Client (Kotlin + Compose)"]
        UI_A["Compose UI (MVVM)"]
        SMS_P["SMS Ingestion Engine"]
        ROOM[("Room SQLite DB (Encrypted)")]
        SYNC_W["Sync Worker (WorkManager)"]
        UI_A <--> ROOM
        SMS_P --> ROOM
        ROOM <--> SYNC_W
    end

    subgraph Web["Web Client (Angular 18+)"]
        UI_W["Angular Standalone Components"]
        STATE_W["Signals & NgRx Store"]
        HTTP_W["HTTP Client + Auth Interceptor"]
        UI_W <--> STATE_W
        STATE_W <--> HTTP_W
    end

    subgraph Cloud["Backend Modular Monolith (FastAPI)"]
        API_GW["FastAPI REST API Gateway / Routers"]
        SVC["Domain Services (Business Logic)"]
        AUTH["Auth & Token Service"]
        SYNC_E["Delta Sync Engine"]
        ORM["SQLAlchemy ORM (Async)"]
        
        API_GW --> AUTH
        API_GW --> SVC
        API_GW --> SYNC_E
        SVC --> ORM
        SYNC_E --> ORM
    end

    subgraph Data["Database Infrastructure"]
        PG[("PostgreSQL 16")]
        ORM <--> PG
    end

    SYNC_W -- "HTTPS / Delta Sync (JWT)" --> API_GW
    HTTP_W -- "HTTPS / REST (JWT)" --> API_GW
```

---

## 2. Android Client Architecture

The Android application strictly implements **MVVM with Clean Architecture** and treats the local Room database as the immutable **Single Source of Truth (SSOT)**.

```mermaid
flowchart LR
    subgraph Presentation["Presentation Layer (Jetpack Compose)"]
        Screens["Compose Screens / NavHost"]
        VMs["ViewModels (StateFlow / UI State)"]
        Screens <--> VMs
    end

    subgraph Domain["Domain Layer (Pure Kotlin)"]
        UseCases["Use Cases / Interactors"]
        DomainModels["Domain Entities"]
        RepoInterfaces["Repository Interfaces"]
        VMs --> UseCases
        UseCases --> RepoInterfaces
        UseCases -.-> DomainModels
    end

    subgraph Data["Data Layer (Android & Room)"]
        RepoImpl["Repository Implementations"]
        LocalDS["Local Data Source (Room DAOs)"]
        RemoteDS["Remote Data Source (Retrofit)"]
        RoomDB[("Room Database (SQLCipher)")]
        API["Backend REST API"]
        
        RepoInterfaces <|-- RepoImpl
        RepoImpl <--> LocalDS
        RepoImpl <--> RemoteDS
        LocalDS <--> RoomDB
        RemoteDS <--> API
    end
```

### 2.1 Android Package Structure

Phase 3A implements a single Gradle app module (`com.financetracker`) with package boundaries:

| Package | Phase 3A responsibility |
| --- | --- |
| `core/network` | Hilt-owned Retrofit/OkHttp configuration and the Kotlin serialization JSON converter. There are no API interfaces, authentication headers, or automatic requests. |
| `data/local` | Hilt-owned Room database with an exported version 1 schema and no DAOs. Repositories will implement domain contracts and mediate access to Room. |
| `domain` | Reserved for pure Kotlin models, use cases, and repository contracts. No framework dependencies or financial code are introduced. |
| `presentation` | Compose app shell and Hilt ViewModel; no access to persistence or transport. Expose read-only `StateFlow` of sealed UI state and collect with `collectAsStateWithLifecycle`. Future ViewModel coroutines belong in `viewModelScope`; data code owns dispatcher changes for blocking I/O. |

The Hilt application supplies a `HiltWorkerFactory` to WorkManager on demand. The manifest removes only WorkManager's default initializer, leaving AndroidX Startup available to other libraries. No worker is created or scheduled in this phase. When synchronization is added, the worker should orchestrate a domain use case and let repositories reconcile results into Room rather than expose network data directly to the UI.

Gradle's wrapper, catalog, and app lockfile pin the toolchain and resolved dependencies. Compose Material 3 and Lifecycle cover the app shell and lifecycle-aware rendering. Hilt and KSP generate injection wiring; Room and its Gradle plugin compile and export the schema. Retrofit, OkHttp, and Kotlin serialization provide typed HTTPS/JSON transport; WorkManager and AndroidX Hilt provide future background execution. Coroutines and StateFlow are the asynchronous primitives, and JUnit 4 runs host-side tests. Debug-only cleartext exceptions are limited to the emulator bridge and device loopback; release disables cleartext and does not use a network logger.

The roadmap package structure below shows the broader target, not packages already implemented.

```
android/app/src/main/java/com/financetracker/
├── core/
│   ├── common/             # Result wrappers, Dispatchers, Extensions, Constants
│   ├── datastore/          # EncryptedSharedPreferences / DataStore for tokens & prefs
│   ├── network/            # Retrofit instances, AuthInterceptor, NetworkBoundResource
│   ├── model/              # Shared domain models (Money, Currency, CategoryType)
│   └── sms/                # SMS parsing engine, bank regexes, deduplicator
├── domain/
│   ├── usecase/
│   │   ├── transaction/    # GetTransactions, SaveTransaction, SplitTransaction
│   │   ├── split/          # CalculateSplitShares, SettleDebt
│   │   ├── account/        # ReconcileAccountBalance, TransferFunds
│   │   ├── budget/         # EvaluateBudgetStatus
│   │   └── sync/           # PerformDeltaSyncUseCase
│   └── repository/         # Repository contracts
├── data/
│   ├── local/              # Room DB instance, entities, DAOs, type converters
│   ├── repository/         # TransactionRepositoryImpl, AccountRepositoryImpl, etc.
│   └── sync/               # SyncManager, SyncWorker, SyncConflictResolver
└── presentation/
    ├── navigation/         # NavGraph, Destinations, BottomBar
    ├── theme/              # Material 3 Color Schemes, Typography, Shapes
    ├── components/         # Reusable Compose widgets (CurrencyText, CategoryIcon, FilterChip)
    ├── dashboard/          # DashboardScreen, DashboardViewModel
    ├── transactions/       # TransactionListScreen, TransactionDetailScreen, AddEditScreen
    ├── split/              # SplitExpenseScreen, FriendsListScreen, SettlementScreen
    ├── accounts/           # AccountListScreen, AccountDetailScreen
    ├── budgets/            # BudgetOverviewScreen, AddBudgetDialog
    ├── review/             # PendingSmsReviewScreen, SmsDetailReviewDialog
    └── analytics/          # SpendingChartsScreen, CategoryDrillDownScreen
```

### 2.2 Compose UI Foundation (Phase 3B and UI/UX Phase 11)

The Compose shell uses shared Material 3 light and dark palettes derived from the TrueSpend Angular tokens. Users can choose System, Light, or Dark in Settings; the app stores the appearance preference locally. The shared page and sheet layouts handle semantic headings, width limits, system bars and the keyboard. The five top-level routes use a bottom bar on phones and a rail on wide windows; detail screens use a back arrow.

Navigation Compose keeps the existing typed destinations and restores tab state. Settings groups profile and appearance and links to Gmail and synchronization status. Dashboard and Transactions both open Pending Transactions. Confirmation preserves the immutable source amount beside the editable amount to post, and shared expenses hand the posted ID to the existing allocation route. Only a saved split changes personal spending; a canceled split does not undo the payment.

Route and tab state belong to the navigation controller. Compose collects Hilt ViewModel state with lifecycle awareness. Dashboard reads the existing planning projections and the first cached pending page without resetting the ledger's active filter or page. Native Compose charts scale bars for presentation only and read exact labels from the server projections. Native registration uses the existing auth endpoint and requires explicit sign-in afterward. Gmail authorization, SMS ingestion, and WorkManager delivery retain their existing boundaries.

Navigation Compose provides typed routes and back-stack handling; Compose tooling enables light, dark, and large-text previews. Material icons supply familiar navigation affordances. AndroidX Test and Compose UI Test provide instrumentation coverage of routes, back navigation, and theme changes.

### 2.3 Phase 4A Accounts

The Android Accounts tab signs in through the existing FastAPI auth endpoints and resolves the authenticated owner through `/users/me`. The access token remains in memory; a restart or rejected session requires signing in again. The Room observer is scoped to that owner and stopped on sign-out. The UI reads cached positions, including archived accounts, and asks the API to create, edit or archive them before updating Room. Offline reads work after sign-in; writes need connectivity and are not queued or treated as successful locally.

Room schema v2 adds a cache that encrypts account details and money fields with AES-GCM using an Android Keystore key. Only the owner and account UUIDs remain outside the ciphertext, and they are bound as authenticated data. This is encrypted account-payload storage, not the planned whole-database SQLCipher migration. Android uses signed integer minor units, the API exchanges fixed-point strings, and PostgreSQL stores exact decimals. Card debt is shown separately from asset balances. The only new Android dependency, Kotlin Coroutines Test, is JVM test-only and controls the ViewModel scheduler.

### 2.4 Phase 4B Transaction Ledger

The FastAPI service serializes financial mutations per owner and locks affected account rows in stable order. One database transaction commits the canonical posting, the exact net balance changes, and its audit/provenance. Revision checks reject stale edits and decisions. Manual posting keys and scoped candidate delivery keys prevent duplicate creation; review only links another source if the user explicitly chooses a compatible posting.

Android shares the existing in-memory Accounts session. The Transactions and Pending Transactions screens load paged owner-scoped results into an encrypted Room cache and read those snapshots by page and filter. The UI can read cached data after sign-in with no network; mutations are server-first and cached snapshots refresh on demand. The screen retains the posting key for retries while the form is open. There is no background sync or persisted outbox, no SMS or Gmail provider access, and no split processing in this phase.

### 2.5 SMS Ingestion Subsystem (On-Device)

Phase 07A supports an explicitly invoked, offline-capable scan and a separate normalized submission. There is no SMS broadcast receiver, background scan, notification, or new screen.

```mermaid
flowchart TD
    Sms["Device SMS inbox"] --> Permission{"Eligible distribution and granted READ_SMS?"}
    Permission -- "No" --> Manual["Inbox unavailable; existing manual entry still works"]
    Permission -- "Yes" --> Parser["Bounded local scan and financial alert parser"]
    Parser -- "Skipped or malformed" --> Discard["Discard text"]
    Parser -- "Normalized facts" --> Room["Encrypted Room queue, unique per owner and device delivery"]
    Room -- "Explicit authenticated submission" --> Candidate["FastAPI pending candidate"]
    Candidate --> Review["Existing review; no import posts to the ledger"]
```

---

## 3. Backend Architecture (FastAPI Modular Monolith)

The backend follows a **Stateless Modular Monolith** pattern. Routers remain thin, delegating all domain logic and invariants to the service layer.

### 3.1 Backend Module Hierarchy
```
backend/
├── app/
│   ├── api/
│   │   ├── v1/
│   │   │   ├── router.py           # Master v1 router aggregating feature endpoints
│   │   │   ├── auth.py             # Login, register, refresh, logout
│   │   │   ├── accounts.py         # Account CRUD, balance adjustments
│   │   │   ├── transactions.py     # Transaction CRUD, transfers
│   │   │   ├── splits.py           # Split bills, friends, settlements
│   │   │   ├── categories.py       # Default and custom categories
│   │   │   ├── budgets.py          # Category budgets, threshold checks
│   │   │   ├── goals.py            # Savings goals, progress contributions
│   │   │   ├── recurring.py        # Subscription and bill recurrence rules
│   │   │   ├── analytics.py        # Dashboard rollups, category breakdowns, trends
│   │   │   └── sync.py             # Delta sync: /push and /pull
│   │   └── deps.py                 # Dependency injection: get_current_user, get_db
│   ├── core/
│   │   ├── config.py               # Pydantic BaseSettings (env vars)
│   │   ├── security.py             # Password hashing (Argon2id/bcrypt), JWT encode/decode
│   │   ├── exceptions.py           # Domain exceptions & RFC 7807 problem handlers
│   │   └── logging.py              # Structured JSON logging (zero PII)
│   ├── models/                     # SQLAlchemy 2.0 async ORM models
│   │   ├── user.py
│   │   ├── account.py
│   │   ├── category.py
│   │   ├── transaction.py
│   │   ├── split.py
│   │   ├── budget.py
│   │   ├── goal.py
│   │   ├── recurring.py
│   │   └── sync_audit.py
│   ├── schemas/                    # Pydantic v2 validation models
│   │   ├── auth.py
│   │   ├── account.py
│   │   ├── transaction.py
│   │   ├── split.py
│   │   ├── budget.py
│   │   ├── analytics.py
│   │   └── sync.py
│   ├── services/                   # Encapsulated Business Logic (Strictly No DB calls in Routers)
│   │   ├── auth_service.py
│   │   ├── account_service.py
│   │   ├── transaction_service.py
│   │   ├── split_service.py
│   │   ├── budget_service.py
│   │   ├── analytics_service.py
│   │   └── sync_service.py
│   ├── db/
│   │   ├── session.py              # Async engine and sessionmaker
│   │   └── base.py                 # Base declarative model
│   └── main.py                     # App factory, CORS, exception handlers, telemetry
├── alembic/                        # Database migration scripts
├── tests/
│   ├── unit/                       # Business logic unit tests
│   └── integration/                # Full API async tests with test PostgreSQL
├── Dockerfile
└── docker-compose.yml
```

---

## 4. Web Application Architecture (Angular 18+)

The Web application is structured for desktop and tablet users who require large-screen financial reports, data export, and manual transaction review:
- **Standalone Components:** No `NgModule` boilerplate; lazy-loaded feature routes.
- **Signals + RxJS:** Angular Signals for local component reactivity; RxJS for complex asynchronous streams and HTTP pipelines.
- **NgRx Store / SignalStore:** Centralized state management for accounts, active filters, and cached financial summaries.
- **Styling & UI:** Tailwind CSS for layout utility; Spartan Brain and shared TrueSpend Helm controls for interactive UI, backed by design tokens. Semantic HTML and CDK cover cases without a suitable Spartan equivalent. Font Awesome Free supplies application icons. Bklit-inspired charts retain the shared Apache ECharts renderer.
- **HTTP Interceptor:** Transparent JWT bearer attachment, proactive token refresh upon receiving 401 Unauthorized, and graceful redirect to login.

---

### Phase 5A mock implementation

Feature routes lazily load standalone screens under the main layout. Components use a Signals-backed finance store and shared Material editors/details, with a typed injection token separating the store from the synthetic in-memory repository. Both build configurations select mock mode. This synchronous demo boundary deliberately makes no HTTP calls; Phase 5B will need an asynchronous adapter and real authentication rather than reusing the simulated session guard.

Integer paise represent all demo money. Account balances use gross posted movements and repayments; budgets and monthly analytics use the personal expense after deducting friend shares. Pending imports are excluded until explicitly posted. Repayments reduce receivables and do not count as income. Profile and ledger edits are ephemeral; local storage contains only the theme preference.

## 5. Offline Transaction Synchronization

### 5.1 Phase 09A: Durable Android transaction writes

Phase 10B keeps local acknowledgement IDs after voiding and stores the voided revision in the encrypted cache. A successful default ledger refresh supersedes acknowledgements already known when the refresh began; later acknowledgements can still overlay it. This prevents an older local snapshot from reinserting an entry omitted by the authoritative page without discarding outbox mutations.

Android saves manual income, expenses and transfers, and edits to cached postings, in the existing Room database before attempting any network request. An encrypted outbox holds the complete draft, observed version and client mutation key. The Transactions list shows the latest local draft separately from the confirmed ledger; local drafts do not change balances, budgets, split receivables or reporting. An acknowledged snapshot keeps the Transactions list usable until a fresh server page arrives. Existing filters and pagination remain server-backed; the app lists unsynchronized drafts separately regardless of those filters.

WorkManager schedules a connected one-time job after saves, manual retries and sign-in. A connected periodic job recovers scheduling interrupted between writing Room and enqueuing the job. The app serializes worker runs. It submits eligible heads in insertion order and blocks descendants behind a rejected or conflicting head; independent chains can proceed. The create response binds the server-assigned ID and removes the acknowledged head atomically, allowing dependent edits to refer to the correct posting. A lost response, process exit, or cancellation leaves the original key and payload available for replay. Transport errors, timeout and server/rate-limit errors retry with WorkManager exponential backoff (starting at 30 seconds); Android controls actual execution time. Definitive input and business-rule rejections require manual retry or correction. No raw provider data enters this queue.

The states are **Pending** (queued or waiting to retry), **Synchronizing**, **Synchronized** (server acknowledged), **Failed** (definitive rejection), and **Conflict** (stale, noneditable, missing or inconsistent target). For a stale version, the user opens the current server posting next to the last saved draft and applies an explicitly reviewed draft as a new mutation against that exact server version. Another intervening write causes another conflict. The app does not merge fields or silently overwrite server data. A corrected or reviewed full draft replaces the blocked chain; **Discard local changes** requires explicit confirmation and never undoes an acknowledged posting. Missing/voided targets and reused incompatible keys cannot be resolved by overwriting them. Split allocation, repayment, refund, balance validation and recurring-payment matching still use the authoritative existing backend paths; an edit changing locked split terms remains rejected.

The existing native flow now persists only the short-lived access token and owner, encrypted with Android Keystore, so an interrupted active session can recover after process death. Work only reads the active owner's queue. When protected calls reject authentication, delivery pauses without losing any draft; successful sign-in as that owner resumes it. No credentials for Gmail or refresh tokens are persisted on Android. A fresh sign-in requires connectivity. Voids, candidate review and split/settlement writes remain online, and unaffected Android views may need a normal refresh for updated server totals. Clearing app storage or uninstalling removes device-only drafts.

### 5.2 Planned bidirectional delta synchronization (not Phase 09A)

The historical design below sketches a future **Timestamped Delta Synchronization Engine**. Its batch endpoints, tombstones, UUIDv7 and last-write-wins suggestions are not implemented by Phase 09A. Phase 09A uses revision checks, not last-write-wins.

```mermaid
sequenceDiagram
    autonumber
    participant Client as Android Client (Room)
    participant Worker as WorkManager (SyncWorker)
    participant Server as FastAPI (/sync/push & /pull)
    participant DB as PostgreSQL 16

    Note over Client: User creates/edits transactions offline.<br/>Saved in Room with sync_status = 'PENDING'
    Note over Worker: Connectivity restored or periodic trigger
    Worker->>Client: Query entities where sync_status != 'SYNCED'
    Worker->>Server: POST /v1/sync/push { mutations: [ ... ], client_time: T1 }
    
    activate Server
    Server->>DB: Begin Transaction
    loop For each mutation in batch
        Server->>DB: Verify UUID and compare client_updated_at with server_updated_at
        alt No Conflict
            Server->>DB: Apply INSERT / UPDATE / Tombstone Soft Delete
        else Server version is newer (Conflict)
            Server->>DB: Execute Conflict Rule (Last-Write-Wins or append)
        end
    end
    Server->>DB: Commit Transaction & update sync audit log
    Server-->>Worker: 200 OK { accepted_ids: [...], rejected_ids: [...], server_time: T2 }
    deactivate Server

    Worker->>Client: Mark accepted entities as sync_status = 'SYNCED'
    
    Worker->>Server: GET /v1/sync/pull?since={last_sync_timestamp}
    Server->>DB: Fetch records where server_updated_at > last_sync_timestamp
    Server-->>Worker: 200 OK { changes: [ ... ], new_sync_timestamp: T3 }
    Worker->>Client: Upsert server changes into Room DB
    Worker->>Client: Save new_sync_timestamp locally
```

### 5.1 UUIDv7 Primary Keys
All entities use **UUIDv7** (time-ordered UUIDs) generated on the client. This guarantees:
- Zero ID collisions between offline Android records and server records.
- Sequential B-tree indexing in PostgreSQL and SQLite, preventing database page fragmentation.

### 5.2 Conflict Resolution Invariants
1. **LWW (Last-Write-Wins):** For standard entities (Account name, Category color, Transaction note), the record with the most recent `updated_at` timestamp takes precedence.
2. **Immutable Financial Events for Splits:** Split settlements and debt payments are recorded as immutable transaction logs rather than mutable balance overrides. Adding a settlement appends a row to `settlements`, ensuring concurrent updates from different devices never overwrite each other.
3. **Soft Deletion & Tombstones:** Deleted entities set `is_deleted = TRUE` and retain `updated_at = now()`. A dedicated `sync_tombstones` table guarantees that devices that have been offline for weeks still receive deletion updates.

---

## 6. End-to-End Data Flow Scenarios

### 6.1 Scenario 1: Expense Splitting Financial Flow

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant Android as Android App
    actor Friend as Rahul (Friend)
    participant Server as Backend API
    participant DB as PostgreSQL

    User->>Android: Pays ₹2,000 for dinner at restaurant
    Android->>Android: Transaction Created: Amount = ₹2,000 (Gross Debit from HDFC Bank)
    User->>Android: Selects "Split Equally with Rahul"
    Android->>Android: Compute: Personal Expense = ₹1,000<br/>Rahul Owed = ₹1,000 (Accounts Receivable)
    Android->>Android: Update Transaction: personal_amount = 1000.00, is_split = true
    Android->>Android: Insert split_bill (total: 2000.00) & split_bill_member (Rahul, owed: 1000.00)
    
    Note over Android: Syncs with backend
    Android->>Server: Push Transaction & Split records
    Server->>DB: Commit Transaction & Split Ledger
    
    Note over User,Friend: Next day, Rahul transfers ₹1,000 to User via UPI
    User->>Android: Record Settlement: Received ₹1,000 from Rahul into HDFC Bank
    Android->>Android: Insert settlement: friend_id = Rahul, amount = 1000.00, account_id = HDFC
    Android->>Android: HDFC Account Balance increases by ₹1,000
    Android->>Android: Rahul's debt reduced to ₹0
    Note over Android: Critical: Net Income for User remains ₹0 (Not counted as income)
```

---

## 7. Security, Privacy & Integrity Architecture

| Security Domain | Architectural Implementation |
|---|---|
| **Data at Rest (Android)** | Local Room DB encrypted via **256-bit SQLCipher**. Passphrase derived securely from the Android Keystore. |
| **Data in Transit** | **TLS 1.3** required on all endpoints. Android network security configuration enforces strict domain certificates. |
| **Authentication** | HS256 access JWTs live up to 15 minutes. Signed refresh credentials use a purpose-specific signing key and a session deadline of up to seven days. PostgreSQL stores refresh digests, serializes rotation and logout, and records session-wide revocation on replay. Protected requests check session ownership, expiration, and account status. |
| **SMS Data Sovereignty** | **Zero raw SMS leaves the device.** Regex extraction occurs exclusively in the Android process space. SMS strings are zeroed out in memory after parsing. |
| **Monetary Precision** | All monetary amounts stored as `NUMERIC(14, 2)` in PostgreSQL and mapped to `BigDecimal` in Kotlin / `Decimal` in Python. Floating-point types are strictly forbidden. |
| **PII & Log Sanitization** | Structured loggers filter and mask email addresses, names, card numbers, and tokens. |

---

## 8. Deployment & DevOps Architecture

### 8.1 Local & Development Topology
```yaml
# docker-compose.yml structure
services:
  db:
    image: postgres:16-alpine
    environment:
      POSTGRES_DB: financetracker
      POSTGRES_USER: ${DB_USER}
      POSTGRES_PASSWORD: ${DB_PASSWORD}
    volumes:
      - pgdata:/var/lib/postgresql/data
    ports:
      - "5432:5432"

  backend:
    build: ./backend
    command: uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
    environment:
      DATABASE_URL: postgresql+asyncpg://${DB_USER}:${DB_PASSWORD}@db:5432/financetracker
      SECRET_KEY: ${SECRET_KEY}
    ports:
      - "8000:8000"
    depends_on:
      - db

  web:
    build: ./web
    ports:
      - "4200:80"
```

### 8.2 Production deployment

- **Backend:** One Uvicorn worker in the Render Docker web service, behind Render's HTTPS edge. Render checks `/health` without contacting PostgreSQL; operators can check `/health/db` separately.
- **Database:** Managed PostgreSQL with verified TLS and a bounded application pool. Supabase is the production default; Neon can be selected explicitly. Run Alembic as the schema owner over a separate migration connection in a trusted shell or CI job. Startup never runs migrations.
- **Clients:** Cloudflare Workers Static Assets serves the TrueSpend Angular SPA. Only `/api/v1` requests run the Worker proxy to Render so the existing refresh cookie stays first-party. Android connects directly over HTTPS with the release build URL and uses the existing App Link for Gmail. See the [Workers deployment guide](CLOUDFLARE_WORKERS_DEPLOYMENT.md).
- **CI and rollout:** The backend CI workflow runs Ruff and the backend suite against disposable PostgreSQL. Cloud backups, restore windows and available resources depend on the database provider and plan. See the [deployment runbook](DEPLOYMENT.md) for manual release and rollback.

## 9. Shared Transaction Ingestion and Gmail Authorization

### 9.1 Source adapters and ledger boundary

Android parses SMS locally and syncs only normalized candidate facts and opaque source IDs through its existing Room outbox and delta sync. Gmail parsing runs in the backend. Manual entry on either client uses the same validation, matching, and posting rules. Android can explicitly confirm a manual transaction offline and reconcile its UUIDv7 when it syncs. Gmail and Android candidates appear in the shared review queue after synchronization. Raw SMS remains device-only. Android and Angular can operate independently of each other.

Adapters convert source fields into amount and currency, direction, occurrence time and timezone provenance, account hints, reference, merchant, source identity, and parse confidence. A provider adapter supplies authorization, bounded listing, incremental changes, minimal message retrieval, and revocation. Gmail is the first proposed adapter. Outlook is a future adapter with its own authorization and cursor semantics.

Persist deliveries idempotently by user, source namespace, connection or device scope, and stable source ID. Reconcile across sources within the same user using trusted bank references with account, currency, direction and amount checks. Use time, merchant and account hints to rank possible matches. Amount and time alone must never merge payments. Keep conflicting metadata and low-confidence matches visible for human review. A transaction may have multiple source observations. A later alert can attach to an existing payment without changing gross or personal amounts. Treat sender addresses and message text as untrusted. Check supported sender and template signals, and route suspicious or incomplete data to review without opening message links or attachments.

Pending candidates stay outside the balance-bearing ledger. Confirmation posts the payment, provenance, and any split receivables atomically. Matching an existing transaction adds provenance only. Decision retries and concurrent clients must not post twice. Existing pending transaction status and SMS hash remain compatible during a future additive migration. This replaces SMS-only auto-confirm with explicit review of imported expenses.

### 9.2 Google authorization and release gates

Phase 2C uses a backend-owned Google web OAuth client with PKCE S256 and offline access. The same application login session must start and complete the flow. The backend callback consumes a hashed, single-use state, encrypts the authorization code, and delivers an opaque proof in the configured return URL's fragment. That proof is exchanged through the authenticated completion endpoint. The code, PKCE verifier, Google client secret, and provider tokens stay on the backend. [Google web-server OAuth](https://developers.google.com/identity/protocols/oauth2/web-server) · [PKCE](https://www.rfc-editor.org/rfc/rfc7636.html)

The planned importer needs message bodies for transaction amounts and bank references, so the implementation requests `gmail.readonly`, the read-only restricted Gmail scope. `openid` supplies a stable Google subject for duplicate detection. The implementation does not request email, profile, write, send, or full mailbox scopes. Confirm that the planned financial use case meets Gmail's approved-use and Limited Use policies before launch. Restricted-scope verification and the security assessment for server handling of restricted data apply unless Google confirms an exception. Public approval remains unverified and live integration defaults to disabled. [Gmail scopes](https://developers.google.com/workspace/gmail/api/auth/scopes) · [Workspace user data policy](https://developers.google.com/workspace/workspace-api-user-data-developer-policy) · [Restricted-scope verification](https://developers.google.com/identity/protocols/oauth2/production-readiness/restricted-scope-verification)

The shared asynchronous `EncryptionProvider` interface encrypts each access credential, refresh credential, and transient callback code with context specific to its record and purpose. AES-256-GCM is the default, and operators can explicitly select Google Cloud KMS. Both resolve at the same HTTP and worker composition boundaries. PostgreSQL retains the existing binary ciphertext columns with provider-versioned ASCII envelopes. AES-GCM authenticates the format, version, key ID and record binding, and selects retained keys for decryption. Startup requires valid provisioned AES keys when Gmail authorization is enabled; it never generates keys. A deployment uses one configured provider. Existing Cloud KMS deployments must explicitly retain that selection until a controlled provider transition is complete. Requests serialize connection changes per application account. A provider subject can belong to one account per provider. Disconnect first disables local use in a committed transaction and then tries revocation. A failed attempt retains only the encrypted refresh credential for retry and surfaces `revocation_pending`. Users can also revoke permissions in their Google account. Phase 07A uses this same grant for imports behind the additional default-off `GMAIL_IMPORT_ENABLED` flag. [Cloud KMS configuration and migration](GCP_KMS.md) · [AES-GCM configuration](AES_GCM.md) · [Google OAuth best practices](https://developers.google.com/identity/protocols/oauth2/resources/best-practices) · [Manage Google connections](https://myaccount.google.com/connections)

#### Deployment and client redirects

Inject these values into the FastAPI process. Container deployments can supply them via a deployment environment override or secrets manager.

| Setting | Value |
| --- | --- |
| `GMAIL_OAUTH_ENABLED` | Defaults to `false`. Enable in a permitted environment after the applicable release gates. |
| `GOOGLE_OAUTH_CLIENT_ID`, `GOOGLE_OAUTH_CLIENT_SECRET` | Backend web application credentials from a Google Cloud project dedicated to the mailbox integration. Google revocation can affect grants across clients in that project. |
| `GOOGLE_OAUTH_REDIRECT_URI` | Exact registered backend HTTPS callback, for example `https://api.example.com/api/v1/email-connections/gmail/callback`. Register this URI in the web client's authorized redirect URIs. |
| `GMAIL_ANGULAR_RETURN_URL` | Fixed HTTPS Angular return route, for example `https://app.example.com/settings/gmail`. Include the Angular origin in the backend CORS configuration. |
| `GMAIL_ANDROID_RETURN_URL` | Fixed HTTPS Android App Link verified by the website's Digital Asset Links configuration, for example `https://links.example.com/gmail`. |
| `ENCRYPTION_PROVIDER` | Defaults to `aes_gcm`. Select `google_cloud_kms` explicitly to use Cloud KMS or retain access to existing Cloud KMS ciphertext. |
| `GCP_KMS_KEY_NAME` | Required for enabled Gmail with Cloud KMS. Fully qualified symmetric CryptoKey; grant the workload `roles/cloudkms.cryptoKeyEncrypterDecrypter` on that key and use ADC. |
| `AES_GCM_ACTIVE_KEY_ID`, `AES_GCM_KEYS_JSON` | Required for enabled Gmail with AES-GCM. The active identifier selects the encryption key; the secret JSON keyring holds standard Base64-encoded 32-byte keys for encryption and decryption. |

Angular initiates with `platform=angular` and opens the authorization URL in the browser. Android initiates with `platform=android` and opens the URL with a system browser or Custom Tab. Both record the initiated `flow_id`, accept a matching return fragment, and send the opaque result in the authenticated completion request. Clear the fragment from browser navigation history after reading it, exclude it from telemetry, and show denied consent without calling completion. Android uses the backend web OAuth client through this browser flow. The callback is registered with Google, while the client return URL is configured only on the backend.

Keep callback query strings, OAuth bodies, and redirect headers out of proxy and tracing logs. Restrict KMS access to the backend workload. A new authorization prunes expired flow records in bounded batches. A production retention schedule should also purge abandoned flows during periods of inactivity.

### 9.3 Future background and incremental imports

Run resumable background jobs per connection. Serialize writes per connection and checkpoint Gmail history only after the corresponding candidates are durable. A user-selected backfill window has its own batch and progress. Establish a history watermark before backfill and replay subsequent changes so alerts arriving during the scan are captured. On an expired Gmail history cursor or provider HTTP 404, rebuild from a bounded rescan and report any coverage gap. Retry transient failures with backoff, jitter, and provider retry hints. Cancelled batches preserve durable results and never advance a cursor past unprocessed changes. Surface last success, progress, failure, and reauthorization state on both clients. [Gmail synchronization](https://developers.google.com/workspace/gmail/api/guides/sync)

Android SMS remains subject to permission declarations and eligibility review. Fallbacks must satisfy the policies governing each input method. [Google Play SMS permissions](https://support.google.com/googleplay/android-developer/answer/10208820)

### 9.4 Phase 01 implementation boundary

The ingestion module runs inside the FastAPI process. Its authenticated manual endpoint accepts a stable delivery ID and structured facts. Internal Android SMS and Gmail adapters accept already-extracted facts and confidence. A new provider can implement the same typed adapter protocol and feed the normalizer without a new service. Validation enforces positive exact amounts, currency codes, UTC instants, bounded identifiers, and confidence in the range 0–1.

The pending store records the first delivery and its optional import batch in the caller's database transaction. Exact delivery retries reuse the same pending candidate. Reusing a delivery ID with changed facts raises a conflict. The reconciliation predicate compares two observations within an owner's data and suggests review when account, reference, amount, currency and direction agree. It never merges observations or posts payments automatically.

Ledger persistence has a separate interface for posting a reviewed decision idempotently. Phase 01 stops at staging. Phase 2C implements provider authorization. Review decisions, split posting, inbox readers, and cursor workers remain later work.


### Phase 06 implemented split flow

FastAPI is authoritative for all allocations and cash effects. Clients select a canonical posted expense and submit allocation rules. The original payment and source facts stay intact; the dashboard reads the split's personal share in place of the gross expense and reports base-currency receivables separately. Receipt, reversal, and merchant refund events update account positions atomically without creating ledger income. The merchant refund reduces the original month's expense and the current friend shares; if that would overpay a friend, FastAPI rejects the change.

Angular reuses the Phase 5A split page, shared editor and request states. Live pending review posts a canonical transaction once, then links to the existing split editor with the resulting transaction ID. Android uses the existing sign-in session, Retrofit, Hilt, encrypted Room cache and Compose navigation. Split reads use the cached confirmed snapshot when offline; writes need a live connection and use server versions or cash request keys. There is no background write queue or provider access in Phase 06.

### 9.5 Phase 07A historical Gmail and on-device SMS adapters

- **Gmail:** FastAPI checks the app session and locks the owner for each import slice, serializing changes with OAuth and disconnect. The adapter uses only the official Gmail API over HTTPS, refreshes expiring access through the existing KMS-backed connection, and renews once on provider authorization rejection. Each request handles one bounded page. Gmail delivery time filters the UTC search window; it is not used as transaction time. A checkpoint retains progress, unprocessed opaque IDs and counts. On transient failures a caller can retry the saved position after the server deadline; repeated per-message failures are counted and later messages still run. Permanent listing failures stop that batch without discarding staged results. There is no incremental history worker, cancellation, live client orchestration, attachment reading, or scheduled mailbox polling.
- **Android:** The provider adapter checks device capability and OS permission before reading and handles permission loss. `AndroidManifest.xml` declares `hardware.telephony` (`required="false"`), `READ_SMS`, `RECEIVE_SMS`, and a `BROADCAST_SMS`-protected `SmsAlertReceiver`, gated behind explicit in-app disclosure and opt-in (`auto_scan_enabled`, default `false`). For Google Play Store distribution without SMS policy approval, strip these restricted declarations via a dedicated manifest overlay/flavor. The parser, sender pre-filter (`isLikelyTransactionalSender`), and permission fallback work independently of a live inbox. Real-time incoming SMS capture, daily 7-day backfill (`DailyIngestionSyncWorker`, gated on opt-in), and manual **Import SMS** / Profile Settings **Rescan SMS inbox** share a content-free SHA-256 fingerprint (`canonicalSmsFingerprint`) in the owner-keyed encrypted Room queue. Sensitive messages (OTP, passcode, login/security/auth/secret code, 2FA, MPIN/TPIN/UPI/ATM/card PIN, CVV/CVC, `do not share`) are dropped strictly on-device. The optional submission uses existing bearer authentication, a random delivery UUID and an opaque owner/device namespace. Inbox IDs, pagination timestamps, senders, and raw message bodies never leave the device. Manual entry is unchanged.
- **Formats:** Both adapters share synthetic contract cases for English bank, UPI and card alerts; explicit INR/Rs/₹, USD, EUR/€ and GBP/£ amounts; simple Indian or Western digit grouping; ISO timestamps with an explicit offset; and day-first timestamps explicitly marked IST. They extract bounded merchant and transaction reference hints and at most four account/card digits. The Gmail adapter reads inline UTF-8 text or simplified HTML in memory; Gmail keyword matches are not proof of origin. These are conservative template heuristics, not institution verification, and may miss localized, multi-transaction, attachment-only or unsupported layouts. Ambiguous/missing money cannot be staged; optional fields and uncertain adjustments are preserved for review. Refund and reversal observations are not ordinary income and cannot use the standard posting path.
- **Verification:** Gmail reads are covered with synthetic bank email and mocked Gmail/KMS responses; live Google access, restricted-scope verification and any required security assessment are not verified. Device inbox behavior is permission-gated and is not a claim of Play eligibility. No Phase 07B reconciliation or Phase 08 work is included.

### 9.6 Phase 07B unified ingestion and review

Both adapters now stage their normalized observations through the same reconciliation service under the existing per-owner PostgreSQL row lock. An exact delivery replay reuses the original observation and does not run matching again. For a new delivery, matching considers only the opposite source, exact amount/currency/known direction and payment kind. Automatic reconciliation requires an exact normalized reference and four-digit account suffix, both timestamps within 300 seconds by default, no contradictory merchant, a server-originated Gmail source, and one unambiguous target. A posted target must still represent the same monetary facts and not be voided. Missing or weaker signals with corroboration, several targets, a conflicting merchant, or a group that already holds the incoming source require a reviewer. Amount alone, contradictory account/reference, out-of-window times, refunds and reversals do not match. Deployments can tune both time windows; the default review window is 30 minutes.

An automatic pre-confirmation link keeps the first observation primary and shows one pending item. An explicit link retains the reviewer-selected primary and its draft. If the primary is already confirmed, new high-confidence provenance attaches directly with an audit revision and no balance change. User linking and approval of a separate payment are explicit, versioned decisions. The owner lock covers reconciliation, version checks, posting, source updates and audit records in a single transaction. Notifications are not used as identity proof: mailbox message text and SMS templates are untrusted observations, and only a user confirmation creates a ledger effect.

Angular uses the existing connected-account view to advance a client-keyed historical Gmail batch, read durable status/history and resume or restart incomplete attempts. The pending view obtains server suggestions, shows combined attribution and hands the confirmed ID to the existing split editor. Angular's ledger and dashboard request authoritative balances and postings when reopened. The isolated synthetic demo remains separate from the live routes.

Android provides explicit, permission-aware SMS scanning from **Import SMS** on the Transactions review filter and **Rescan SMS inbox** (with an **Auto-scan incoming SMS** toggle) directly under **Gmail connection** in Profile Settings. Both flows show an in-app disclosure before requesting `READ_SMS` and `RECEIVE_SMS`, handle permanent denial with a System Settings redirect, re-check permissions on resume, scan the recent seven-day window locally, submit only encrypted-queue-derived normalized facts, and retain unacknowledged delivery IDs for replay after network failure. Refresh reads the same owner-scoped queue as Angular and updates encrypted cached pages. Confirming a shared expense hands its canonical ID to the existing split editor, which loads the precise posted expense even if it is off the current page. Split allocation remains a separate Phase 06 operation; no client recomputes shares. Neither live Gmail nor a physical-device SMS run or Google Play SMS policy approval is claimed.

### 9.7 Phase 09B Gmail synchronization and cross-platform review

An incremental batch is shared by both clients and serialized with OAuth changes and transaction review under the PostgreSQL owner lock. Historical imports keep their UTC windows and checkpoints. When starting incremental sync for the first time, FastAPI captures the mailbox history ID, rescans seven UTC calendar days (including today), then uses Gmail history to catch arrivals during the scan. A Gmail history 404 triggers the same bounded rescan and a durable coverage-gap warning; use a historical import to try to cover older still-available alerts. Added message IDs are processed in bounded slices through the existing parser and mailbox deduplication. Known deleted or unsupported items are classified; a provider read failure can pause or fail without advancing the committed incremental cursor. The final cursor, candidates, and progress commit together. See [Gmail history semantics](https://developers.google.com/workspace/gmail/api/reference/rest/v1/users.history/list).

The existing access and refresh grants stay encrypted on the server. A rejected access token can be renewed once per slice; a revoked grant requires reconnecting the same mailbox before a paused batch can resume. Transient failures use bounded exponential delays and provider retry hints. Terminal failures require explicitly restarting from durable history; no failed writes are silently converted to ledger postings. With `GMAIL_BACKGROUND_ENABLED=true` (default false), the backend lifespan loop uses the existing async DB session factory to continue due **user-started** batches about every 30 seconds; it does not start new scans or poll idle mailboxes. Both Gmail release flags must also be enabled. Reverse proxies should suppress OAuth callback query logging; application transport logging excludes outgoing request URLs.

Angular displays server progress in the existing Connected Accounts view, and reloads the shared review queue on navigation or tab focus. Android uses the existing Gmail destination and reads the same API; after a completed import it updates Room's default pending and ledger snapshots without touching the Phase 09A outbox or rebasing an offline edit. Android authorization opens the system browser, validates the configured HTTPS App Link and consumes the short-lived proof only for the matching app owner and authorization attempt. Set the Android build property or environment variable `FINANCE_GMAIL_ANDROID_HOST` to the hostname in backend `GMAIL_ANDROID_RETURN_URL=https://<host>/gmail`; publish the appropriate app package and signing certificate in that host's Digital Asset Links file. The default host is intentionally nonfunctional.

Gmail stages evidence; only canonical review can post or link a transaction. Android and Angular share the same existing owner-scoped version checks, cross-source duplicate rules, split allocations and settlement/refund accounting. No live Gmail, Android App Link association or restricted-scope approval is implied by synthetic tests. Ledger and pending-state reads are refreshed, not streamed; background continuation does not imply client push.

### 9.7 Phase 08A financial projections and planning

FastAPI reads the canonical ledger once per financial query. Shared UTC buckets group confirmed income and net personal expenses in SQL, without joining SMS/Gmail provenance or settlement events. Split expenses contribute their current personal share; recorded merchant refunds reduce that share in the original payment month, voids remove the posting, and settlements and their reversals affect balances but not cash-flow totals. Pending adjustment observations never alter the report by themselves. Dashboard and budget/report projections share that query. Reads that combine multiple financial queries take the existing shared owner lock; mutations serialize under the same owner lock. Currency conversion is not performed.

Budgets are fixed-currency limits for month and exact historical category label. Alerts and overspending are derived on read; configurable warnings are in-app, not delivered as push notifications. Savings contributions have a goal-scoped retry key and do not move cash or create transactions. A date range clips transactions (including partial months), not the budget ceiling or current goal balances.

Angular keeps the existing dashboard, chart renderer and navigation; its budget route uses the API in live mode, and the overview links to a date-range analytics page. Android reuses Retrofit, Hilt, the existing session and navigation, and encrypted Room storage keyed by owner and selected filter. Cached reads are available after a successful sync while a session is active. Planning writes require connectivity; no offline write queue or notification delivery is implemented in this phase.

### 9.8 Phase 08B expected payments and bill reminders

Recurring schedules never execute transfers or post expected money. FastAPI advances a durable anchor-based UTC cursor on authenticated sync, through a 30-day lookahead and at most 120 dates per active schedule per call. No scheduler service was present; clients request sync on opening/refreshing the feature. Calendar anchors clip to shorter months but return to the original day in a longer month. The shared per-owner PostgreSQL lock serializes generation, schedule edits, and payment confirmation. A unique rule/date plus a stable occurrence ID protects retries and concurrent calls. Cancellation preserves history; pausing suppresses outstanding reminders and resume catches up from the cursor.

An occurrence can be confirmed by reporting an actual payment, or by explicitly attaching a compatible canonical posting. The normal manual ledger and confirmed import paths can associate the same expected occurrence; nothing is computed as an expense merely because it is due. Import matching uses immutable normalized facts: direction, currency, amount, UTC date, known masked account and normalized merchant. Only a unique corroborated same-day match is automatic on confirmation. Compatible partial evidence or nearby dates are review choices; an already-posted payment can accept new evidence through the existing duplicate decision. This deliberately does not claim matching when an alert lacks useful facts or matches more than one target. The shared Phase 08A ledger calculation is unchanged, including split shares, settlements, refunds and voids.

Explicit confirmation uses an occurrence-scoped retry key and an append-only result audit. An actual ledger posting and its link commit together, with domain failures rolled back to a savepoint and recorded as a failed attempt. The canonical payment remains the source of truth; voiding it returns the occurrence to its expected state. Recurring schedules store no Gmail credentials, raw SMS, or provider payloads.

Angular and Android display the same projected reminder and payment state. Per-owner defaults and optional schedule lead times control visibility; dismissing is keyed to one occurrence and never marks it paid. Android reuses the encrypted planning snapshot cache and emits generic local alerts during a successful foreground sync only when OS permission/channel settings allow them. Stable occurrence tags and a local delivery marker suppress repeated alerts; current notifications are cleared when no longer applicable or the session ends. No WorkManager job, push delivery, or guaranteed background timing is claimed.
