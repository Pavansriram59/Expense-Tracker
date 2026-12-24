# Codex use — Phase 09A

**Source:** Workspace session `3d8e550d-3a0e-4750-82d3-997212470a46`, Phase 09A request and tool results. Git history alone does not establish Codex attribution.

| Activity | Attributable outcome and fit |
| --- | --- |
| Planning and code inspection | Read repository instructions, ledger and split services, Android session/cache/worker wiring, and architecture/contracts. Reused version checks, the owner lock, Room AES-GCM, Retrofit, and Compose surfaces already in place. |
| Test-first debugging | Added and ran PostgreSQL replay/concurrency tests before the backend change. The observed 409 failures established why checking the live version first was incompatible with a retried edit. `python-fact-grounded-coding` guided verification with runtime evidence. |
| Implementation and review | Added audit-linked receipts and Android durable delivery, then checked both for response-loss replay, stale versions, owner scoping, and atomic persistence. Kept raw provider content and refresh tokens out of the queue. |
| Validation and recovery | Ran PostgreSQL, Python static checks, Android variants, lint and an in-memory SQLite migration comparison. Fixed a compile error in the first instrumentation-test cleanup approach and rebuilt. Device execution was kept separate from APK compilation. |
| Evidence | Used `codex-evidence-collector` to distinguish executed checks, simulations, and device-only checks. See [Test results](TEST_RESULTS.md) and [Artifacts](ARTIFACTS.md). |
