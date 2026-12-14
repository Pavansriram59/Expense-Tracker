# Codex usage — Phase 4B

Source: Codex turn `01a27269-2d6a-7f52-8935-4c7e46bb48e8`.

- Inspected Phase 4A and the existing ingestion pipeline; wrote the implemented contract before adding routes, and added backend ledger tests before implementing mutations.
- Reused existing auth, PostgreSQL transaction scope, normalized ingestion, Room, Hilt, and Android Keystore code. Preserved the previously imported observations with an additive migration.
- Implemented exact ledger deltas, request replay checks, explicit review, and append-only audit, then wired Android screens and cached pages to the same server.
- Tested fake Android flows, real concurrent PostgreSQL writes and a migration preserving a legacy candidate. See [test results](TEST_RESULTS.md) for observed outcomes and gaps.
- Used the evidence collector and Git review workflow for closeout. Neither staged nor published the changes.
