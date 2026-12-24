# Codex usage

Source: Codex task session `463d9616-24e5-4a97-8b70-3b8a6d6e717f` (Phase 08A). Code links are corroborating artifacts, not proof of Codex attribution on their own.

| Activity | Action and outcome |
| --- | --- |
| Inspection and design | Read the repository instructions, requirements, API/schema and prior-phase evidence. Located a working split-aware dashboard, a budget scaffold, the Angular demo view and Android placeholder. Documented the new API before implementation and preserved the canonical ledger boundary. |
| Test-driven implementation | Wrote the first three PostgreSQL finance workflows before the new routes existed. They reached the expected missing-route failures; they passed after implementation. Added an exact threshold and multi-currency edge case. [Tests](../../backend/tests/test_finance_planning.py) |
| Engineering | Reused the owner lock and canonical posting/split amounts; added a migration and savings retry keys; extended the existing Angular and Android architecture instead of adding client-side financial logic. |
| Debugging and validation | Ran PostgreSQL regressions, built Angular, and investigated toolchain/browser problems. The first Android build identified a typed session-expiry callback mismatch, which was corrected at the call boundary. [Run history](TEST_RESULTS.md) |
| Evidence collection and review | Used the repo's evidence workflow for this closeout, separating working-tree evidence from commits, device runs and publication. [Git status](GIT_HISTORY.md) |
