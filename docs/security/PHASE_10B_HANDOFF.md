# Phase 10A handoff to Phase 10B

The handoff below is preserved as the starting scope. Actual execution and outstanding checks are recorded in the [Phase 10B test report](../testing/TEST_REPORT.md).

## Completed in 10A

- FastAPI configuration, exception handling and Gmail OAuth callback hardening.
- Cross-source review after corrected amounts, recurring link edit guard, and reversal classification shared by Gmail and Android SMS.
- Focused dependency remediation and advisory triage, using existing runtime and build major versions.
- Added regressions for production origins, sanitized failure logging, revoked OAuth callback, corrected-source deduplication, incompatible recurring edits and debit-shaped reversal notices. Existing authentication, cross-user authorization, AES/Gmail lifecycle, split/settlement, budgets and ledger concurrency tests were reused.

## Required integration verification

| Scenario | What to verify |
| --- | --- |
| Hosted session and ingress | Exact production CORS, Secure cookie restore/login/logout in Angular, multiple tabs, expired/revoked native sessions, rate-limit behavior behind the actual proxy and no raw callback queries or credentials in ingress/telemetry logs. |
| Gmail device and browser return | Run consent, denied consent, expired/revoked callback, disconnect/retry and reconnection using approved test grants or mocks. Check Android verified App Link routing and Angular tab ownership. Check provider/key inventory before any AES/KMS cutover. |
| Mixed client review and offline recovery | With concurrent browser/device sessions, ingest paired and independent SMS/Gmail alerts; correct the amount before late delivery, review the suggestion and attach without a second debit. Confirm rejected and pending observations don't change balances or charts. Exercise Android network loss, process restart, account switching, retry and stale edits during sync. |
| Cash, splits and analytics | Make a split with a fractional-cent allocation across multiple people, partial and full receipts, a reversal and a merchant refund. Compare bank cash, personal spending, category budgets and both clients. Verify occurrence payment editing, void/reopen and safe retry. |
| Build and release hygiene | Recheck remaining build/development advisories before exposing or deploying any dev/test service. Verify intended APK variant, real device storage/OS permission behavior, and static Angular production hosting. |

## Unresolved and out of scope

Production ingress/log configuration, actual Gmail verification/release and key inventory, historical correction candidates, general imported adjustment posting, and database defense-in-depth remain open. See the [security findings](SECURITY_AUDIT.md), [financial findings](FINANCIAL_INTEGRITY_AUDIT.md) and [actual validation](../../evidence/phase-10/TEST_RESULTS.md). No general UI stabilization, comprehensive cross-platform E2E suite, live mailbox access or production changes were performed in Phase 10A.
