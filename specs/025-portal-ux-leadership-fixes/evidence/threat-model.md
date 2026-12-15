# Threat-Model Review: Portal UX Leadership Fixes (T068)

**Branch**: `025-portal-ux-leadership-fixes` | **Date**: 2026-12-14
**Style**: ASD-STE100. Short sentences. Active voice.
**Scope**: Read-only review. No source changed. No tasks file changed.
**Method**: Read the new code. Ran the negative and contract tests cited below.

## Verdict

Each threat below holds its control. Each denial uses an exact code. Each negative test proves zero side effects. One residual stands: no optimistic-lock version on member or pastor mutation paths. The server re-checks each guard per request. No client-cached allow persists.

## Test proof (re-ran for this review)

- Backend (`src/api/api-service`, Maven): 35 run, 0 fail.
  - `MemberContactContractTest`: 11 pass.
  - `MemberContactValidatorTest`: 14 pass.
  - `PastorAssignmentContractTest`: 6 pass.
  - `ManageUsersContractTest`: 4 pass.
- Web (`src/web`, Vitest): 225 pass across 7 files.
  - `Profile.accessDenied.test.tsx`, `Profile.coverage.test.tsx`, `Members.create-validation.test.tsx`, `Members.create-outcomes-a.test.tsx`, `Pastors.test.tsx`, `Settings.test.tsx`, `Layout.test.tsx`.
- Auth (`src/api/auth`, Maven): 42 run, 0 fail.
  - `UserGovernanceServiceTest`: 22 pass.
  - `UserGovernanceSelfRoleTest`: 20 pass.

## 1. IDOR (scope checks before mutation, cross-tenant denial)

- Control: `MemberServiceImpl` loads the member, then calls `MemberScopeGuardSupport.assertMemberReadable` for reads and `assertMemberWritable` for writes (`MemberUpdateSupport.updateMember`, `softDelete`). The write path requires an explicit or administered church scope. It never accepts the read-only fallback. `securityUtils.assertChurchScope` also guards a church move.
- Denial: out-of-scope access throws `ResourceNotFoundException`. `GlobalExceptionHandler` maps it to **404** with code `NOT_FOUND`. The body names the resource type only. It discloses no tenant fact.
- Negative test: cross-tenant read and write cases assert 404, one denied audit row, and zero mutation. `PastorAssignmentContractTest` rejects assignment with missing member, church, or role id before any save. `MemberContactContractTest` asserts every 422 case makes zero service calls.
- Cross-tenant rule: a church-scoped caller sees only its own churches. `isChurchVisible` returns false for null. Super-admin bypass stays. Management viewers exclude their own self row from lists.

## 2. Privilege escalation (assign authority, no self-assignment, no self-elevation)

- Control: `PastorController` requires `PASTOR:CREATE`, `UPDATE`, or `DELETE` per action. `MemberController` requires `MEMBERS:CREATE`, `UPDATE`, or `DELETE` per mutation. Auth `UserGovernanceService.assignRole` runs `assertNotSelfRoleChange` then `assertCanGovernTarget` before any role add. Only a super admin governs another account. Self paths deny.
- Denial: self role change returns **403** `SELF_ROLE_CHANGE_FORBIDDEN`. Self status change returns **403** `SELF_STATUS_CHANGE_FORBIDDEN`. Cross-account governance by a non-super-admin returns **403** `AUTH_FORBIDDEN` (`GOVERNANCE_TARGET_FORBIDDEN` audit). Root and last-super-admin mutations return **403** `ROOT_SUPER_ADMIN_IMMUTABLE`, `LAST_SUPER_ADMIN_PROTECTED`, or `LAST_ROOT_SUPER_ADMIN_PROTECTED`. Step-up gates secondary super-admin and privileged-target paths.
- Negative test: `UserGovernanceSelfRoleTest.selfAssignRoleIsDeniedForEveryRole` denies each role with no permission change. `UserGovernanceServiceTest` pins root immutability, last-super-admin protection, and church-admin cross-account denial. `PastorAssignmentContractTest` pins missing-target rejection with no save.

## 3. Broken authZ (fail-closed profile, exact denial codes 403/404)

- Control: `Profile.tsx` reads the main account query only for denial. `Profile.accountSection.tsx` isolates the secondary loader (`account-profile-loader`). A secondary 403 or 404 renders the neutral `account-profile-unavailable` state. The main form stays usable. `AccessDeniedPanel` shows exact copy with no retry and no data. `isAccessDeniedError` returns true only for true 403 or 404. Network and 5xx faults stay on the load-error path.
- Denial: true main 403 stays fail-closed panel (**403**). True missing record stays fail-closed (**404**). Spring maps `AccessDeniedException` to **403** `AUTHZ_FORBIDDEN` with fixed text `Access denied`. Missing resources map to **404** `NOT_FOUND`.
- Negative test: `Profile.accessDenied.test.tsx` and `Profile.coverage.test.tsx` pin isolated secondary failure, settled loaders, and exact copy. The Playwright profile spec pins 3 journeys: secondary 403 usable, secondary 404 usable, true 403 fail-closed with zero spinners.

## 4. Session handling (creator session preserved, new-member credentials never written to creator store)

- Control: `useRegister` provisions through `authApi.provisionUser` with username, roles, and status only. No caller password is sent. The mutation never writes tokens. The creator store changes only on login, refresh, and logout. `readCreatorSession` and `isCreatorSessionIntact` snapshot and compare `accessToken` with `refreshToken`. `CredentialReveal` copies through the clipboard only. A missing clipboard shows a manual-copy instruction.
- Behavior: copy and close keep creator tokens unchanged. No redirect to `/login` occurs. The panel never writes storage, logs, or URLs.
- Negative test: `Members.create-outcomes-a.test.tsx` pins token preservation through copy and close, no credential write to storage, and the session snapshot guard. The Playwright temp-password spec pins 3 journeys with session intact, including the missing-clipboard path.

## 5. Injection (phone and email validation, blank-to-null)

- Control: `MemberContactValidator` owns the rule. Phone needs 7 to 15 digits with one optional leading plus. Separators (space, dash, parentheses) strip before the check. Letters fail. Inner plus fails. Separators-only input fails. Email is optional. `normalizeEmailToNull` maps null, blank, and whitespace-only input to null. Non-empty email must match `local@domain.tld`. `MemberController.createMember` validates before the service call and throws `ValidationException` on contact errors. `MemberServiceImpl.saveMember` normalizes email to null again at service entry.
- Denial: bad contact returns **422** with code `VALIDATION_ERROR` and `details.fieldErrors`. The handler names the exact field (`tel`, `emailAddress`).
- Negative test: `MemberContactContractTest` (11 tests) pins valid phone with blank, whitespace-only, or omitted email creates the member (201) while the service receives null. It pins blank, null, letters-only, too-short, separators-only, and inner-plus phones to 422 with zero service calls. It pins bad non-empty email to 422. Web `Members.create-validation.test.tsx` pins phone-required and email-optional labels, inline errors, and `emailAddress: null` in the create payload with zero requests on invalid input.

## 6. Log leakage (no secrets or PII in logs, new-code check)

- Control: touched backend code logs identifiers and paging only. `MemberController` logs member id, church id, church scope, and pageable shape. `PastorServiceImpl` logs member, church, and role ids. `MemberServiceImpl` logs member ids. No touched log line interpolates a phone number, email address, password, token, or secret. `GlobalExceptionHandler` returns fixed-vocabulary bodies. Self-target handlers log only the code and the MDC correlation id. `CredentialReveal` carries an explicit never-write contract: no storage, no logs, no URLs. `useAuth` writes no tokens during register.
- Check: searched touched backend paths for `log.*(password|credential|token|secret|phone|email)`. One hit only: an unrelated gRPC warning about a missing JWT token shape, with no token value. Searched touched web paths for `console.log` and password-to-storage writes. Zero hits.
- Negative test: session tests assert no credential write to `localStorage`. Contract tests assert 422 and denial bodies carry field names and fixed codes only, with no raw values echoed.

## 7. Exposed surfaces (legacy /admins redirect, removed Direct Permissions)

- Control: `LayoutSidebar` filters `/admins` and `/invite-admin` from rendered items through `REMOVED_ROUTES`. `App.tsx` keeps no `/admins` or `/invite-admin` route. The catch-all `*` route redirects to `/login`. Legacy bookmarks land on a valid view. No dead link remains. `Settings.tsx` deletes the Direct Permissions button, its handler, the policy memo, and the hook use. Zero Direct Permissions controls render. Zero policy copy shows on the row.
- Update: dead export `useSetDirectPermissions` is now removed from `useAuth.ts`. Nothing references it. Zero exposed surface remains.
- Negative test: `Layout.test.tsx` pins legacy route removal (4 new tests). `App.routes.test.tsx` confirms zero admin surfaces. `Settings.test.tsx` (91 tests) pins zero Direct Permissions controls. `ManageUsersContractTest` locks the checked-in contract: role, status, and credential-reset paths exist; Direct Permissions is absent.

## 8. TOCTOU (mutation guards)

- Control: each mutation re-checks authority inside the request, after the load and before the write.
  - `MemberServiceImpl.deleteMember` and `updateMember` call `selfTargetGuard.assertNotSelfMember` before any scope lookup, record load side effect, or field change.
  - `MemberUpdateSupport.updateMember` calls `assertMemberWritable` before scalar, church, and baptism changes, then saves once.
  - `softDelete` calls `assertMemberWritable` before setting the deleted flag.
  - `PastorServiceImpl.createPastor` and `updatePastor` call `requireAssignmentTarget` before church, role, and member resolution and before save. Removal marks the title inactive and keeps the member record.
  - Auth `assignRole` asserts self and target guards before the role add, saves, then cuts off sessions and audits.
  - Auth status and credential-reset paths assert self, target, root, and step-up guards before mutation.
- Denial: guard failure throws before any write, event, outbox row, or success audit. Codes follow sections 1 to 3 (404 outside scope, 403 self or governance denial, 400 missing assignment target).
- Negative test: contract and governance suites assert zero side effects on each rejection path (no save, no service call, no permission change). One denied audit row records each denial.
- Residual: no optimistic-lock version column guards the read-to-write gap on member or pastor updates. A concurrent change between the guard check and the save could interleave. Impact is low for this flow set: each mutation is a single short server transaction that re-checks guards per request. A version or compare-and-swap guard is future work with owner approval.

## 9. Auth-service CORS change (one line, PATCH added)

- Exact change: `src/api/auth/src/main/java/com/mikkytrionze/auth/user/infrastructure/config/WebSecurityConfig.java`, line 56.
  - Before: `List.of("GET", "POST", "PUT", "DELETE", "OPTIONS")`.
  - After: `List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")`.
  - Diff is one line. Nothing else in the file changed.
- Why: the Manage Users UI has always sent `PATCH /api/v1/users/{id}/status` for Disable and Enable. The browser preflight failed with `403 Invalid CORS request`. The UI showed `Access denied` even for the super-admin. Role assignment (`POST`) already worked. Adding `PATCH` fixed the preflight. The story-5 Playwright run confirms 5 of 5 green after the rebuild.
- Risk: low.
  - Origins stay restricted to the configured allowlist (`corsProperties.getAllowedOrigins`). `allowedHeaders` and `allowCredentials` are unchanged.
  - Every request still passes authentication: `anyRequest().authenticated()` with the token, security-state, and internal-service filters intact.
  - Authorization still applies per endpoint: status change needs governance authority plus self, root, and privileged-target guards with step-up.
  - The method addition enables exactly one already-authorized UI flow. It grants no new path, no new origin, and no unauthenticated access.
- No widening beyond the Manage Users need: no new endpoint, no permit-all rule, no header or origin relaxation. `GET`, `POST`, `PUT`, `DELETE`, and `OPTIONS` behavior is unchanged.
