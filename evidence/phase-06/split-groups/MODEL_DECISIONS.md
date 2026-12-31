# Model decisions

- Phase number and name: Phase 13 — Full Split Groups (Backend, Web, Android)
- Task or session reference: Antigravity conversation `78805266-7108-4d57-8f84-7d4d5c9ca02a`

| Field | Record |
| --- | --- |
| Task and scope | Initial redesign mockup generation & feasibility Q&A (prior to implementation) |
| Actual model and source | Gemini Helium (Medium) — **User-supplied** (`USER_SETTINGS_CHANGE` header) |
| Actual reasoning effort and source | Medium (model tier) — **User-supplied** |
| Selection rationale and source | Retrospective assessment: moderate complexity suited to generating visual concepts and read-only codebase Q&A. |
| Changes in settings and reason, if applicable | Switched to Gemini Helium (High) by the user before starting the cross-platform Split Groups implementation. |

| Field | Record |
| --- | --- |
| Task and scope | Contract-first docs, backend migration/service/routes/tests, Angular web wiring, Android Kotlin/Compose/Room wiring, validation, and evidence collection |
| Actual model and source | Gemini Helium (High) — **User-supplied** (`USER_SETTINGS_CHANGE` header) |
| Actual reasoning effort and source | High (model tier) — **User-supplied** |
| Selection rationale and source | Retrospective assessment: cross-stack change involving financial invariants, optimistic concurrency, omitted-vs-null semantics, additive migration safety, and multi-platform test verification. |
| Changes in settings and reason, if applicable | None during implementation. |
