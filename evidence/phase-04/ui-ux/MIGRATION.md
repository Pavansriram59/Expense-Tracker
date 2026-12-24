# UI/UX Phase 04 — Material migration checklist

Baseline: `030be7e1e91bab707a05b89b9dc3d86b8c515b07` on `develop`. Scope: the Angular web client and its shared UI.

| Baseline dependency or control | Replacement checklist |
| --- | --- |
| `MatButtonModule`: text, filled and outlined actions | Local Helm button directive over Spartan Brain; keep existing Font Awesome icons and named icon buttons. |
| `MatInputModule`, `mat-form-field`, labels and errors | Local Helm input directive over Brain, with real HTML labels and associated Reactive Forms errors. Keep native date/month inputs and their string/UTC contract. |
| `MatSelectModule`, `mat-select`, `mat-option` | Shared themed Spartan Select and Popover; preserve placeholders, blank choices, existing values, keyboard selection, and Reactive Forms. |
| `MatCheckboxModule` | Spartan Checkbox for split participants; preserve disabled state and accessible names. |
| `MatRadioModule` | Spartan Radio Group for the saved appearance preference. |
| `MatDialog`, dialog data/reference and template directives | Spartan Dialog for the shared editor and read-only details; preserve focus, dismissal, save interlocks and result handling. |
| `MatSnackBar` | Single globally mounted Spartan Sonner toaster; retain visible dismissal and success/error lifetimes. |
| `MatMenuModule`, menu trigger and actions | Styled CDK Menu native buttons/links. The compatible Brain pin does not export a Menu primitive; retain CDK menu keyboard navigation and focus restoration. |
| Material Sass theme, MDC overrides and animation provider | Existing TrueSpend tokens and local Helm styles; retain only CDK overlay infrastructure. Verify no remaining Material references before closeout. |
| Material dependency and lock entries | Remove Material and the now-unused Angular animations package. Retain CDK (Brain peer and menu) and existing Brain peers. |
| Semantic panels, ledger tables, pagination, badges, skeletons, details, native progress and shell navigation | Already non-Material. Keep native semantics, responsive layout and styling. No unused widgets or secondary icon packages. |
| Charts and tooltips | Keep Bklit-inspired ECharts plots and their original data/interaction; keep the existing Spartan shell tooltip. |

Compatibility: Angular 20.3.36, CDK 20.2.0, Tailwind 4.1.14 and Spartan Brain 0.0.1-alpha.707. The installed Brain manifest declares Angular/CDK peers `>=20 <22` and Tailwind `>=3.3.0`. Consulted the [official Spartan Select composition](https://www.spartan.ng/components/select) and verified its underlying API against the pinned package. Local Helm skins use existing application tokens rather than importing a competing theme or icon pack.

The baseline Material package depended on shared `tslib` and declared Angular/CDK peers; it had no separate runtime icon package. The final installed dependency tree has no direct or transitive Material package. Angular animations is no longer installed; the platform-browser manifest still declares it as an optional upstream peer, not an application requirement.

## Route coverage

- Public: login, registration and password reset preview.
- Workspace: dashboard, accounts, transactions, pending review (both variants), and categories.
- Planning: budgets, savings goals, analytics, recurring payments, and splits (friends, allocations, settlements and history).
- Preferences: settings/profile, Gmail connection and import history (both variants).
- Shared: shell, request and state feedback, edit/confirmation and detail dialogs, toast, and existing chart renderer. Root and wildcard continue to redirect through the unchanged guards.
