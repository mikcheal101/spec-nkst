# Contract: Component Interfaces (Portal UX and Layout Fixes)

**Feature**: `023-portal-ux-layout-fixes`
**Date**: 2026-12-13
**Language rule**: ASD-STE100.

## OnboardingStepper (NEW, WS-A)

- **Props**: `steps: Array<{ id: string; label: string; state: 'completed' | 'active' | 'pending' }>`.
- **Renders**: horizontal progress bar plus one indicator per step. `aria-current="step"` on active step. Text announces "Step X of Y".
- **Rules**: No raw Unicode emojis. Icons from approved primitives. Zero overflow at 375 px.

## RefreshFailureBanner action (CHANGED, WS-A, in FirstLogin view)

- **Props**: `onSignInAgain: () => void`. Uses locale key `firstLogin.signInAgainAction`.
- **Behavior**: Clears access and refresh tokens. Navigates to `/login`. Safe on empty tokens. Safe on double activation.
- **Rules**: Visible focus indicator. WCAG 2.1 AA contrast. `role="alert"` region keeps existing message.

## DashboardFallback (NEW, WS-B)

- **Props**: `guidanceKey: string` (default `dashboard.fallbackGuidance`).
- **Renders**: `dashboard.fallbackUnavailable` plus guidance text. No provider reason in UI.
- **Rules**: Diagnostics go to telemetry, not props.

## ModuleCard style (CHANGED, WS-B, Dashboard view)

- **Uses**: shared `cardBase`, `shadow-card`, badge variants, transition token.
- **Rules**: Hierarchy, border, hover lift, icon badge. Badge contrast meets WCAG 2.1 AA.

## AccessDeniedPanel (NEW, WS-B, Profile view)

- **Props**: none (static copy from `profile.accessDeniedTitle` and `profile.accessDeniedBody`).
- **Renders**: title plus body. No Retry button. No profile data.
- **Rules**: Shows only on true fail-closed denial. Loading spinner and network error keep separate states.

## Sidebar glow (CHANGED, WS-C, Layout styles)

- **Token**: new accent-based text-glow token in `theme.css`.
- **Rule**: scoped to sidebar links in `base.css`. Hover and active states glow with no underline. Global link rules stay unchanged.

## Admin table layout (CHANGED, WS-C, ChurchDetail view)

- **Rules**: Admin card width equals summary card content width. Table wrapper scrolls horizontally at 375 px. Search, filter, and pagination keep generous space on desktop and tablet.
