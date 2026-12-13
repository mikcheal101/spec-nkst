# Data Model: Portal UX and Layout Fixes

**Feature**: `023-portal-ux-layout-fixes`
**Date**: 2026-12-13
**Language rule**: ASD-STE100. Short sentences. One instruction in each sentence.

No database change is required. No migration is required. All entities below are UI state or existing backend records. The tables describe fields, states, and rules only.

## 1. Session Token Set

- **Fields**: access token (opaque string), refresh token (opaque string), token owner (user id).
- **States**: valid, expired, empty.
- **Rules**: The portal clears both tokens on banner button activation. Empty state still navigates to `/login`. No token value enters logs.

## 2. Post-Password Banner State

- **Fields**: visible (boolean), message key (fixed `firstLogin.signInAgain`), action label key (new key `firstLogin.signInAgainAction`).
- **States**: hidden, shown.
- **Rules**: The banner shows only when password change succeeds and session refresh fails. The banner always pairs message with button.

## 3. Onboarding Step

- **Fields**: id (string: `password`, `profile`), label key (locale), state (completed, active, pending).
- **States**: completed (password done), active (current work), pending (later work).
- **Rules**: The steps array holds two entries now. Future steps append without component change. Screen readers receive current step and total count.

## 4. Dashboard Widget State

- **Fields**: status (loading, ready, empty, failed), provider reason (example: `NO_PROVIDER_CONFIGURED`), display copy (fixed fallback on failed), diagnostic record (structured log only).
- **States**: loading (skeleton), ready (values), empty (no rows), failed (fallback copy).
- **Rules**: Failed state never shows provider reason in UI. Failed state always writes diagnostics to telemetry. All providers failed still keeps page layout stable.

## 5. Module Card

- **Fields**: id (members, contributions, churches, projects), icon badge (approved primitive), value (count or fallback), target route.
- **States**: default, hover, focus-visible.
- **Rules**: Badge contrast meets WCAG 2.1 AA. Hover lifts card via shared transition token.

## 6. Profile Record and Tier Grant

- **Fields**: Profile record (user id, church scope id, name fields, contact fields). Tier grant (tier name, scope id).
- **States**: loaded, denied (true 403/404), load error (network or server fault).
- **Rules**: In-scope load shows data with no banner. True denial shows the "Access denied" panel with no Retry and no data. Unauthorized and cross-tenant reads fail closed with zero side effects.

## 7. Church Detail View

- **Fields**: summary card (name, parent, members, sub-churches), admin table rows (assignee user id, status, scope type, assigned at), search text, filter values, page index.
- **States**: loading, ready, empty (zero rows keeps full width), paged.
- **Rules**: Admin card width equals summary card content width. Table scrolls horizontally at 375 px. Pagination stays usable at 375 px.
