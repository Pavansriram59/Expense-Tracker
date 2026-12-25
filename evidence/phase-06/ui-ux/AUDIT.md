# Route-by-route declutter audit

The routed page owns its single primary heading. Shared chrome keeps navigation, profile, theme and the demo identifier. The existing dark-first design tokens and light palette remain in use. `web/DESIGN.md` does not exist in this checkout; the development log identifies the supplied root design attachment as the current reference.

| View | Removed, simplified or regrouped | Deliberately kept |
| --- | --- | --- |
| Sign in | Dropped generic live sign-in copy; put the demo entry beside the primary workflow, before account help links. | Demo credential warning, validation, registration, reset, and login. |
| Registration | Dropped boilerplate workspace copy and tightened shared auth card spacing. | Field labels, validation, and demo credential warning. |
| Password reset | Replaced generic copy with an upfront preview/no-email notice, including in demo mode. | Reset preview form and outcome, validation, and return link. |
| Financial overview | Removed repeated month and activity copy, the context-free Recurring shortcut, and nested budget fills. Combined the posted-income qualifier with its label and clarified the ledger link. | Month scope, Analytics drill-through, recent/pending links, separate balance and personal-spend meanings, all plots and exact amounts. |
| Accounts | Removed the generic subtitle, repeated glyphs and badge strip. Put account kind and archived status next to the name. | Signed balances and debt context, Details, Edit and live Archive. |
| Transactions | Removed repeated direction glyphs and routine status pills. Pending retains its warning treatment; all status text remains. | Distinct posted, pending and voided filtering, search/type/source controls, transfer, history and review actions, pagination and provenance. |
| Pending review (both routes) | Removed the redundant list heading and routine pending badge. Grouped Edit, Reject, Find match and Confirm shared under a keyboard-operable More disclosure. | Confirm stays visible, adjustment-only Reject stays visible, and confidence, duplicate warnings, source, dates, exact amounts and protections remain. |
| Categories | Simplified section labels to Income and Expense and replaced default pills with text. Removed Custom pills where editing already identifies the editable categories. | Income/expense grouping, explicit default status, Add and named Edit controls. |
| Budgets | Paired UTC month and Create budget in one toolbar; removed a generic Savings goals shortcut and "On track" pills. | Spending, limit, progress, thresholds/overspend, alerts, edit/delete and separately accessible goals. |
| Savings goals | Removed repeated icons and shortened contribution chart copy. | Virtual allocation context, exact targets and amounts, due dates, contribute/edit/delete/history, charts. |
| Analytics | Flattened the date-filter container, removed repeated date-range descriptions and the second exact spending list. Exact monthly figures and all category values remain under Spartan disclosures. | Submitted range distinct from draft date inputs, currency, all plots, exact table, budget comparison caveat and drill-through links. |
| Recurring payments | Reduced duplicate reminder messages, switched display enums to readable capitalization, and used a short status instead of an empty expected-payment table. | Refresh/catch-up, preferences, schedules, due dates, history, dismissal and payment confirmation. |
| Split expenses | Simplified the participant legend; removed repeated receivables subtitles and nested row dividers. Grouped Add friend with its section. | Gross versus personal share, receivables, outstanding amounts, partial/full settlement, refunds, reversals and history. |
| Settings | Removed generic introductory copy, section icons and a hard-coded disconnected badge that could be wrong. | Profile, theme and Gmail entry points; actual status remains on Connected accounts. |
| Connected accounts (both routes) | Consolidated permissions into the connection panel, removed redundant heading icons, and tucked custom UTC dates into a Spartan disclosure that always reports the selected range. Removed the needless confirmation from **synthetic-only** disconnect. | Consent and mailbox privacy information, live disconnection confirmation and revocation, historical/incremental sync distinction, retry, last sync, review and demo isolation. |
| Root and wildcard redirects | No separate surface to declutter. | Both still route to the overview. |

Cross-cutting changes: consistent page heading spacing; fewer tile-action rules; compact loading text, inline errors with Retry, and concise empty states. Core controls use existing Spartan Brain/Helm components. Native date/month inputs use the shared Helm input; ordinary navigation anchors remain links. The existing shell profile-menu behavior is unchanged.

No financial calculations, requests/contracts, auth flow, supported routes, Bklit chart definitions, or dependencies were changed. Consequential confirmations were retained for production finance and access changes.
