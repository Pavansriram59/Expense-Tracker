# Phase 5A — Angular Application Setup and UI Development

Phase 5A builds the mock web workspace under [web](../../web). It serves people who want to inspect spending across accounts and understand how much of a shared bill is their own expense. The preview demonstrates the project's [gross debit versus personal spending design](../../docs/REQUIREMENTS.md), not a claim of market originality.

- **Foundation:** Standalone lazy feature routes, Angular Material, Tailwind, strict TypeScript and a Signals store with an injected synthetic repository.
- **Screens:** Authentication previews, dashboard and accessible chart alternatives, accounts, transactions and pending import review, categories, budgets, split expenses and settings.
- **Financial behavior:** Fixed-point INR, pending imports excluded until confirmation, separate friend receivables and settlement history.
- **Boundary:** In-memory changes reset on refresh; only the theme preference persists. No real authentication, backend requests, OAuth or provider access. Phase 5B was not started.
- **Closeout:** See [validation](TEST_RESULTS.md), [screenshots](ARTIFACTS.md) and [Git scope](GIT_HISTORY.md). No staging, commit or push was performed.
