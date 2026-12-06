# US3 — Member, leadership, and church management — Test Evidence

**Date**: 2026-12-05
**Command**:

```bash
`npx vitest run src/pages/Members src/pages/Churches.test.tsx src/pages/ChurchDetail.test.tsx src/pages/Admins.test.tsx src/pages/PersonDetail.test.tsx`
```

**Result**: **11 files / 384 tests passed**, 0 failed, 0 skipped.
**Surfaces covered**: members, churches, admins, person detail.

## Playwright result (T058)

```bash
npx playwright test e2e/church-admin-member-scoping.spec.ts e2e/church-hierarchy-admin.spec.ts --project=chromium
```

| Spec | Result |
|---|---|
| `church-admin-member-scoping.spec.ts` | **23 passed / 23** (chromium; the same spec also passes on the tablet-768 and mobile-375 projects) |
| `church-hierarchy-admin.spec.ts` | **3 passed, 6 failed** — every failure is a `toHaveScreenshot` baseline mismatch after the approved visual migration; all functional, authorization, dialog, and keyboard assertions pass. Baseline regeneration is the explicitly deferred T083 task (Phase 8). |

The run also exposed dropped selector hooks and icon-only buttons without accessible names;
both were restored (`evidence/test-hook-restoration.md`).

## Visual capture (T059)

`evidence/after/us3/` contains `/members`, `/members/8`, `/churches`, `/churches/6`, and
`/admins` at 1920/768/375 (15 PNGs). Scope-denied, read-only, no-access, and sub-church-admin
states are exercised at the same three widths by the passing scoping spec above. No
authorization-related copy or state changed; no new visual correction was required.
