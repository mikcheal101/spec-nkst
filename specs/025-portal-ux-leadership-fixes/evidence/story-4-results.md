# Story 4 Results: Leadership Management (US4)

**Feature**: specs/025-portal-ux-leadership-fixes/spec.md (FR-022, SC-014)
**Tasks**: T032-T040 | **Date**: 2026-12-14 | **Branch**: 025-portal-ux-leadership-fixes
**Rule**: Assignment only on existing members. Removal keeps member and marks title INACTIVE.

## Independent Test

Assign, view, update, and remove pastor, elder, and deacon titles on an
existing member. Member and church views reflect each change. No dead links.

## TDD Fail-First Proof

- T032: 4 new Vitest tests in `src/web/src/pages/Pastors.test.tsx` failed
  before the fix (4 failed, 54 skipped in the targeted run).
- T033: 3 new backend contract tests failed before the fix
  (`assignRejectsMissingMemberId`, `assignRejectsMissingChurchId`,
  `assignRejectsMissingRole`; 3 failed, 3 passed in the 6-test suite).
- T034: New journey `src/web/e2e/portal-ux-leadership.spec.ts` lists 12 tests
  (3 journeys x 4 browsers). The copy assertions target text that did not
  exist in the UI before the fix (verified by search), so they fail pre-fix
  by construction. Browser execution needs the E2E stack.

## Per-Task Outcome

- T032: Pass. 4 assignment-only Vitest tests added. Full file: 58 tests pass.
- T033: Pass. 6-test contract suite created. 6 of 6 pass after the fix.
- T034: Pass (lists clean, 12 tests). Browser run needs the E2E stack.
- T035: Pass. `leadershipNavItems` groups `/pastors`, `/elders`, `/deacons`
  in `LayoutNav.tsx`. Each target has a live route in `App.tsx`. No dead links.
- T036: Pass. `Pastors.tsx` assigns on existing members only, updates the
  title, and removes with member-kept copy. Net growth is 1 import line.
- T037: Pass. `Elders.tsx` mirrors the flow with member-kept removal copy.
  Net growth is 1 import line.
- T038: Pass. `Deacons.tsx` mirrors the flow with member-kept removal copy.
  Mutation success refreshes the list, so member views reflect each change.
  Net growth is 1 import line.
- T039: Pass. `PastorServiceImpl` rejects assign and update calls with a
  missing member, church, or role id, and removal marks the title inactive
  while the member record stays. Authority stays enforced by `@PreAuthorize`
  on `PastorController`. File is 161 lines (limit 200).
- T040: This file. Targeted runs below.

## Targeted Test Counts

- Web: `Pastors.test.tsx` + `Elders.test.tsx` + `Deacons.test.tsx`: 161 pass.
- Web: `LayoutSidebar.test.tsx` + `App.routes.test.tsx`: all pass.
- API new: `PastorAssignmentContractTest`: 6 of 6 pass.
- API existing: `PastorServiceImplTest`: 13 of 13 pass.
- ESLint on all touched web files: clean. `tsc --noEmit`: no new errors.
- Playwright: `portal-ux-leadership.spec.ts --list` reports 12 tests, 0 load errors.

## SC-014 Assessment

SC-014 is met at the unit and contract level: an authorized user can assign,
view, update, and remove pastor, elder, and deacon titles on existing members
only, with zero dead links and member-kept removal. Full browser proof of
SC-014 needs the E2E stack run from `src/web`.

## Known Pre-Existing Blocks (Out of Story Scope)

- `MemberContactValidatorTest` (US2, T007) references a missing class, so a
  full `./mvnw test` compile fails. The US4 backend tests were compiled and
  run in isolation: 19 of 19 pass.
- Two `Layout.test.tsx` US6 tests fail on a broken `new URL` test idiom.
  They do not touch leadership files. All nav tests pass.

## SC-014 Browser Proof (Landed Later)

SC-014 browser proof landed after this file: `portal-ux-leadership.spec.ts` ran 3 of 3 on Chromium in T064 (`quickstart-results.md`) and T067 (`coverage.md`), plus 3 of 3 each on Firefox, WebKit, and Edge in `convergence-f3f4.md` (F4). Five spec runs total, all green.
