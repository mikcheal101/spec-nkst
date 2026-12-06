# Route & Navigation Inventory (SC-013 / U4 / P3)

**Captured before conversion**: 2026-12-05 from `src/web/src/App.tsx` at `HEAD`
**Re-captured after conversion**: 2026-12-05 from the working tree

## Route entries — 27 total (22 page components)

| # | Path | Component | Guard | Priority |
|---:|---|---|---|---|
| 1 | `/` | redirect → `/login` | none | — |
| 2 | `/login` | `Login` | `PublicRoute` | P1 (US1) |
| 3 | `/forgot-password` | `ForgotPassword` | `PublicRoute` | P1 (US1) |
| 4 | `/reset-password` | `ResetPassword` | `PublicRoute` | P1 (US1) |
| 5 | `/first-login` | `FirstLogin` | `FirstLoginRoute` | P1 (US1) |
| 6 | `/onboarding` | `Onboarding` | `OnboardingRoute` | P1 (US1) |
| 7 | `/dashboard` | `Dashboard` | `Protected` | P1 (US2) |
| 8 | `/search` | `SearchResults` | `Protected` | P3 (US4) |
| 9 | `/members` | `Members` | `Protected` + `anyPermission` | P2 (US3) |
| 10 | `/admins` | `Admins` | `Protected` + `anyPermission` | P2 (US3) |
| 11 | `/announcements` | `Announcements` | `Protected` + `permission` | P3 (US4) |
| 12 | `/contributions` | `Contributions` | `Protected` + `permission` | P3 (US4) |
| 13 | `/churches` | `Churches` | `Protected` + `permission` | P2 (US3) |
| 14 | `/churches/:id` | `ChurchDetail` | `Protected` + `permission` | P2 (US3) |
| 15 | `/pastors` | `Pastors` | `Protected` + `permission` | P2 (US3) |
| 16 | `/pastors/:id` | `PastorDetail` | `Protected` + `permission` | P2 (US3) |
| 17 | `/elders` | `Elders` | `Protected` + `permission` | P2 (US3) |
| 18 | `/elders/:id` | `PersonDetail` | `Protected` + `permission` | P2 (US3) |
| 19 | `/deacons` | `Deacons` | `Protected` + `permission` | P2 (US3) |
| 20 | `/deacons/:id` | `PersonDetail` | `Protected` + `permission` | P2 (US3) |
| 21 | `/members/by-user/:userId` | `PersonDetail` | `Protected` + `anyPermission` | P2 (US3) |
| 22 | `/members/:id` | `PersonDetail` | `Protected` + `anyPermission` | P2 (US3) |
| 23 | `/projects` | `Projects` | `Protected` + `permission` | P3 (US4) |
| 24 | `/notifications` | `Notifications` | `Protected` + `permission` | P3 (US4) |
| 25 | `/settings` | `Settings` | `Protected` + `permission` | P3 (US5) |
| 26 | `/profile` | `Profile` | `Protected` | P3 (US5) |
| 27 | `*` | redirect → `/login` | none | — |

Unique page components: `Login`, `ForgotPassword`, `ResetPassword`, `FirstLogin`,
`Onboarding`, `Dashboard`, `SearchResults`, `Members`, `Admins`, `Announcements`,
`Contributions`, `Churches`, `ChurchDetail`, `Pastors`, `PastorDetail`, `Elders`,
`PersonDetail`, `Deacons`, `Projects`, `Notifications`, `Settings`, `Profile` = **22**.

## Post-migration diff (T102)

`git diff HEAD -- src/web/src/App.tsx` contains exactly two categories of change:

1. removed `import './App.css'`;
2. replaced `<div className="loading-screen">` with `<LoadingScreen>` in `PublicRoute`.

No `<Route>` element, path, element, guard, or ordering changed. `Layout.tsx` navigation
items still use the same `nav.*` translation keys and the same route targets; only the markup
and classes around them changed. **Removed destinations: 0. Removed labels: 0. Removed
content areas: 0.**

## How a missed screen fails visibly (P3)

The inventory is keyed by route entry, not by file. T102 re-runs this capture after
conversion; any route that disappears from `App.tsx`, or any nav label that disappears from
`Layout.tsx`, is a diff line in this file and blocks the release gate. The route count and the
unique-component count are both explicit, so adding or dropping a screen cannot pass silently.
