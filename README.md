# TrueSpend

> An offline-first, privacy-focused personal finance management system designed to track income, expenses, bank accounts, credit cards, and UPI transactions. Featuring automated on-device bank SMS transaction detection, non-distorting split expense management, budgets, savings goals, and cross-platform synchronization between Android, FastAPI backend, and Angular web.

---

## Why TrueSpend?

### The problem

Starting **January 1, 2027**, HDFC Bank is discontinuing SMS alerts for eligible UPI payments of **₹500 or less**, as [Mint reported][hdfc-alert-policy]. This is not a change at every Indian bank. When an email alert still arrives but no SMS does, an SMS-only tracker can miss the payment. And even when a tracker captures the payment, counting the whole bill as personal spending overstates what the payer actually spent when friends share the cost.

### TrueSpend's solution

- **Capture and review:** Import eligible bank alerts from a connected Gmail account or through on-device Android SMS detection, or enter a transaction manually. Imported expenses wait in **Pending Review** until confirmed. Matching Gmail and SMS alerts are reconciled so the same payment is not posted twice; uncertain matches are left for the user to resolve.
- **Track what you actually spent:** After confirming a shared payment, use the split workflow to specify your contribution. TrueSpend preserves the original debit, counts only your share in spending analytics, and tracks what friends owe separately. Repayments settle that balance rather than counting as income.

### Example: a ₹400 meal

You pay ₹400 for a meal split equally between you and three friends. TrueSpend can detect the bank's Gmail alert even if no SMS arrives. You review and confirm the payment, then record the split: **₹400 original debit**, **₹100 personal expense**, and **₹300 owed by friends**.

```mermaid
flowchart TD
    A["Gmail import or Android SMS detection"] --> B["Reconcile matching alerts"]
    B --> C["Pending Review"]
    C --> D["Confirm and record original payment"]
    D --> E{"Was the payment shared?"}
    E -->|No| F["Full payment counts as personal spending"]
    E -->|Yes| G["Confirm your share in the split workflow"]
    G --> H["Count your share as spending and track what friends owe"]
```

[hdfc-alert-policy]: https://news.google.com/articles/CBMi_gFBVV95cUxNb0xUN0JqZ2p3S0ljMUpZMmZ1ZHFkWVBPZGhVOEl4RlhNNWpSVEljZkQxdFN0Vlh2UzZuMzVWb2xkck1VQ1MyQm16RmY1LXhqbEd2NlZSdTZnWDZWOVNuWUtjcDhheHk2NV9NZTJGNmJlUUs0ZWEyMnpKc3haMHdweUIwU3dDdkI1VnhFU2lEejYxZEJqNi0xVEZKMUJ1dFBmSFhMNGpGRTM0TGtLdUotSFNxSlc4YUhQTld0VmVwblVSdEdBNXppck5JNlNIOE5JNG5rQ3A0X18zdld0XzBMSy1vUi1pdXFlRE1oVDd2QTdUYmgyVUdqS2VNODQ4Z9IBgwJBVV95cUxON3RMQnpxSElNQ1h1a2ZsM0lELU56MzFNU3FpY2xoVWRkYW1CV3hOYWhhQm9veHNhSHpsMlFzdXZOc3B6WnowUDFNM0haeDFYYTg1encxNWZsWVR6ODdaa3FkT3FGaGJNR1g2WUt6VVpld0VaTDhQTEhaMTcycE5PazN5eHZ5RnJMSWc4b3ZQNHhQdExoaG5JbWl5VVh5NmpVSWdyZlR6SVFDdXhXblhBa1dybk1tZ0FlYVc3WEhSRVI3a0hfWGhDLU9acERHR3dwMWljdVlMUktvZGNQNWU2WFFBXzRKV1pKbWxrSkoxZV9BbHFpd1o1MlVnZ0YxWU1SY2JF?oc=5

---

## ✨ Core Features & Highlights

- 📱 **Automated On-Device SMS Transaction Ingestion (Android):**
  - Instant detection of incoming bank, UPI, and credit card debit/credit SMS messages.
  - On-device regex and heuristic parsing engine (zero raw SMS data uploaded to the cloud).
  - Smart deduplication and "Pending Review" confirmation queue with actionable push notifications.
  - Policy-compliant modular ingestion architecture with fallback to notification listeners or synthetic test fixtures.
- 👥 **Fair Split Expenses & Friends Ledger:**
  - Real-world expense splitting (Equal, Exact, Percentage, Shares).
  - **Financial Integrity Guarantee:** Preserves the gross bank account debit while isolating net personal expense. Money owed by friends is tracked as receivables (`ACCOUNTS_RECEIVABLE`) and friend repayments are never misclassified as income.
  - Partial and full settlement tracking with complete audit trail.
- 💳 **Unified Multi-Account Management:**
  - Track liquid Bank Accounts, Credit Cards (with limits, billing cycles, and due dates), Cash, and UPI Wallets.
  - Account-to-account transfers (e.g., ATM withdrawals or credit card bill payments) that do not distort income or expenses.
- 📊 **Budgets & Analytics:**
  - Category-based monthly spending limits with proactive 80% and 100% threshold alerts.
  - Real-time Net Worth calculation (Liquid Assets minus Credit Card liabilities).
  - Cash flow velocity, burn rate, and category breakdowns rendered via Jetpack Compose and Apache ECharts.
- 🎯 **Savings Goals & Recurring Bills:**
  - Target amount, deadline, and contribution tracking for savings goals.
  - Recurring bill and subscription reminders with native Android alarms.
- 🔄 **Offline-First Delta Synchronization:**
  - 100% functional offline on Android using local encrypted Room database as the Single Source of Truth.
  - Seamless two-way delta sync (`/v1/sync/push` & `/v1/sync/pull`) using client-generated UUIDv7 keys and soft-delete tombstones.

---

## Planned Gmail Bank-Alert Import

Android and Angular web will support manual entry and consent-based Gmail import alongside policy-permitted, on-device Android SMS detection. Starting in January 2027, some Indian bank products may stop sending SMS alerts for small payments while continuing email alerts. Policies vary, and detection will support any amount.

All three sources will converge on a shared review and reconciliation flow and a single financial ledger. Imported expenses require confirmation. Splits preserve the original payment and record separate receivables. Gmail linking, background and historical imports, and disconnection are design targets gated by provider approval. This update changes the documentation only. [Requirements](docs/REQUIREMENTS.md) · [Architecture](docs/ARCHITECTURE.md)

## 🏗️ Technology Stack

| Layer | Platform | Technologies | Key Responsibilities |
|---|---|---|---|
| **Android Client** | Native Android (API 28+) | Kotlin, Jetpack Compose, MVVM + Clean Architecture, Room (SQLCipher), Hilt, Coroutines, StateFlow, WorkManager | On-device SMS parsing, offline-first transaction entry, local encrypted storage, delta sync worker |
| **Backend API** | Python 3.12+ | FastAPI, SQLAlchemy 2.0 (Async), Alembic, Pydantic v2, Pytest, Uvicorn | Stateless modular monolith, JWT token family rotation, delta sync engine, financial domain rules |
| **Database** | Relational | PostgreSQL 16 (Server), SQLite 3.35+ / Room (Client) | Multi-tenant financial ledger, `NUMERIC(14,2)` precision, time-ordered UUIDv7 indexing |
| **Web Client** | Modern Web | Angular 18+, TypeScript, Tailwind CSS, Angular Signals, RxJS, Apache ECharts | Desktop/tablet dashboard, financial reporting, data export, responsive management |
| **Infrastructure** | Containerization & CI | Docker, Docker Compose, GitHub Actions | Reproducible development environment, automated linting (`ruff`, `ktlint`), automated test suites |

---

## 📁 Repository Structure

```
Expense Tracker/                          ← Monorepo root
├── android/                              ← Native Android application (Kotlin + Jetpack Compose)
│   └── app/src/main/java/com/financetracker/
│       ├── core/                         # Shared infrastructure, starting with networking
│       ├── domain/                       # Use cases, repository interfaces, domain rules
│       ├── data/                         # Room and future repository implementations
│       └── presentation/                 # Compose screens, ViewModels, navigation, theme
├── backend/                              ← Python / FastAPI REST API
│   ├── app/
│   │   ├── api/v1/                       # Thin route handlers (auth, accounts, transactions, sync)
│   │   ├── core/                         # Config, security (Argon2id/JWT), exception handlers
│   │   ├── models/                       # SQLAlchemy 2.0 declarative ORM models
│   │   ├── schemas/                      # Pydantic v2 validation models
│   │   ├── services/                     # Business logic and domain calculations
│   │   ├── db/                           # Async database session & engine
│   │   └── main.py                       # Application entry point & middleware
│   ├── alembic/                          # Database schema migrations
│   ├── tests/                            # Unit & live PostgreSQL integration tests
│   └── Dockerfile
├── web/                                  ← Angular web application
│   └── src/app/
│       ├── core/                         # Auth guards, HTTP interceptors, singleton services
│       ├── shared/                       # Reusable UI components, pipes, directives
│       └── features/                     # Feature slices (dashboard, transactions, reports)
├── docs/                                 ← Master Technical Blueprint
│   ├── REQUIREMENTS.md                   ← Functional & non-functional requirements
│   ├── ARCHITECTURE.md                   ← System architecture, data flows, and diagrams
│   ├── DATABASE_SCHEMA.md                ← Database entities, constraints, indexes & ERD
│   └── API_CONTRACT.md                   ← REST API endpoint contracts & payloads
├── AGENTS.md                             ← Guidelines & rules for AI coding assistants
├── DEVELOPMENT_LOG.md                    ← Phased milestones, changelog, and decisions
├── docker-compose.yml                    ← Local multi-container orchestration
└── README.md                             ← You are here
```

---

## 🗺️ Phased Development Roadmap

- [x] **Milestone 0: Architecture & Backend Scaffolding** (System specs, modular monolith scaffold, settings, logging, health probes, Docker, Alembic, 23 Pytest tests).
- [ ] **Milestone 1: Backend Domain Models, Auth & Accounts** (PostgreSQL tables, JWT rotation, Account & Category CRUD, Alembic migrations).
- [ ] **Milestone 2: Android Core, Room & Offline SSOT** (Encrypted Room DB, Hilt DI, Accounts UI, offline storage).
- [ ] **Milestone 3: Transactions & Non-Distorting Split Engine** (Transaction CRUD, Friends directory, Split bill logic, Settlements).
- [ ] **Milestone 4: Android On-Device SMS Detection Pipeline** (SMS receiver, bank regex engine, synthetic test suite, Pending Review UI).
- [ ] **Milestone 5: Budgets, Savings Goals & Financial Analytics** (Category budgets with threshold alerts, goals, dashboard metrics).
- [ ] **Milestone 6: Offline-First Bidirectional Delta Sync** (FastAPI `/sync/push` & `/sync/pull`, Android WorkManager, tombstone deletion).
- [ ] **Milestone 7: Responsive Angular Web Application** (Standalone components, Tailwind CSS, ECharts visualizations).

---

## 🚀 Quick Start (Development Setup)

### Prerequisites
- **Git**
- **Docker Desktop** running with Linux containers, or **Docker Engine with Docker Compose v2** (for PostgreSQL). Check with `docker compose version` and `docker info`.
- **Python 3.12** (the recommended backend version). On Linux, install your distribution's Python 3.12 virtual environment support if `venv` is unavailable.
- **Android only:** Android Studio Narwhal 2025.1.1 or newer with AGP 8.11 support, JDK 17, Android SDK Platform 36, Build-Tools 35.0.0, and Platform-Tools.
- **Web only:** Node.js **22.12+ on the 22.x line**, or **24.x**, with npm. Check with `node --version`.

### 1. Database & Backend Setup
Run these steps from the repository root. If you already have `backend/.env`, keep it and check its settings rather than copying over it.

| Shell | Copy the example | Generate a random value (run twice) |
| --- | --- | --- |
| Windows PowerShell | `Copy-Item backend/.env.example backend/.env` | `py -3.12 -c "import secrets; print(secrets.token_hex(32))"` |
| macOS/Linux | `cp backend/.env.example backend/.env` | `python3.12 -c "import secrets; print(secrets.token_hex(32))"` |

Paste one generated value into `SECRET_KEY` and the other into `POSTGRES_PASSWORD` in `backend/.env`. Keep the file local. Leave `DATABASE_URL` and `MIGRATION_DATABASE_URL` empty to use the local PostgreSQL settings, and leave the Gmail flags disabled for basic setup. If host port 5432 is already in use, set `POSTGRES_PORT=5433` in that file **before** starting Compose.

If `py` or `python3.12` is unavailable, use `python` or `python3` only after checking that its `--version` reports Python 3.12.

```sh
docker compose --env-file backend/.env up -d --wait db
docker compose --env-file backend/.env ps db
```

Once PostgreSQL is healthy, run the commands for your shell. Run Alembic from `backend/` so it finds both its configuration and the local environment file. These commands use the virtual environment directly; no shell activation is needed.

**Windows PowerShell**

```powershell
cd backend
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.lock
.\.venv\Scripts\python.exe -m alembic upgrade head
.\.venv\Scripts\python.exe -m uvicorn app.main:app --reload --host 127.0.0.1 --port 8000
```

**macOS/Linux**

```sh
cd backend
python3.12 -m venv .venv
.venv/bin/python -m pip install -r requirements.lock
.venv/bin/python -m alembic upgrade head
.venv/bin/python -m uvicorn app.main:app --reload --host 127.0.0.1 --port 8000
```

If a command fails, fix it before continuing. Check [API health](http://127.0.0.1:8000/health) and open [Swagger UI](http://127.0.0.1:8000/docs). Keep the server running in this terminal while using either client.

- **Connection refused:** From the repository root, check `docker compose --env-file backend/.env ps db` and confirm the configured host port matches the published port.
- **Password authentication failed after changing the environment file:** PostgreSQL initializes credentials only when the data volume is new. Use the credentials that initialized your local volume or update the PostgreSQL role password; do not delete the volume to troubleshoot if it contains data you need.
- **Port 8000 already in use:** Stop the conflicting process before starting FastAPI. The web proxy and default Android debug URL both expect port 8000.

### Web quick start

In a second terminal, from the repository root, run `cd web`, `npm ci`, then `npm start`. Open [http://localhost:4200](http://localhost:4200) and register a local account. Use `localhost` for the browser URL so it matches the configured development origin. The Angular proxy reaches FastAPI at `127.0.0.1:8000`. To preview without PostgreSQL or FastAPI, run `npm start -- --configuration demo` instead and choose **Explore demo**. See [Web application](#web-application) for validation commands.

### Production deployment

The [deployment runbook](docs/DEPLOYMENT.md) covers the Render Docker backend, managed PostgreSQL, explicit Alembic migrations, and Android's HTTPS build configuration. Keep Gmail disabled until its release and encryption prerequisites are satisfied. The local Docker Compose workflow above is unchanged.

For the TrueSpend web release, use the [Cloudflare Workers deployment guide](docs/CLOUDFLARE_WORKERS_DEPLOYMENT.md). Workers Static Assets serves the Angular SPA, and an API-only Worker proxy keeps browser sessions first-party while forwarding requests to Render. Supabase is the backend's production database default; Neon remains available explicitly.

#### Gmail credential encryption

The backend defaults to AES-256-GCM through a reusable encryption provider. When Gmail OAuth is enabled, provision and retain the AES keyring or explicitly select Google Cloud KMS with `ENCRYPTION_PROVIDER=google_cloud_kms`, a CryptoKey and Application Default Credentials. Existing Cloud KMS installations must retain that explicit selection until any provider transition is complete. See [AES-GCM setup and rotation](docs/AES_GCM.md) and [Cloud KMS setup and migration](docs/GCP_KMS.md) before deploying against a database with existing connected accounts.

### 2. Android Setup

1. Open [`android/`](android/) as the project in Android Studio. Set Gradle JDK to JDK 17 and sync. For CLI use, set `JAVA_HOME` and `ANDROID_HOME`; Android Studio can also supply the SDK path through its untracked `local.properties`.
2. Start the local backend, select the `debug` variant, and run the `app` configuration on an emulator or device with Android 9.0 (API 28) or newer. The emulator uses the debug URL below; a USB device needs the ADB forwarding setup below. Register or sign in against your local backend.
3. From `android/`, run the following checks. Use `./gradlew` instead of `./gradlew.bat` on macOS or Linux.

```powershell
./gradlew.bat :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug
```

| Variant | Setting | Default |
| --- | --- | --- |
| Debug | `FINANCE_DEBUG_API_BASE_URL` | `https://truespend-zez7.onrender.com/api/v1/` (override with `http://10.0.2.2:8000/api/v1/` for local emulator) |
| Release | `FINANCE_RELEASE_API_BASE_URL` | `https://truespend-zez7.onrender.com/api/v1/` (production TrueSpend API) |

Set the URL as an environment variable or a Gradle property (for example, in the Gradle user home's `gradle.properties`; Gradle properties take precedence). For a USB-connected device, run `adb reverse tcp:8000 tcp:8000` and use `http://127.0.0.1:8000/api/v1/` in debug. Use HTTPS for a remote endpoint and always for release. URLs must end in `/` and must not contain credentials, queries, or fragments. These values are embedded in the APK; never put secrets in them. Release builds are unsigned by default and use the deployed TrueSpend API unless explicitly overridden.

#### Build and install the debug APK

The current version is `0.1.0` (version code `1`). The debug package is `com.financetracker.debug`, separate from the release package `com.financetracker`. It uses a development signature, not a production key.

From `android/`, with Android SDK Platform-Tools on your PATH, run:

```powershell
./gradlew.bat assembleDebug
Get-FileHash -Algorithm SHA256 app/build/outputs/apk/debug/app-debug.apk
adb devices -l
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n com.financetracker.debug/com.financetracker.presentation.MainActivity
```

Use `./gradlew assembleDebug` and `shasum -a 256 app/build/outputs/apk/debug/app-debug.apk` on macOS/Linux. Start an emulator or enable USB debugging on your own device and accept its authorization prompt. If multiple devices are listed, add `-s SERIAL` to the ADB commands. For manual installation, transfer the APK to an Android device, compare its checksum to the published checksum if downloading it, and allow installation from the app opening the file only if Android prompts you. If an existing debug install uses a different key, Android rejects the update; uninstall the old debug app only if you accept losing its local data.

#### Future signed releases

Keep the release private key in a restricted secret store and back it up securely: Android updates need the same signing identity. Increase `versionCode` for each distributed update and set the production HTTPS base URL, which is public configuration, not a credential. Build `:app:assembleRelease` and sign the unsigned APK outside the source tree with the SDK's `apksigner`. If aligning it manually, run `zipalign` **before** signing. For local signing, let `apksigner sign --ks <keystore> --out <signed-apk> <aligned-unsigned-apk>` prompt for passwords; in CI use protected secrets and a temporary keystore, never password literals in command arguments or repository files. Verify the signed artifact with `apksigner verify --verbose --print-certs <signed-apk>`, test an install and update, and hash the final signed APK. Publish only the APK and matching checksum as GitHub Release assets after publication is approved; do not commit binaries, keystores or passwords. No Google Play publishing is part of this workflow.

---

## 📚 Technical Documentation Index

| Document | Purpose |
|---|---|
| [**REQUIREMENTS.md**](docs/REQUIREMENTS.md) | Exhaustive functional requirements, user personas, non-functional constraints, and scope boundaries. |
| [**ARCHITECTURE.md**](docs/ARCHITECTURE.md) | System topology, Android Clean Architecture, SMS pipeline, offline sync sequence diagrams, and security model. |
| [**DATABASE_SCHEMA.md**](docs/DATABASE_SCHEMA.md) | Complete PostgreSQL table definitions, `NUMERIC(14,2)` precision, indexes, ERD, and Room mapping. |
| [**API_CONTRACT.md**](docs/API_CONTRACT.md) | RESTful API specifications, JSON request/response structures, JWT family rotation, and sync payloads. |
| [**DEPLOYMENT.md**](docs/DEPLOYMENT.md) | Render and Neon configuration, migration procedure, client setup, and rollback. |
| [**AGENTS.md**](AGENTS.md) | Strict coding standards and architectural guardrails for AI coding assistants. |
| [**DEVELOPMENT_LOG.md**](DEVELOPMENT_LOG.md) | Architectural decision logs, milestone roadmaps, acceptance criteria, and testing strategies. |

---

## 🔒 Security & Privacy Commitments

- **Zero Raw SMS Upload:** Bank SMS messages are processed locally on the Android device; raw SMS text is never transmitted over the network or saved in server databases.
- **Encrypted Local Storage:** Room SQLite database encrypted using 256-bit SQLCipher with keys protected by the Android Keystore.
- **Strict Monetary Precision:** Fixed-point representations (`NUMERIC(14, 2)` / `BigDecimal` / `Decimal`) are strictly enforced; floating-point money math is prohibited.
- **Token Family Rotation:** Refresh tokens rotate on every exchange; token reuse triggers immediate family revocation.

---

## 📄 License
MIT License. See `LICENSE` for details.

## Web application

Run from `web/` with Node 22.12+ (22.x) or Node 24 and npm:

```sh
npm ci
npm start
```

Start FastAPI on localhost port 8000 with its PostgreSQL database migrated to Alembic head, then open http://localhost:4200. The Angular development proxy forwards the API on the same origin. Production requires a same-origin HTTPS reverse proxy that preserves Host and bypasses caching for authenticated responses.

For the offline preview, start Angular with `npm start -- --configuration demo` and choose **Explore demo**. In demo mode, sign-in and registration are simulated. Password reset, Gmail connections, budgets and split expenses are not connected to the live API. The synthetic INR ledger and profile changes reset on page refresh. Only the browser theme preference persists. The default statement is December 2026; select another statement month in the overview to inspect historical or newly added periods.

| Choice | Why |
| --- | --- |
| Angular 20.3 standalone, Router, Signals and RxJS 7.8 | Within the repository's Angular 18+ baseline; lazy feature routes and local state without a global state library. RxJS handles router events and dialog completion. |
| TypeScript 5.9, Angular template checks, ESLint 9 | Strict types, templates and static analysis. |
| Angular Material/CDK 20.2, Tailwind CSS 4.1 + PostCSS | One set of UI controls, dialogs and menus; Tailwind utilities and shared Sass for layouts and the theme. |
| Apache ECharts 6 | Modular bar and donut charts with a textual alternative. |
| Jasmine/Karma and Playwright | Ledger invariants and browser-level interaction tests. |

Validation from `web/`: `npm run build`, `npm run typecheck`, `npm run lint`, `npm test`, and `npm run test:e2e`. Install Playwright Chromium with `npx playwright install chromium`, or set `CHROME_BIN` to an installed Chrome executable for both test suites. Browser checks run against a local development server and can save synthetic screenshots (set EVIDENCE_SCREENSHOTS=1) to the Phase 5 evidence directory.

For live browser tests, start the disposable PostgreSQL-backed fixture with `python -m tests.web_preview_server` from `backend/` using the configured backend environment in development mode. Then run `npm run test:e2e:live` from `web/`. Use a local test database; the fixture creates a temporary schema and removes it at shutdown.

See [Phase 5A demo evidence](evidence/phase-05/SUMMARY.md), [Phase 5B API evidence](evidence/phase-05/5b/SUMMARY.md), and the [browser API contract](docs/API_CONTRACT.md#11-phase-5b-angular-integration).

### Gmail and transaction review — Phase 5C

Open **Settings → Manage Gmail** for shared connection state or **Transactions → Review imports** for the incoming queue. Live authorization requires the existing server Gmail configuration and Google release gates; set the configured Angular return URL to the same HTTPS application origin plus `/settings/gmail`. Real Google access was not verified. Live sync history, mailbox addresses and import counts are unavailable through the current API.

Choose **Synthetic demo** (or start Angular with `npm start -- --configuration demo`) to connect a fictional mailbox and run **Import now**. Review the ₹250 email, compare the ₹1,200 Gmail/SMS pair, or reject the incorrectly detected alert. Run import again for an empty result, or use **Simulate import failure**. The sandbox makes no Google or Gmail API calls and does not change the live ledger.

See the [Phase 5C evidence](evidence/phase-05/5c/SUMMARY.md) and [Gmail UI contract](docs/API_CONTRACT.md#12-phase-5c-gmail-ui-and-pending-review).
