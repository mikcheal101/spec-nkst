# US1 — Sign-in and account-access journeys — Test Evidence

**Date**: 2026-12-05
**Command**:

```bash
`npx vitest run src/pages/Login.test.tsx src/components/AuthLayout.test.tsx src/pages/auth`
```

**Result**: **3 files / 20 tests passed**, 0 failed, 0 skipped.
**Surfaces covered**: auth pages and auth lifecycle.

## Playwright result (T035)

```bash
npx playwright test e2e/auth-ux.spec.ts e2e/auth-lifecycle.spec.ts --project=chromium
```

| Spec | Result |
|---|---|
| `auth-ux.spec.ts` | **18 passed / 18** |
| `auth-lifecycle.spec.ts` | **40 passed / 40** |

The auth focus assertion was updated from the deleted maroon border token to the rendered
accent focus ring; the sign-in button now meets the ≥40 px mobile touch target.

## Visual capture (T036)

`evidence/tools/capture-after-screenshots.mjs` captured `/login`, `/forgot-password`, and
`/reset-password` at 1920/768/375 into `evidence/after/us1/` (9 PNGs) against the production
Docker build. No new visual correction was required; see `corrections.md`.
