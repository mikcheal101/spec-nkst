# Static Analysis: Portal UX Leadership Fixes (T065)

Branch: `025-portal-ux-leadership-fixes`. Date: 2026-12-14.
Scope: ESLint plus TypeScript for `src/web`. Checkstyle plus SpotBugs for touched API modules. Article XII size gates (180 lines per `*.tsx`, 200 lines per `*.ts` and `*.java`, 35 lines per function) on all touched and new files.
Method: ESLint engine with `max-lines` and `max-lines-per-function` (`skipBlankLines`, `skipComments`). Counts below use that semantic.

## Commands and results

| Check | Command | Result |
| --- | --- | --- |
| ESLint full web | `npx eslint src --max-warnings=0` from `src/web` | Exit 0. Zero diagnostics. |
| ESLint targeted | `npx eslint <26 touched/new files> --max-warnings=0` from `src/web` | Exit 0. Zero diagnostics. Target list covers every inventory implementation file plus `memberContactSubmit.ts`, `phoneValidation.ts`, `emailNormalize.ts`, `phoneValidation.test.ts`, and `leadershipAssignmentCopy.ts`. (`utilities.css` carries no ESLint config and stays out of the run.) |
| TypeScript | `npx tsc -b --force` from `src/web` | Exit 0. Empty log. |
| api-service gates | `mvn checkstyle:check spotbugs:check -DskipTests` in `src/api/api-service` | Exit 0. BUILD SUCCESS. 0 Checkstyle violations. SpotBugs BugInstance size 0. |
| auth gates | `mvn checkstyle:check spotbugs:check -DskipTests` in `src/api/auth` | Exit 0. BUILD SUCCESS. 0 Checkstyle violations. SpotBugs BugInstance size 0. |

## Web size gates per file

`Raw` is `wc -l`. `Eff` is effective lines (ESLint semantic). `Base` is the T004 baseline effective count. `dEff` is the change vs baseline. New files show `n/a` as baseline.

| File | Raw | Eff | Base | dEff | File gate | Function gate |
| --- | ---: | ---: | ---: | ---: | --- | --- |
| `src/pages/Profile.tsx` | 114 | 102 | <=180 | 0 | PASS | PASS |
| `src/pages/Profile.accountSection.tsx` | 155 | 135 | <=180 | n/a | PASS | PASS |
| `src/pages/Profile.personalForm.tsx` | 157 | 143 | <=180 | n/a | PASS | PASS |
| `src/pages/Profile.accessDenied.tsx` | 25 | 21 | <=180 | n/a | PASS | PASS |
| `src/pages/members/MemberIdentityFields.tsx` | 160 | 147 | FAIL fn 96 | fixed | PASS | PASS |
| `src/pages/members/useMemberSubmit.ts` | 197 | 182 | fn 145 | -2 | PASS (<=200) | FAIL (`useMemberSubmit` 143, pre-existing) |
| `src/pages/members/memberContactSubmit.ts` (new) | 39 | 32 | n/a | n/a | PASS | PASS |
| `src/shared/phoneValidation.ts` (new) | 18 | 10 | n/a | n/a | PASS | PASS |
| `src/shared/emailNormalize.ts` (new) | 7 | 6 | n/a | n/a | PASS | PASS |
| `src/pages/leadership/leadershipAssignmentCopy.ts` (new) | 19 | 16 | n/a | n/a | PASS | PASS |
| `src/hooks/useAuth.ts` | 164 | 133 | <=200 | n/a | PASS | PASS |
| `src/components/CredentialReveal.tsx` | 98 | 81 | fn 66 | +2 | PASS | FAIL (`CredentialReveal` 68, pre-existing) |
| `src/pages/members/MemberConfirmDialogs.tsx` | 72 | 66 | <=180 | n/a | PASS | PASS |
| `src/components/LayoutNav.tsx` | 77 | 75 | <=180 | n/a | PASS | PASS |
| `src/pages/Pastors.tsx` | 381 | 355 | 354 | +1 | FAIL (pre-existing) | FAIL (pre-existing) |
| `src/pages/Elders.tsx` | 372 | 345 | 344 | +1 | FAIL (pre-existing) | FAIL (pre-existing) |
| `src/pages/Deacons.tsx` | 367 | 342 | 341 | +1 | FAIL (pre-existing) | FAIL (pre-existing) |
| `src/pages/Settings.tsx` | 780 | 707 | 744 | -37 | FAIL (pre-existing) | FAIL (pre-existing) |
| `src/pages/Profile.fields.tsx` | 37 | 29 | <=180 | n/a | PASS | PASS |
| `src/pages/Churches.tsx` | 690 | 627 | 627 | 0 | FAIL (pre-existing) | FAIL (pre-existing) |
| `src/components/ChurchCombobox.tsx` | 306 | 268 | 268 | 0 | FAIL (pre-existing) | FAIL (pre-existing) |
| `src/pages/ChurchDetail.tsx` | 168 | 167 | <=180 | n/a | PASS | PASS |
| `src/pages/ChurchDetailAssignModal.tsx` | 166 | 160 | <=180 | n/a | PASS | PASS |
| `src/pages/ChurchDetailAdminTable.tsx` | 167 | 161 | <=180 | n/a | PASS | PASS |
| `src/components/LayoutSidebar.tsx` | 53 | 48 | fn 42 | 0 | PASS | FAIL (`LayoutSidebar` 42, pre-existing) |

## Pre-existing ceiling violations: growth check

The six files flagged in `evidence/size-conformance.md` keep their status. Story work did not split them. This task fixes none of them.

- `Pastors.tsx`: 354 to 355 (+1). The added line is one import of the shared `leadershipAssignmentCopy` helpers. All other edits replace inline copy with helper calls. No function grew.
- `Elders.tsx`: 344 to 345 (+1). Same single shared-copy import. No function grew.
- `Deacons.tsx`: 341 to 342 (+1). Same single shared-copy import. No function grew.
- `Settings.tsx`: 744 to 707 (-37). `UsersPanel` fell from 265 to 228 after removal of Direct Permissions controls and dead governance copy. No function grew.
- `Churches.tsx`: 627 to 627 (0). No change.
- `ChurchCombobox.tsx`: 268 to 268 (0). No change.
- `CredentialReveal.tsx`: function 66 to 68 (+2). US3 added a clipboard-availability guard. File stays under the 180 file gate (81). The function violation pre-dates story work.
- `useMemberSubmit.ts`: function 145 to 143 (-2). File stays under the 200 `*.ts` gate (182).
- `MemberIdentityFields.tsx`: the T004 function violation (`MemberIdentityFields` 96 lines) is gone. US2 split the component. File and function gates pass.
- `LayoutSidebar.tsx`: function stays at 42. File passes.

## Java size gates per file

`Eff` uses the same blank-line and comment skip. The repo Checkstyle config sets no `FileLength`, `MethodLength`, or `LineLength` rule, so the 200/35 ceilings below come from manual measurement. Method bodies count non-blank lines between braces.

| File | Raw | Eff | File gate (200) | Longest method (body lines) | Function gate (35) |
| --- | ---: | ---: | --- | ---: | --- |
| `member/api/MemberController.java` | 186 | 155 | PASS | `handleContactValidation` 21 | PASS |
| `member/api/request/MemberRequest.java` | 55 | 38 | PASS | Record. No methods. | PASS |
| `member/application/service/MemberServiceImpl.java` | 195 | 165 | PASS | Constructor 23 | PASS |
| `pastor/application/service/PastorServiceImpl.java` | 161 | 121 | PASS | `createPastor` 17 | PASS |
| `member/application/validation/MemberContactValidator.java` (new) | 83 | 61 | PASS | `isValidPhone` 13 | PASS |
| `auth/.../config/WebSecurityConfig.java` | 92 | 83 | PASS | `securityFilterChain` 24 | PASS |

All other detected Java methods run 11 body lines or fewer.

## Touched test and E2E files

T004 excludes test files from the size pass. The repo 300-line test gate covers only feature-024 test files, not these. Full ESLint passes on all of them. Raw counts follow for traceability.

- `Profile.accessDenied.test.tsx` 111. `Profile.coverage.test.tsx` 184. `Profile.account.test.tsx` 274.
- `Members.create-outcomes-a.test.tsx` 383. `Members.create-timeout-a.test.tsx` 248. `Members.create-validation.test.tsx` 255.
- `Pastors.test.tsx` 644. `Elders.test.tsx` 667. `Deacons.test.tsx` 585.
- `Layout.test.tsx` 333. `Settings.test.tsx` 1003. `phoneValidation.test.ts` 77.
- E2E specs: `portal-ux-layout-polish` 278, `portal-ux-leadership` 181, `portal-ux-manage-users` 65, `portal-ux-member-contact` 177, `portal-ux-profile-access` 110, `portal-ux-temp-password` 242.

## Verdict

- ESLint: PASS (full `src` and all touched/new files, exit 0).
- TypeScript `tsc -b`: PASS (exit 0).
- Checkstyle plus SpotBugs: PASS for `api-service` and `auth` (exit 0, 0 violations, 0 bugs).
- New story files (`phoneValidation.ts`, `emailNormalize.ts`, `leadershipAssignmentCopy.ts`, `memberContactSubmit.ts`, `MemberContactValidator.java`): PASS all gates.
- Pre-existing violators: status unchanged. No story fix grew any over-ceiling function except `CredentialReveal` (+2 guard lines, file still passes). `Settings.tsx` shrank by 37. `MemberIdentityFields.tsx` now passes both gates. No source file changes were needed or made by this task.
