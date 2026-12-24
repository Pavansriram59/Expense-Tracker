# Phase 07 — Gmail/SMS Ingestion, Reconciliation and Client Integration

**07A:** [Implemented ingestion adapters](7a/SUMMARY.md) published on `develop`. Both adapters produce the existing normalized candidate format; the Gmail adapter pages history through mocked provider APIs in tests, and Android parses on-device and retains an encrypted, owner-specific retry queue.

**07B:** Implemented owner-scoped cross-source matching, shared candidate review and canonical posting. An exact, corroborated match joins source observations; a reviewable suggestion requires a user decision; a new source can join a confirmed expense without changing its balance. An amount alone is never a match. Refunds and reversals stay separate.

The existing Angular Gmail screen reads checkpoint history and starts or resumes date-range imports; pending review reads backend suggestions and existing ledger attribution. Android adds explicit SMS import/retry and uses the same server candidate API. Both clients pass the confirmed payment ID to the existing Phase 06 split editor. The existing provider authorization, ledger models, split allocator and client screens are reused.

**Problem addressed:** Different notifications often describe the same payment, while equal amounts can represent legitimate separate purchases. Source provenance and explicit ambiguity handling keep the ledger accurate without silently treating unrelated purchases as duplicates.

**Validation scope:** [Results and limitations](TEST_RESULTS.md) distinguish synthetic provider and real PostgreSQL integration, Android JVM and APK validation, browser startup limits, and checks not performed. Live Gmail, Google verification/security assessment, Play SMS eligibility, physical SMS and a browser-to-device session are not verified. Phase 08 was not started.

See [API](../../docs/API_CONTRACT.md#phase-07b-unified-review) and [architecture](../../docs/ARCHITECTURE.md#96-phase-07b-unified-ingestion-and-review).
