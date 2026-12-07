# T001 — Primary/Blue Button Usage & Token Path Inventory

Scope: visual/IA-only baseline. Read-only audit of every primary/blue button usage and its token
path in `src/web/src`. No source files were modified to produce this file.

## 1. Canonical token definition

- `src/web/src/shared/ui/primitives.ts:2` — `buttonBase`: layout + interaction shell
  (`focus-visible:ring-accent`, `disabled:cursor-not-allowed disabled:opacity-55`).
- `src/web/src/shared/ui/primitives.ts:5` — `buttonVariants.primary`:
  `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` (solid brand fill,
  white foreground token, hover/active states; disabled + focus-visible inherited from `buttonBase`).
- **Critical finding: `buttonVariants.primary` / `buttonBase` have ZERO importers.** No page,
  dialog, or shared component imports from `shared/ui/primitives.ts` (verified by grep for
  `buttonVariants|buttonBase` — only definition site matches). Every primary button below
  inlines the accent-token classes by hand, so the token contract exists but is unenforced.

## 2. Page-level `bg-accent text-on-accent` buttons (inline token, not via primitives)

| File:line | Button | Variant/token used | States handled |
|---|---|---|---|
| `src/web/src/pages/Churches.tsx:382` | "New Church" header CTA | `border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover` | hover; focus-visible ring + disabled:opacity-55 via base prefix |
| `src/web/src/pages/Churches.tsx:655` | Church create/edit form submit (`.mf-btn-save`) | `bg-accent text-on-accent hover:bg-accent-hover` | `disabled={submitting \|\| updateMut.isPending \|\| createMut.isPending}` + disabled:opacity-55 |
| `src/web/src/pages/Members.tsx:692` | "Add Member" header CTA | `border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover` | hover; focus-visible ring; no disabled |
| `src/web/src/pages/Members.tsx:1156-1164` | Member create/edit dialog submit (`.mf-btn-save`) | `bg-accent text-on-accent hover:bg-accent-hover` | `disabled={submitting \|\| createMut.isPending \|\| updateMut.isPending}`, `aria-busy`, spinner + "Saving..." label |
| `src/web/src/pages/Admins.tsx:200` | Row "Make Admin" action | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` + `px-3 py-1.5 text-xs` | `disabled={assignMut.isPending}` + disabled:opacity-55 |
| `src/web/src/pages/Admins.tsx:243` | "Create Account" modal submit (`.mf-btn-save`) | `bg-accent text-on-accent hover:bg-accent-hover` | `disabled={registerMut.isPending}`, "Creating..." label |
| `src/web/src/pages/ChurchDetail.tsx:371` | Directory search submit | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` | `disabled={searching}` + disabled:opacity-55 |
| `src/web/src/pages/ChurchDetail.tsx:398` | Row assign action (`.btn-sm`) | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` + `px-3 py-1.5 text-xs` | `disabled={assigning === p.id \|\| (requireLinkedUser && !userId)}` |
| `src/web/src/pages/ChurchDetail.tsx:486` | Assign-admin dialog submit | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` | `disabled={saving}` |
| `src/web/src/pages/ChurchDetail.tsx:783` | "Assign Admin" header CTA | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` + `px-3 py-1.5 text-xs`, `<UserPlusIcon>` | no disabled |
| `src/web/src/pages/Pastors.tsx:167` | "Add Pastor" header CTA | `border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover`, `<PlusIcon>` | no disabled |
| `src/web/src/pages/Pastors.tsx:359` | Pastor create/edit submit (`.mf-btn-save`) | `bg-accent text-on-accent hover:bg-accent-hover` | `disabled={createMut.isPending \|\| updateMut.isPending}` |
| `src/web/src/pages/Elders.tsx:70` | "Add" header CTA | `border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover` | no disabled |
| `src/web/src/pages/Elders.tsx:293` | Directory search submit | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` + `px-3 py-1.5 text-xs`, spinner while `searching` | `disabled={searching}` |
| `src/web/src/pages/Elders.tsx:347` | Row assign action | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` + `px-3 py-1.5 text-xs` | conditional assign path |
| `src/web/src/pages/Deacons.tsx:68` | "Add" header CTA | `border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover` | no disabled |
| `src/web/src/pages/Deacons.tsx:288` | Directory search submit | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` + `px-3 py-1.5 text-xs`, spinner while `searching` | `disabled={searching}` |
| `src/web/src/pages/Deacons.tsx:342` | Row assign action | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` + `px-3 py-1.5 text-xs` | conditional assign path |
| `src/web/src/pages/Login.tsx:62` | Sign-in submit (`min-h-11 w-full`) | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` | `disabled={submitting}` + disabled:opacity-55 |
| `src/web/src/pages/FirstLogin.tsx:175` | Password-update submit (`w-full`) | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` | `disabled={submitting \|\| mutation.isPending}` |
| `src/web/src/pages/Profile.tsx:140` | Account-profile save (`account-profile-save`) | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` | `disabled={mutation.isPending}`, label swaps to `common.saving` |
| `src/web/src/pages/Profile.tsx:344` | Personal-info save (`profile-save`, `data-dirty`) | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` | `disabled={updateProfileMut.isPending \|\| !dirty}` |
| `src/web/src/pages/Profile.tsx:396` | Password change submit | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` | `disabled={changePwMut.isPending}`, label swaps to `common.saving` |

Other in-scope-surface accent buttons (same inline token, listed for completeness):
`Announcements.tsx:157,336,386`; `Contributions.tsx:57,97`; `Onboarding.tsx:187,234`;
`ForgotPassword.tsx:54`; `ResetPassword.tsx:98`; `PersonDetail.tsx:642`; `PastorDetail.tsx:324`;
`Settings.tsx:277,534,625,660,724,750,796`; `Layout.tsx:136` (active sidebar item).

## 3. Legacy `.btn-primary` pagination paths

| File:line | Usage | Token path | Verdict |
|---|---|---|---|
| `src/web/src/pages/Churches.tsx:560` | numbered page button, active → `btn btn-sm btn-primary` | **legacy class only** — no `bg-accent text-on-accent` in the active branch | DIVERGED — T013 target |
| `src/web/src/pages/Members.tsx:879` | numbered page button, active → `btn btn-sm btn-primary` | **legacy class only** — no `bg-accent text-on-accent` in the active branch | DIVERGED — T014 target |
| `src/web/src/pages/Pastors.tsx:269` | numbered page button | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` **+** `btn-primary` (dual) | accent-token correct — T015 verify-only |
| `src/web/src/pages/Elders.tsx:191` | numbered page button | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` **+** `btn-primary` (dual) | accent-token correct — T016 verify-only |
| `src/web/src/pages/Deacons.tsx:189` | numbered page button | `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong` **+** `btn-primary` (dual) | accent-token correct — T017 verify-only |
| `src/web/src/pages/ChurchDetail.tsx:156` | directory pager (`.st-page-btn`) | `border-accent bg-accent text-on-accent` on active | accent-token correct |
| `src/web/src/pages/ChurchDetail.tsx:419` | second pager (`.st-page-btn`) | `border-accent bg-accent text-on-accent` on active | accent-token correct |

All pagination buttons share `disabled={totalPages <= 1}` (+ prev/next edge guards);
none render an explicit `disabled:` foreground override beyond the base `disabled:opacity-55`.

## 4. Dialog / disclosure primary actions

- `src/web/src/shared/components/ConfirmDialog.tsx:116` — confirm button:
  non-danger branch `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong btn-primary`;
  danger branch `bg-danger-solid text-ink-inverse hover:bg-danger-solid/90 btn-danger`.
  States: `disabled={loading}`, spinner + "..." label suffix while loading; cancel button
  (`ConfirmDialog.tsx:115`) is secondary. Focus trap + Escape handling in `:25-97`.
- `src/web/src/components/CredentialReveal.tsx:87` — dismiss button:
  `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong`; no disabled state
  (dismiss always enabled); copy button (`CredentialReveal.tsx:74`) is secondary.

## 5. State-coverage summary

- Default / hover / active: covered inline everywhere via `hover:bg-accent-hover active:bg-accent-strong`
  (except `primitives.ts:5` itself, which is unused).
- Focus-visible: covered via the shared base prefix (`focus-visible:ring-accent`) on all inline buttons.
- Disabled: `disabled:opacity-55` present on all inline primary buttons; most submits wire a real
  `disabled={...isPending}` guard. Known gaps: header CTAs (Members:692, Pastors:167, Elders:70,
  Deacons:68, Churches:382, ChurchDetail:783) have no disabled state at all.
