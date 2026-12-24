# TEST RESULTS — Phase 06

- Backend: `TEST_POSTGRES=1 python -m pytest -q --tb=short` passed 126 tests on the implementation worktree before an additional full-refund/void test was added. The later full run outcome is not verified after interruption.
- Allocation TDD began with a missing implementation; a subsequent failure exposed an incorrect expected tie-break in the test. The corrected test passed in the PostgreSQL suite.
- Migrations 0001–0010 applied in an isolated PostgreSQL schema.
- Angular: `npm run typecheck`, `npm run lint`, `npm test` (20 passed), and `npm run build` exited 0 before the final dashboard template adjustment.
- Live Playwright: four failed during sign-up because the isolated server harness used a transaction context incompatible with auth's rollback. The split flow did not execute.
- Android: offline Gradle attempts failed before validation; an online retry reached the app build but its outcome was not retained. Instrumentation/device validation not verified.
