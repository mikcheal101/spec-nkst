# Quickstart: Multi-Viewport Validation

**Feature**: `018-multi-viewport-responsiveness` | **Date**: 2026-12-07

**Governance**: Hirekaan Micheal Hemen is sole human decision-maker. This file uses ASD-STE100.

## Prerequisites

- Node.js 26 LTS active. Dependencies installed with `npm ci` in `src/web`.
- E2E stack built with throughput overrides. Auth seed ready.
- Browsers ensured for Playwright. Edge path set where required.

## Start the Stack

- Build with E2E overrides: `docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build`
- Fresh volumes when credentials go stale, then seed auth and run `npm run prepare:e2e` in `src/web`.

## Run the CI Gate

- From `src/web`, run `npm run test:e2e:ci` and require exit 0 before push.
- This command runs the exact workflow subset on Chromium, Firefox, WebKit, and Edge.

## Run Responsive Suites

- Run viewport matrix suites for 375, 768, laptop/desktop, and large/TV widths.
- Run contrast and overflow audits across bundled locales.
- Run 200% zoom spot checks on dashboard and members screens.
- Run 320 px and 3840 px spot checks for narrow and TV bounds.
- Run keyboard and focus suites with Tab-only operation.

## Run Unit and Component Gates

- From `src/web`, run `npm run test` with coverage and require 95% or higher on touched layers.
- Run `npx eslint src --max-warnings=0` and require zero warnings.
- Run `tsc -b` and require zero errors.

## Expected Outcomes

- Zero page-level horizontal overflow at each tier width.
- Zero clipped critical labels with long strings and at 200% zoom.
- Dialogs and drawers stay fully inside the viewport on phones.
- Focus stays visible and tab order stays logical at each tier.
- Contrast meets WCAG 2.1 AA at each breakpoint.
- Existing suites pass without hook rewrites.
