# Validation — Phase 10A

All code checks used the dirty Phase 10A worktree based on `e77e5291d87b16a5516bed3960381b318c10e46c` on `develop`. Test data and OAuth responses were synthetic. The code did not run against the user's existing finance database. Sources are the command results recorded in the Phase 10A Codex session; no external CI run is attributed.

## Backend (working directory: `backend/`)

| Run | Command / setup | Observed result |
| --- | --- | --- |
| Before fixes: HTTP and ledger regressions | `python -m pytest -q --tb=short tests/test_config.py tests/test_exceptions.py tests/test_email_connections.py tests/test_unified_reconciliation.py tests/test_recurring.py tests/test_gmail_parsing.py -k 'production_cors or unexpected_exception or after_logout or amount_correction or incompatible_financial_edit or debit'` | **9 failed**, 56 deselected, exit 1. Failures established unsafe origin configuration, raw exception logging, callback after logout, and both ledger defects. |
| Before fixes: parser | `python -m pytest -q --tb=short tests/test_gmail_parsing.py` | **1 failed, 19 passed**, exit 1. The new reversal fixture was classified as an ordinary debit. |
| First post-fix affected-suite attempt | Same selection as the final run, before migrating the disposable public schema and isolating inherited provider flags. | **227 passed, 2 failed, 1 skipped**, exit 1. Registration race test needed a migrated public schema; the default-disabled Gmail test inherited an enabled import flag. No assertions were changed. |
| Migration and targeted rerun | `python -m alembic upgrade head` and `python -m alembic current` on disposable PostgreSQL 18.6; rerun with `TEST_POSTGRES=1`, synthetic test settings, disabled actual Gmail/background integration, and fixture-local provider mocks. | Migration reached **0016_gmail_history (head)**, exit 0. Affected suites: **229 passed, 1 skipped**, exit 0, 168.05s. The skip was the explicit live Cloud KMS opt-in. |
| Repository Ruff selector | `python -m ruff check --select E9,F63,F7,F82 app tests` | **Passed**, exit 0. |
| Dependency checks | `python -m pip_audit --strict --disable-pip --no-deps --timeout 12 -r requirements.lock`; repeated with `-r requirements-dev.lock -r requirements-aws-migration.lock`. | **No known vulnerabilities found** in either scan, exit 0. |

Final pytest selection from the configured virtual environment:

```text
python -m pytest -q --tb=short -rs
  tests/test_config.py tests/test_exceptions.py tests/test_session_security.py
  tests/test_core_auth.py tests/test_auth.py tests/test_web_integration.py
  tests/test_aes_gcm.py tests/test_encryption.py tests/test_email_connections.py
  tests/test_gmail_parsing.py tests/test_gmail_import.py tests/test_ingestion.py
  tests/test_reconciliation_rules.py tests/test_unified_reconciliation.py
  tests/test_recurring.py tests/test_transactions.py tests/test_transaction_sync.py
  tests/test_split_allocation.py tests/test_split_ledger.py tests/test_finance_planning.py
  tests/test_accounts.py tests/test_users.py
```

## Android (working directory: `android/`)

- Cached Gradle 8.13, JDK 17 and Android SDK: `gradle --offline :app:testDebugUnitTest --tests com.financetracker.domain.ingestion.SmsAlertParserTest`. **1 JVM test passed**, traversing **19 shared synthetic cases**; Gradle exit 0. The source test resource was reused without weakening other cases.
- OSV `POST /v1/querybatch`: **354** locked Maven coordinates scanned, **17** affected coordinate versions, **0** in the declared debug/release application runtime configurations. Service response fully matched the submitted coordinate count. See the [dependency findings](../../docs/security/SECURITY_AUDIT.md#dependencies).

| Affected coordinates | OSV advisory IDs (union across locked versions) |
| --- | --- |
| Guava JRE 32.0.1, 33.2.1, 33.3.1 | GHSA-xxph-c9ww-hj94 |
| Protobuf Java and Kotlin 3.24.4 | GHSA-735f-pc8j-v9w8 |
| Netty HTTP/2, 4.1.93.Final and 4.1.110.Final | GHSA-563q-j3cm-6jxm, GHSA-5x3r-wrvg-rp6q, GHSA-93wv-jw9v-4972, GHSA-c2gf-v879-257j, GHSA-c69g-56f8-xwqj, GHSA-f6hv-jmp6-3vwv, GHSA-prj3-ccx8-p6x4, GHSA-w9fj-cfpg-grvv, GHSA-xpw8-rcwv-8f8p |
| Netty HTTP, same versions | GHSA-38f8-5428-x5cv, GHSA-4mp9-239f-g9hg, GHSA-57rv-r2g8-2cj3, GHSA-5jpm-x58v-624v, GHSA-6cqp-g7gg-8hr5, GHSA-6jqx-86gh-f27w, GHSA-84h7-rjj3-6jx4, GHSA-8c42-7qj2-3j46, GHSA-f6hv-jmp6-3vwv, GHSA-fghv-69vj-qj49, GHSA-gcjf-9mgh-3p7g, GHSA-hvcg-qmg6-jm4c, GHSA-jppx-w49h-x2qq, GHSA-m4cv-j2px-7723, GHSA-mvh2-crg5-v77c, GHSA-pwqr-wmgm-9rr8, GHSA-q4f6-jm68-57ww, GHSA-v8h7-rr48-vmmv, GHSA-xxqh-mfjm-7mv9 |
| Netty codec and common, same versions | GHSA-3p8m-j85q-pgmj, GHSA-558v-64gr-wgg4, GHSA-mj4r-2hfc-f8p6, GHSA-389x-839f-4rhx, GHSA-xq3w-v528-46rv |
| Netty handler and proxy handler, same versions | GHSA-3qp7-7mw8-wx86, GHSA-4g8c-wm8x-jfhw, GHSA-6mjq-h674-j845, GHSA-c4c3-7fpv-j4q5, GHSA-c653-97m9-rcg9, GHSA-fccg-mwvh-qqg4, GHSA-x4gw-5cx5-pgmh, GHSA-45q3-82m4-75jr |

## Angular (working directory: `web/`)

- Before changes: Node 24.19.0, `npm audit --json` reported 57 affected package entries (3 Critical, 17 High, 36 Moderate, 1 Low); `npm audit --omit=dev --json` reported 9 (8 High, 1 Moderate).
- npm returned `ERESOLVE` when the existing lockfile still held exact Angular 20.3.0 peer versions. A temporary resolution removed only stale entries in the changed dependency families, retained unrelated lock entries where possible, and succeeded using standard peer rules. No force or legacy-peer-resolution options were used.
- First remediated lock: `npm ci --ignore-scripts --no-audit --no-fund`, `npm run typecheck`, and `npm run build -- --configuration production` passed. The production audit had zero findings. The full audit still identified Vite 7.3.7 through Angular Build and a vulnerable direct PostCSS pin, prompting a second focused update.
- Final lock resolved with the Vite 7.3.8 scoped override and PostCSS 8.5.35. `npm ci --ignore-scripts --no-audit --no-fund`, `npm run typecheck`, `npm run build -- --configuration production` and `npm test` all exited 0; **27 Chrome Headless tests passed**. Final production-only audit returned **0** affected entries. Final full audit returned **26** (0 Critical, 1 High, 25 Moderate); findings were confined to development dependencies.
- `node node_modules/@angular/cli/bin/ng.js serve --host 127.0.0.1 --port 41739`: the patched dev server returned HTTP 200 on loopback and was stopped after the smoke check. The separate disposable PostgreSQL server was also stopped after testing.

## Not run

Live Google access, live KMS, production ingress logging and topology, customer data inventory, physical-device instrumentation, comprehensive multi-client E2E, and deployment. No new migration or remote CI run was requested or performed. Git whitespace checks were run separately; only platform line-ending notices were observed.

Selected credential signatures were absent from the proposed changes and 41 generated browser bundle files. This was a pattern check, not a full secret-history or deployment audit.
