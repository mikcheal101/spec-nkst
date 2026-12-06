# US2 — Authenticated shell, navigation, and dashboard — Test Evidence

**Date**: 2026-12-05
**Command**:

```bash
`npx vitest run src/components/Layout.test.tsx src/components/GlobalSearch.test.tsx src/pages/Dashboard.test.tsx`
```

**Result**: **3 files / 55 tests passed**, 0 failed, 0 skipped.
**Surfaces covered**: shell, global search, dashboard.

## Playwright result (T044)

```bash
npx playwright test e2e/church-search-live-sync.spec.ts --project=chromium
```

**Result**: **10 passed, 3 skipped, 0 failed** (the skipped cases are the pre-existing
conditional cross-principal setup paths).

## Visual capture (T045)

`evidence/after/us2/` contains the shell and dashboard at 1920/768/375 (6 PNGs) from the
production Docker build. No new visual correction was required; see `corrections.md`.
