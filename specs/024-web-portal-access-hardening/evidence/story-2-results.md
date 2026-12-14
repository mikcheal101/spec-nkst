# Story 2 results (T040) — First-login sign-out redirects at once

- Date (UTC): 2026-12-14T00:37:24Z
- Branch: `024-web-portal-access-hardening` (commit `fe3e6c1`, short SHA at run time)
- Scope: T040 only. No source files modified; this evidence file is the only write.
- Verdict: GREEN — next story may proceed.

## Story-scoped tests

### T036 — Component test, immediate sign-out redirect and cleared session (`FirstLogin.signout.test.tsx`)
- Command (in `src/web/`): `npx vitest run src/pages/FirstLogin.signout.test.tsx`
- Exit code: 0
- Result: `Test Files 1 passed (1)` / `Tests 2 passed (2)` (2/2 PASS)

### Auth context suite (`src/context/`)
- Command (in `src/web/`): `npx vitest run src/context/`
- Exit code: 0
- Result: `Test Files 10 passed (10)` / `Tests 75 passed (75)` (75/75 PASS)

### T037 — Playwright sign-out journey (`e2e/first-login-signout.spec.ts`) — LIST ONLY, not executed
- Command (in `src/web/`): `npx playwright test e2e/first-login-signout.spec.ts --list`
- Exit code: 0
- Result: `Total: 8 tests in 1 file` (2 tests × chromium, firefox, webkit, edge)
- Breakdown: sign-out clears the session and reaches `/login` within 2 seconds + back navigation after sign-out shows a fresh sign-in with no restored session.
- NOT executed: browsers were never launched — execution needs the dev server + seeded auth per task instructions.

## Full suites (green before next story)

### Web unit suite
- Command (in `src/web/`): `npm run test`
- Exit code: 0
- Result: `Test Files 219 passed (219)` / `Tests 2090 passed (2090)` in ~238 s

## Static analysis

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
| T036 component | `npx vitest run src/pages/FirstLogin.signout.test.tsx` (`src/web/`) | 0 | 2/2 PASS |
| Auth context | `npx vitest run src/context/` (`src/web/`) | 0 | 75/75 PASS (10 files) |
| T037 Playwright | `npx playwright test e2e/first-login-signout.spec.ts --list` (`src/web/`) | 0 | 8 listed (2×4 projects), not executed |
| Web full suite | `npm run test` (`src/web/`) | 0 | 219 files / 2090 tests PASS |
| Web lint | `npm run lint` (`src/web/`) | 0 | PASS |
| Web typecheck | `npx tsc --noEmit` (`src/web/`) | 0 | PASS |
