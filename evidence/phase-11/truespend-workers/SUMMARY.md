# Phase 11 — Cloudflare Workers Static Assets

Moved TrueSpend's deployment target from Pages to the `truespend` Worker. Angular remains a CSR SPA; static assets handle page navigation and only `/api/v1` runs the first-party proxy to the existing Render API. Added TrueSpend manifest metadata without install icons or a service worker. FastAPI, database provider selection and Android source were not changed. No Worker or Pages project was deployed.

See the [Workers runbook](../../../docs/CLOUDFLARE_WORKERS_DEPLOYMENT.md) for manual release, exact Render origin and Google callback settings. Local and hosted verification are distinguished in [test results](TEST_RESULTS.md).
