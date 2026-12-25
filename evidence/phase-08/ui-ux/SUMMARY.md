# UI/UX Phase 08 — Pending review queue

The pending-review queue previously grew when secondary actions expanded, making financial rows harder to compare. The redesigned queue uses a compact Table with right-aligned amounts, source Badges, and viewport-aware rows. The follow-up removed the dedicated Review column and default status badge. Warnings appear beneath flagged payments, missing fields are highlighted in context, and a keyboard-accessible Spartan Tooltip shows parse confidence and the full merchant name. The confidence data itself is unchanged.

The ellipsis opens a CDK-backed Spartan Dropdown Menu. Confirm remains the primary action; edit, matching, shared confirmation, and rejection remain available under the same conditions. Reject uses Spartan Alert Dialog defaults and initially focuses Cancel. Existing accounting, API requests, version handling and synthetic workflows are unchanged.

The established owner-supplied `design_md.txt` remains unchanged; `web/DESIGN.md` is absent. See [test evidence](TEST_RESULTS.md) for verified scope and limitations. No publication or deployment was performed.
