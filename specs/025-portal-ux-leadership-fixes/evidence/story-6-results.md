# Story 6 Results: Clean Portal Layout and Control Polish (US6)

**Feature**: `specs/025-portal-ux-leadership-fixes/spec.md`
**Branch**: `025-portal-ux-leadership-fixes`
**Date**: 2026-12-14
**Tasks**: T048 to T059
**Method**: Tests first. Each new test failed before the fix and passed after it.

## Task Outcomes

| Task | Change | Result |
|------|--------|--------|
| T048 | New US6 block in `src/web/src/components/Layout.test.tsx`. Covers the card-no-ring guard, the 24px tab gap, the inline clear button, and legacy route removal. | 4 new tests failed before the fix. 32 of 32 pass after it. |
| T049 | New sweep in `src/web/e2e/portal-ux-layout-polish.spec.ts`. Covers FR-004 to FR-013 on desktop and 375px width. | Spec collected 32 entries (8 tests times 4 projects). 8 of 8 pass on chromium. 8 of 8 pass on firefox. |
| T050 | `src/web/src/styles/utilities.css` gains a `.card-no-ring` guard and a 24px rule for the account profile section. No card markup changed shape. | Pass. |
| T051 | `src/web/src/pages/Profile.fields.tsx` gains `ClearFieldButton`. It sits inside the right edge of the input. It has a 36px hit target and an accessible name. It renders null when the field holds no value. | Pass. Unit tests cover show, hide, position, size, and no centered control. |
| T052 | `src/web/src/pages/Churches.tsx` uses `ChurchIcon` in the modal badge, the Church Details header, the name field, and the empty state. Zero `FacebookBrandIcon` uses remain. The header title uses an inline flex row. Church cards carry `card-no-ring`. | Pass. 78 Churches tests still pass. |
| T053 | `src/web/src/components/ChurchCombobox.tsx` menu uses `z-50`, an opaque surface, dark text, and a `parent-church-menu` hook. The selected option gains a distinct tint. The loading state uses dark text. | Pass. 38 related tests still pass. |
| T054 | `src/web/src/pages/ChurchDetail.tsx` owns the breadcrumb now. Back arrow, Churches link, separator, and name sit in one `flex-nowrap` centered row with no wrap. | Pass. |
| T055 | The search icon fix lives with its component in `src/web/src/pages/ChurchDetailAdminTable.tsx`. The icon sits in an absolute left slot inside the input. The input uses `pl-9` so text never slides under the icon. | Pass. Deviation from the task text is recorded below. |
| T056 | `src/web/src/pages/ChurchDetailAssignModal.tsx` dialog uses `max-w-2xl` (672px) with responsive padding and scroll for short screens. Filters stack in a column at 375px width. The unused breadcrumb definition left the file. | Pass. File holds 166 lines. |
| T057 | `src/web/src/pages/ChurchDetailAdminTable.tsx` aligns row action buttons with `justify-end` under the right-aligned ACTIONS header. The shared hook is `cd-row-actions`. Cards carry `card-no-ring`. | Pass. 151 related detail tests still pass. |
| T058 | `src/web/src/components/LayoutSidebar.tsx` filters `/admins` and `/invite-admin` from rendered items. Legacy routes fall through the App catch-all to a valid view. | Pass. Unit and route tests confirm zero admins surfaces. |
| T059 | Targeted Vitest, type check, lint, and Playwright runs. This file records the outcome. | Pass. See gates below. |

## Targeted Gates

- Vitest: 316 tests pass across Layout (32), ChurchCombobox plus LayoutSidebar plus App routes (38), Churches (78), ChurchDetail suites (151), and Profile (17). Zero fail.
- TypeScript: `tsc --noEmit` exits 0.
- ESLint: touched files and the new spec exit 0 with zero warnings.
- Playwright: 8 of 8 pass on chromium. 8 of 8 pass on firefox. The sweep covers default desktop width and 375px width with zero horizontal overflow.
- Size: each touched `*.tsx` file holds 180 lines or fewer. Each new function holds 35 lines or fewer. `Churches.tsx` and `ChurchCombobox.tsx` keep pre-existing length. Edits there stay surgical.

## Success Criteria

- SC-002: Pass. Cards carry `card-no-ring`. The guard blocks outer focus rings. Inputs and buttons keep their own focus rings.
- SC-003: Pass. The account profile section keeps a 24px top margin below the tab pill bar on desktop and 375px width.
- SC-004: Partial. `ClearFieldButton` exists in `Profile.fields.tsx` and passes unit tests. Page-level adoption in `Profile.accountSection.tsx` and `Profile.personalForm.tsx` belongs to US1 files, so this story does not touch them. Zero centered clear links show on the personal tab. The centered Clear buttons in the account section need US1 adoption of the new control.
- SC-005: Pass. Zero Facebook icons remain in `Churches.tsx`. The church icon sits inline with Church Details.
- SC-006: Pass. The ChurchCombobox menu is opaque with dark text and stays at `z-50` above the modal footer.
- SC-007: Pass. Breadcrumb parts share one horizontal centerline. Measured center delta stays at or below 2px.
- SC-008: Pass. The search icon sits inside the input border at the left edge with no text overlap on desktop and 375px width.
- SC-009: Pass. The Assign Sub-Church Administrator dialog measures 672px on desktop. Filters and the results table keep clean space. Filters stack at 375px with no horizontal overflow.
- SC-012: Pass. Row action buttons sit directly below the ACTIONS header with zero drift on desktop and 375px width.
- SC-013: Pass. The sidebar shows zero Admins entries on desktop and 375px width. `/admins` and `/invite-admin` leave the dead path and land on a valid view.

## Deviations and Follow-ups

- T055 names `ChurchDetail.tsx`. The search field component lives in `ChurchDetailAdminTable.tsx`. The fix landed with its component. Both files belong to this story.
- The Create Church modal Parent Church control is `SearchableSelect`. That file sits outside this story. It keeps its current behavior. Its owner can copy the T053 pattern (opaque menu, high layer, readable states).
- The 375px evidence comes from the in-spec mobile test on chromium and firefox. It asserts one-line breadcrumb, inside-input icon, no page overflow, and sidebar state.

## SC-004 Close-out (2026-12-14)

- Status changes from Partial to Pass. Page-level adoption now exists.
- `Profile.accountSection.tsx` uses `ClearFieldButton` in each account field. Each input wraps in a relative box. Each input uses `pr-9`. Each button sits at the right edge. Each button uses `h-9` and `w-9`. Each button uses `Clear Full name`, `Clear Email`, or `Clear Phone number` as its name. Zero centered `Clear` links remain. The incomplete state disables each button.
- `Profile.personalForm.tsx` uses `ClearFieldButton` in each editable personal field. Each input uses `pl-9` and `pr-9`. Each button sits inside the icon wrap. The username row keeps no clear button. The clear action empties the field, marks the form dirty, and clears the field error.
- `Profile.fields.tsx` accepts an optional `disabled` flag. The flag preserves the incomplete-state rule. The component still returns null when the field holds no value.
- Tests: `Profile.account.test.tsx` queries buttons by accessible name. One new test asserts trailing position, hit size, relative wrapper, `pr-9`, and zero centered links. All Profile suites pass. `Layout.test.tsx` still passes. Type check passes. ESLint passes on touched files.
- Files respect ceilings. Each touched `*.tsx` file holds 180 lines or fewer. Each function holds 35 lines or fewer.
