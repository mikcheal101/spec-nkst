# US4 — Finance, communications, projects, search — Test Evidence

**Date**: 2026-12-05
**Command**:

```bash
`npx vitest run src/pages/Contributions.test.tsx src/pages/Announcements.test.tsx src/pages/Projects.test.tsx src/pages/Notifications.test.tsx src/pages/SearchResults.test.tsx`
```

**Result**: **5 files / 88 tests passed**, 0 failed, 0 skipped.
**Surfaces covered**: contributions, announcements, projects, notifications, search.

## Playwright result (T068 / T067)

```bash
npx playwright test e2e/members-announcements-users-governance.spec.ts e2e/design-system.spec.ts --project=chromium
```

| Spec | Result |
|---|---|
| `members-announcements-users-governance.spec.ts` | **3 passed / 3** |
| `design-system.spec.ts` | **5 passed / 5**, including the new overlay-stacking coverage (mobile drawer, confirm dialog, and an error toast above an open dialog) |

## Visual capture (T069)

`evidence/after/us4/` contains `/contributions`, `/announcements`, `/projects`,
`/notifications`, and `/search?q=e2e` at 1920/768/375 (15 PNGs). `/contributions` and
`/projects` render the same permission-denied dashboard as the pre-migration baseline because
the seeded `SUPER_ADMIN` role has no finance/project permissions in this environment; that is
unchanged authorization behavior, not a styling regression. No new visual correction was
required.
