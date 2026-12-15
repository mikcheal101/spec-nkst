# Size Conformance: Portal UX Leadership Fixes (T004)

Branch: `025-portal-ux-leadership-fixes`. Date: 2026-12-14.
Scope: 21 web implementation files from `evidence/inventory.md`.
Gates: 180 lines per `*.tsx`, 200 lines per `*.ts`, 35 lines per function.
Counts use ESLint semantics. Blank lines and comments do not count.

## Command run

Run from `src/web/`:

```bash
npx eslint src/pages/Profile.tsx src/pages/Profile.accountSection.tsx \
  src/pages/Profile.personalForm.tsx src/pages/Profile.accessDenied.tsx \
  src/pages/members/MemberIdentityFields.tsx src/pages/members/useMemberSubmit.ts \
  src/hooks/useAuth.ts src/components/CredentialReveal.tsx \
  src/pages/members/MemberConfirmDialogs.tsx src/components/LayoutNav.tsx \
  src/pages/Pastors.tsx src/pages/Elders.tsx src/pages/Deacons.tsx \
  src/pages/Settings.tsx src/pages/Profile.fields.tsx src/pages/Churches.tsx \
  src/components/ChurchCombobox.tsx src/pages/ChurchDetail.tsx \
  src/pages/ChurchDetailAssignModal.tsx src/pages/ChurchDetailAdminTable.tsx \
  src/components/LayoutSidebar.tsx
```

Result: exit 0. No errors reported.

Note the gap. The repo config gates only feature-024 files. It does not gate these files yet. Only `LayoutNav.tsx` overlaps the gated set. Plain ESLint passes, but it does not prove size conformance.

## Gate verification method

Ran the same ESLint engine (`max-lines`, `max-lines-per-function`) against each file. Applied the T004 ceilings directly. Used `skipBlankLines` and `skipComments`. Results below come from that check.

## Per-file verdicts

| File | Raw lines | Effective lines | File gate | File verdict | Function verdict |
| --- | ---: | ---: | ---: | --- | --- |
| `src/pages/Profile.tsx` | 114 | <=180 | 180 | PASS | PASS |
| `src/pages/Profile.accountSection.tsx` | 134 | <=180 | 180 | PASS | PASS |
| `src/pages/Profile.personalForm.tsx` | 149 | <=180 | 180 | PASS | PASS |
| `src/pages/Profile.accessDenied.tsx` | 24 | <=180 | 180 | PASS | PASS |
| `src/pages/members/MemberIdentityFields.tsx` | 110 | <=180 | 180 | PASS | FAIL |
| `src/pages/members/useMemberSubmit.ts` | 200 | <=200 | 200 | PASS (at ceiling) | FAIL |
| `src/hooks/useAuth.ts` | 137 | <=200 | 200 | PASS | PASS |
| `src/components/CredentialReveal.tsx` | 94 | <=180 | 180 | PASS | FAIL |
| `src/pages/members/MemberConfirmDialogs.tsx` | 70 | <=180 | 180 | PASS | PASS |
| `src/components/LayoutNav.tsx` | 74 | <=180 | 180 | PASS | PASS |
| `src/pages/Pastors.tsx` | 380 | 354 | 180 | FAIL | FAIL |
| `src/pages/Elders.tsx` | 371 | 344 | 180 | FAIL | FAIL |
| `src/pages/Deacons.tsx` | 366 | 341 | 180 | FAIL | FAIL |
| `src/pages/Settings.tsx` | 818 | 744 | 180 | FAIL | FAIL |
| `src/pages/Profile.fields.tsx` | 11 | <=180 | 180 | PASS | PASS |
| `src/pages/Churches.tsx` | 690 | 627 | 180 | FAIL | FAIL |
| `src/components/ChurchCombobox.tsx` | 306 | 268 | 180 | FAIL | FAIL |
| `src/pages/ChurchDetail.tsx` | 156 | <=180 | 180 | PASS | PASS |
| `src/pages/ChurchDetailAssignModal.tsx` | 177 | <=180 | 180 | PASS | PASS |
| `src/pages/ChurchDetailAdminTable.tsx` | 165 | <=180 | 180 | PASS | PASS |
| `src/components/LayoutSidebar.tsx` | 49 | <=180 | 180 | PASS | FAIL |

## Pre-existing violations

All violations pre-date story work. No story fix has landed yet. This task changes no source file.

File-length violations (effective lines vs 180):

- `Pastors.tsx`: 354 lines. Exceeds gate by 174.
- `Elders.tsx`: 344 lines. Exceeds gate by 164.
- `Deacons.tsx`: 341 lines. Exceeds gate by 161.
- `Settings.tsx`: 744 lines. Exceeds gate by 564.
- `Churches.tsx`: 627 lines. Exceeds gate by 447.
- `ChurchCombobox.tsx`: 268 lines. Exceeds gate by 88.

Function-length violations (35-line ceiling):

- `MemberIdentityFields.tsx`: `MemberIdentityFields` runs 96 lines.
- `useMemberSubmit.ts`: `useMemberSubmit` runs 145 lines.
- `CredentialReveal.tsx`: `CredentialReveal` runs 66 lines.
- `Pastors.tsx`: `Pastors` runs 323 lines. One arrow function runs 45 lines.
- `Elders.tsx`: `Elders` runs 182 lines. One arrow function runs 51 lines. `AddElderModal` runs 139 lines.
- `Deacons.tsx`: `Deacons` runs 179 lines. One arrow function runs 51 lines. `AddDeaconModal` runs 139 lines.
- `Settings.tsx`: `Settings` runs 51 lines. `RolesPanel` runs 177 lines. `UsersPanel` runs 265 lines. `ConfigPanel` runs 82 lines. `AuditLogPanel` runs 57 lines. Two arrow functions run 58 and 57 lines.
- `Churches.tsx`: `Churches` runs 486 lines. `useFormModalFocus` runs 64 lines. `handleSubmit` runs 46 lines. Two arrow functions run 58 and 107 lines.
- `ChurchCombobox.tsx`: `ChurchCombobox` runs 253 lines.
- `LayoutSidebar.tsx`: `LayoutSidebar` runs 42 lines. Exceeds gate by 7.

## Out-of-scope items

- `src/web/src/shared/phoneValidation.ts`: file does not exist yet. Phase 2 creates it.
- `src/web/src/shared/emailNormalize.ts`: file does not exist yet. Phase 2 creates it.
- `src/web/src/styles/utilities.css`: CSS file. Line gates do not apply.
- Test files: excluded from this pass. Implementation files come first per task scope.

## Verdict

Baseline does NOT meet the size gates. 6 of 21 files fail the file-length gate. 10 of 21 files fail the function-length gate. 11 of 21 files pass both gates.

Story work must split oversized files and extract oversized functions. US4 owns Pastors, Elders, and Deacons. US5 owns Settings. US6 owns Churches, ChurchCombobox, and LayoutSidebar. US2 owns MemberIdentityFields and useMemberSubmit. US3 owns CredentialReveal. US7 removes dead code across touched files and must re-verify this evidence.
