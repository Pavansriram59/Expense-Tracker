# Codex usage — UI/UX Phase 10

| Stage | Activity and evidence |
| --- | --- |
| Audit | Checked the design reference, [account contract](../../../docs/API_CONTRACT.md), existing account presentation and [Spartan Card](https://www.spartan.ng/components/card) and [Skeleton](https://www.spartan.ng/components/skeleton) documentation. |
| Implementation | Adapted the Helm slots to the existing theme tokens and reused the editor, alert dialog and dropdown. Reviewed the presentation-only [summary](../../../web/src/app/features/accounts/account-overview.ts) for signed and mixed-currency positions. |
| Verification | Used the [demo browser test](../../../web/e2e/accounts.spec.ts), [synthetic API browser test](../../../web/e2e-live/accounts-contract.spec.ts) and [unit tests](../../../web/src/app/features/accounts/account-overview.spec.ts). Inspected dark desktop and light mobile renders. |
| Closeout | Used the evidence-collector skill, updated the [evidence index](../../README.md), and left Git unchanged pending approval. |
