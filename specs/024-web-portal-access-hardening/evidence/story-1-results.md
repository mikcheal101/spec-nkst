# Story 1 results (T019) — Web portal permits only authorized roles

- Date (UTC): 2026-12-13T23:55:22Z
- Branch: `024-web-portal-access-hardening` (commit `fe3e6c1`, short SHA at run time)
- Scope: T019 only. No source files modified; this evidence file is the only write.
- Verdict: GREEN — next story may proceed.

## Story-scoped tests

### T010 — Contract test, plain-member 403 (`PortalDenialContractTest`)
- Command (in `src/api/announcement/`): `./mvnw -q -Dtest=PortalDenialContractTest test`
- Exit code: 0
- Result: `Tests run: 2, Failures: 0, Errors: 0, Skipped: 0` (2/2 PASS)
- Source: `target/surefire-reports/com.mikkytrionze.announcement.contract.PortalDenialContractTest.txt`

### T011 — Component test, inline denial page (`App.denial.test.tsx`)
- Command (in `src/web/`): `npx vitest run src/App.denial.test.tsx`
- Exit code: 0
- Result: `Test Files 1 passed (1)` / `Tests 3 passed (3)` (3/3 PASS)

### T013 — Security regression, cross-church denial + no self-elevation (`PortalIsolationTest`)
- Command (in `src/api/announcement/`): `./mvnw -q -Dtest=PortalIsolationTest test`
- Exit code: 0
- Result: `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0` (4/4 PASS)
- Source: `target/surefire-reports/com.mikkytrionze.announcement.security.PortalIsolationTest.txt`

### T012 — Playwright denial journey (`e2e/portal-denial.spec.ts`) — LIST ONLY, not executed
- Command (in `src/web/`): `npx playwright test e2e/portal-denial.spec.ts --list`
- Exit code: 0
- Result: `Total: 52 tests in 1 file` (13 each × chromium, firefox, webkit, edge)
- Breakdown: SC-001 plain-member denial (baptised × 4 routes, non-baptised, API-403) + SC-002 authorized-role access within 5 s (ELDER, ADMIN, SUPER_ADMIN, PASTOR, DEACON, CHURCH_ADMIN, Choir Leader) across the 1920/768/375 px matrix via `runViewportMatrix`; `ACCESS_BUDGET_MS = 5000`.
- NOT executed: browsers were never launched — execution needs the dev server + seeded auth per task instructions.

## Full suites (green before next story)

### Web unit suite
- Command (in `src/web/`): `npm run test`
- Exit code: 0
- Result: `Test Files 217 passed (217)` / `Tests 2085 passed (2085)` in ~140 s
- Note: task brief expected 216 files / 2082 tests; actual is 217 / 2085 (story-1 tests included). Known flaky `PastorDetail debounces member search` did NOT flake in this run, so no single-file rerun was needed.

### Announcement module verify
- Command (in `src/api/announcement/`): `./mvnw verify`
- Exit code: 0
- Result: `Tests run: 185, Failures: 0, Errors: 0, Skipped: 0` — `BUILD SUCCESS` in ~1 min
- Gates: JaCoCo `check` — `All coverage checks have been met`; Checkstyle — `You have 0 Checkstyle violations`; SpotBugs — `BugInstance size is 0`, `Error size is 0`, `No errors/warnings found`.

## Static analysis

### Web lint
- Command (in `src/web/`): `npm run lint` (`eslint src --max-warnings=0`)
- Exit code: 0
- Result: PASS, zero warnings/errors.

### Announcement Checkstyle
- Command (in `src/api/announcement/`): `./mvnw -q checkstyle:check`
- Exit code: 0
- Result: PASS (quiet output, no violations).

## Summary table

| Check | Command (cwd) | Exit | Count / status |
|---|---|---|---|
| T010 contract | `./mvnw -q -Dtest=PortalDenialContractTest test` (`src/api/announcement/`) | 0 | 2/2 PASS |
| T011 component | `npx vitest run src/App.denial.test.tsx` (`src/web/`) | 0 | 3/3 PASS |
| T013 security | `./mvnw -q -Dtest=PortalIsolationTest test` (`src/api/announcement/`) | 0 | 4/4 PASS |
| T012 Playwright | `npx playwright test e2e/portal-denial.spec.ts --list` (`src/web/`) | 0 | 52 listed (13×4 projects), not executed |
| Web full suite | `npm run test` (`src/web/`) | 0 | 217 files / 2085 tests PASS |
| API verify | `./mvnw verify` (`src/api/announcement/`) | 0 | 185 tests PASS; JaCoCo/Checkstyle/SpotBugs PASS |
| Web lint | `npm run lint` (`src/web/`) | 0 | PASS |
| API checkstyle | `./mvnw -q checkstyle:check` (`src/api/announcement/`) | 0 | PASS |
