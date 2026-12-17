# Phase 09B — Gmail Synchronization and Cross-Platform Consistency

Phase 09B extends the existing Gmail authorization and ingestion flow: backend-owned incremental cursor, bounded bootstrap/recovery, durable progress, retry and shared status. Existing Android and Angular screens use the same API. Neither client reads Gmail directly or gains access to provider credentials.

An import stages observations, not ledger entries. The same canonical review, provenance, split and settlement rules serve both clients. Android refreshes Room snapshots without overwriting queued drafts from [Phase 09A](../SUMMARY.md). The server's version checks still govern any queued edit.

The purpose is to recover a financial alert import after a lost response, revoked grant or expired Gmail history without duplicate payments or hidden coverage gaps. No live Gmail authorization, Google restricted-scope approval, deployment or Phase 10 work is claimed.

See [test results](TEST_RESULTS.md), [artifacts](ARTIFACTS.md), [architecture](../../../docs/ARCHITECTURE.md#97-phase-09b-gmail-synchronization-and-cross-platform-review), and [configuration](../../../backend/.env.example). A verified App Link and an authorized device test are still needed for device-level acceptance.
