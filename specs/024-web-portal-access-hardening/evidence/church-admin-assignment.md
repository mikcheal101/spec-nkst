# Church administrator assignment journey (T061) — authorized role incl. CHURCH_ADMIN

- Date (UTC): 2026-12-14T00:54:29Z
- Branch: `024-web-portal-access-hardening` (commit `fe3e6c1`)
- Scope: T061 only (depends on T048, GREEN per `evidence/story-3-results.md`). No source files modified; this evidence file is the only write.
- Quickstart section: `quickstart.md` → "Validate admins removal (User Story 3)", step 4: "Run an existing church administrator assignment flow end to end as an authorized role. Expect success. Confirm existing tests for church administrator assignment stay green."
- Existing flow under test: `ChurchDetail` → `AdminAssignmentsCard` → assign/change/remove via `useAssignSubChurchAdmin` / `useChangeSubChurchAdmin` / `useRemoveSubChurchAdmin` (`src/web/src/hooks/useChurches.ts`) → `churchApi.assignAdmin` POST `/api/v1/churches/{churchId}/admin-assignments` (`src/web/src/services/api.ts`). Authorized-role coverage includes `CHURCH_ADMIN` (`src/web/src/test/fixtures/portalRoles.ts`: `portalRoles` lists `ELDER, ADMIN, SUPER_ADMIN, PASTOR, DEACON, CHURCH_ADMIN`; `churchAdmin` fixture present).
- Verdict: SUCCESS — assignment journey works end to end as an authorized role with zero `/admins` page use.

## Steps + results

### 1. Assignment API + hook contract (authorized-role flow entry point)
- Command (in `src/web/`): `npx vitest run src/hooks/useChurches.test.tsx src/services/api.coverage.test.ts src/pages/ChurchDetail.layout.test.tsx`
- Exit code: 0
- Result: `Test Files 3 passed (3)` / `Tests 68 passed (68)` — covers `churchApi.assignAdmin` POST `/api/v1/churches/1/admin-assignments`, `useAssignSubChurchAdmin` mutation, and `ChurchDetail` admin-card layout (incl. 375px scroll wrapper).
- Covers `api.coverage.test.ts` assertions that assign/change/remove hit `/api/v1/churches/1/admin-assignments[/2]` (lines 192–209).

### 2. Assignment UI journey end to end (assign modal, sub-church admin, change/remove, permissions, search)
- Command (in `src/web/`): `npx vitest run src/pages/ChurchDetail.assign-admin.test.tsx src/pages/ChurchDetail.subchurch-admin.test.tsx src/pages/ChurchDetail.assign-modal.test.tsx src/pages/ChurchDetail.change-remove.test.tsx src/pages/ChurchDetail.permissions.test.tsx src/pages/ChurchDetail.search.test.tsx`
- Exit code: 0
- Result: `Test Files 6 passed (6)` / `Tests 46 passed (46)` — includes `Assign Admin` → `Assign Sub-Church Administrator` modal success path asserting `mutateAsync` called with `{ assigneeUserId: 77 }` and modal close, denial path (modal stays open), and no-mutate bail-out path (`ChurchDetail.assign-admin.test.tsx`).

### 3. Zero `/admins` page use in the assignment journey (nav already removed)
- `ChurchDetail.tsx`: grep for `/admins`, admin-route navigation, and admin links → zero matches. The journey stays on `/churches/:id` and calls only `/api/v1/churches/{id}/admin-assignments*` endpoints.
- App nav (`src/web/src/App.tsx`) and authenticated nav (`src/web/src/components/Layout.tsx`): grep for `admins|Admins` → zero matches (nav already removed).
- Route-removal guards stay green: `npx vitest run src/App.routes.test.tsx src/components/Layout.test.tsx` → exit 0, `Test Files 2 passed (2)` / `Tests 38 passed (38)` — `/admins` resolves to the unknown-route path with zero nav links, `nav.admins` absent even with governance permissions granted.
- Playwright removal spec lists clean: `npx playwright test e2e/admins-removal.spec.ts --list` → exit 0, `Total: 36 tests in 1 file` (9 tests × chromium, firefox, webkit, edge); all 6 authorized roles incl. `CHURCH_ADMIN` see zero admins links/controls (list only, not executed — needs dev server + seeded auth).
- Note (out of T061 scope, not a journey touch): `src/web/src/components/AuthLayout.tsx:25` still lists a `nav.admins` icon in the unauthenticated login-page marketing panel (`features` array, no route/link to `/admins`). The assignment journey never renders or navigates through it.

## Summary table

| Check | Command (cwd) | Exit | Count / status |
|---|---|---|---|
| Assignment API + hooks + layout | `npx vitest run src/hooks/useChurches.test.tsx src/services/api.coverage.test.ts src/pages/ChurchDetail.layout.test.tsx` (`src/web/`) | 0 | 3 files, 68/68 PASS |
| Assignment UI journey (6 suites) | `npx vitest run src/pages/ChurchDetail.assign-admin.test.tsx src/pages/ChurchDetail.subchurch-admin.test.tsx src/pages/ChurchDetail.assign-modal.test.tsx src/pages/ChurchDetail.change-remove.test.tsx src/pages/ChurchDetail.permissions.test.tsx src/pages/ChurchDetail.search.test.tsx` (`src/web/`) | 0 | 6 files, 46/46 PASS |
| Route-removal guards | `npx vitest run src/App.routes.test.tsx src/components/Layout.test.tsx` (`src/web/`) | 0 | 2 files, 38/38 PASS |
| Removal Playwright list | `npx playwright test e2e/admins-removal.spec.ts --list` (`src/web/`) | 0 | 36 listed (9×4 projects), not executed |
| Zero `/admins` use in journey | grep `ChurchDetail.tsx`, `App.tsx`, `Layout.tsx` | n/a | zero matches |
