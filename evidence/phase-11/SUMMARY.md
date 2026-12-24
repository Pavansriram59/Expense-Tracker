# Phase 11 — Render and Neon deployment preparation

**Status:** Repository preparation complete; Docker image verification and hosted rollout remain open. No Render or Neon resources were created, and no production migrations ran.

The deployment separates stateless FastAPI on Render Free from PostgreSQL on Neon Free without replacing the canonical ledger, client sessions, or Gmail connection workflow. The container keeps one worker, reads Render's port, and uses the existing liveness route. Runtime and migration roles use different connection strings; the direct migration procedure remains independent of Render startup. Angular keeps its first-party refresh cookie through its hosting proxy, and Android keeps the existing HTTPS build variables. Gmail remains gated; its scopes, AES-GCM ciphertext format, and account isolation were not changed.

- [Deployment runbook](../../docs/DEPLOYMENT.md): setup, migration, client configuration, Google release gates, verification, and rollback.
- [Validation](TEST_RESULTS.md): local tests, disposable PostgreSQL and production-mode smoke checks, plus hosted limitations.
- [Codex usage](CODEX_USAGE.md), [model decisions](MODEL_DECISIONS.md), [Git history](GIT_HISTORY.md), and [artifacts](ARTIFACTS.md).

The next verification is a Docker build and container smoke test on a host with Docker, followed by a separately approved Neon/Render rehearsal. Live Gmail claims require authorized provider testing and any applicable Google release gates.
