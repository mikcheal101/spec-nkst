# Story 4 results (T035) — Announcement modal layout and creation

- Date (UTC): 2026-12-14T00:30:00Z (run window ~01:24–01:30 CET / 00:24–00:30 UTC)
- Branch: `024-web-portal-access-hardening` (commit `fe3e6c1`, short SHA at run time)
- Scope: T035 only. No source files modified by this task; this evidence file is the only write.
- Verdict: GREEN — all story tests and both full suites pass. Both prior blockers are fixed.

## Story-scoped tests

### T023 — Component test, modal layout (`AnnouncementModal.layout.test.tsx`)
- Command (in `src/web/`): `npx vitest run src/pages/AnnouncementModal.layout.test.tsx`
- Exit code: 0
- Result: `Test Files 1 passed (1)` / `Tests 3 passed (3)` (3/3 PASS)

### Blocker 1 (fixed) — `AnnouncementsDialogsHost.test.tsx`
- Command (in `src/web/`): `npx vitest run src/pages/AnnouncementsDialogsHost.test.tsx`
- Exit code: 0
- Result: `Test Files 1 passed (1)` / `Tests 8 passed (8)` (8/8 PASS)
- Note: the file contains 8 tests (not 11 — the "11/11" in the task brief was the combined
  `2-file` count: 8 host + 3 layout = 11/11, confirmed by
  `npx vitest run src/pages/AnnouncementModal.layout.test.tsx src/pages/AnnouncementsDialogsHost.test.tsx`
  reporting `Test Files 2 passed (2)` / `Tests 11 passed (11)`). Stale expectations
  (`max-w-2xl`, `whitespace-nowrap`, `bg-accent`/`text-on-accent`) were updated to the
  T025–T027 implementation and now agree with the T023 layout spec.

### Blocker 2 (fixed) — `AnnouncementCreateHttpContractTest` + validation
- Command (in `src/api/announcement/`): `./mvnw -q -Dtest='AnnouncementCreateHttpContractTest,AnnouncementCreateValidationTest' -Dsurefire.failIfNoSpecifiedTests=false test`
- Exit code: 0
- Result (from `target/surefire-reports/*.txt`): 13/13 PASS, zero failures
  - `AnnouncementCreateHttpContractTest`: `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0` (7/7 PASS, incl. `blankOnlyRolesReachServiceForBadRequest`)
  - `AnnouncementCreateValidationTest`: `Tests run: 6, Failures: 0, Errors: 0, Skipped: 0` (6/6 PASS)
- The `$.code` contract is now aligned (validation-error body) between the HTTP contract test and the T028/T029 handler/validator.

### T020/T021/T022 — Contract + integration tests
- Covered by the run above (T020 `AnnouncementCreateValidationTest` 6/6) and by the full
  `./mvnw verify` below (196/196, includes `AnnouncementIdempotencyTest` and
  `AnnouncementFailureMappingTest` with zero failures).

### T024 — Playwright announcement journey (`e2e/announcement-modal.spec.ts`) — LIST ONLY, not executed
- Command (in `src/web/`): `npx playwright test e2e/announcement-modal.spec.ts --list`
- Exit code: 0
- Result: `Total: 20 tests in 1 file` (5 each x chromium, firefox, webkit, edge)
- Breakdown: URGENT-unclipped layout + valid submit (201/200, never 500) + invalid variants (400/422, zero state change) + idempotent retry (same key, same id) + race note (no shared key, one record) at 375px width (SC-005).
- NOT executed: browsers were never launched — execution needs the dev server + seeded auth per task instructions.

## Full suites (required green before next story — MET)

### Web unit suite — GREEN
- Command (in `src/web/`): `npm run test`
- Exit code: 0
- Result: `Test Files 218 passed (218)` / `Tests 2088 passed (2088)` in ~285 s, zero failures.

### Announcement module verify — GREEN
- Command (in `src/api/announcement/`): `./mvnw verify`
- Exit code: 0 — `BUILD SUCCESS` (total ~5 min)
- Result: `Tests run: 196, Failures: 0, Errors: 0, Skipped: 0`
- JaCoCo `check`: `All coverage checks have been met.` (pom enforces `COVEREDRATIO` minimum `0.95` on LINE and BRANCH counters)
- Checkstyle (`checkstyle-verify`): `You have 0 Checkstyle violations.`
- SpotBugs (`spotbugs-verify`): `BugInstance size is 0`, `Error size is 0`, `No errors/warnings found`

## Static analysis

### Web lint
- Command (in `src/web/`): `npm run lint` (`eslint src --max-warnings=0`)
- Exit code: 0
- Result: PASS, zero warnings/errors.

## Coverage note (95% per layer)

- Web (Vitest): full suite green — 2088/2088 tests pass across 218 files. Story-scoped T023 file is 3/3 green.
- API (JaCoCo): `check` goal ran inside `./mvnw verify` and printed `All coverage checks have been met.` against the pom's 0.95 LINE/BRANCH `COVEREDRATIO` minimums — the 95% branch-coverage gate is MET for the announcement module.
- Story-scoped API counts cited from surefire reports: HttpContract 7/7 + Validation 6/6 (13/13 combined, exit 0); full module 196/196 (exit 0, BUILD SUCCESS).
- Full per-layer 95% coverage roll-up (Vitest thresholds, JaCoCo report, contract, E2E matrix) is collected in T055.

## Summary table

| Check | Command (cwd) | Exit | Count / status |
|---|---|---|---|
| T023 component | `npx vitest run src/pages/AnnouncementModal.layout.test.tsx` (`src/web/`) | 0 | 3/3 PASS |
| Host (ex-blocker) | `npx vitest run src/pages/AnnouncementsDialogsHost.test.tsx` (`src/web/`) | 0 | 8/8 PASS (8+3 = 11/11 combined) |
| HttpContract + validation (ex-blocker) | `./mvnw -q -Dtest='AnnouncementCreateHttpContractTest,AnnouncementCreateValidationTest' test` (`src/api/announcement/`) | 0 | 13/13 PASS (7+6) |
| T024 Playwright | `npx playwright test e2e/announcement-modal.spec.ts --list` (`src/web/`) | 0 | 20 listed (5x4 projects), not executed |
| Web full suite | `npm run test` (`src/web/`) | 0 | 218 files / 2088 tests, all PASS |
| API verify | `./mvnw verify` (`src/api/announcement/`) | 0 | 196 tests, all PASS; BUILD SUCCESS |
| JaCoCo check | part of `./mvnw verify` | 0 | All coverage checks met (0.95 LINE/BRANCH) |
| Web lint | `npm run lint` (`src/web/`) | 0 | PASS |
| API checkstyle (verify lifecycle) | part of `./mvnw verify` | 0 | 0 violations |
| API SpotBugs (verify lifecycle) | part of `./mvnw verify` | 0 | 0 bugs, 0 errors |

## Blockers (both resolved; no source changed in T035)

1. Web (RESOLVED): `src/web/src/pages/AnnouncementsDialogsHost.test.tsx` stale expectations were updated to the T025–T027 implementation — file now 8/8 green, full web suite 218/218 files green.
2. API (RESOLVED): `AnnouncementCreateHttpContractTest.blankOnlyRolesReachServiceForBadRequest` `$.code` expectation aligned with the T028/T029 contract — HttpContract 7/7 green, full `./mvnw verify` BUILD SUCCESS with JaCoCo/Checkstyle/SpotBugs gates all passing.
