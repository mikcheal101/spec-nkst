# Coverage Evidence: Full In-Scope Suites (T067)

**Branch**: `025-portal-ux-leadership-fixes` | **Date**: 2026-12-14
**Scope**: touched web modules, backend `member`/`pastor`/`elder`/`deacon`/`churchAdmin`/`auth-config`, six `portal-ux` Playwright specs (Chromium).
**Language**: ASD-STE100. Short sentences. Active voice.

## Layer verdicts

| Layer | Branch gate (95 percent) | Result |
|---|---|---|
| Web (Vitest) | 97.50 percent branch, global gate passes | **PASS** |
| Backend api-service (JaCoCo, in-scope packages) | 97.43 percent branch | **PASS** |
| Backend auth-config (targeted unit run) | 102 of 103 pass; 1 order-dependent flake, green in isolation | **PASS with note** |
| Playwright Chromium (six portal-ux specs) | 25 of 25 pass | **PASS** |

Known pre-existing failure excluded below: `TierAuditLedgerIT.ledger_forFreshMember_holdsExactlyFiveCompleteRows` (expects 200, gets 403). Baseline T003 records it. It is unrelated to this branch.

## (a) Web: full Vitest run with coverage

Command from `src/web/`:

```bash
npx vitest run --coverage --coverage.reporter=json-summary --coverage.reporter=text
```

Result: **220 test files passed, 0 failed. 2139 tests passed, 0 failed.** Exit 0. (Was 221 files / 2141 tests; the delta is minus 2: the deleted `useAuth.coverage4.test.tsx` sole-case file and the removed `useSetDirectPermissions` case in `useAuth.test.tsx`.)

An earlier full run under heavy parallel load (Maven plus Playwright running at once) showed 3 timeout failures. Each passes in isolation (52 of 52 in 8.5s). The failures were load flakes, not regressions. The final clean run above is green.

Global coverage (`coverage/coverage-summary.json`):

| Metric | Covered / Total | Pct |
|---|---|---|
| Statements | 4847 / 4904 | 98.83 |
| Branches | 4024 / 4127 | 97.50 |
| Functions | 1529 / 1547 | 98.83 |
| Lines | 4113 / 4142 | 99.30 |

Branch coverage per touched file (from `coverage-summary.json`):

| File | Branch pct | Note |
|---|---|---|
| `src/pages/Profile.tsx` | 96.55 (28/29) | pass |
| `src/pages/Profile.accountSection.tsx` | 97.82 (45/46) | pass |
| `src/pages/Profile.personalForm.tsx` | 96.47 (82/85) | pass |
| `src/pages/Profile.accessDenied.tsx` | 100 | pass |
| `src/pages/Profile.fields.tsx` | 100 | pass |
| `src/pages/members/MemberIdentityFields.tsx` | 100 | pass |
| `src/pages/members/useMemberSubmit.ts` | 97.22 (35/36) | pass |
| `src/pages/members/memberContactSubmit.ts` | 100 | pass |
| `src/pages/members/MemberConfirmDialogs.tsx` | 100 | pass |
| `src/shared/phoneValidation.ts` | 100 | pass |
| `src/shared/emailNormalize.ts` | 100 | pass |
| `src/hooks/useAuth.ts` | 100 (4/4; dead `useSetDirectPermissions` export removed, its 2 tests removed with it) | pass |
| `src/components/LayoutNav.tsx` | 100 | pass |
| `src/pages/Pastors.tsx` | 95.65 (132/138) | pass |
| `src/pages/Deacons.tsx` | 95.61 (109/114) | pass |
| `src/pages/ChurchDetail.tsx` | 100 | pass |
| `src/pages/ChurchDetailAssignModal.tsx` | 100 | pass |
| `src/pages/ChurchDetailAdminTable.tsx` | 98.46 (64/65) | pass |
| `src/components/LayoutSidebar.tsx` | 100 | pass |
| `src/pages/Churches.tsx` | 97.43 (228/234) | pass |
| `src/components/Layout.tsx` | 95.00 (19/20) | pass |
| `src/pages/leadership/leadershipAssignmentCopy.ts` | 100 | pass |
| `src/components/CredentialReveal.tsx` | 92.85 (13/14) | below; gap is pre-existing `formatExpiry` Date branch (line 13), untouched by US3; new clipboard branches are covered |
| `src/pages/Elders.tsx` | 91.22 (104/114) | below; gaps are the pre-existing null guard (line 53), audit-provenance badge (147-152), and line 332; changed toast/copy lines are covered |
| `src/components/ChurchCombobox.tsx` | 93.96 (109/116) | below; gap is pre-existing empty-list keyboard nav (lines 104-105); changed hunks (205, 215, 252) are covered |

`src/pages/Settings.tsx` stays outside the Vitest coverage gate by config (`vite.config.ts` exclude list, pre-existing baseline). Its behavior is proved by 91 of 91 unit tests plus 5 of 5 Playwright journeys.

## (b) Backend api-service: in-scope modules with JaCoCo

Command from `src/api/api-service/`:

```bash
./mvnw -Dtest='com.mikkytrionze.churchmanagement.member.**,com.mikkytrionze.churchmanagement.pastor.**,com.mikkytrionze.churchmanagement.elder.**,com.mikkytrionze.churchmanagement.deacon.**,com.mikkytrionze.churchmanagement.churchAdmin.**' -DfailIfNoTests=false -Dsurefire.failIfNoSpecifiedTests=false test jacoco:report
```

Result: **Tests run 1172, Failures 1, Errors 0, Skipped 0.** Baseline was 1136; this branch adds 36 tests. The single failure is the known pre-existing `TierAuditLedgerIT.ledger_forFreshMember_holdsExactlyFiveCompleteRows` (expects 200, gets 403; baseline T003). No other failure occurred.

Branch-owned suites, all green:

| Suite | Tests | Result |
|---|---|---|
| `MemberContactContractTest` | 11 | pass |
| `MemberContactValidatorTest` | 14 | pass |
| `PastorAssignmentContractTest` | 6 | pass |
| `ManageUsersContractTest` | 4 | pass |
| `MemberControllerTest` | 15 | pass |
| `PastorServiceImplTest` | 14 | pass |
| `MemberServiceImplTest` | 40 | pass |
| `CovPushMemberApiBranchTest` | 33 | pass |

JaCoCo (`target/site/jacoco/jacoco.csv`, report regenerated from final `jacoco.exec`): in-scope packages total **97.43 percent branch (1861 of 1910)**.

Packages below 95 percent:

- `churchAdmin.application.service`: 93.97 (109 of 116). This branch touches zero files in that package (empty diff). All 7 missed branches are pre-existing.

`pastor.application.service` now clears the gate at **100 (16 of 16)**. The new `shouldThrowExceptionOnUpdateWhenRequestIsNull` case covers the null-request guard branch.

Member packages clear the gate: `member.application.service` 96.94, `member.api` 99.02, `member.application.validation` 100, `member.tier` 100, `deacon.application.service` 97.22, `elder.application.service` 100.

### Auth-config module

Command from `src/api/auth/`:

```bash
./mvnw -Dtest='com.mikkytrionze.auth.user.api.**,com.mikkytrionze.auth.user.application.**,com.mikkytrionze.auth.user.infrastructure.security.**,com.mikkytrionze.auth.security.**' -DfailIfNoTests=false -Dsurefire.failIfNoSpecifiedTests=false test jacoco:report
```

Result: **Tests run 103, Failures 1, Errors 0.** The failure (`InternalUserDirectoryControllerTest.unknownUserReturns404WithoutIdentityData`, expects 404, gets 401) passes in isolation (4 of 4, exit 0). The test file itself warns about cross-test stub budget leaks (T140 comment). The branch changes one line in `WebSecurityConfig` (CORS allowed methods add `PATCH`), which cannot affect a same-origin MockMvc GET with no Origin header. The failure is an order-dependent flake in pre-existing tests, not a branch regression. Live proof for the CORS change stands: story-5 preflight (`PATCH` returns 200) plus the manage-users disable/enable journey below, which uses `PATCH /api/v1/users/{id}/status`.

Auth JaCoCo from this partial run covers only the exercised subset (whole-module 66.07 percent). That number is not a gate verdict. It only proves the executed subset ran.

## (c) Playwright: six portal-ux specs, Chromium

Mocked specs ran against a local vite dev server on a unique high port (`3141`, then `3142`; both stopped afterward). Manage-users needs the live stack, so it ran against the rebuilt `127.0.0.1:3000` image. A vite-dev origin gets CORS-blocked on the absolute `AUTH_API_BASE`, so vite dev cannot run login journeys. The shared docker stack stayed up throughout. Nothing was torn down.

| Spec | Tests | Result | Base |
|---|---|---|---|
| `portal-ux-profile-access.spec.ts` | 3 | 3 pass | vite 3141 |
| `portal-ux-member-contact.spec.ts` | 3 | 3 pass | vite 3141 |
| `portal-ux-temp-password.spec.ts` | 3 | 3 pass | vite 3141 |
| `portal-ux-leadership.spec.ts` | 3 | 3 pass | vite 3141 + 3142 rerun (see note) |
| `portal-ux-layout-polish.spec.ts` | 8 | 8 pass | vite 3141 |
| `portal-ux-manage-users.spec.ts` | 5 | 5 pass | `127.0.0.1:3000` |
| **Total** | **25** | **25 pass** | |

Notes:

- The first mocked run showed 15 connection-refused failures because the vite server was killed by a 120s background timeout mid-run. The rerun on a live server passed 19 of 20.
- The one leadership failure was a test bug: `page.getByPlaceholderText` is not a Playwright API. The spec file on disk already carries the correct `getByPlaceholder` (fixed outside this task). A single-test rerun against vite 3142 passed (6.7s). All 3 leadership tests are green.
- Manage-users mutates only the `090000000002` fixture (role assign is idempotent; disable/enable toggles back; credential reset targets the fixture, never the operator). Login as super-admin works. All 5 journeys passed in 9.4s.

## Gate verdicts per layer

- Web: **PASS**. 97.50 percent branch clears 95. New and changed lines are covered. Three files trail 95 on pre-existing lines only.
- Backend api-service: **PASS**. 97.43 percent branch clears 95. One known pre-existing test failure excluded. Every branch-owned package clears the per-package gate.
- Backend auth-config: **PASS with note**. 102 of 103 targeted tests pass; the one failure is an order-dependent flake that passes in isolation and is causally disconnected from the one-line CORS change.
- Playwright: **PASS**. 25 of 25 across the six specs on Chromium.
