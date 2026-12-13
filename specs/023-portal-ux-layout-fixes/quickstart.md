# Quickstart: Portal UX and Layout Fixes

**Feature**: `023-portal-ux-layout-fixes`
**Date**: 2026-12-13
**Language rule**: ASD-STE100. Short sentences. One instruction in each sentence.

## Prerequisites

- Use branch `023-portal-ux-layout-fixes`.
- Install web dependencies with `npm ci` in `src/web`.
- Confirm contracts in `contracts/` before code work.

## Validation scenarios

### 1. Sign in again after password change

- Force refresh failure after password change.
- Confirm the banner shows "Sign in with new password".
- Activate the button.
- Expected: tokens cleared, portal shows `/login` within 10 seconds.

### 2. Onboarding stepper

- Open `/onboarding` at 1920 px, 768 px, and 375 px.
- Expected: bar plus completed, active, and pending states. No overflow at 375 px. Screen reader announces step count.

### 3. Dashboard fallback and cards

- Remove provider for one widget.
- Expected: widget shows "Unable to load" plus guidance. Telemetry holds diagnostics. Cards show borders, hover, and badges.

### 4. Profile and tier

- Sign in as authorized user. Open `/profile`.
- Expected: profile and tier load with no banner.
- Request cross-tenant data as negative test.
- Expected: exact fail-closed code, denial panel, zero side effects.

### 5. Sidebar and church detail

- Hover sidebar links.
- Expected: glow with no underline.
- Open church detail view.
- Expected: no container border. Admin card matches summary width within 1 px on desktop and tablet. Table scrolls at 375 px.

## Gate commands

- Run `npx eslint src --max-warnings=0` in `src/web`.
- Run `npx tsc -b` in `src/web`.
- Run `npx vitest run --coverage` in `src/web` (per-file gates apply).
- Run backend `mvn verify` in touched modules (JaCoCo, Checkstyle, SpotBugs).
- Run Playwright critical journeys on 4 browsers at 1920 px, 768 px, and 375 px.
- Confirm zero secret-scan findings.
- Record defensive-security evidence in the PR body. Keep red-team notes in `contracts/threat-model-notes.md`.
