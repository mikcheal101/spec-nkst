# Contract: Component Interfaces (Portal UX and Layout Fixes)

**Feature**: `023-portal-ux-layout-fixes`
**Date**: 2026-12-13
**Language rule**: ASD-STE100.

## OnboardingStepper (NEW, WS-A)

- **Props**: `steps: Array<{ id: string; label: string; state: 'completed' | 'active' | 'pending' }>`.
- **Renders**: horizontal progress bar plus one indicator per step. `aria-current="step"` on active step. Text announces "Step X of Y".
- **Rules**: No raw Unicode emojis. Icons from approved primitives. Zero overflow at 375 px.
- **SC-002 check**: Playwright opens `/onboarding` at 1920 px, 768 px, and 375 px. The DOM shows one completed step. The DOM shows one active step. The DOM shows `aria-current="step"`. The DOM shows "Step X of Y". No manual study decides the result.

## RefreshFailureBanner action (CHANGED, WS-A, in FirstLogin view)

- **Props**: `onSignInAgain: () => void`. Uses locale key `firstLogin.signInAgainAction`.
- **Behavior**: Clears access and refresh tokens. Navigates to `/login`. Safe on empty tokens. Safe on double activation.
- **Contract test location**: `src/web/e2e/` holds the canonical contract test for this behavior.
- **Timing rule**: The Playwright journey asserts navigation to `/login` within 10 seconds of activation.
- **Rules**: Visible focus indicator. WCAG 2.1 AA contrast. `role="alert"` region keeps existing message.
- **Style scope**: Button styles live inline in the FirstLogin view part. No separate style file exists.

## DashboardFallback (NEW, WS-B, `src/web/src/pages/DashboardFallback.tsx`)

- **Props**: `guidanceKey: string` (default `dashboard.fallbackGuidance`).
- **Renders**: `dashboard.fallbackUnavailable` plus guidance text. No provider reason in UI.
- **Rules**: Diagnostics go to telemetry, not props.
- **Component test**: `src/web/src/pages/Dashboard.test.tsx` asserts exact copy and no reason leak.
- **Contrast test**: badge assertions live in `src/web/src/pages/Dashboard.test.tsx`.

## ModuleCard style (CHANGED, WS-B, `src/web/src/pages/Dashboard.tsx`)

- **Uses**: shared `cardBase`, `shadow-card`, badge variants, transition token.
- **Rules**: Hierarchy, border, hover lift, icon badge. Badge contrast meets WCAG 2.1 AA.
- **Diagnostics rule**: `Dashboard.tsx` routes full diagnostics to structured console telemetry only. The UI never renders provider reason strings.

## AccessDeniedPanel (NEW, WS-B, Profile view part)

- **Props**: none (static copy from `profile.accessDeniedTitle` and `profile.accessDeniedBody`).
- **Renders**: title plus body. No Retry button. No profile data.
- **Rules**: Shows only on true fail-closed denial. Loading spinner and network error keep separate states.
- **Component test**: `src/web/src/pages/Profile.test.tsx` covers title, body, no Retry, no data.

## Sidebar glow (CHANGED, WS-C, Layout styles)

- **Token**: `--text-glow-accent` with value `0 0 8px rgba(2, 132, 199, 0.55)` in `theme.css`.
- **Rule**: scoped to `.sidebar .sidebar-item:hover` and `.sidebar .sidebar-item.active` in `base.css`. Hover text uses `#ffffff` against resting `#c2d2e2`. Active state keeps the same glow. Underline stays `none`. Global link rules stay unchanged.
- **Unit test**: `src/web/src/components/Layout.test.tsx` asserts glow classes and no underline. The test asserts computed `text-shadow`. The test asserts `text-decoration: none`.

## Admin table layout (CHANGED, WS-C, ChurchDetail admin table part)

- **Targets**: `.cd-admin-card` must match `.cd-summary` content width within 1 px on desktop and tablet. FR-014 uses this 1 px tolerance. SC-007 governs the measurement.
- **Rules**: Table wrapper scrolls horizontally at 375 px. Search, filter, and pagination use spacing from the shared spacing scale on desktop and tablet.
- **Layout test**: `src/web/src/pages/ChurchDetail.layout.test.tsx` asserts the 1 px width match and 375 px scroll.

## Church workspace border (CHANGED, WS-C, ChurchDetail view parts)

- **Targets**: `.cd-page` carries no border. `.cd-summary` carries no border. Inner cards keep their own borders.
- **Rules**: `:focus-visible` outlines stay on controls only. No container outline replaces the removed border.
- **Unit test**: layout tests assert no border on `.cd-page` and `.cd-summary`. Tests assert visible focus on controls.
