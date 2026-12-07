# UI Contract 3: Verification & Evidence

**Applies to**: all remediation work in this feature

## Guarantees

1. Visual-regression snapshots cover the five remediated screens (buttons, profile/password, church detail, members, admins) across Chromium, Firefox, WebKit, Edge at 1920/768/375px; snapshots are limited to critical workflows/key states (loading, empty, validation-error, dialog open, disabled/focus).
2. Automated locale/key-leak scans and WCAG 2.1 AA contrast scans run across every routed page × 3 viewports × all bundled locales (`en/es/fr/ha/ig/tiv/yo`).
3. Unit/component coverage (Vitest + RTL) on touched surfaces and full in-scope Playwright suites pass at release gate; HTML + JUnit reports retained as CI artifacts.
4. Existing journey suites remain green — zero regressions in routes, workflows, API behavior, or `data-testid` hooks.

## Acceptance checks

- [ ] Snapshot specs exist and pass for the five screens (artifact links recorded).
- [ ] Full route walk records zero raw-key leaks, zero contrast failures, zero concatenated pairs, zero overflow pages.
- [ ] Coverage evidence retained; failures block merge; any exception is time-bound with owner, rationale, expiry.
- [ ] UX/QA summary lists verified journeys, key states, and negative auth/RBAC journeys where touched.

## Non-goals

- No exhaustive decorative snapshots beyond the five screens; no new E2E tooling (Playwright only).
