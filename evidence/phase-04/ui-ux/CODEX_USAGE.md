# Codex usage — UI/UX Phase 04

- Audited all route definitions, templates, components, theme rules, the dependency graph and prior UI evidence before editing. The [inventory](MIGRATION.md) maps every observed Material usage to its replacement and separates already-native components.
- Read the repository's authoritative design attachment and checked its hash against the earlier phase. Consulted the official Spartan Select documentation and the pinned Brain declarations/source to implement the local Helm skins without replacing Font Awesome or ECharts.
- Reused the shared Angular editors, detail views, request states, Reactive Forms and feature API calls. Changed the UI layer rather than duplicating financial workflows.
- Used browser regressions to find a Brain dialog difference: the close lock also blocks programmatic close. Preserved the pending-save lock and released it immediately before closing a successful save. Added checks for keyboard selection, focus restoration, validation, notifications and route layouts.
- Reproduced a stale account list after a confirmed edit in the combined browser tests. Added a focused HTTP regression and used the server's existing account timestamps to prevent an older list from replacing its confirmed record; no new endpoints or balance computation.
- Created a disposable loopback PostgreSQL database for the existing FastAPI app and exercised the web client using synthetic accounts. No live provider access or real finance data was used. See [validation](TEST_RESULTS.md) and [browser captures](ARTIFACTS.md).
- Used the repository's evidence collector workflow. Session reference: `13772ca4-276d-4c59-a8a5-18a6fb56dc85`. Exact settings are recorded separately in [model decisions](MODEL_DECISIONS.md).
