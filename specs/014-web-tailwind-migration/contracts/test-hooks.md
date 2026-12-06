# Contract: Test Hooks

**Feature**: `014-web-tailwind-migration`
**Status**: Phase 1 design contract
**Consumers**: `src/web/src/**/*.test.tsx`, `src/web/e2e/**/*.spec.ts`, `src/web/tests/**`

This contract freezes every selector that automated tests use today. Styling may change;
these hooks may not, unless an entry is explicitly marked as re-expressed with an
equivalent behavioral assertion in the same change.

## 1. Rules

1. A hook class is **unstyled**: it stays on the element as a stable marker while Tailwind
   utilities provide appearance. It may not carry CSS rules once `App.css` is deleted.
2. Hook classes are additive. Do not rename, shorten, or "clean up" them in this feature.
3. New elements must use `data-testid`; introducing new class-based selectors in tests is
   prohibited.
4. `data-testid` values and element `id`s are frozen exactly.
5. Accessible names, roles, and visible text used by `getByRole`/`getByText` are frozen.
6. No test may be skipped, deleted, or loosened. Class assertions that cannot be preserved
   must be replaced by role/testid assertions that verify the same user-visible behavior.

## 2. Hook classes

| Hook class | Where it must remain | Current consumers |
|---|---|---|
| `mf-input` | all dialog/form inputs (member, church, pastor, role, profile forms) | 17 files, E2E + unit; also used as a Playwright screenshot mask |
| `mf-dialog` | dialog container | 10 files, E2E |
| `mf-header` | dialog header region | 10 files, E2E bounding-box checks |
| `mf-footer` | dialog footer region | 9 files, E2E bounding-box checks |
| `mf-body`, `mf-field`, `mf-label`, `mf-btn`, `mf-btn-save`, `mf-btn-cancel`, `mf-close`, `mf-overlay`, `mf-spinner` | dialog internals | unit + E2E |
| `church-card` | church list/search result card | E2E live-search and accessibility specs |
| `stat-card` | dashboard counter card | E2E counter lookup |
| `stat-card-label` | dashboard counter label | E2E counter filter |
| `stat-card-value` | dashboard counter value | E2E counter read + accessibility |
| `stat-card-unavailable` | unavailable counter state | E2E availability assertions |
| `auth-form` | auth page form element | E2E auth flows |
| `spinner` | inline submit spinner | E2E auth UX |
| `alert-error`, `alert-danger`, `text-danger` | error surfaces | E2E auth error lookup (comma selector — at least one must match) |
| `loading-spinner` | shared spinner | unit |
| `skeleton` | shared skeleton | unit |
| `settings-*` (`settings-table`, `settings-table-wrap`, `settings-th-actions`) | settings tables | unit |
| `cd-*` (`cd-hero-*`, `cd-section*`) | church detail sections | unit |
| `announcement-*` | announcement cards/modals | unit |
| `perm-*` | permission tables/cards | unit |

If a surface is rebuilt with different internal markup, the hook class moves to the closest
equivalent element that preserves the same selector semantics (for example `mf-dialog`
stays on the element that contains the header and footer).

## 3. Frozen `data-testid` values

`account-profile-save`, `account-profile-section`, `auth-layout`, `confirm-cancel`,
`confirm-dialog`, `confirm-message`, `confirm-ok`, `dashboard`, `login`, `members`,
`navigate`, `onboarding`, `onboarding-step-password`, `onboarding-step-profile`,
`onboarding-success`, `person-detail`, `profile-load-error`, `profile-refresh-warning`,
`profile-save`, `searchable-select`.

New testids may be added; existing ones may not change.

## 4. Frozen element ids

Form and control ids used by unit/E2E tests:

`#login-email`, `#login-password` (auth), `#currentPassword`, `#newPassword`,
`#confirmPassword`, `#onboarding-fullName`, `#onboarding-email`,
`#member-first-name`, `#member-middle-name`, `#member-last-name`, `#member-phone`,
`#member-church-combobox`, and the remaining `#member-*` field ids.

Where an id belongs to an input wrapper, the actual `<input>`/`<select>`/`<textarea>` must
keep the id and its label association (`htmlFor`/`aria-labelledby`).

## 5. Frozen accessible contracts

- Dialogs keep `role="dialog"`/`aria-modal` and an accessible name used by
  `getByRole('dialog', { name: 'Create Church' })` and similar.
- Comboboxes keep `role="combobox"`, listbox/option roles, `aria-expanded`,
  `aria-activedescendant` semantics.
- Status/alert messages keep `role="alert"` (or the existing live-region semantics).
- Navigation keeps landmark and link roles; active item remains identifiable via
  `aria-current="page"`.
- Credential reveal keeps its toggle role, `aria-pressed`/expanded state, and accessible
  name.

## 6. Compliance evidence

- `npm run test` green with the existing 164 class-based assertions, or each changed
  assertion listed in the PR with its replacement and the behavior it now verifies.
- `npm run lint` green.
- `npm run test:e2e` green on all four browsers plus tablet/mobile projects with these hooks.
- A grep check confirms every hook class in section 2 still appears in `src/`.
