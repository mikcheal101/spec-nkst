# T002 — data-testid & Layout-Hook Inventory (diff baseline for T047)

Scope: in-scope screens + shared components they render. **Do not modify hooks listed here** —
this file is the diff baseline for T047. Verbatim hook values as found in source on 2026-12-06.

## Per-screen hook lists (verbatim)

### `src/web/src/pages/Profile.tsx` — 5 hooks (ONLY in-scope page with hooks)

| Line | Hook (verbatim) |
|---|---|
| `Profile.tsx:93` | `data-testid="account-profile-section"` (`<section>`, account profile block) |
| `Profile.tsx:140` | `data-testid="account-profile-save"` (`<button type="submit">`, account save) |
| `Profile.tsx:291` | `data-testid="profile-load-error"` (`<div role="alert">`, profile load error) |
| `Profile.tsx:338` | `data-testid="profile-refresh-warning"` (`<div role="status">`, refresh warning) |
| `Profile.tsx:344` | `data-testid="profile-save"` + `data-dirty={'true'\|'false'}` (`<button type="submit">`, personal-info save) |

### `src/web/src/pages/ChurchDetail.tsx` — (none)

No `data-testid` in page source (verified by grep — zero matches). Stable layout hooks present
(non-testid selectors tests/E2E may rely on — also frozen): `.st-page-btn` (pagers, lines 150,156,159,
413,419,422), `.st-search-clear` (114), `.cd-add-btn` (46), `.cd-breadcrumb-link` (716), `.btn-sm` (398).

### `src/web/src/pages/Members.tsx` — (none)

No `data-testid` in page source (zero matches). Stable layout hooks: `.pagination` wrapper,
`.btn .btn-sm .btn-primary/.btn-outline` (872,873,879,882,883), `.btn-icon` row actions (825,829),
`[data-tooltip]` (825,829), `.mf-footer/.mf-btn/.mf-btn-save/.mf-btn-cancel` dialog footer
(1154,1155,1156), `.mf-close` (966), `.mf-spinner` (1163), `[aria-label]` pager nav buttons
(872,873,882,883), `[data-testid]` **only inside test mocks** (`Members.test.tsx:72-76`
`confirm-dialog/confirm-message/confirm-cancel/confirm-ok` — test-local, not production hooks).

### `src/web/src/pages/Admins.tsx` — (none)

No `data-testid` in page source (zero matches). Stable layout hooks: `.mf-overlay/.mf-dialog/
.mf-header/.mf-form/.mf-body/.mf-field/.mf-input/.mf-footer/.mf-btn/.mf-btn-save/.mf-btn-cancel`
(create-account modal, 214-245), `.mf-close` (227), `.search-clear` (124).

### `src/web/src/pages/Churches.tsx` — (none)

No `data-testid` in page source (zero matches). Stable layout hooks: `.pagination .btn-primary`
(active page; asserted by `Churches.test.tsx:537`), `.btn .btn-sm .btn-outline`, `.search-clear`
(401), `.mf-close/.mf-footer/.mf-btn/.mf-btn-save/.mf-btn-cancel` (586,654,655).

## Shared components rendered by in-scope screens (production source hooks)

| Component | Hook (verbatim) | Notes |
|---|---|---|
| `src/web/src/components/AuthLayout.tsx:36` | `data-testid="auth-layout"` | wraps Login/FirstLogin/ForgotPassword/ResetPassword |
| `src/web/src/components/GlobalSearch.tsx:92` | `data-testid="global-search-panel"` | global header search |
| `src/web/src/pages/Onboarding.tsx:153` | `data-testid="onboarding-step-password"` | onboarding stepper (not in-scope screen, listed for completeness) |
| `src/web/src/pages/Onboarding.tsx:160` | `data-testid="onboarding-step-profile"` | onboarding stepper |
| `src/web/src/pages/Onboarding.tsx:179` | `data-testid="onboarding-success"` | onboarding success frame |
| `ConfirmDialog` (`shared/components/ConfirmDialog.tsx`) | (none in prod source) | `confirm-dialog/confirm-cancel/confirm-ok` testids exist **only** in per-page test mocks (`Deacons.test.tsx:34-38`, `Members.test.tsx:72-76`); prod dialog hooks are classes `.dialog-overlay/.dialog/.dialog-actions/.btn-primary/.btn-danger` |
| `CredentialReveal` (`components/CredentialReveal.tsx`) | (none) | prod hook is class `.credential-reveal` |
| `SearchableSelect` (`shared/components/SearchableSelect.tsx`) | (none in prod source) | `searchable-select`/`ss` testids exist only in test mocks (`Churches.test.tsx:55,469,484`, `Churches.create-visibility.test.tsx:54`); prod hooks are `.searchable-select-option/.selected` |

## T047 diff procedure

Re-run `grep -rn 'data-testid' src/web/src/pages/Profile.tsx src/web/src/pages/ChurchDetail.tsx
src/web/src/pages/Members.tsx src/web/src/pages/Admins.tsx src/web/src/pages/Churches.tsx
src/web/src/shared/components/ src/web/src/components/` and diff the hook set against the lists
above. Any added/removed/renamed hook = T047 failure.
