# Contract: UI Surfaces, Routes, and Behavior Invariants

**Feature**: `014-web-tailwind-migration`
**Status**: Phase 1 design contract
**Source of truth**: `src/web/src/App.tsx`

## 1. Hard invariants

| Invariant | Evidence |
|---|---|
| Route paths, order, and redirects are unchanged | `src/App.routes.test.tsx` plus a route-table diff in review |
| Guard composition is unchanged (`PublicRoute`, `FirstLoginRoute`, `OnboardingRoute`, `Protected`, `SecurityGate`, `PermissionRoute`) | Route inventory below; guard unit tests |
| Permission strings are unchanged | Route inventory below |
| No request is added, removed, or reordered on any existing surface | Hook tests + E2E network assertions |
| Unauthenticated `/` and unknown paths redirect to `/login` | `App.routes.test.tsx` |
| First-login and onboarding redirects take precedence over the dashboard | Guard tests |
| Denied access keeps its existing destination and message | `PermissionRoute`/`SecurityGate` tests |

## 2. Route inventory (must not change)

| Path | Element | Guard / permission |
|---|---|---|
| `/` | redirect → `/login` | — |
| `/login` | `Login` | `PublicRoute` |
| `/forgot-password` | `ForgotPassword` | `PublicRoute` |
| `/reset-password` | `ResetPassword` | `PublicRoute` |
| `/first-login` | `FirstLogin` | `FirstLoginRoute` |
| `/onboarding` | `Onboarding` | `OnboardingRoute` |
| `/dashboard` | `Dashboard` | `Protected` |
| `/search` | `SearchResults` | `Protected` |
| `/members` | `Members` | any of `can_view_members`, `can_read_members`, `MEMBERS:VIEW`, `MEMBERS:READ` |
| `/admins` | `Admins` | any of `MEMBERS:UPDATE`, `CHURCH:UPDATE`, `CHURCHES:UPDATE`, `can_update_members`, `can_update_church` |
| `/announcements` | `Announcements` | `can_read_announcements` |
| `/contributions` | `Contributions` | `can_read_contribution` |
| `/churches` | `Churches` | `can_read_church` |
| `/churches/:id` | `ChurchDetail` | `can_view_church` |
| `/pastors` | `Pastors` | `can_read_pastor` |
| `/pastors/:id` | `PastorDetail` | `can_view_pastor` |
| `/elders` | `Elders` | `can_read_elders` |
| `/elders/:id` | `PersonDetail` | `can_view_elders` |
| `/deacons` | `Deacons` | `can_read_deacons` |
| `/deacons/:id` | `PersonDetail` | `can_view_deacons` |
| `/members/by-user/:userId` | `PersonDetail` | any of `can_view_members`, `MEMBERS:VIEW` |
| `/members/:id` | `PersonDetail` | any of `can_view_members`, `MEMBERS:VIEW` |
| `/projects` | `Projects` | `can_read_projects` |
| `/notifications` | `Notifications` | `can_read_notification` |
| `/settings` | `Settings` | `can_read_settings` |
| `/profile` | `Profile` | `Protected` |
| `*` | redirect → `/login` | — |

## 3. Surface states

Each surface must present these states with the tokens in `design-tokens.md`:

| State group | Surfaces | Requirement |
|---|---|---|
| Loading | every data surface | Skeleton/spinner in stable space; reduced-motion respected |
| Empty | members, churches, projects, announcements, notifications, search, contributions, admins | Explicit empty message; no phantom table/card |
| Error | every data surface | Alert surface + retry where it exists today |
| Validation | all forms/dialogs | Inline message, `aria-invalid`, focus to first error where it exists today |
| Scope-denied | members, churches, admins, person detail, settings | Existing banner/disabled-action behavior preserved and at least as prominent |
| Success | all mutations | Existing toast/dialog confirmation unchanged in position and copy |
| Partial data | dashboard counters, search | Per-item unavailable treatment preserved |

## 4. Reference mapping

| Reference | Governed surfaces |
|---|---|
| `001.jpeg` | Authenticated shell, dashboard KPI cards, tables, cards, badges, top bar |
| `002.jpeg` | Narrow-width composition: header, primary action prominence, quick actions, stacking order |
| `003.jpeg` | All auth/account-access surfaces: split branded panel, credential card, form and helper-link styling |

The narrow-viewport navigation pattern stays the existing overlay sidebar (spec Assumptions;
`002.jpeg`'s bottom tab bar is a mobile-app pattern, not adopted for the web shell).

## 5. Out of scope (must not appear)

- New navigation destinations (attendance, events, voting, reports, communication,
  membership as a menu group).
- A dashboard trend chart or new metrics; the existing five counters only.
- A product rename or a new logo.
- A dark-theme toggle.
- Any change to mobile (`src/mobile/`) or backend (`src/api/`).

## 6. Review checklist for each converted surface

1. Route and guard untouched.
2. All hook classes from `contracts/test-hooks.md` still present.
3. No new network request.
4. All states styled; focus-visible visible; contrast AA.
5. 1920/768/375 screenshots captured and attached to the design-review record.
6. Every visual correction logged with before/after evidence.
