# Size Remediation: Portal UX Leadership Fixes Convergence F1 (T069)

Branch: `025-portal-ux-leadership-fixes`. Date: 2026-12-14.
Scope: Constitution XII ceilings (180 lines per `*.tsx`, 200 lines per `*.ts`,
35 lines per function) on the nine web areas flagged in
`evidence/static-analysis.md` lines 21-62. CE-023-01 covers different files and
does not apply here.
Method: move-only extraction into sibling `*.ts` helper modules / split
`*.tsx` files. No rendered output, DOM structure, class names, ARIA wiring, or
control flow was changed. Counts below use the ESLint `max-lines` /
`max-lines-per-function` semantic (`skipBlankLines`, `skipComments`).

## Remediated (4 areas, all green)

| File | Before (Eff / max fn) | After (Eff / max fn) | What was extracted |
| --- | ---: | ---: | --- |
| `src/components/CredentialReveal.tsx` | 81 / `CredentialReveal` 68 | 41 / `CredentialReveal` 31 | Clipboard + expiry format moved to new `credentialClipboard.ts` (`formatCredentialExpiry`, `copyTemporaryPassword`, `handleCopyPassword`); dialog body moved to new `CredentialRevealPanel.tsx` (`CredentialRevealPanel` 34, `CredentialFields` 23, `CredentialActions` 10). Copy state machine (`copied`/`copyFailed`) is byte-identical to the original. |
| `src/components/LayoutSidebar.tsx` | 48 / `LayoutSidebar` 42 | 20 / `LayoutSidebar` 17 | Brand, nav list (with `REMOVED_ROUTES` filter), and footer moved to new `LayoutSidebarSections.tsx` (file 72; fns `visibleSidebarItems` 3, `SidebarBrand` 11, `SidebarNavList` 13, `NavLinkRow` 9, `NavLinkRowInner` 18, `SidebarFooter` 13). |
| `src/pages/members/useMemberSubmit.ts` | 182 / `useMemberSubmit` 143 | 115 / `useMemberSubmit` 33 (`toActionContext` 30) | Create/recovery/retry flows moved to new `memberSubmitCreate.ts` (file 148; `recoverTimedOutMember` 18, `validateForCreate` 17, `submitCreateFlow` 30, `runCreateGuardedFlow` 24, `retryCredentialFlow` 14); submit-action wiring moved to new `memberSubmitActions.ts` (file 59; `submitEditFlow` 12, `handleSubmitFlow` 17, `dismissOutcomeFlow` 4, `revealHiddenMemberFlow` 5). One regression caught and fixed during work: the `t` wrapper dropped interpolation options (`successIssued` name); corrected to forward `opts`. |
| `src/components/ChurchCombobox.tsx` | 268 / `ChurchCombobox` 253 | 28 / `ChurchCombobox` 14 | Keyboard contract + selection + derived view + UI-state hook moved to new `churchComboboxState.ts` (file 160; max fn `deriveComboboxView`/`handleComboboxKeyDown` 28); prop-bundle hooks moved to new `churchComboboxProps.ts` (file 87; max fn `useComboboxController` 23); dropdown menu moved to new `ChurchComboboxMenu.tsx` (file 158; fns 11-27); label/badge/input moved to new `ChurchComboboxTop.tsx` (file 109; `ComboboxInput` 35, others <=20). All class names, ARIA attributes, and focus behavior preserved verbatim. |

## Verification (remediated files)

- `npx tsc -b --force` from `src/web`: exit 0, empty log.
- `npx eslint src --max-warnings=0` from `src/web`: exit 0.
- Gate check with project ESLint semantics on all 13 new/touched files
  (`max-lines` 180 / `max-lines-per-function` 35): zero diagnostics.
- `npx vitest run` (full web suite): **220 files passed, 2139 tests passed**,
  including `CredentialReveal.test.tsx`, `LayoutSidebar.test.tsx`,
  `ChurchCombobox.test.tsx` (21 tests), `Members.outcomes-a.test.tsx`,
  `Members.create-outcomes-a.test.tsx`, and `Members.create-validation.test.tsx`.

## Left intact (5 files, need formal exception, NOT approved)

The following files were deliberately NOT split. Each is a pre-existing
violation the story did not grow (story delta <= +1 import line each, no
function grew; see `static-analysis.md` lines 52-62). Bringing any of them
under *both* gates requires decomposing page-level component functions that
span 150-340 effective lines (state, effects, handlers, and large JSX) into
10+ sub-functions across 3-5 new files each. That is a behavior-risk
rearchitecture (focus management, pagination pinning, modal state, permission
gating), not a safe move-only split, so per the task rules work stopped and
the files are left byte-identical (verified: not modified in `git status`).

| File | Eff now | Shape of the violation |
| --- | ---: | --- |
| `src/pages/Pastors.tsx` | 355 | Single `Pastors` component function (~340 lines): member search, role filter, table, pagination, create/edit modal, delete flow. Needs >= 3-file split. |
| `src/pages/Elders.tsx` | 345 | `Elders` page (~215) + `AddElderModal` function (~145); both over the function gate. Needs >= 3-file split. |
| `src/pages/Deacons.tsx` | 342 | Same shape as Elders (`Deacons` page + `AddDeaconModal` ~145). Needs >= 3-file split. |
| `src/pages/Settings.tsx` | 707 | Six large units in one file: `UsersPanel` (~240), `RolesPanel` (~195), `ConfigPanel` (~85), `AuditLogPanel` (~60), `PermissionToggles` (~34), `StepUpModal` + `Settings` shell. Even one-panel-per-file still leaves `UsersPanel`/`RolesPanel` over the file gate; needs >= 6-file split with intra-panel splits. |
| `src/pages/Churches.tsx` | 627 | `Churches` (~470) + `useFormModalFocus` (~75) + `SelectFilter`. Needs >= 4-file split with intra-component splits. |

## Draft exception request (requires owner approval, NOT granted)

> **Exception CE-025-XX (DRAFT, unapproved).** Owner: Hirekaan Micheal Hemen.
> Scope: the five files above (`Pastors`, `Elders`, `Deacons`, `Settings`,
> `Churches`) remain over Constitution XII ceilings (180/file, 35/function).
> Rationale: violations pre-date feature 025 (story delta <= +1 line each, no
> function grew); safe move-only remediation of the other four flagged areas
> is complete and proven green in this task. Risk of leaving as-is: none to
> runtime behavior; size gates stay red for these files, masking future
> growth. Risk of forcing the split now: high-touch rearchitecture of focus,
> pagination, modal, and permission logic without a dedicated test-expansion
> budget. Expiry: 2026-12-28 (two weeks) or next leadership-portal story,
> whichever is first. Remediation plan: one follow-up task per file (or per
> Elders/Deacons pair sharing a modal pattern), each with expanded component
> tests before the split, verified by the same gate (`tsc`, ESLint size
> config, full Vitest suite). Until approved, this draft grants nothing; the
> files stay flagged.

## Files changed by this task (web only, no backend, no ledger edits)

Modified: `src/web/src/components/CredentialReveal.tsx`,
`src/web/src/components/LayoutSidebar.tsx`,
`src/web/src/components/ChurchCombobox.tsx`,
`src/web/src/pages/members/useMemberSubmit.ts`.
Added: `credentialClipboard.ts`, `CredentialRevealPanel.tsx`,
`LayoutSidebarSections.tsx`, `memberSubmitCreate.ts`,
`memberSubmitActions.ts`, `churchComboboxState.ts`, `churchComboboxProps.ts`,
`ChurchComboboxMenu.tsx`, `ChurchComboboxTop.tsx`.
No commits made. ASD-STE100.
