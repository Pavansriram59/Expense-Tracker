# AGENTS.md — AI Coding Guidelines for Personal Finance Tracker

> This file instructs AI coding assistants (GitHub Copilot, Gemini, Claude, etc.) on the conventions, principles, and guardrails to follow when contributing to this repository.

---

## 1. Project Identity

| Field       | Value                              |
|-------------|------------------------------------|
| Project     | Personal Finance Tracker           |
| Monorepo    | `android/`, `backend/`, `web/`     |
| Docs        | `docs/`                            |
| Primary API | REST / JSON over HTTPS             |

---

## 2. Architectural Principles

1. **Separation of Concerns** — Keep data access, business logic, and presentation in distinct layers. Never let UI or transport concerns bleed into domain logic.
2. **Offline-First on Android** — The Android app treats the local Room database as the source of truth. Remote sync is a background concern.
3. **Stateless Backend** — The FastAPI service must be horizontally scalable. Store no user session state in memory; use the database for refresh tokens.
4. **Contract-First API** — Every new endpoint must be documented in `docs/API_CONTRACT.md` *before* implementation begins.
5. **Schema Migration Safety** — Never drop columns in a single migration. Deprecate first, remove in a later PR.
6. **Feature Flags over Long-Lived Branches** — Prefer feature flags and trunk-based development over multi-week feature branches.

---

## 3. Code Conventions

### 3.1 General
- Prefer **readability** over cleverness.
- Keep functions/methods **single-responsibility** and ≤ 40 lines where possible.
- Write **self-documenting names**; avoid abbreviations unless universally understood (`id`, `url`, `db`).
- All public APIs (functions, classes, endpoints) must have **docstrings / KDoc**.

### 3.2 Backend (Python / FastAPI)
- Follow **PEP 8**; enforced by `ruff`.
- Type hints are **mandatory** for all function signatures.
- Use **Pydantic v2** schemas for all request and response models.
- Business logic lives in `app/services/`; routers in `app/api/` are thin.
- Raise `HTTPException` only in routers, never in services; services raise domain-specific exceptions.
- Use **async/await** throughout; never block the event loop.
- Never log PII (email, passwords, tokens).

### 3.3 Android (Kotlin)
- Follow the **official Kotlin coding conventions**.
- Use **Jetpack Compose** for all new UI; no more XML layouts.
- Apply **MVVM + Clean Architecture**: `data` → `domain` → `presentation`.
- Inject dependencies via **Hilt**; never instantiate repositories or services directly in ViewModels.
- Coroutines with `viewModelScope` for ViewModel work; `withContext(Dispatchers.IO)` for I/O.
- Sealed classes/interfaces for UI state and domain results.

### 3.4 Web (Angular / TypeScript)
- Use **strict TypeScript** (`"strict": true` in tsconfig).
- Prefer **standalone components** (Angular 17+).
- Use the **Angular HTTP Client** with interceptors for auth headers.
- Manage global state via **NgRx** (or signals-based state for simpler slices).
- CSS via **TailwindCSS** utility classes; avoid inline styles.

### 3.5 Web UI design and modernization

- Read `web/DESIGN.md` before any web UI work. If the maintainer supplies an authoritative design reference in another location, read that reference instead; do not create or rename a design file to fill the gap. Never modify the design specification without explicit approval.
- Spartan UI is the primary Angular component library. Reuse the shared, token-styled Helm components and Spartan Brain primitives. Use accessible native Angular/HTML or CDK controls when Spartan has no suitable primitive. Do not reintroduce Angular Material or force peer dependencies.
- Standardize application icons on individually imported Font Awesome Free icons via the official Angular integration. Give icon-only controls an accessible name and hide decorative icons from assistive technology. Do not replace semantic money signs, currency symbols, or text labels with icons.
- Follow the approved Bklit-inspired visualization patterns using Angular and the existing ECharts renderer. Preserve exact textual equivalents, currency and status distinctions, and keyboard and reduced-motion support. Do not introduce React, React Native, shadcn/ui, or a second frontend framework.
- Keep Angular UI components in separate `.ts`, `.html`, and `.css` files; do not use inline templates or styles. Reuse shared UI components and the existing routes, services, and state where practical. Preserve functionality, backend integrations, financial calculations, and API contracts unless the maintainer explicitly requests a behavior change.

---

## 4. Security Practices

| Rule | Detail |
|------|--------|
| **No secrets in source** | Use environment variables or a secrets manager. Never commit `.env` files or keys. |
| **Input validation** | Validate at the API boundary (Pydantic). Sanitize before DB writes. |
| **Parameterized queries** | Always use SQLAlchemy ORM or parameterized raw SQL. Never f-string SQL. |
| **Least privilege** | DB user for the app must only have SELECT/INSERT/UPDATE/DELETE — not DDL. |
| **Dependency hygiene** | Pin dependencies with lock files. Run `pip-audit` / `npm audit` in CI. |
| **CORS** | Restrict `allow_origins` to known domains; never `*` in production. |
| **Auth token lifetime** | Access tokens: 15 min. Refresh tokens: 7 days, single-use, stored hashed. |
| **Error messages** | Never expose stack traces or internal details to clients in production. |

---

## 5. Testing Standards

- **Backend:** `pytest` + `httpx` async test client. Target ≥ 80% coverage on `app/services/` and `app/api/`.
- **Android:** JUnit 4/5 for unit tests; Espresso / Compose UI testing for UI flows.
- **Web:** Jasmine/Karma for unit tests; Playwright or Cypress for E2E.
- Every PR must pass existing tests. New features require new tests.
- Do not mock the database in integration tests — use a real PostgreSQL test instance (via Docker).

---

## 6. Git & PR Conventions

- Branch naming: `feat/`, `fix/`, `chore/`, `docs/` prefixes.
- Commit messages follow **Conventional Commits**: `feat(backend): add budget endpoint`.
- Each PR targets `main` and must pass CI before merge.
- Keep PRs small and focused — one concern per PR.
- Update `DEVELOPMENT_LOG.md` with a brief entry for every significant change.

---

## 7. AI Assistant Guardrails

When an AI tool generates code for this project, it **must**:

- ✅ Follow all conventions in this file.
- ✅ Read `docs/API_CONTRACT.md` before generating backend routes or client calls.
- ✅ Read `docs/DATABASE_SCHEMA.md` before generating models or migrations.
- ✅ Generate tests alongside implementation code.
- ✅ Flag potential security issues explicitly in comments or PR description.
- ❌ **Never** generate code that stores plain-text passwords.
- ❌ **Never** commit secrets, tokens, or credentials.
- ❌ **Never** bypass the domain/service layer to query the DB directly from a router.
- ❌ **Never** introduce a new dependency without documenting the rationale.
- ❌ **Never** silently swallow exceptions with bare `except: pass`.

---

## 8. Documentation Requirements

Every change that affects behavior must update at least one of:

- `docs/REQUIREMENTS.md` — if a requirement changes.
- `docs/ARCHITECTURE.md` — if a component or data flow changes.
- `docs/DATABASE_SCHEMA.md` — if a table or column changes.
- `docs/API_CONTRACT.md` — if an endpoint is added, changed, or removed.
- `DEVELOPMENT_LOG.md` — always, for significant changes.

---

## 9. Competition Development Policy

- Use Codex throughout planning, implementation, testing, debugging, review, and deployment. Follow the architecture, coding, and security rules above throughout.
- Choose the model and reasoning effort deliberately for each task's complexity and risk. Record the actual model, reasoning effort, sources, and selection rationale in `evidence/phase-XX/MODEL_DECISIONS.md` using the [model-decision template](evidence/MODEL_DECISIONS_TEMPLATE.md). Use session information or explicit user-supplied settings and mark unsupported values **Not verified**.
- Use test-driven development for critical business logic. Write a failing test first, implement the behavior, then rerun the test and refactor. Run relevant tests before closing each phase and record outcomes and blockers.
- After each completed phase, use `codex-evidence-collector` to document the work and update the [evidence index](evidence/README.md). Review the evidence and changes, then use `git-commit-push` to preserve meaningful, focused commits under the Git conventions above. Obtain explicit approval for local commits and remote pushes.
- Stop after reporting phase closeout. Start the next phase only when the user explicitly requests it.

## 10. Transaction Ingestion and Provider Access

- Use the shared normalization, review, and reconciliation rules for manual, Android SMS, and email sources. Keep raw SMS on-device and subject SMS access to Android and Google Play policies. Bank alert amount thresholds are business context only.
- Treat Gmail as a separate, optional authorization grant. Use supported Google OAuth flows, minimum required scopes, and server-side provider token handling. Never collect Google passwords or scrape mailboxes. Exclude real mailbox content from logs and test fixtures. Keep provider tokens out of all clients.
- Keep one canonical ledger. Preserve original payments, auto-link high-confidence cross-source duplicates as provenance regardless of arrival order, and auto-post structurally valid independent imported payments (matching a single active owned account with matching currency, including low-confidence parses flagged with `LOW_CONFIDENCE` / `needs_check = true`). Keep potential duplicates, refunds/reversals, and incomplete or unmapped/ambiguous observations as `PENDING_REVIEW` inside the **Needs review** filter. Track split receivables separately, store candidate provenance, and resolve ambiguous matches explicitly.
- Use synthetic fixtures and mock provider responses for development and demonstrations until applicable verification, assessment, and release gates are cleared. Record plans and verified evidence using the existing competition workflow. Start development only on explicit request.

---

## 11. Development Continuation Rules

1. Before each phase, inspect the current implementation, relevant documentation, and [DEVELOPMENT_LOG.md](DEVELOPMENT_LOG.md).
2. Reuse existing components, services, repositories, APIs, and database models wherever possible.
3. Do not recreate functionality completed in previous phases.
4. Before implementing, identify what already works, what is missing, and what must change.
5. Keep FastAPI authoritative for financial business logic.
6. Follow the existing Angular architecture and naming conventions.
7. Every Angular UI component must have separate `.ts`, `.html`, and `.css` files. Do not use inline templates or inline styles.
8. Preserve existing Angular layouts, themes, routing, and reusable components.
9. Maintain compatibility across Android, Angular, and the shared backend.
10. Implement only the current phase's scope.
11. Write or update relevant tests and run available validation checks.
12. Update [DEVELOPMENT_LOG.md](DEVELOPMENT_LOG.md) and affected documentation.
13. Invoke `$codex-evidence-collector` for the completed phase.
14. Invoke `$git-commit-push` only after evidence collection. Obtain explicit approval before committing and explicit approval before pushing.
15. Never fabricate model usage, test results, screenshots, or Git operations. Mark unverifiable evidence as **Not verified**.
16. Do not start the next phase automatically. Wait for an explicit request.
