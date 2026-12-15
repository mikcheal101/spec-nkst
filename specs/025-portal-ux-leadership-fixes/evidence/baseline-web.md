# Baseline Web Tests

Date: 2026-12-14. Branch: `025-portal-ux-leadership-fixes`.
Scope: Touched web modules for Profile, Members, Settings, ChurchDetail, Churches, Pastors, Elders, Deacons, Layout.

## Command

Run from `src/web/`:

```bash
npx vitest run src/pages/Profile.test.tsx src/pages/Profile.coverage.test.tsx src/pages/Profile.accessDenied.test.tsx src/pages/Members.create-validation.test.tsx src/pages/Members.create-outcomes-a.test.tsx src/pages/Settings.test.tsx src/pages/ChurchDetail.render.test.tsx src/pages/ChurchDetail.assign-modal.test.tsx src/pages/Churches.test.tsx src/pages/Pastors.test.tsx src/pages/Elders.test.tsx src/pages/Deacons.test.tsx src/components/Layout.test.tsx
```

Runner: Vitest v4.1.12. Duration: 10.14s.

## Files Covered

- `src/pages/Profile.test.tsx`
- `src/pages/Profile.coverage.test.tsx`
- `src/pages/Profile.accessDenied.test.tsx`
- `src/pages/Members.create-validation.test.tsx`
- `src/pages/Members.create-outcomes-a.test.tsx`
- `src/pages/Settings.test.tsx`
- `src/pages/ChurchDetail.render.test.tsx`
- `src/pages/ChurchDetail.assign-modal.test.tsx`
- `src/pages/Churches.test.tsx`
- `src/pages/Pastors.test.tsx`
- `src/pages/Elders.test.tsx`
- `src/pages/Deacons.test.tsx`
- `src/components/Layout.test.tsx`

Count: 13 test files. Selection covers each touched area. Selection lists exact files run.

## Results

- Test files: 13 passed, 0 failed.
- Tests: 400 passed, 0 failed.
- Pre-existing failures: None in this subset.

## Notes

- No source files changed.
- No test files changed.
- Baseline shows green subset. Later story runs compare against this baseline.
