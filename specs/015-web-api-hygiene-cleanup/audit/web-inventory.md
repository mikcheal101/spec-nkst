# Web Inventory — Layout / Page / Component Hygiene Audit (T001)

**Feature**: 015-web-api-hygiene-cleanup | **Date**: 2026-12-06 | **Scope**: `src/web/src/`, `src/web/e2e/`
**Method**: Read-only walk of source tree. No source file changed.
**Style**: ASD-STE100. Active voice. One term for one thing.

## Hygiene categories (short codes)

- `icon` — raw SVG path data or `d` attribute outside an approved icon module.
- `emblem` — ad-hoc symbol character used as an icon (`✝ × « ‹ › » ✓ ✗`).
- `duplicate-header` — more than one page `header` landmark per page per viewport, or inner `header` elements beside the shell header.
- `landmark` — missing or wrong semantic landmark (`main`, `aside`, `header`, section without label).
- `heading` — missing page `h1`, skipped level, or duplicated page-title level.
- `magic-style` — arbitrary bracket value (`w-[...]`, `text-[...]`, `bg-[#...]`, `translate-x-[...]`).
- `background-pattern` — ad-hoc gradient, dot pattern, or `linear-gradient` at call site.
- `selector` — test hook status (`data-testid` present or absent; legacy hook class used as hook).
- `legacy-hook` — obsolete styling hook class (`btn`, `mf-*`, `cd-*`, `page-title`, `sidebar-*`, `auth-*`, `search-clear`, `role-badge`, `perm-*`).

## Route list (F1 baseline coverage)

`App.tsx` declares these routes. Baseline checks cover all routes.

| Route | Page file | Shell |
|---|---|---|
| `/` → `/login` | — | none |
| `/login` | `src/web/src/pages/Login.tsx` | AuthLayout, public |
| `/forgot-password` | `src/web/src/pages/ForgotPassword.tsx` | AuthLayout, public |
| `/reset-password` | `src/web/src/pages/ResetPassword.tsx` | AuthLayout, public |
| `/first-login` | `src/web/src/pages/FirstLogin.tsx` | none (FirstLoginRoute) |
| `/onboarding` | `src/web/src/pages/Onboarding.tsx` | none (OnboardingRoute) |
| `/dashboard` | `src/web/src/pages/Dashboard.tsx` | Layout |
| `/search` | `src/web/src/pages/SearchResults.tsx` | Layout |
| `/members` | `src/web/src/pages/Members.tsx` | Layout |
| `/admins` | `src/web/src/pages/Admins.tsx` | Layout |
| `/announcements` | `src/web/src/pages/Announcements.tsx` | Layout |
| `/contributions` | `src/web/src/pages/Contributions.tsx` | Layout |
| `/churches` | `src/web/src/pages/Churches.tsx` | Layout |
| `/churches/:id` | `src/web/src/pages/ChurchDetail.tsx` | Layout |
| `/pastors` | `src/web/src/pages/Pastors.tsx` | Layout |
| `/pastors/:id` | `src/web/src/pages/PastorDetail.tsx` | Layout |
| `/elders` | `src/web/src/pages/Elders.tsx` | Layout |
| `/elders/:id` | `src/web/src/pages/PersonDetail.tsx` | Layout |
| `/deacons` | `src/web/src/pages/Deacons.tsx` | Layout |
| `/deacons/:id` | `src/web/src/pages/PersonDetail.tsx` | Layout |
| `/members/by-user/:userId`, `/members/:id` | `src/web/src/pages/PersonDetail.tsx` | Layout |
| `/projects` | `src/web/src/pages/Projects.tsx` | Layout |
| `/notifications` | `src/web/src/pages/Notifications.tsx` | Layout |
| `/settings` | `src/web/src/pages/Settings.tsx` | Layout |
| `/profile` | `src/web/src/pages/Profile.tsx` | Layout |

## Module-owner table (C2 — one owner per directory group)

| Module (directory group) | Owner role | File count* |
|---|---|---|
| App shell (`App.tsx`, `main.tsx`, `vite-env.d.ts`) | Frontend web principal | 3 |
| Layouts and shell components (`components/`) | Web architect | 6 source |
| Pages and routes (`pages/`, incl. `pages/auth/`) | Frontend web senior | 22 source |
| Shared UI components (`shared/components/`, `shared/ui/`) | UI/UX senior | 13 source |
| Shared platform (`shared/api/`, `shared/hooks/`, `shared/utils/`, `shared/i18n/`, `shared/index.ts`) | Frontend web principal | 18 source |
| State, data hooks, services (`context/`, `hooks/`, `services/`) | Frontend web senior | 22 source |
| Theme and styles (`styles/`) | UI/UX principal | 3 source |
| E2E suite (`e2e/`, incl. helpers, snapshots, evidence) | QA principal | 20 specs + 6 helpers |

\* Counts cover non-test source files. Test files (`*.test.*`) sit beside sources and use the same owner.

## App shell

| File | Kind | Plausible categories |
|---|---|---|
| `src/web/src/App.tsx` | layout | landmark, heading, selector |
| `src/web/src/main.tsx` | layout | none observed |
| `src/web/src/vite-env.d.ts` | layout | none observed |

- `App.tsx` renders all routes. It applies `Layout` to protected pages only. Public pages use `AuthLayout`. First-login and onboarding render without a shell.
- `App.tsx` injects a bare `LanguageSwitcher` for logged-out users outside any landmark.

## Layouts and shell components (`components/`)

| File | Kind | Plausible categories |
|---|---|---|
| `src/web/src/components/Layout.tsx` | layout | icon, emblem, duplicate-header, landmark, magic-style, legacy-hook |
| `src/web/src/components/AuthLayout.tsx` | layout | icon, emblem, heading, landmark, magic-style, background-pattern, selector, legacy-hook |
| `src/web/src/components/GlobalSearch.tsx` | component | magic-style, selector |
| `src/web/src/components/ChurchCombobox.tsx` | component | emblem, magic-style, legacy-hook |
| `src/web/src/components/CredentialReveal.tsx` | component | landmark |
| `src/web/src/components/SecurityGate.tsx` | component | landmark |

- `Layout.tsx` owns the single app `header`, one `aside` sidebar, and one `main`. It also owns the `NavIcon` set: 14 named icons whose vector data lives as raw `path`/`rect`/`circle`/`line` strings in `iconPaths`. No icon carries a label. Only decorative use sets `aria-hidden`.
- `Layout.tsx` renders a `✝` emblem in the brand block. It renders two extra raw SVG icons inline (globe, chevron) in the language control.
- `Layout.tsx` uses magic values (`text-[10px]`, `tracking-[0.25em]`, `max-h-[420px]`, `top-[calc(100%+4px)]`) and legacy hook classes (`layout`, `sidebar`, `sidebar-open`, `sidebar-overlay`, `sidebar-brand`, `sidebar-nav`, `sidebar-item`, `sidebar-footer`, `active`).
- `AuthLayout.tsx` stores 6 feature icons as raw `d` strings in a `features` array. Each renders through `<path d={feature.icon} />` with `aria-hidden`. No typed icon module exists.
- `AuthLayout.tsx` renders a `✝` emblem twice (panel medallion, card header). It uses an `h1` plus an `h2` title. Its two content `section` elements carry no `main` landmark and no labels.
- `AuthLayout.tsx` carries a dot-matrix background pattern in a bracket class (`[background-image:radial-gradient(...)]`, `[background-size:18px_18px]`). It uses magic values (`text-[11px]`, `tracking-[0.32em]`). It carries legacy hooks (`auth-page`, `auth-card`, `auth-header`, `auth-cross`). Its root sets `data-testid="auth-layout"`.
- `GlobalSearch.tsx` sets correct `combobox`, `listbox`, `option`, and `aria-hidden` group labels. It uses one magic value (`max-h-[420px]`). It sets no `data-testid`.
- `ChurchCombobox.tsx` renders a `×` emblem for the clear control. It uses magic values and `!`-forced overrides (`rounded-[10px]!`, `max-h-[280px]!`, `color-mix` brackets). It sets correct `combobox`/`listbox`/`option` roles.
- `CredentialReveal.tsx` uses `role="dialog"` with `aria-labelledby`. No icon or magic style observed.

## Pages and routes (`pages/`)

All protected pages render inside the `Layout` shell header. Most pages therefore inherit the shell `header` landmark. Inner `header` elements below create `duplicate-header` findings.

| File | Kind | Plausible categories |
|---|---|---|
| `src/web/src/pages/Login.tsx` | page | heading, selector, legacy-hook |
| `src/web/src/pages/ForgotPassword.tsx` | page | heading, selector, legacy-hook |
| `src/web/src/pages/ResetPassword.tsx` | page | heading, selector, legacy-hook |
| `src/web/src/pages/FirstLogin.tsx` | page | heading, selector |
| `src/web/src/pages/Onboarding.tsx` | page | selector, magic-style |
| `src/web/src/pages/Dashboard.tsx` | page | icon, heading, magic-style, selector |
| `src/web/src/pages/SearchResults.tsx` | page | emblem, heading, magic-style, selector, legacy-hook |
| `src/web/src/pages/Members.tsx` | page | heading, magic-style, selector, legacy-hook |
| `src/web/src/pages/Admins.tsx` | page | emblem, heading, magic-style, selector, legacy-hook |
| `src/web/src/pages/Announcements.tsx` | page | duplicate-header, heading, magic-style, background-pattern, selector, legacy-hook |
| `src/web/src/pages/Contributions.tsx` | page | heading, magic-style, selector |
| `src/web/src/pages/Projects.tsx` | page | emblem, heading, magic-style, selector |
| `src/web/src/pages/Churches.tsx` | page | icon, emblem, duplicate-header, heading, magic-style, selector, legacy-hook |
| `src/web/src/pages/ChurchDetail.tsx` | page | duplicate-header, heading, landmark, magic-style, selector, legacy-hook |
| `src/web/src/pages/Pastors.tsx` | page | emblem, heading, magic-style, selector, legacy-hook |
| `src/web/src/pages/PastorDetail.tsx` | page | duplicate-header, heading, landmark, magic-style, legacy-hook |
| `src/web/src/pages/Elders.tsx` | page | emblem, heading, magic-style, selector, legacy-hook |
| `src/web/src/pages/Deacons.tsx` | page | emblem, heading, magic-style, selector, legacy-hook |
| `src/web/src/pages/PersonDetail.tsx` | page | heading, landmark, magic-style, background-pattern, selector |
| `src/web/src/pages/Notifications.tsx` | page | heading, selector |
| `src/web/src/pages/Settings.tsx` | page | heading, magic-style, selector, legacy-hook |
| `src/web/src/pages/Profile.tsx` | page | heading, magic-style, selector |

Detail notes:

- Auth pages (`Login`, `ForgotPassword`, `ResetPassword`) render inside `AuthLayout` and supply only the `h2` title. Tests locate them through `data-testid="auth-layout"`. No production `data-testid` on inputs observed.
- `FirstLogin.tsx` and `Onboarding.tsx` render without shell landmarks. `Onboarding.tsx` sets `data-testid` values (`onboarding-step-password`, `onboarding-step-profile`, `onboarding-success`).
- `Dashboard.tsx` uses `h2` as the page title. No `h1` exists in the shell. It formats a `legacy` variable and may need a rename during cleanup.
- `SearchResults.tsx` uses `h2` as the page title. It renders `‹`/`›` emblem buttons for paging. It uses `rounded-[8px]` magic values.
- `Members.tsx` uses `h2.page-title` as the page title. It carries `mf-*` dialog hook classes. Production `data-testid` coverage is absent. Tests query `mf-*` classes and text.
- `Admins.tsx` uses `h2.page-title`. It carries a full `mf-overlay`/`mf-dialog`/`mf-header`/`mf-body`/`mf-footer`/`mf-input`/`mf-close` hook set. Tests query those hooks directly.
- `Announcements.tsx` uses `h2.page-title` and renders two inner card `header` elements beside the shell header. It uses `linear-gradient` avatar backgrounds at call sites.
- `Contributions.tsx` uses `h2.page-title`. No inner header observed.
- `Projects.tsx` uses `h2` page title. It renders `✓ Approve` and `✗ Reject` emblem text on action buttons. It uses hardcoded hex fills (`bg-[#2e7d32]!`, `bg-[#c62828]!`).
- `Churches.tsx` is the largest page. It defines 13 inline SVG icons (`IconPlus`, `IconSearch`, `IconX`, `IconEye`, `IconEdit`, `IconTrash`, `IconShield`, `IconClose`, `IconChevron`, `IconCheck`, plus globe and location icons) as raw vector data. It renders `« ‹ › »` paging emblems. It uses `h2.page-title` with no page `h1`. It carries `mf-*` dialog hooks plus `search-clear`. It uses many magic values (`w-[110px]`, `rounded-[6px]`, `min-w-[200px]`, `max-w-[320px]`, `w-[44px]`, `rounded-[12px]`, `w-[28px]`, `color-mix` brackets) and `linear-gradient` avatar fills.
- `ChurchDetail.tsx` renders a clickable card `header` with `role="button"` plus a hero `header` with an `h1`. The clickable header pattern needs landmark review. It carries `cd-card-header`, `cd-card-title`, `cd-hero`, `cd-hero-title` hooks.
- `Pastors.tsx` uses `h2.page-title`. It renders `« ‹ › »` paging emblems and `role-badge` hooks.
- `PastorDetail.tsx` renders two hero `header` elements and an `h1`. It carries `cd-hero` hooks. One `h2` covers the not-found state only.
- `Elders.tsx` and `Deacons.tsx` mirror each other. Each uses `h2.page-title`, `« ‹ › »` paging emblems, `linear-gradient` avatar fills, `mf-dialog` hooks, and spinner brackets (`w-[14px]`, `border-[color:...]`, `animate-[spin...]`).
- `PersonDetail.tsx` mixes `h1` (two variants) with `h2` section titles. It uses `max-w-[960px]`, `rounded-[10px]`, `w-[48px]`, `h-[1px]`, `text-[0.8125rem]`, and `linear-gradient` avatar fills. A `h-[5px]` status dot uses inline style.
- `Notifications.tsx` uses `h2.page-title`. No icon or magic style observed at call site.
- `Settings.tsx` uses `h2.page-title`. It uses `translate-x-[18px]`, `max-h-[420px]!`, `max-w-[320px]`, `max-w-[180px]`, and `w-[18px]! h-[18px]!` overrides on revoke buttons. It carries `perm-*` hooks.
- `Profile.tsx` uses `h2.page-title`. It sets production `data-testid` values (`account-profile-section`, `account-profile-save`, `profile-load-error`, `profile-refresh-warning`, `profile-save`). It uses `w-[80px]` avatar magic values.

## Shared UI components (`shared/components/`, `shared/ui/`)

| File | Kind | Plausible categories |
|---|---|---|
| `src/web/src/shared/components/ConfirmDialog.tsx` | component | heading, selector |
| `src/web/src/shared/components/DataTable.tsx` | component | selector, legacy-hook |
| `src/web/src/shared/components/ErrorBoundary.tsx` | component | heading |
| `src/web/src/shared/components/LanguageSwitcher.tsx` | component | icon |
| `src/web/src/shared/components/LoadingScreen.tsx` | component | none observed |
| `src/web/src/shared/components/LoadingSpinner.tsx` | component | magic-style |
| `src/web/src/shared/components/PermissionRoute.tsx` | component | landmark |
| `src/web/src/shared/components/ProtectedRoute.tsx` | component | landmark |
| `src/web/src/shared/components/SearchableSelect.tsx` | component | emblem, selector |
| `src/web/src/shared/components/Skeleton.tsx` | component | magic-style |
| `src/web/src/shared/components/index.ts` | theme | none observed |
| `src/web/src/shared/ui/cx.ts` | theme | none observed |
| `src/web/src/shared/ui/primitives.ts` | theme | magic-style, legacy-hook |

- `ConfirmDialog.tsx` uses `h3` for the dialog title with `aria-labelledby`. No `data-testid` on buttons observed.
- `DataTable.tsx` renders paging controls. Tests locate controls by text, not identifiers.
- `ErrorBoundary.tsx` renders a bare `h2` fallback with no landmark context.
- `LanguageSwitcher.tsx` renders two inline raw SVG icons (globe, chevron) with no text alternative and no `aria-hidden`.
- `SearchableSelect.tsx` renders a `×` emblem for the clear control. It sets correct `combobox`/`listbox`/`option` roles.
- `primitives.ts` defines shared button and input compositions. Call sites duplicate the same long composition strings instead of reusing them, and append `btn`, `btn-sm`, `btn-outline`, `btn-primary`, `btn-danger` legacy classes.

## Shared platform (`shared/api/`, `shared/hooks/`, `shared/utils/`, `shared/i18n/`)

| File | Kind | Plausible categories |
|---|---|---|
| `src/web/src/shared/api/apiClient.ts` | component | none observed |
| `src/web/src/shared/api/index.ts` | component | none observed |
| `src/web/src/shared/hooks/index.ts` | component | none observed |
| `src/web/src/shared/hooks/useApi.ts` | component | none observed |
| `src/web/src/shared/utils/error.ts` | component | none observed |
| `src/web/src/shared/utils/permissions.ts` | component | legacy-hook |
| `src/web/src/shared/utils/profile.ts` | component | none observed |
| `src/web/src/shared/utils/securityState.ts` | component | none observed |
| `src/web/src/shared/utils/swal.ts` | component | icon |
| `src/web/src/shared/i18n/i18n.ts` | theme | none observed |
| `src/web/src/shared/i18n/en.json` | theme | none observed |
| `src/web/src/shared/i18n/es.json` | theme | none observed |
| `src/web/src/shared/i18n/fr.json` | theme | none observed |
| `src/web/src/shared/i18n/ha.json` | theme | none observed |
| `src/web/src/shared/i18n/ig.json` | theme | none observed |
| `src/web/src/shared/i18n/tiv.json` | theme | none observed |
| `src/web/src/shared/i18n/yo.json` | theme | none observed |
| `src/web/src/shared/index.ts` | theme | none observed |

- `permissions.ts` normalizes `legacyAlias` permission inputs. The alias path stays in active use and blocks hook removal until unified.
- `swal.ts` stores two raw SVG strings (`checkIcon`, `xIcon`) as HTML literals outside any icon module.
- The seven locale files carry multi-locale strings. French uses `« »` as quotation punctuation, not as icon emblems. No action needed there.

## State, data hooks, services (`context/`, `hooks/`, `services/`)

Out of hygiene scope for markup rules. Listed for ownership only. No layout, page, or theme finding applies.

| Files | Kind |
|---|---|
| `src/web/src/context/AuthContext.tsx` | component |
| `src/web/src/hooks/queryInvalidation.ts`, `useAnnouncements.ts`, `useApi.ts`, `useAuth.ts`, `useBodyScrollLock.ts`, `useChurches.ts`, `useConfig.ts`, `useContributions.ts`, `useDashboard.ts`, `useFeatureFlag.ts`, `useGlobalSearch.ts`, `useNotifications.ts`, `usePeople.ts`, `useRoles.ts`, `useSecurityState.ts`, `useWorkflows.ts` | component |
| `src/web/src/services/api.ts` | component |

- `services/api.ts` contains `Legacy` comments and `legacy` payload fallbacks. Backend-convention work owns those, not web hygiene.

## Theme and styles (`styles/`)

| File | Kind | Plausible categories |
|---|---|---|
| `src/web/src/styles/theme.css` | theme | none observed |
| `src/web/src/styles/base.css` | theme | legacy-hook |
| `src/web/src/styles/index.css` | theme | none observed |

- `theme.css` defines the canonical token set (nav, accent, page, surface, line, ink, success, warning, danger, info, radius, shadow). No literal color outside this file is permitted.
- `base.css` holds base styles. `legacy-removal.test.ts` gates removal of `App.css` and legacy root `index.css` imports.
- `index.css` only imports theme and base layers.

## E2E suite (`e2e/`)

| File group | Kind | Notes |
|---|---|---|
| 20 `*.spec.ts` files (auth, members, churches, hierarchy, permissions, search, design-system, responsive, governance) | test | Selector risk: specs locate elements by text and legacy hooks. Baseline covers all routes. |
| `e2e/helpers/` (axe, profile, rate-limit, scoping, search, timing) | test | Shared helpers for accessibility and scoping checks. |
| `e2e/*.spec.ts-snapshots/` (church-hierarchy-admin: 48 PNG, design-system: 28 PNG) | test | Visual evidence. Critical-journey snapshots live here. |
| `e2e/evidence/`, `e2e/screenshots/` | test | Latency JSON evidence and manual screenshots. |

E2E spec files inventoried:

- `accessibility-responsive.spec.ts`, `auth-lifecycle.spec.ts`, `auth-ux.spec.ts`
- `church-admin-member-scoping.spec.ts`, `church-hierarchy-admin.spec.ts`
- `church-search-live-sync.accessibility.spec.ts`, `church-search-live-sync.spec.ts`
- `church-selector-performance.spec.ts`, `design-system.spec.ts`
- `login-debug.spec.ts`, `member-onboarding-hardening.spec.ts`
- `members-announcements-users-governance.spec.ts`, `permission-propagation.spec.ts`
- `profile-cross-stack.spec.ts`, `profile-hydration-persistence.spec.ts`, `profile-save-errors.spec.ts`
- `sc-008-add-member-first-attempt.spec.ts`, `search-latency.spec.ts`
- `super-admin-governance.spec.ts`, `super-admin-safeguards.spec.ts`

## Counts

- Non-test source files in `src/web/src`: ~75 (3 app shell, 6 components, 22 pages, 13 shared UI, 18 shared platform, 22 state/hooks/services counting `useApi.ts`, 3 styles; `pages/auth/` holds 1 test only).
- Test files beside sources (`*.test.*`): ~100. Tests rely on legacy hooks (`mf-*`, `btn-*`) and text queries. Few production `data-testid` values exist.
- E2E specs: 20. E2E helpers: 6. Snapshot PNG files: ~76 plus evidence JSON.

## Large or surprising areas

1. `Churches.tsx` is the largest single hygiene surface. It holds 13 inline SVG icons, paging emblems, `mf-*` hooks, duplicated button compositions, and many bracket values. It needs split ownership attention within the pages module.
2. `Layout.tsx` already centralizes 14 nav icons as data, but the data is raw vector strings, not typed components. The typed icon module can absorb this record directly.
3. `AuthLayout.tsx` duplicates the same icon problem with 6 feature icons and adds the only dot-matrix background pattern in the tree.
4. No page except detail pages renders an `h1`. All list pages use `h2.page-title`. Heading repair touches every page at once.
5. `swal.ts` hides raw SVG inside a utility file, outside `components/`. Icon scans must cover `shared/utils/`.
6. `Elders.tsx` and `Deacons.tsx` are near-duplicates (same paging, dialog, avatar, spinner patterns). One remediation pattern covers both.
7. `Projects.tsx` is the only file with hardcoded hex colors (`#2e7d32`, `#c62828`) and `✓`/`✗` emblems on buttons.
8. Snapshot volume is large (church-hierarchy-admin and design-system PNG sets across 4 browsers × 3 viewports). Visual parity work must target critical journeys only, not the full matrix.
