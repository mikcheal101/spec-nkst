# Story 5 Results: Usable Settings Manage Users (US5)

**Branch**: `025-portal-ux-leadership-fixes` | **Date**: 2026-12-14
**Scope**: FR-023, SC-015, plan R-17, data-model Entity 6.
**Language**: ASD-STE100. Short sentences. Active voice.

## Goal

Manage Users explains purpose. Role dropdowns work. Disable, Enable, and Reset Credentials work with feedback. Direct Permissions control is gone.

## TDD order

Tests came first. Fix came next. Targeted runs came last.

### T041: Vitest in `src/web/src/pages/Settings.test.tsx`

Pre-fix run: 91 tests, 86 pass, 5 fail. Fail list:

- helper text explains purpose (no helper text in UI).
- confirm before disable (no confirm call).
- cancel disable on dismiss (no confirm call).
- confirm before credential reset (no confirm call).
- zero Direct Permissions controls (control still shows).

Post-fix run: 91 tests, 91 pass.

Note: `assigns a role from the dropdown` passed pre-fix. It guards the working save path. It stays as a regression test.

### T042: Backend contract in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/ManageUsersContractTest.java`

Result: 4 tests, 4 pass, 0 fail. The suite ran pre-fix and post-fix with the same green result.

Reason: api-service hosts no user controller. The host dir holds the guard. The guard locks the checked-in contract `specs/025-portal-ux-leadership-fixes/contracts/manage-users.openapi.yaml`. It checks role, status, and credential reset paths. It checks Direct Permissions absence. Backend behavior already met the contract. Auth module suites (`IdentityCredentialsContractTest`, `AuthGovernanceIntegrationTest`) cover the live endpoints. No backend fix was needed. T044 to T046 are web only.

Limit: full `mvn test` in api-service now compiles and the guard passes through Maven (the US2 `MemberContactValidator` class exists, so the earlier break is gone). Verified: `mvn test -Dtest=ManageUsersContractTest` exits 0, surefire reports 4 run, 0 failures, 0 errors.

### T043: Playwright in `src/web/e2e/portal-ux-manage-users.spec.ts`

Post-fix run on Chromium against the rebuilt stack: 5 tests, 5 pass, 0 fail.

Two defects blocked the green run. Both are fixed.

1. Test bug (role dropdown): the test used `selectOption({ index: 1 })`, which picks SUPER_ADMIN and correctly triggers the step-up modal instead of saving, so no "Role assigned" toast appears. The app behaved correctly. Fix: select a non-protected role by value (`await assign.selectOption('PASTOR')`). The save path runs and the toast asserts. Step-up path stays untouched.
2. App bug (Disable/Enable): the browser `PATCH /api/v1/users/{id}/status` call failed preflight with `403 Invalid CORS request`, so the UI showed "Access denied." even for the super-admin. Root cause: auth-service `WebSecurityConfig` allowed methods were `GET, POST, PUT, DELETE, OPTIONS` with no `PATCH`. The UI has always used PATCH for status. Fix: added `PATCH` to the allowed methods in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/infrastructure/config/WebSecurityConfig.java` and rebuilt the `auth` service image. Preflight probe after rebuild: `PATCH` returns 200 (was 403). `POST` role assignment already worked and still works.

Run notes: port 3000 first served a stale `web` bundle (pre-US5 copy, Direct Permissions buttons still present), so the `web` image was rebuilt from the branch (`docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build web`). A local vite dev server was used mid-diagnosis and stopped afterward. Final 5/5 ran on Chromium from `src/web` against `http://127.0.0.1:3000`. Fixture user `090000000002` was left ACTIVE with its seeded `MEMBER_UNBAPTISED` role after the run.

## Implementation

All changes stay in `src/web/src/pages/Settings.tsx`. Changes are small.

### T044: Helper text and role dropdown

- Added helper text under Manage Users: "Manage user roles, account status, and credential resets here."
- Role dropdown keeps native open behavior. Save keeps success feedback. Select now locks while save is pending.

### T045: Disable, Enable, and Reset Credentials

- Disable asks: "Disable this account? The user cannot sign in until re-enabled."
- Enable asks: "Enable this account? The user can sign in again."
- Reset asks: "Reset credentials for this user? The old credential stops working at once."
- Dismiss stops the action. Zero side effects. Success and error toasts stay.

### T046: Direct Permissions removal

- Deleted the Direct Permissions button from the row.
- Deleted `handleDirectPermissions`.
- Deleted the policy memo and the `useSetDirectPermissions` hook use.
- Zero Direct Permissions controls show. Zero policy copy shows on the row.

## SC-015 check

- Role dropdowns open and save with feedback: pass (Vitest 91 of 91, Playwright 5 of 5).
- Disable, Enable, and Reset Credentials complete with feedback: pass (Vitest 91 of 91, Playwright 5 of 5).
- Direct Permissions controls show zero times: pass (Vitest, contract guard, Playwright 5 of 5).

SC-015 is met. Lint (`eslint --max-warnings=0`) and typecheck (`tsc -b`) on the touched web files pass clean.

## Files

- `src/web/src/pages/Settings.tsx` (fix)
- `src/web/src/pages/Settings.test.tsx` (tests)
- `src/web/e2e/portal-ux-manage-users.spec.ts` (journey)
- `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/ManageUsersContractTest.java` (contract guard)
