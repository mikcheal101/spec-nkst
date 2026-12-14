# Story 1 Results: Correct Profile Access and Stable Loading (T016)

Branch: `025-portal-ux-leadership-fixes`. Date: 2026-12-14.
Scope: US1 tasks T009 through T016. Goal: SC-001.

## Verdict

SC-001 holds. SUPER_ADMIN opens `/profile` with zero false denial and zero stuck loaders. Fail-closed stays for real denial.

## TDD record

Tests came first. New tests failed before the fix and pass after it.

- Before fix: 5 new tests failed, 12 existing tests passed.
- After fix: all green. No existing test broke.

## Targeted Vitest runs

Run from `src/web/` with `npx vitest run`:

| File | Tests | Result |
| --- | ---: | --- |
| `src/pages/Profile.accessDenied.test.tsx` | 6 | PASS (4 old + 2 new US1 isolation) |
| `src/pages/Profile.coverage.test.tsx` | 11 | PASS (8 old + 3 new US1 settle) |
| `src/pages/Profile.test.tsx` | 10 | PASS, no regression |
| `src/pages/Profile.account.test.tsx` | 8 | PASS, no regression |
| `src/pages/Profile.accessDeniedText.test.tsx` | 3 | PASS, exact copy kept |
| `src/pages/Profile.password-grid.test.tsx` + `src/pages/Profile.securityForm.pending.test.tsx` | 6 | PASS, no regression |
| `src/pages/Profile.coverage2-7.test.tsx` (6 files) | 17 | PASS, no regression |
| `src/shared/i18n/locales.test.ts` + `src/shared/utils/profile.test.ts` | 27 | PASS, locale fallback holds |

## Targeted Playwright run

Spec: `src/web/e2e/portal-ux-profile-access.spec.ts` (new, mocked routes, no live stack).
Command: `PLAYWRIGHT_BASE_URL=http://localhost:3001 npx playwright test e2e/portal-ux-profile-access.spec.ts --project=chromium`.
Result: 3 passed.

- Secondary 403 keeps the main form usable with a neutral fallback. No denial. No load error. Zero spinners.
- Secondary 404 keeps the main form usable with a neutral fallback. No denial. No load error. Zero spinners.
- True main 403 keeps the fail-closed panel with exact copy and no retry button. No form inputs.

Note: the first run hit port 3000, which serves the prebuilt docker web image without this fix, so the two secondary tests failed there. Re-run against vite dev with current source passes 3 of 3. This confirms the tests detect the old behavior.

## Behavior proof per acceptance scenario

1. Clean load shows the account form with no denial banner. Covered by Vitest clean-load tests and the e2e settle check.
2. Secondary 403, 404, or missing record keeps the main form usable with a neutral fallback. Covered by 2 new Vitest tests and 2 new e2e journeys.
3. All loaders settle with zero stuck spinners. Each loader binds to one request (`profile-personal-loader`, `account-profile-loader`). Covered by 3 new Vitest settle tests and e2e spinner counts.
4. True denial stays fail-closed with exact copy. Covered by existing denial tests plus 1 new e2e journey.

## Files changed

- `src/web/src/pages/Profile.tsx`: personal loader carries `profile-personal-loader` test id. Denial reads the main query only.
- `src/web/src/pages/Profile.accountSection.tsx`: secondary loader carries `account-profile-loader` test id. Settled secondary error renders neutral `account-profile-unavailable` state. Absent data without error still renders nothing.
- `src/web/src/pages/Profile.personalForm.tsx`: form carries `profile-personal-form` test id with `aria-busy` bound to the save request only.
- `src/web/src/pages/Profile.accessDenied.tsx`: comment locks fail-closed use. Copy unchanged.
- `src/web/src/shared/i18n/en.json`: adds `profile.account.unavailableTitle` and `profile.account.unavailableBody`. Other locales fall back to English.
- Tests: `src/web/src/pages/Profile.accessDenied.test.tsx`, `src/web/src/pages/Profile.coverage.test.tsx`, `src/web/e2e/portal-ux-profile-access.spec.ts`.

## Size and lint

All four implementation files stay within ceilings (114, 157, 149, 25 raw lines, each below 180; every function below 35 lines). ESLint passes on all touched files with zero errors.
