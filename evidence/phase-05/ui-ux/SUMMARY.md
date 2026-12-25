# UI/UX Phase 05 — Responsive Spartan Sidebar

TrueSpend's mobile disclosure and fixed desktop sidebar left no way to reclaim workspace width. This follow-up replaces both with the matching Spartan Helm Sidebar source, adapted to the project's tokens, shared button, and Font Awesome icons.

- Desktop keeps Workspace, Planning, and Preferences, and switches between labeled navigation and an icon rail with keyboard/pointer tooltips. A non-sensitive, seven-day cookie restores the desktop choice on refresh.
- Mobile uses Spartan Brain Sheet with a separate open state, Escape and close-button dismissal, initial link focus, and automatic closing with focus moved to the main region after routing.
- The workspace can shrink; the unchanged chart wrapper resizes the canvases through its existing ResizeObserver. Light and dark palettes are retained, with reduced-motion CSS for sidebar transitions.
- Router configuration, demo/live visibility rules, authentication, dashboard, chart definitions, finance rules, and dependencies are unchanged.

See [validation](TEST_RESULTS.md) and [Git scope](GIT_HISTORY.md). Local implementation only; publication awaits approval. No originality claim is made about the upstream component.
