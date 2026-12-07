# Route Inventory — 018 Multi-Viewport Responsiveness

Source is `src/web/src/App.tsx`.
`Protected` means `SecurityGate` outside `Layout`, with `PermissionRoute` added when permissions are required.
Public pages use `AuthLayout` inside the page. Protected pages use `Layout`.

## Redirects

- Path `/` redirects to `/login`. It has no page file and no layout wrapper.
- Path `*` redirects to `/login`. It has no page file and no layout wrapper.

## Public routes

- Path `/login` renders `src/web/src/pages/Login.tsx`. Its wrapper is `PublicRoute` with inner `AuthLayout`.
- Path `/forgot-password` renders `src/web/src/pages/ForgotPassword.tsx`. Its wrapper is `PublicRoute` with inner `AuthLayout`.
- Path `/reset-password` renders `src/web/src/pages/ResetPassword.tsx`. Its wrapper is `PublicRoute` with inner `AuthLayout`.

## Gated setup routes

- Path `/first-login` renders `src/web/src/pages/FirstLogin.tsx`. Its wrapper is `FirstLoginRoute` with inner `AuthLayout`. It does not use `Layout`.
- Path `/onboarding` renders `src/web/src/pages/Onboarding.tsx`. Its wrapper is `OnboardingRoute` with inner `AuthLayout`. It does not use `Layout`.

## Protected routes without permission check

- Path `/dashboard` renders `src/web/src/pages/Dashboard.tsx`. Its wrapper is `SecurityGate` plus `Layout`.
- Path `/search` renders `src/web/src/pages/SearchResults.tsx`. Its wrapper is `SecurityGate` plus `Layout`.
- Path `/profile` renders `src/web/src/pages/Profile.tsx`. Its wrapper is `SecurityGate` plus `Layout`.

## Protected routes with permission check

- Path `/members` renders `src/web/src/pages/Members.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute(anyPermission)` plus `Layout`.
- Path `/admins` renders `src/web/src/pages/Admins.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute(anyPermission)` plus `Layout`.
- Path `/announcements` renders `src/web/src/pages/Announcements.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/contributions` renders `src/web/src/pages/Contributions.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/churches` renders `src/web/src/pages/Churches.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/churches/:id` renders `src/web/src/pages/ChurchDetail.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/pastors` renders `src/web/src/pages/Pastors.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/pastors/:id` renders `src/web/src/pages/PastorDetail.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/elders` renders `src/web/src/pages/Elders.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/elders/:id` renders `src/web/src/pages/PersonDetail.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/deacons` renders `src/web/src/pages/Deacons.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/deacons/:id` renders `src/web/src/pages/PersonDetail.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/members/by-user/:userId` renders `src/web/src/pages/PersonDetail.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute(anyPermission)` plus `Layout`.
- Path `/members/:id` renders `src/web/src/pages/PersonDetail.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute(anyPermission)` plus `Layout`.
- Path `/projects` renders `src/web/src/pages/Projects.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/notifications` renders `src/web/src/pages/Notifications.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.
- Path `/settings` renders `src/web/src/pages/Settings.tsx`. Its wrapper is `SecurityGate` plus `PermissionRoute` plus `Layout`.

## Wrapper files

- `PublicRoute` is defined in `src/web/src/App.tsx`.
- `Protected` is defined in `src/web/src/App.tsx`.
- `SecurityGate` is `src/web/src/components/SecurityGate.tsx`.
- `PermissionRoute` is `src/web/src/shared/components/PermissionRoute.tsx`.
- `Layout` is `src/web/src/components/Layout.tsx`.
- `AuthLayout` is `src/web/src/components/AuthLayout.tsx`.
