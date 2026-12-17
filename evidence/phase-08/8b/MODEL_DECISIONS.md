# Phase 08B model decisions

| Field | Evidence |
| --- | --- |
| Task and session | Design, implementation and validation of the recurrence engine and both clients in session `463d9616-24e5-4a97-8b70-3b8a6d6e717f`. |
| Exact model and source | **Not verified**; current session metadata did not expose the selected model. |
| Reasoning effort and source | **Not verified**; current session metadata did not expose the setting. |
| Rationale | Retrospective: correctness depended on reasoning about anchored dates, cross-source evidence, owner locking and the distinction between future expectations and actual money. PostgreSQL concurrency tests and observed UI behavior were the evidence for those decisions, not presumed model settings. |
