# Git review — Android UI/UX

- Baseline: `dd9dadf27e2f710726991cd4f7e7672e10837382` on `develop` (README update, preceding this phase).
- Proposal: `feat(android): modernize TrueSpend finance workflows` on `develop`. Includes the scoped Android sources, tests, and release URL default, plus the affected repository documentation and this phase's evidence. The pre-existing untracked `design_md.txt` remains unmodified and excluded.
- Local HEAD and the existing `origin/develop` tracking ref had no ahead or behind commits at review. Live remote status was not contacted.
- Work remains uncommitted and unstaged. No PR or push. Git operations require explicit approval; a branch push is separate from the local commit.

| Proposed paths | Purpose |
| --- | --- |
| `android/app/src/main/java/com/financetracker/presentation/`; `android/app/src/main/res/values/strings.xml` | Theme, navigation, screens, visualizations, and targeted UI state. |
| `android/app/src/main/java/com/financetracker/{data,domain}/` | Existing registration endpoint binding and immutable candidate amount mapping; no ledger or provider behavior changes. |
| `android/app/src/test/`; `android/app/src/androidTest/` | JVM regressions and Compose instrumentation. |
| `android/app/build.gradle.kts`; `README.md`; `docs/ARCHITECTURE.md`; `DEVELOPMENT_LOG.md`; `evidence/README.md`; `evidence/phase-11/ui-ux/` | Release URL, architecture and phase closeout. |

Excluded from the proposal: generated APKs and reports, build caches, environment configuration, and the pre-existing design attachment. A scan of added material found no credential signatures; fixtures use synthetic data.
