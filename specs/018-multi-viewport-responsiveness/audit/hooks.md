# Test Hook Inventory — 018 Multi-Viewport Responsiveness

Source scan covers `src/web/src`.
Production hooks are usable in Playwright viewport suites.
Test mocks exist only in Vitest files and are not present in the browser.

## Production data-testid hooks

| Hook | File | Element |
| --- | --- | --- |
| `global-search-panel` | `src/web/src/components/GlobalSearch.tsx` | Search results panel container |
| `auth-layout` | `src/web/src/components/AuthLayout.tsx` | Auth page root container |
| `account-profile-section` | `src/web/src/pages/Profile.tsx` | Account profile section |
| `account-profile-save` | `src/web/src/pages/Profile.tsx` | Account profile save button |
| `profile-save` | `src/web/src/pages/Profile.tsx` | Profile save button |
| `profile-load-error` | `src/web/src/pages/Profile.tsx` | Profile load error alert |
| `profile-refresh-warning` | `src/web/src/pages/Profile.tsx` | Profile refresh warning status |
| `onboarding-step-password` | `src/web/src/pages/Onboarding.tsx` | Onboarding password checklist item |
| `onboarding-step-profile` | `src/web/src/pages/Onboarding.tsx` | Onboarding profile checklist item |
| `onboarding-success` | `src/web/src/pages/Onboarding.tsx` | Onboarding success status |

Production `data-testid` coverage is sparse.
Most list, form, table, and dialog controls lack stable IDs.
Viewport suites must use roles and labels instead.

## Test-only data-testid mocks

These exist only in `*.test.tsx` files.
They are not rendered in production builds.
Do not use them as Playwright selectors.

| Hook | File | Element |
| --- | --- | --- |
| `dashboard`, `members`, `person-detail`, `login` | `src/web/src/App.routes.test.tsx` | Route mock containers |
| `dashboard`, `login`, `onboarding` | `src/web/src/App.test.tsx` | Route mock containers |
| `navigate` | `src/web/src/pages/FirstLogin.test.tsx`, `Onboarding.test.tsx`, `SecurityGate.test.tsx`, `ProtectedRoute.test.tsx`, `PermissionRoute.test.tsx` | Router Navigate mock |
| `confirm-dialog`, `confirm-message`, `confirm-cancel`, `confirm-ok` | `src/web/src/pages/Members.test.tsx`, `Deacons.test.tsx` | ConfirmDialog mock |
| `searchable-select`, `ss` | `src/web/src/pages/Churches.test.tsx`, `Churches.create-visibility.test.tsx`, `Churches.subchurch-admin.test.tsx` | SearchableSelect mock |
| `auth-layout` | `src/web/src/pages/Login.test.tsx`, `ForgotPassword.test.tsx`, `ResetPassword.test.tsx` | AuthLayout mock |
| `outside` | `src/web/src/shared/components/SearchableSelect.test.tsx` | Outside-click target |

## Semantic landmarks

| Hook | File | Element |
| --- | --- | --- |
| `aside#app-sidebar` | `src/web/src/components/Layout.tsx` | App sidebar container |
| `nav[aria-label="Primary"]` | `src/web/src/components/Layout.tsx` | Primary navigation |
| `header` (sticky top bar) | `src/web/src/components/Layout.tsx` | Top bar with menu, search, locale, alerts |
| `main` | `src/web/src/components/Layout.tsx` | Routed page content |
| `main[aria-labelledby="auth-page-title"]` | `src/web/src/components/AuthLayout.tsx` | Auth page content |
| `section[aria-label]` (brand panel) | `src/web/src/components/AuthLayout.tsx` | Auth marketing panel |
| `section` (account profile) | `src/web/src/pages/Profile.tsx` | Profile form section |
| `section` (search groups) | `src/web/src/pages/SearchResults.tsx` | Grouped search results |
| `section.cd-card` + `header.cd-card-header` | `src/web/src/pages/ChurchDetail.tsx` | Detail card and card header |
| `nav[aria-label="Breadcrumb"]` | `src/web/src/pages/ChurchDetail.tsx`, `PastorDetail.tsx`, `PersonDetail.tsx` | Breadcrumb trail |
| `footer` (dialog footer) | `src/web/src/pages/Announcements.tsx` | Dialog action footer |
| `header` (logged-out language) | `src/web/src/App.tsx` | Logged-out language header |

`Layout.tsx` landmarks are stable across viewports.
They suit phone bottom-bar and TV safe-area assertions.

## ARIA roles and labels

| Hook | File | Element |
| --- | --- | --- |
| `role="combobox"` | `src/web/src/components/GlobalSearch.tsx`, `ChurchCombobox.tsx`, `shared/components/SearchableSelect.tsx` | Search and select inputs |
| `role="listbox"` + `role="option"` | `src/web/src/components/GlobalSearch.tsx`, `ChurchCombobox.tsx`, `shared/components/SearchableSelect.tsx` | Result and option lists |
| `role="status"` / `aria-live="polite"` | `src/web/src/components/GlobalSearch.tsx`, `ChurchCombobox.tsx`, `LoadingScreen.tsx`, `Members.tsx`, `Admins.tsx`, `Churches.tsx`, `SearchResults.tsx`, `Onboarding.tsx`, `Profile.tsx`, `ChurchDetail.tsx` | Loading and live feedback |
| `role="alert"` | `src/web/src/pages/Profile.tsx`, `Members.tsx`, `Churches.tsx`, `SearchResults.tsx`, `Onboarding.tsx`, `FirstLogin.tsx`, `Dashboard.tsx`, `ErrorBoundary.tsx`, `CredentialReveal.tsx` | Errors and warnings |
| `role="dialog"` + `aria-modal="true"` | `src/web/src/pages/Churches.tsx`, `Admins.tsx`, `Members.tsx`, `Pastors.tsx`, `Elders.tsx`, `Deacons.tsx`, `ChurchDetail.tsx`, `PastorDetail.tsx`, `PersonDetail.tsx`, `Announcements.tsx`, `Contributions.tsx`, `Settings.tsx`, `ConfirmDialog.tsx`, `CredentialReveal.tsx` | Forms and confirmations |
| `role="toolbar"` + `aria-label="Member filters and actions"` | `src/web/src/pages/Members.tsx` | Member filter toolbar |
| `role="radiogroup"` + `role="radio"` | `src/web/src/pages/Announcements.tsx` | Priority selector |
| `role="group"` | `src/web/src/components/GlobalSearch.tsx` | Grouped search results |
| `role="img"` | `src/web/src/components/icons/IconBase.tsx` | Icon base |
| `aria-label="Clear search"` | `src/web/src/pages/Churches.tsx`, `Admins.tsx`, `Members.tsx`, `Pastors.tsx`, `ChurchDetail.tsx`, `Announcements.tsx` | Search clear buttons |
| `aria-label="First page"`, `"Previous page"`, `"Next page"`, `"Last page"` | `src/web/src/pages/Churches.tsx`, `Members.tsx`, `Admins.tsx`, `Pastors.tsx`, `Elders.tsx`, `Deacons.tsx`, `SearchResults.tsx`, `ChurchDetail.tsx`, `PastorDetail.tsx` | Pagination buttons |
| `aria-label="View"`, `"Edit"`, `"Delete"`, `"Close"`, `"Menu"`, `"Notifications"`, `"Switch language"`, `"Select language"`, `"Clear selection"` | `src/web/src/pages/Members.tsx`, `Announcements.tsx`, dialog pages, `Layout.tsx`, `LanguageSwitcher.tsx`, `SearchableSelect.tsx` | Row and chrome actions |

Dialog and pagination labels repeat across pages.
They need page-scoped queries in viewport tests.

## Stable hook classes

Useful when no role or test ID exists.
Prefer roles first. Use classes only as a fallback.

| Hook | File | Element |
| --- | --- | --- |
| `.sidebar`, `.sidebar-nav`, `.sidebar-item`, `.sidebar-overlay`, `.sidebar-open` | `src/web/src/components/Layout.tsx` | Sidebar and nav items |
| `.auth-page` | `src/web/src/components/AuthLayout.tsx` | Auth page root |
| `.members-toolbar`, `.members-touch` | `src/web/src/pages/Members.tsx` | Filter toolbar and touch targets |
| `.mf-dialog`, `.mf-close`, `.mf-field-error` | `src/web/src/pages/Members.tsx`, `Churches.tsx`, `Admins.tsx`, `Pastors.tsx`, `Elders.tsx`, `Deacons.tsx`, `PastorDetail.tsx`, `PersonDetail.tsx` | Dialog shell, close button, field error |
| `.dialog`, `.dialog-overlay`, `.dialog-actions`, `.dialog-form`, `.dialog-lg`, `.dialog-narrow`, `.dialog-wide` | `src/web/src/shared/components/ConfirmDialog.tsx`, `ChurchDetail.tsx`, `Settings.tsx`, `Contributions.tsx` | Generic dialog variants |
| `.announcement-dialog` | `src/web/src/pages/Announcements.tsx` | Announcement dialog |
| `.search-clear`, `.st-search-clear` | `src/web/src/pages/Churches.tsx`, `Admins.tsx`, `Pastors.tsx`, `ChurchDetail.tsx` | Search clear buttons |
| `.cd-breadcrumb`, `.cd-card`, `.cd-card-header` | `src/web/src/pages/ChurchDetail.tsx`, `PastorDetail.tsx` | Breadcrumb and detail card |
| `.st-page-btn` | `src/web/src/pages/ChurchDetail.tsx` | Table pager buttons |

## Gaps for viewport work

- Phone and tablet suites lack stable hooks for tables, cards, and bottom navigation.
- Dialog close buttons rely on `aria-label="Close"` and `.mf-close`.
- Row actions rely on repeated `aria-label="View"`, `"Edit"`, and `"Delete"`.
- No tier or breakpoint hook exists for 320, 768, 1280, 1440, or 3840 px checks.
- New Playwright specs should scope selectors by dialog, toolbar, or page landmark.
