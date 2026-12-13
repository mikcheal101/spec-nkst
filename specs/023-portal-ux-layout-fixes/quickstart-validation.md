# Quickstart Validation Record: Portal UX and Layout Fixes

**Feature**: `023-portal-ux-layout-fixes`
**Date**: 2026-12-13
**Language rule**: ASD-STE100. Short sentences. One instruction in each sentence.
**Owner**: Hirekaan Micheal Hemen is the sole decision-maker.

## Run environment

- Stack ran via docker compose with E2E overrides. Build exit 0. All services healthy.
- Auth prep ran via `npm run prepare:e2e`. Exit 0. Seed pin came from `.env`.
- Paystack vars passed via shell exports with TEST-ONLY stub values. No file changed.
- Node v26.14.0. Browsers: chromium, firefox, webkit, edge.

## CI gate run

- Command: `npm run test:e2e:ci`.
- Exit code: 0. Total 68. Passed 56. Failed 0. Errors 0. Skipped 12 (known skips).
- Per browser: 14 passed on each of the 4 browsers.
- Artifacts: `/tmp/e2e-ci-junit.xml`, `/tmp/e2e-ci-report`.

## Journey run (final bundle)

- Specs: refresh-failure-sign-in-again, ui-polish-church-detail, onboarding-stepper, profile-denial, dashboard-fallback, onboarding-rotation-guard.
- Exit code: 0. Total 48. Passed 48. Failed 0. Errors 0. Skipped 0.
- Per browser: 12 passed on each of the 4 browsers.
- Artifacts: `/tmp/e2e-journey3-junit.xml`, `/tmp/e2e-journey3-report`.

## Scenario results

- Scenario 1 (sign in again): pass. Banner shows. Button clears tokens plus user state. Portal reaches `/login` on all 4 browsers.
- Scenario 2 (onboarding stepper): pass. Bar plus completed, active, pending states show. No overflow at 375 px. Screen reader receives step count.
- Scenario 3 (dashboard fallback and cards): pass. Widgets show `Unable to load` plus guidance. Diagnostics stay in telemetry. Cards show borders, hover, badges.
- Scenario 4 (profile and tier): pass. Authorized load shows no banner. Cross-tenant denial returns exact codes with the access-denied panel. No Retry. No data.
- Scenario 5 (sidebar and church detail): pass. Glow shows with no underline. No container border. Admin card matches summary width within 1 px. Table scrolls at 375 px.

## Open CI verdicts

- OWASP Dependency-Check and Wiz run in CI on push. Risk acceptance in `scans/risk-acceptance-f2.md` covers the local gap. Expiry 2026-12-27.
- In-repo HTML and JUnit reports hold the last local run. CI artifacts hold the push verdict.
