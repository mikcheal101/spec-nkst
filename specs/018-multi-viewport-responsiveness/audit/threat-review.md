# Threat Review — 018 Multi-Viewport Responsiveness

Branch is `018-multi-viewport-responsiveness`.
Date is 2026-12-07.
Owner is Hirekaan Micheal Hemen.
Style is ASD-STE100.

## Scope

This change alters presentation only.
It changes CSS tokens, grids, containers, and layout variants.
It changes stacked cards, bottom bar, drawers, dialogs, and focus styles.
It does not change routes.
It does not change APIs.
It does not change auth flows.
It does not change scopes.
It does not change contracts.
It does not change test hooks.

## Trust boundaries crossed

No new trust boundary opens.
Browser to API boundary stays unchanged.
Auth service to resource service boundary stays unchanged.
No new origin opens.
No new iframe opens.
No new postMessage channel opens.
No new storage boundary opens.
No new third-party script opens.
Layout code does not parse auth tokens.
Layout code does not store credentials.
Layout code does not alter permission checks.

## Attack surface

Attack surface does not grow.
Responsive rules do not add endpoints.
Responsive rules do not add parameters.
Responsive rules do not add roles.
Responsive rules do not relax gates.
Risk is visual only.
Risk is hidden controls, clipped dialogs, obscured close buttons, and lost focus.
Mitigation is containment checks, wrap-first rules, safe-area margins, and visible focus.

## Denial regression expectation

Auth surfaces must deny identically in all new layouts.
Viewport width must not change auth decisions.
Orientation change must not change auth decisions.
Split-screen resize must not change auth decisions.
Zoom at 200% must not change auth decisions.
Long text must not change auth decisions.
Bottom bar must not bypass `SecurityGate`.
Stacked cards must not bypass `PermissionRoute`.
Compact menus must not expose gated links.
Hidden overflow must not trap close, back, or submit controls.
Denied navigation must cause zero side effects.
Denied navigation must not send mutations.
Denied navigation must not refresh tokens.
Denied navigation must not clear valid tokens.
Denied navigation must not write audit SUCCESS.

## Auth surfaces in scope

Public surfaces use `AuthLayout`.
Public surfaces are `/login`, `/forgot-password`, `/reset-password`.
Gated setup surfaces are `/first-login` and `/onboarding`.
Protected surfaces use `SecurityGate` plus `Layout`.
Permission surfaces add `PermissionRoute`.
Deep links must fail closed through `SecurityGate`.
Gated sessions must reach only the public login screen.

## Exact denial codes to assert

Assert client redirects first.
Assert backend codes second.
Assert zero side effects third.

### Client gate redirects

- Unauthenticated user on protected route redirects to `/login`.
- Missing security state redirects to `/login`.
- Gated security state (`securityStateGated` true) redirects to `/login`.
- `mustChangePassword` true redirects to `/first-login`.
- `onboardingMissing` contains `PROFILE` redirects to `/onboarding`.
- `onboardingRequired` true redirects to `/first-login`.
- `credentialState` not `ACTIVE` redirects to `/first-login`.
- Missing `permission` or `anyPermission` shows toast `Access denied` and redirects to `/dashboard`.
- Authenticated user on `/login` redirects to `/dashboard`.
- Unknown path `*` redirects to `/login`.
- Root path `/` redirects to `/login`.

### Backend denial codes

- HTTP 401 with code `AUTH_TOKEN_REVOKED` means revoked or blacklisted token.
- HTTP 401 with code `TOKEN_EXPIRED` means expired access token.
- HTTP 401 with code `AUTH_UNAUTHORIZED` means missing or invalid credential.
- HTTP 403 with code `AUTHZ_FORBIDDEN` means forbidden action.
- HTTP 403 with code `AUTH_SECURITY_STATE_REQUIRED` means gated security state.
- HTTP 403 with code `AUTH_FORBIDDEN` means governance denial.
- Audit outcome `DENIED` with matching `reasonCode` records each denial.

### Zero side effects to assert per denial

- Send no POST request.
- Send no PUT request.
- Send no PATCH request.
- Send no DELETE request.
- Send no token refresh request for gated-state denials.
- Keep `accessToken` unchanged unless refresh flow owns it.
- Keep `refreshToken` unchanged unless refresh flow owns it.
- Render no protected data component.
- Render no gated form values.
- Write no audit entry with outcome `SUCCESS`.

## Regression matrix

Run each denial at 320 px, 375 px, 768 px, 1280 px, 1440 px, 1920 px, and 3840 px.
Run each denial at 200% zoom.
Run each denial with 40% text expansion.
Run each denial after rotate and after split-screen resize.
Confirm identical redirect target at each width.
Confirm identical backend code at each width.
Confirm identical toast text for permission denial.
Confirm dialog close control stays visible.
Confirm focus stays visible after redirect.

## Verdict

PASS on design review.
Change is presentation-only.
No new trust boundary exists.
Denial behavior stays authoritative in backend and mirrored in frontend gates.
Release gate must retain Playwright denial evidence plus audit `DENIED` evidence before merge.
