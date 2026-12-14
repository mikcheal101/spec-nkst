# Story 3 results (T048) — Admins page and invite-admin removal

- Date (UTC): 2026-12-14T00:53:18Z
- Branch: `024-web-portal-access-hardening` (commit `fe3e6c1`, short SHA at run time)
- Scope: T048 only. No source files modified by this rerun; this evidence file is the only write. (Working-tree source fix from the unblocked story work — `src/web/src/components/Layout.test.tsx` stale admins expectation → zero-`nav.admins` — was already present and was NOT touched here.)
- Verdict: GREEN — full web suite is green (219/219 files, 2091/2091 tests). T061 unblocked.

## Story-scoped tests (all GREEN)

### Layout file — stale admins expectation fixed (`Layout.test.tsx`)
- Command (in `src/web/`): `npx vitest run src/components/Layout.test.tsx`
- Exit code: 0
- Result: `Test Files 1 passed (1)` / `Tests 28 passed (28)` (28/28 PASS)
- Fix present in working tree (not made here): `shows no admins nav even when any governance permission is granted` asserts `queryByText('nav.admins')` is absent (was `getAllByText('nav.admins')` ≥ 1). The mock-restore cascade on the following permission-filtered-list test is gone.

### T041 — Route test, `/admins` resolves to not-found (`App.routes.test.tsx`)
- Command (in `src/web/`): `npx vitest run src/App.routes.test.tsx`
- Exit code: 0
- Result: `Test Files 1 passed (1)` / `Tests 10 passed (10)` (10/10 PASS)

### i18n locale parity after admins-string removal (`locales.test.ts`)
- Command (in `src/web/`): `npx vitest run src/shared/i18n/locales.test.ts`
- Exit code: 0
- Result: `Test Files 1 passed (1)` / `Tests 22 passed (22)` (22/22 PASS)

### T042 — Playwright removed-route journey (`e2e/admins-removal.spec.ts`) — LIST ONLY, not executed
- Command (in `src/web/`): `npx playwright test e2e/admins-removal.spec.ts --list`
- Exit code: 0
- Result: `Total: 36 tests in 1 file` (9 tests × chromium, firefox, webkit, edge)
- Breakdown: 6 roles (ELDER, ADMIN, SUPER_ADMIN, PASTOR, DEACON, CHURCH_ADMIN) see zero admins links/controls + plain member sees zero admins links + old `/admins` route resolves to unknown-route path + removed invite-admin endpoints return not-found.
- NOT executed: browsers were never launched — execution needs the dev server + seeded auth per task instructions.

## Full suite (GREEN — gate met)

### Web unit suite
- Command (in `src/web/`): `npm run test`
- Exit code: 0
- Result: `Test Files 219 passed (219)` / `Tests 2091 passed (2091)` in ~213 s
- Note: `Members.create-outcomes-b` flake noted in the task did NOT reproduce in this run — full suite passed first time with zero retries, no solo re-run needed.

## Static analysis (both GREEN)

### Web lint
- Command (in `src/web/`): `npm run lint` (`eslint src --max-warnings=0`)
- Exit code: 0
- Result: PASS, zero warnings/errors.

### Web typecheck
- Command (in `src/web/`): `npx tsc --noEmit`
- Exit code: 0
- Result: PASS, clean (no output).

## Summary table

| Check | Command (cwd) | Exit | Count / status |
|---|---|---|---|
| Layout file | `npx vitest run src/components/Layout.test.tsx` (`src/web/`) | 0 | 28/28 PASS |
| T041 route | `npx vitest run src/App.routes.test.tsx` (`src/web/`) | 0 | 10/10 PASS |
| i18n locales | `npx vitest run src/shared/i18n/locales.test.ts` (`src/web/`) | 0 | 22/22 PASS |
| T042 Playwright | `npx playwright test e2e/admins-removal.spec.ts --list` (`src/web/`) | 0 | 36 listed (9×4 projects), not executed |
| Web full suite | `npm run test` (`src/web/`) | 0 | 219/219 files, 2091/2091 tests — ALL PASS |
| Web lint | `npm run lint` (`src/web/`) | 0 | PASS |
| Web typecheck | `npx tsc --noEmit` (`src/web/`) | 0 | PASS |
