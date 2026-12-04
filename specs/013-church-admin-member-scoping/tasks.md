---
description: "Task list for Church Admin Member Visibility & Scope Isolation"
---

# Tasks: Church Admin Member Visibility & Scope Isolation

**Input**: Design documents from `/specs/013-church-admin-member-scoping/`

**Prerequisites**: `plan.md`, `spec.md`, `research.md`, `data-model.md`, `contracts/`, `quickstart.md`

**Tests**: Included by requirement. The project constitution mandates TDD and layered evidence
(unit, repository/integration, contract, web, cross-stack E2E, and negative security tests with
exact status/code and zero unauthorized side effects). Write each test task first, confirm it fails
for the intended reason, then implement the matching task.

**Organization**: Tasks are grouped by user story so each story is independently implementable,
testable, and demoable after the shared foundation. `US1`, `US2`, and `US3` are all P1; deliver them
first even though the phase numbers are sequential.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different file, no dependency on an incomplete task)
- **[Story]**: `[US1]`–`[US5]` for user-story phases only; setup, foundational, and polish tasks
  carry no story label
- Every description names the exact file to create or change

## Path Conventions

- Auth service: `src/api/auth/src/main/java/com/mikkytrionze/auth/`
- Member/church service: `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/`
- Web app: `src/web/src/`
- Tests live beside the existing language convention, not in a separate top-level `tests/`
- E2E: `src/web/e2e/`
- Feature evidence: `specs/013-church-admin-member-scoping/`

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Add the copy, fixtures, and harness the stories reuse. No behavior change yet.

- [X] T001 [P] Add the feature's translation keys to `src/web/src/shared/i18n/en.json`, `es.json`, `fr.json`, `ha.json`, `ig.json`, `tiv.json`, and `yo.json` for: no-managed-churches, self-role forbidden, self-target forbidden, read-only profile heading, directory-unavailable, and no-access empty state; keep English authoritative and register any new key in `src/web/src/shared/i18n/locales.test.ts`.
- [X] T002 [P] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/support/MemberScopeTestFixtures.java` with builders for two disjoint hierarchies (`A` → `A1` → `A1a`, and peer `B`), a member per church, a `UserChurchScope` grant, and an active `SubChurchAdminAssignment`, so US1/US4/US5 tests share one seeding shape.
- [X] T003 [P] Create `src/web/e2e/helpers/scoping.ts` with API helpers that create a parent church, sub-churches, scopes/assignments, and members for a given bearer token, plus cleanup by name prefix; reuse the existing login helper rather than hard-coding credentials.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared denial exceptions, denial audit, the self-target guard, and the additive index
changeset that every story relies on.

**⚠️ CRITICAL**: No user-story phase can start until this phase compiles and its tests pass.

- [X] T004 [P] Create `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/exception/SelfTargetNotAllowedException.java` as a `RuntimeException` carrying the fixed code `SELF_TARGET_FORBIDDEN` and a non-disclosing message.
- [X] T005 [P] Create `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/exception/SelfRoleChangeNotAllowedException.java` as a `RuntimeException` carrying the fixed code `SELF_ROLE_CHANGE_FORBIDDEN` and a message that names only the attempted operation.
- [X] T006 [P] Write `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/shared/audit/SecurityDenialAuditServiceTest.java` asserting exactly one row per denial with `outcome = "DENIED"`, the supplied `reasonCode`, the current actor, and the MDC correlation id, and that a failure to write the denial audit never changes the caller's exception.
- [X] T007 Create `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/audit/SecurityDenialAuditService.java` with a `@Transactional(propagation = REQUIRES_NEW)` `recordDenied(action, resourceType, resourceId, reasonCode)` that writes `AuditLogEntity` (`id` UUID, `occurredAt`, `action`, `resourceType`, `resourceId`, `outcome = "DENIED"`, `reasonCode`, `correlationId`, actor id/username) and never stores credentials or free-form personal data.
- [X] T008 Add `@ExceptionHandler` methods to `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/exception/handler/GlobalExceptionHandler.java` mapping `SelfTargetNotAllowedException` to `403`/`SELF_TARGET_FORBIDDEN` and `SelfRoleChangeNotAllowedException` to `403`/`SELF_ROLE_CHANGE_FORBIDDEN`, both through the existing `ErrorResponse` builder with a WARN log containing only the correlation id and code.
- [X] T009 [P] Write `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/shared/security/SelfTargetGuardTest.java` covering: self member id denied, another member id allowed, self user id denied, another user id allowed, missing/unresolvable actor denies, and role checks limited to `DEACON`/`ELDER`.
- [X] T010 Create `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/SelfTargetGuard.java` with `assertNotSelfMember(Long memberId)`, `assertNotSelfMemberUser(Long targetUserId)`, and `assertNotSelfRoleChange(Long targetUserId, String roleName)`. Resolve the actor with `SecurityUtils.getCurrentMemberOrNull()`/`getCurrentUserIdOrNull()`; fail closed (deny) when the actor identity cannot be resolved; record the denial through `SecurityDenialAuditService` before throwing.
- [X] T011 [P] Create `src/api/api-service/src/main/resources/db/changelog/v2/017-member-scope-indexes.xml` with two changeSets: `idx_members_church_deleted` on `members(church_id, deleted)` and `idx_members_church_user` on `members(church_id, user_id)`. Each changeSet must declare `tableExists`/`columnExists` preconditions, use `onFail="MARK_RAN"`, and provide a rollback that drops only its own index.
- [X] T012 Register `v2/017-member-scope-indexes.xml` after `v2/016-member-event-outbox.xml` in `src/api/api-service/src/main/resources/db/changelog/db.changelog-master.xml`.
- [X] T013 [P] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/integration/MemberScopeIndexMigrationTest.java` using Testcontainers MySQL to apply the full changelog, assert both indexes exist with the exact columns and order, run the changelog a second time to prove idempotency, and assert rollback drops only the two new indexes.

**Checkpoint**: Denial plumbing, self-target guard, and the index changeset are green.

---

## Phase 3: User Story 1 — See Only Members Within the Churches I Manage (Priority: P1) 🎯 MVP

**Goal**: Every member list, search, count, and detail for a church administrator is limited to the
union of assigned churches and all descendants; out-of-scope direct access is a non-disclosing `404`.

**Independent Test**: Assign `admin-a` to parent `A` (children `A1`, `A1a`) and `admin-b` to peer `B`.
As `admin-a`, page and search the members list; assert only `A`/`A1`/`A1a`, correct totals, empty
results for `B`-only values, and `404 NOT_FOUND` for a `B` member id.

### Tests for User Story 1

- [X] T014 [P] [US1] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/domain/repository/MemberRepositoryScopeTest.java` with `@DataJpaTest` and Testcontainers MySQL, seeding `A`/`A1`/`A1a`/`B`; assert `findAllByChurchIdIn`, `searchByChurchIdIn`, and `countByChurchIdIn` never return or count a `B` row, and that multi-page scoped results keep correct `totalElements`.
- [X] T015 [P] [US1] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImplScopeTest.java` covering: super-admin unchanged; non-super-admin with a two-level scope lists/searches every descendant; empty scope returns `PageImpl` total `0` for list, search, and baptised variants; `searchMembers` no longer calls `getLoggedInUserChurch()`; `getById`/`updateMember`/`deleteMember` for an out-of-scope member throw `ResourceNotFoundException`, never `AccessDeniedException`.
- [X] T016 [P] [US1] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberScopingContractTest.java` (`@WebMvcTest` + mocked service) asserting `GET /api/v1/members`, `GET /api/v1/members/search`, and `GET /api/v1/members/{id}` return scoped pages and the exact `404 NOT_FOUND` body shape for missing/out-of-scope ids, with no member data and no `403` for a member-id resource.

### Implementation for User Story 1

- [X] T017 [US1] Add `Page<Member> searchByChurchIdInAndIsBaptised(Collection<Long> churchIds, String query, boolean baptised, Pageable pageable)` to `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/domain/repository/MemberRepository.java`, applying `m.church.id IN :churchIds`, `m.deleted = false`, `m.isBaptised = :baptised`, and the existing name/phone/email matching before `Pageable`.
- [X] T018 [US1] Replace the non-super-admin branch of `searchMembers` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java` with `securityUtils.getScopedChurchIds()` plus `searchByChurchIdIn`/`searchByChurchIdInAndIsBaptised`; short-circuit an empty scope to an empty page with total `0`; keep the super-admin `searchAll` path untouched.
- [X] T019 [US1] Change `getById` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java` to load the member once, then check `securityUtils.hasChurchScope(member.getChurch().getId())`; on failure throw `ResourceNotFoundException("Member", id)` so missing and out-of-scope are identical `404 NOT_FOUND`.
- [X] T020 [US1] Change `updateMember` and `deleteMember` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java` so the current member's church is checked after load and an out-of-scope target throws `ResourceNotFoundException`, while the target `churchId` on update still uses `assertChurchScope`; perform no mutation before both checks pass.
- [X] T021 [US1] Add scoped read methods `findAllByChurchIdIn(Collection<Long> churchIds, Pageable pageable)`, `findByChurchIdIn(Collection<Long> churchIds, Long id)`, and an overloaded scoped `searchEligibleMembers(Collection<Long> churchIds, String query, Pageable pageable)` to `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/deacon/domain/repository/DeaconRepository.java`, then switch `fetchDeacons`, `getDeacon`, and `searchProspectiveDeacons` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/deacon/application/service/DeaconServiceImpl.java` to `getScopedChurchIds()` with an empty-set short-circuit and `404` for an out-of-scope id; the search query's role-exclusion subquery MUST filter `d.church.id IN :churchIds` (not a single church id) so a deacon in one scoped church is not offered as prospective in another (FR-046 / SC-015).
- [X] T022 [US1] Add the equivalent scoped read methods and an overloaded `searchEligibleMembers(Collection<Long> churchIds, String query, Pageable pageable)` to `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/elder/domain/repository/ElderRepository.java`, then switch `getElders`, `getElder`, and `searchEligibleMembersForElder` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/elder/application/service/ElderServiceImpl.java` to the scoped set with the same empty-set and `404` behaviour; the search query's role-exclusion subquery MUST filter `e.church.id IN :churchIds` (not a single church id) with the same cross-church exclusion guarantee (FR-046 / SC-015).
- [X] T023 [P] [US1] Extend `src/web/src/pages/Members.scope.test.tsx` to prove the list renders the server `totalElements`/pages for a scoped response, never filters scope client-side, and shows the explicit no-access empty state when the page is empty with `totalElements = 0`.
- [X] T024 [US1] Implement the explicit no-managed-church / no-access empty state in `src/web/src/pages/Members.tsx` using the T001 keys, with a status role and guidance that does not expose global counts; keep the existing pagination, sort, and baptised filters server-driven.
- [X] T025 [US1] Add the US1 cross-principal journey to `src/web/e2e/church-admin-member-scoping.spec.ts`: sign in as `admin-a`, page and search members, assert no `B` row or `B`-only search hit, open an in-scope detail, and assert a `B` member id returns a `404` screen that is indistinguishable from a nonexistent id.

**Checkpoint**: US1 is independently functional and testable; this is the MVP.

---

## Phase 4: User Story 2 — Choose Only Churches I Manage When Adding a Member (Priority: P1)

**Goal**: The add-member selector offers exactly the managed hierarchy, pages/scales to it, blocks an
out-of-scope submission, and shows an explicit no-managed-churches state.

**Independent Test**: As `admin-a`, open Add member, search and page the selector; assert every option
is in `A`/`A1`/`A1a`, `B` never appears, the selected chip persists, missing church blocks with focus,
and a direct `POST /api/v1/members` with `churchId = B` creates nothing.

### Tests for User Story 2

- [X] T026 [P] [US2] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/api/ChurchSelectorScopeContractTest.java` asserting `GET /api/v1/churches` returns only scoped churches across multiple pages, excludes `B` even when searched, returns an empty page for an empty scope, and never accepts a client-supplied scope parameter.
- [X] T027 [P] [US2] Extend `src/web/src/components/ChurchCombobox.test.tsx` with a no-managed-churches case: empty first page, no invented total, polite announcement, and the combobox remaining operable so the user can retry; keep the existing FR-013 assertions that each result exposes name, address, and parent-church context.
- [X] T028 [US2] Add the explicit no-managed-churches state to `src/web/src/components/ChurchCombobox.tsx` using the T001 keys, and block member submission in `src/web/src/pages/Members.tsx` when the scoped church set is empty, with guidance that names the missing administrative assignment.
- [X] T029 [P] [US2] Extend `src/web/src/pages/Members.church-required.test.tsx` to assert that saving without a church focuses the combobox, sets `aria-invalid`/an alert, preserves all other entered values, and submits no request.
- [X] T030 [US2] Implement or correct the required-church *field-validation* behaviour in `src/web/src/pages/Members.tsx` and `src/web/src/components/ChurchCombobox.tsx`: saving with no church selected focuses the combobox, sets `aria-invalid`/an alert, preserves every other entered value, and submits no request. This owns only the empty-field validation; the empty-*scope* state and its submission block belong to T028, so do not add a second empty-scope branch here. Reuse the `011` selector rather than adding a second control.
- [X] T031 [P] [US2] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberCreateScopeTest.java` asserting `POST /api/v1/members` with an out-of-scope `churchId` returns `403 AUTHZ_FORBIDDEN`, creates no member row, and emits no outbox/event row.
- [X] T032 [US2] Add the US2 journey to `src/web/e2e/church-admin-member-scoping.spec.ts`: scoped selector search/paging, selected-chip persistence, no-managed-church state, required-church focus, and the direct-out-of-scope create denial.

**Checkpoint**: US2 works independently and reuses the existing selector contract.

---

## Phase 5: User Story 3 — Prevent Anyone From Giving Themselves a Deacon or Elder Role (Priority: P1)

**Goal**: No user can assign, change, or remove `DEACON`/`ELDER` on their own record through any path;
an independent authorized actor still can; denials produce no role, permission, event, or success audit.

**Independent Test**: As `admin-a` and as an ordinary member, call both api-service create paths and the
auth assign/revoke paths for self; assert `403 SELF_ROLE_CHANGE_FORBIDDEN`, unchanged role sets, no new
`deacons`/`elders` rows or events. Then have `super` assign the same role successfully.

### Tests for User Story 3

- [X] T033 [P] [US3] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/deacon/application/service/DeaconSelfRoleTest.java` asserting self `createDeacon` throws `SelfRoleChangeNotAllowedException` before any `Deacon` save or `DeaconCreatedEvent`, an out-of-scope target is denied, and another eligible in-scope member still succeeds.
- [X] T034 [P] [US3] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/elder/application/service/ElderSelfRoleTest.java` with the same matrix for `makeElder` (`Elder` save and `ElderCreatedEvent` must not happen on denial).
- [X] T035 [P] [US3] Create `src/api/auth/src/test/java/com/mikkytrionze/auth/service/UserGovernanceSelfRoleTest.java` asserting self `assignRole`/`revokeRole` for `DEACON` and `ELDER` returns `403`/`SELF_ROLE_CHANGE_FORBIDDEN`, leaves the role set unchanged, never cuts off sessions or writes a `SUCCESS` audit, writes exactly one `DENIED` audit, and an independent super admin can still assign/revoke.
- [X] T036 [US3] Add `selfTargetGuard.assertNotSelfRoleChange(member.getUserId(), "DEACON")` and `securityUtils.assertChurchScope(member.getChurch().getId())` to `createDeacon` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/deacon/application/service/DeaconServiceImpl.java` before the duplicate check and save; inject `SelfTargetGuard` via the existing constructor.
- [X] T037 [US3] Add the equivalent self-role and scope guards to `makeElder` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/elder/application/service/ElderServiceImpl.java` before the duplicate check and save.
- [X] T038 [US3] Add a private `assertNotSelfRoleChange(actor, targetUserId, roleName)` to `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/UserGovernanceService.java` and call it at the start of `assignRole`, `revokeRole`, and `setDirectPermissions` for **any** role or permission mutation, not only `DEACON`/`ELDER`; throw `ApiException(HttpStatus.FORBIDDEN, "SELF_ROLE_CHANGE_FORBIDDEN", …)` and write a `DENIED` audit with the same reason code before any role/session/permission mutation.
- [X] T039 [P] [US3] Extend `src/web/src/pages/PersonDetail.test.tsx` (and `src/web/src/pages/Members.test.tsx` if the row menu exposes role actions) to assert self-role controls are absent or disabled when the signed-in user is the target, and remain available for another user.
- [X] T040 [US3] Add `userId?: number` to the `User` shape and populate it from the token's `uid` claim in `src/web/src/context/AuthContext.tsx`, then hide/disable deacon/elder actions for the signed-in user in `src/web/src/pages/PersonDetail.tsx` and `src/web/src/pages/Members.tsx`; this is a UX aid only — the server guard remains authoritative.
- [X] T041 [US3] Add the US3 journey to `src/web/e2e/church-admin-member-scoping.spec.ts`: attempt self deacon and self elder from the UI and by direct request, assert the clear denial and no role change, then verify an independent actor succeeds.

**Checkpoint**: All P1 privilege-escalation paths are closed in both services.

---

## Phase 6: User Story 4 — Keep My Own Account Out of Lists Where It Should Not Appear (Priority: P2)

**Goal**: A management viewer's own member row is excluded in SQL from management lists/search with
consistent totals; direct self-targeted management actions are denied; read-only viewers still see the
administrator; the auth governance list returns nothing to a non-super-admin.

**Independent Test**: As `admin-a`, open Members and search own name — no self row and the total matches
the manageable set; with only self in scope, show the empty state; direct self update/delete/make-admin
return `403` with no state change; as `super`, the row is visible and manageable.

### Tests for User Story 4

- [X] T042 [P] [US4] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/domain/repository/MemberRepositorySelfExclusionTest.java` asserting the nullable `:excludeMemberId` predicate excludes exactly one row for list, baptised list, search, and baptised search, keeps `totalElements` truthful, and behaves identically when the id is `null`.
- [X] T043 [P] [US4] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImplSelfExclusionTest.java` covering: a management viewer holding **any** action a row exposes (`MEMBERS:UPDATE`/`DELETE`, `DEACONS:CREATE`/`UPDATE`, `ELDERS:CREATE`/`UPDATE`, or `CHURCH:UPDATE`) with a member row excludes self across list, search, and the church-filtered list; `MEMBERS:VIEW`-only viewer keeps the administrator row; caller with no member row behaves as no exclusion; super admin is unchanged.
- [X] T044 [P] [US4] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/ChurchAdminSelfTargetTest.java` asserting an out-of-scope church is denied before mutation and a self `setChurchAdmin` returns `403 SELF_TARGET_FORBIDDEN` with no `isAdmin` change and no church-admin event.
- [X] T045 [P] [US4] Create `src/api/auth/src/test/java/com/mikkytrionze/auth/service/UserGovernanceListTest.java` asserting `listUsers` returns every account for a super admin, an empty list for a non-super-admin **church administrator**, and unchanged existing behavior for a non-super-admin pastor/treasurer (they keep their current user-list result and are not treated as church administrators), while `getUser(self)` still works and `getUser(other)` stays denied.
- [X] T046 [P] [US4] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/SelfTargetMutationContractTest.java` asserting `PUT /api/v1/members/{selfId}`, `DELETE /api/v1/members/{selfId}`, and `PUT /api/v1/church-admin/{selfId}` return `403` with `SELF_TARGET_FORBIDDEN`, exact body keys, and no repository/outbox mutation.

### Implementation for User Story 4

- [X] T047 [US4] Add `isManagementViewer()` to `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/SecurityUtils.java`: true when a non-super-admin holds any action a management row exposes — `MEMBERS:UPDATE`/`DELETE`, `DEACONS:CREATE`/`UPDATE`, `ELDERS:CREATE`/`UPDATE`, or `CHURCH:UPDATE` (including the legacy `CAN_*` and lower-case authority forms already accepted by `PermissionEvaluatorService`).
- [X] T048 [US4] Add self-exclusion query variants to `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/domain/repository/MemberRepository.java` for scoped list, baptised list, search, baptised search, and the church-filtered list (`findAllByChurchId` variants), each with `(:excludeMemberId IS NULL OR m.id <> :excludeMemberId)` placed before `Pageable`.
- [X] T049 [US4] Wire `selfMemberId` into `getAllMembers`, `searchMembers`, and `getAllChurchMembers` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java`: pass the current member id only when `!isSuperAdmin()` and `isManagementViewer()`; otherwise pass `null`; keep the empty-scope short-circuit and the church-scope assertion.
- [X] T050 [US4] Call `selfTargetGuard.assertNotSelfMember(id)` at the start of `updateMember` and `deleteMember` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java`, before any scope check, field change, or soft delete, so a self-target returns `403 SELF_TARGET_FORBIDDEN` (A1 precedence).
- [X] T051 [US4] In `setChurchAdmin` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/ChurchAdminServiceImpl.java`, call `selfTargetGuard.assertNotSelfMember(memberId)` first (A1 precedence), then `securityUtils.assertChurchScope(member.getChurch().getId())` for a non-self target, before replacing the administrator or publishing an event.
- [X] T052 [US4] In `updateDeacon` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/deacon/application/service/DeaconServiceImpl.java`, call `selfTargetGuard.assertNotSelfMember(deacon.getMember().getId())` first (A1 precedence); for a non-self target, check `securityUtils.hasChurchScope(targetChurchId)` and throw `ResourceNotFoundException` when false so an out-of-scope target member returns the non-disclosing `404 NOT_FOUND` rather than `403 AUTHZ_FORBIDDEN` (I2), before any member field change; the target member must also be in scope, not only the existing deacon record. The initial deacon load is handled by T106; do not rely on the single-church `getLoggedInUserChurch()` lookup.
- [X] T053 [US4] Change `listUsers` in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/UserGovernanceService.java` to return `List.of()` for a non-super-admin **church administrator** instead of the actor-only row; leave pastors, treasurers, and other non-super-admin roles on their existing behavior; keep super-admin visibility and the existing self-only `getUser` rule.
- [X] T054 [P] [US4] Extend `src/web/src/pages/Members.test.tsx` to assert the server-returned self-excluded page renders no self row, shows the correct total, and shows the explicit empty state when only self exists.
- [X] T056 [US4] Add the US4 journey to `src/web/e2e/church-admin-member-scoping.spec.ts`: self row absent after search, empty state when alone, direct self update/delete/make-admin denials, and super-admin visibility.

**Checkpoint**: Management lists no longer expose self-targetable rows, and hiding is not the only control.

---

## Phase 7: User Story 5 — Open a Church Administrator's Details Without an Access Error (Priority: P2)

**Goal**: A `MEMBERS:VIEW` viewer opens a read-only profile for a church administrator — including an
account with no member row — with no privileged controls; missing and out-of-scope are the same `404`.

**Independent Test**: As `elder-a` (`MEMBERS:VIEW`, no `MEMBERS:READ`) open the administrator row from
Members; assert a read-only profile with identity/affiliation and no Edit/Delete/Make-Admin/role
controls. Repeat for an account-only administrator; assert a `B`-affiliated one returns the same `404`
as a nonexistent id.

### Tests for User Story 5

- [X] T057 [P] [US5] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/application/mapper/MemberDirectoryMapperTest.java` asserting the projection contains only `id`, first/middle/last name, `gender`, `address`, `tel`, `emailAddress`, a minimal `DirectoryChurch{id,name,address}` (no `parentChurchName` or other selector fields), and `readOnly = true`, and never `userId`, `isAdmin`, `userType`, baptism, role, permission, credential, or account-status data.
- [X] T058 [P] [US5] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberDirectoryContractTest.java` asserting `GET /api/v1/members/{id}/directory` requires the named `MEMBERS:VIEW` permission (`403 AUTHZ_FORBIDDEN` without it), returns `200` for an in-scope member, returns the identical `404 NOT_FOUND` body for missing/out-of-scope/unresolvable-affiliation, and leaks no withheld field; also assert `GET /api/v1/members/{id}` still requires `MEMBERS:READ`.
- [X] T059 [P] [US5] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/infrastructure/directory/IdentityDirectoryClientTest.java` asserting the `X-Internal-Service-Token` header is sent, blank token fails closed, timeout/non-2xx/malformed body maps to an unavailable result, and no response PII is logged.
- [X] T060 [P] [US5] Create `src/api/auth/src/test/java/com/mikkytrionze/auth/user/api/InternalUserDirectoryControllerTest.java` asserting `GET /internal/v1/users/{userId}/directory-profile` rejects a missing/wrong token with no identity data, returns only `userId`, `username`, `fullName`, `email`, `phoneNumber`, and returns `404` for an unknown user.
- [X] T061 [P] [US5] Create `src/web/src/pages/PersonDetail.readonly.test.tsx` asserting a `MEMBERS:VIEW`-only viewer gets the read-only profile, no Edit/Delete/Make-Admin/deacon/elder/credential controls, no `useAllChurches`/management fetch, and the heading/affiliation are announced.
- [X] T062 [P] [US5] Create `src/web/src/pages/Members.state.test.tsx` asserting search, filter, sort, and page are written to the URL and restored when returning from a detail, and that a direct detail load still falls back to `/members`.

### Implementation for User Story 5

- [X] T063 [US5] Create `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/response/MemberDirectoryResponse.java` with exactly the allow-listed fields from `data-model.md` §4 and a primitive `readOnly` that is always `true`.
- [X] T064 [US5] Create `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/response/DirectoryChurch.java` as an explicit Java record `DirectoryChurch(Long id, String name, String address)`, then create `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/mapper/MemberDirectoryMapper.java` mapping only the allow-listed member fields and that `DirectoryChurch` projection; do not reuse `ChurchSummary`.
- [X] T065 [US5] Add `getDirectory(Long id)` and `getDirectoryByUser(Long userId)` to `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/domain/service/MemberService.java` and implement them in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java`: authorize the member's church (or the account's affiliation from `findByAssigneeUserIdAndStatus(...ACTIVE)` then `userChurchScopeRepository.findByUserId`) against `getScopedChurchIds()`; any miss throws `ResourceNotFoundException` so the response is identical to a missing record; denial auditing is handled by T100.
- [X] T066 [US5] Add `GET /api/v1/members/{id}/directory` and `GET /api/v1/members/directory/by-user/{userId}` to `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberController.java`, both `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'VIEW')")`; keep `GET /api/v1/members/{id}` on `MEMBERS:READ`. Order the literal `directory` mapping so it cannot be captured by `/{id}`.
- [X] T067 [US5] Create `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/infrastructure/directory/IdentityDirectoryClient.java` calling `${services.auth.url}${services.auth.directory-path:/internal/v1/users/{userId}/directory-profile}` with `X-Internal-Service-Token: ${services.auth.internal-token:}`, bounded connect/read timeouts, and fail-closed handling of blank tokens, non-2xx, and malformed bodies.
- [X] T068 [US5] Create `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/UserDirectoryService.java` and `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/InternalUserDirectoryController.java` for `GET /internal/v1/users/{userId}/directory-profile`, returning only `userId`, `username`, `fullName`, `email`, `phoneNumber`; unknown user -> `404`, never roles/permissions/credential/account status.
- [X] T069 [P] [US5] Add `src/api/auth/src/test/java/com/mikkytrionze/auth/user/infrastructure/security/InternalRouteExposureTest.java` asserting the new internal route is covered by `InternalServiceTokenFilter`, `/internal/**` still `permitAll` only behind the token filter, and `src/web/nginx.conf` keeps `location /internal/ { return 404; }` so the route is not publicly routed.
- [X] T070 [US5] Add the directory DTO types and `peopleApi.getDirectory(id)` / `peopleApi.getDirectoryByUser(userId)` calls to `src/web/src/services/api.ts`, and matching `useMemberDirectory` / `useAccountDirectory` hooks in `src/web/src/hooks/usePeople.ts`.
- [X] T071 [US5] Add the read-only branch to `src/web/src/pages/PersonDetail.tsx`: when the viewer lacks `MEMBERS:READ`, fetch the directory projection instead of `usePerson`, render identity/contact/church affiliation, mount no Edit/Delete/Make-Admin/deacon/elder/credential controls, and do not call `useAllChurches`; handle `/members/by-user/:userId` with the account projection.
- [X] T072 [US5] Change the `/members` route in `src/web/src/App.tsx` to accept **either** `can_view_members` **or** `can_read_members` (do not replace `READ` with `VIEW`, which would lock out existing management users), and add `/members/by-user/:userId` with `can_view_members`; leave `/members/:id` on `can_view_members`. Note that the list API still requires `MEMBERS:VIEW`, which every canonical role holding `MEMBERS:READ` also holds.
- [X] T073 [US5] Sync the Members list state to the URL in `src/web/src/pages/Members.tsx` (query, gender/status filter, sort, page) and make the detail back action in `src/web/src/pages/PersonDetail.tsx` use `navigate(-1)` when history exists, falling back to `/members`; this preserves state per FR-039 without a new store.
- [X] T074 [US5] Add the US5 journey to `src/web/e2e/church-admin-member-scoping.spec.ts`: elder/member read-only profile, account-only administrator by-user profile, no privileged controls, negative `MEMBERS:VIEW` denial, out-of-scope `404`, and return-navigation state preservation.

**Checkpoint**: All five stories are independently functional.

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Release-gate evidence, accessibility, scale, threat model, and regression.

- [X] T075 [P] Add accessibility assertions (axe + keyboard) for the scoped Members list, add-member dialog, no-managed-church/empty states, and read-only profile to `src/web/e2e/church-admin-member-scoping.spec.ts`, using `src/web/e2e/helpers/axe.ts`.
- [X] T076 [P] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/integration/MemberScopeScaleTest.java` seeding 100 churches and 10,000 members, asserting the first page and total for list/search, page 2 equals page 1 in cost shape (no in-memory filtering), and no out-of-scope row appears; record timing evidence rather than a hard unit-test threshold.
- [X] T077 [P] Create `specs/013-church-admin-member-scoping/threat-model.md` covering cross-church IDOR, scope widening via request parameters, self-elevation through hidden/duplicate paths, self-lockout, non-disclosure differences, internal-endpoint spoofing, stale scope, and TOCTOU; map each threat to the exact negative test and expected status/code with a zero-side-effect statement.
- [X] T078 [P] Create `specs/013-church-admin-member-scoping/coverage-baseline.md` recording per-layer coverage for the touched auth/api-service/web modules, the 95% target, the exact commands used, any time-bound coverage exception with owner/rationale/expiry/remediation, and `CE-013-01` as the only registered constitution exception (Tailwind), noting that it does not waive coverage.
- [X] T079 [P] Create `specs/013-church-admin-member-scoping/e2e-coverage-matrix.md` mapping every in-scope acceptance criterion to the Playwright test, browser, and viewport (1920px desktop, 768px tablet, 375px mobile), and noting the cross-stack (web → api-service → auth) paths.
- [X] T080 Execute every scenario in `specs/013-church-admin-member-scoping/quickstart.md` against the compose stack and record the captured evidence in `specs/013-church-admin-member-scoping/quickstart-evidence.md`, including the 100-church/10,000-member timings, denial status/code, and before/after state checks.
- [X] T081 [P] Extend the T006 `SecurityDenialAuditServiceTest` and T035 `UserGovernanceSelfRoleTest` so every `SelfTargetGuard`, directory, and auth self-role denial is proven to write exactly one `DENIED` audit row with the expected reason code and no `SUCCESS` row; do not create a second copy of the same assertions.
- [X] T082 [P] Add a backward-compatibility contract check that every pre-013 member/church/auth route, status code, and response field is unchanged **except the documented deprecation of `GET /api/v1/members/church-members/{churchId}/{memberId}`, whose out-of-scope response intentionally changes from `403 AUTHZ_FORBIDDEN` to `404 NOT_FOUND`**, that the new directory endpoints are purely additive, and that the deprecated route is marked deprecated, still returns `MemberResponse` for an in-scope record, and returns the same `404 NOT_FOUND` as `GET /api/v1/members/{id}` for an out-of-scope or missing record; assert the 403-to-404 change explicitly. Cover it in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberScopingContractTest.java` and `src/api/auth/src/test/java/com/mikkytrionze/auth/user/api/InternalUserDirectoryControllerTest.java`.
- [X] T083 Run the `009`, `010`, and `011` regression journeys from their quickstarts (hierarchy create/assign/change/remove, dashboard/global-search scoped counts, add-member onboarding, one-time credential, first-login rotation) and record the result in `specs/013-church-admin-member-scoping/quickstart-evidence.md`.
- [X] T084 Run the release gate with module-scoped commands: `cd src/api/api-service && ./mvnw -q verify`, `cd src/api/auth && ./mvnw -q verify`, `cd src/web && npm run lint`, `npm run test`, `npm run build`, and the full in-scope Playwright suite; attach coverage, SAST/SCA, and negative-security evidence, record the SC-012 security-review sign-off confirming no unresolved high or critical finding, record `CE-013-01` as the only registered constitution exception, and do not commit or push without explicit approval.

---

## Phase 9: Analysis Remediation (2026-12-04)

**Purpose**: Close the post-plan analysis findings that were not explicit enough in the phases above.
These IDs run after T084 numerically but execute **inside the phase named in each task**, not in
numeric order. Each task names the exact file and the phase whose checkpoint it belongs to. `T055`
is retired and superseded by `T087`; the ID is intentionally not reused so historical references stay
stable. Export was removed from FR-009/FR-040 because no export surface exists.

### Remediation tasks

- [X] T085 [US3] (US3 phase) Extend `src/api/auth/src/test/java/com/mikkytrionze/auth/service/UserGovernanceSelfRoleTest.java` to prove the guard rejects self `assignRole`/`revokeRole` for **every** role (for example `CHURCH_ADMIN`, `PASTOR`, `TREASURER`, `MEMBER_BAPTISED`) and self `setDirectPermissions`, each with `403 SELF_ROLE_CHANGE_FORBIDDEN`, unchanged state, no session cutoff, and exactly one denied audit; keep the `DEACON`/`ELDER` cases as the explicit minimum. (FR-045 / SC-014)
- [X] T086 [US4] (US4 phase) Extend `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/domain/repository/MemberRepositorySelfExclusionTest.java` and `.../application/service/MemberServiceImplSelfExclusionTest.java` with the church-filtered `/api/v1/members/church-members/{churchId}` case: a management viewer's self row is absent, totals match, a read-only viewer still sees it, and an out-of-scope church still returns `403 AUTHZ_FORBIDDEN`. (GAP1)
- [X] T087 [US4] (US4 phase) Implement the `Admins.tsx` degradation in `src/web/src/pages/Admins.tsx`: when `useUsers()` is empty for a non-super-admin **church administrator**, render the explicit governance-unavailable state, keep the members-derived directory context, and never treat every member as accountless or offer a false "Create account"; update `src/web/src/pages/Admins.test.tsx` accordingly and leave other non-super-admin roles on their existing behavior. (INC1)
- [X] T088 [US4] (US4 phase) Replace the in-memory filtering in `src/api/auth/src/main/java/com/mikkytrionze/auth/common/api/AuditLogController.java` and add equivalent query-level filters to `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/audit/AuditLogController.java`/`AuditLogRepository.java` for `action`, `actorUserId`, `targetUserId` (mapped to `resourceId`), and `correlationId`, applied before `Pageable`; add `src/api/auth/src/test/java/com/mikkytrionze/auth/common/api/AuditLogQueryFilterTest.java` and the matching api-service test proving page totals reflect the filter and no page is post-filtered. (FR-026 / Constitution VIII)
- [X] T089 [US4] (US4 phase) Add the legacy self-assigned role review test: assert each deacon/elder holder's linked member id and user id appear in the scoped list responses, the `roleAuditProvenance` marker is `UNVERIFIED` when the api-service audit trail has no independent `USER_ROLE_ASSIGNED` row and `VERIFIED` otherwise, and the review path never deletes or rewrites a role; a field-only `updateDeacon` leaves a legacy record `UNVERIFIED`. Implementation lives in T103. (GAP2 / I1 / FR-026 / SC-014)
- [X] T090 [US1] (US1 phase) Add a service/contract test proving an out-of-scope member detail, update, or delete writes exactly one internal `DENIED` audit row with reason `MEMBER_OUTSIDE_SCOPE`, while a genuinely missing id writes none, and that both responses are byte-identical in status, code, body keys, and **timing within a bounded delta** (for example p95 difference under a configured epsilon over N samples on a fixed-cost path), so FR-041's non-disclosure includes timing. (GAP6 / FR-041 / FR-042)
- [X] T091 [US1] (US1 phase) Add `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/dashboard/application/service/DashboardScopeTest.java` and a global-search scope test proving `DashboardServiceImpl` and `SearchQueryService` use the same resolved scope on the next request; assert no `B` count or hit, and that the dashboard total is a scoped total including the administrator. (GAP4 / FR-009 / FR-040)
- [X] T092 [US1] (US1 phase) Add an FR-008 scope-change test that removes or moves a church assignment and asserts the next list, search, dashboard, and global-search request drops the church with no cached result; include the corresponding `quickstart.md` §3.4/§3.6 scenario. (GAP3 / FR-008)
- [X] T093 [US2] (US2 phase) Add the edit-mode selected-church test to `src/web/src/pages/Members.test.tsx` (saved `A1a` stays selected when outside the first selector page; saving an unrelated field does not reassign; clearing blocks) and a distinct no-managed-churches vs no-results assertion in `src/web/src/components/ChurchCombobox.test.tsx`. (GAP5 / FR-017 / AMB1)
- [X] T094 [US5] (US5 phase) Add `DirectoryChurch` to `src/web/src/services/api.ts` and a web unit assertion that both directory response types use `{id,name,address}` only, with no `parentChurchName` or selector fields; update `MemberDirectoryResponse`/`AccountDirectoryResponse` types. T057 owns the backend mapper assertions; do not duplicate them here. (INC2)
- [X] T095 [US5] (US5 phase) Add a route-guard test for `src/web/src/App.tsx` proving `/members` is reachable with the named `MEMBERS:VIEW` permission **or** `MEMBERS:READ`, `/members/:id` stays on `MEMBERS:VIEW`, and a `MEMBERS:READ`-only user is not regressed by the change; assert the permission key names, not just the `can_*` aliases, and document that the list API still requires `MEMBERS:VIEW` (every canonical role holding `MEMBERS:READ` also holds it). (INC5)
- [X] T096 [US4] (US4 phase) Add `updateDeacon` target-scope coverage to `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/deacon/application/service/DeaconSelfRoleTest.java`: a non-self target member that has moved out of scope is denied before any field change with `ResourceNotFoundException` / `404 NOT_FOUND` (from `hasChurchScope`, not `403 AUTHZ_FORBIDDEN`), and a self-target whose own record is outside scope still returns `403 SELF_TARGET_FORBIDDEN` (A1 precedence). Also cover a deacon record that belongs to a second managed church so the test proves the T106 scoped lookup rather than a single-church `404`. (INC3 / A1 / I2)
- [X] T097 [Polish] (Polish phase) Retarget the module-command cleanup: remove every stale `mvn -pl` / `src/api/mvnw` reference from `ci/` scripts and `.github/workflows/*` (leaving `quickstart.md` and task commands on the already-correct `src/api/api-service/mvnw` and `src/api/auth/mvnw`), and add an explicit acceptance grep such as `! grep -rnE 'src/api/mvnw|mvn +-pl' ci .github` that must exit 0. (UND3)
- [X] T098 [Polish] (Polish phase) Reconcile drift and terminology across `specs/013-church-admin-member-scoping/plan.md`, `tasks.md`, `research.md`, `data-model.md`, and `quickstart.md` (`management viewer`, `directory viewer`, `governance list`), remove any remaining duplicate intent between T028/T030, confirm SC-008 maps to T104 and SC-012 maps to the T084 security-review sign-off, then re-run `/speckit.analyze` and record the remediation result in `specs/013-church-admin-member-scoping/quickstart-evidence.md`. (INC4 / INC6 / GAP7 / DUP1)
- [X] T099 [US5] (US5 phase) Extend the T082 compatibility check with the contract assertion that `GET /api/v1/members`, `GET /api/v1/members/search`, and `GET /api/v1/members/church-members/{churchId}` keep returning the unchanged management `MemberResponse` for a `MEMBERS:VIEW` caller, and that `GET /api/v1/members/{id}/directory` is the only read-only projection; assert `userId`, `isAdmin`, and `baptismRecord` belong to the management schema and are never presented as part of the read-only projection. (I1 / FR-030 / FR-034)
- [X] T100 [US1] (US1 phase) Implement `SecurityDenialAuditService.recordDenied(action, "MEMBER", id, "MEMBER_OUTSIDE_SCOPE")` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java` immediately before throwing `ResourceNotFoundException` for an out-of-scope member in `getById`, `updateMember`, `deleteMember`, `getDirectory`, and `getDirectoryByUser`, only when the record exists but is out of scope or unaffiliated; keep T090 as the member test and T109 as the directory test. (I2 / FR-042)
- [X] T101 [US1] (US1 phase) Deprecate `GET /api/v1/members/church-members/{churchId}/{memberId}` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberController.java`: mark the handler `@Deprecated`, return the same `404 NOT_FOUND` as `GET /members/{id}` for out-of-scope or missing records (retiring the `403 AUTHZ_FORBIDDEN` church-scope response), remove or redirect any web caller to `/members/{id}`, and add a deprecation contract test. (I5)
- [X] T102 [US3] (US3 phase) Create `src/api/auth/src/test/java/com/mikkytrionze/auth/service/UserGovernanceConcurrencyTest.java` that fires two parallel self `assignRole` calls (for example `CountDownLatch` + executor, or a locked transaction) and asserts both are denied, no role row is created, exactly one `DENIED` audit per attempted transaction, and no `SUCCESS` audit. (G1 / FR-022 / US3 AC7)
- [X] T103 [US1] (US1 phase) Record role-assignment provenance locally and expose it on the scoped deacon and elder lists: write exactly one `USER_ROLE_ASSIGNED` `SUCCESS` audit row from `createDeacon` and `makeElder` only — never from `updateDeacon`, whose field-only update MUST NOT create assignment provenance — through the existing api-service `AuditLogRepository` (actor, target user id, correlation id); add `findByActionAndResourceIdIn(String action, Collection<String> resourceIds)` to `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/audit/AuditLogRepository.java`; add `RoleHolderResponse`/`RoleHolderPage` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/response/` extending the management fields with `roleAuditProvenance`; switch the list endpoints `DeaconController.getDeacons` and `ElderController.elders` from `Page<MemberResponse>` to `RoleHolderPage` so the marker reaches the list JSON; keep the prospective-member `search` endpoints (`DeaconController.search`, `ElderController.search`) on `Page<MemberResponse>` because they return non-role-holders; populate `VERIFIED` only when a matching independent row exists in the api-service trail (`actor_user_id != resource_id`). No auth cross-service join. Assert `UNVERIFIED` for a legacy record with no audit row and `VERIFIED` for an independent assignment, without deleting or rewriting either, and assert a legacy record stays `UNVERIFIED` after a field-only `updateDeacon`. (U2 / I1 / U1 / FR-026 / FR-042 / FR-046 / SC-015)
- [X] T104 [Polish] (Polish phase) Add the SC-008 first-attempt measurement: an instrumented Playwright or usability script that records whether the add-member task completes with the correct church on the first attempt, runs N attempts across the managed hierarchy, reports the percentage, and fails CI below 95% or records a dated exception. (G4 / SC-008)
- [X] T105 [Polish] (Polish phase) Configure `src/web/playwright.config.ts` with explicit browser and viewport projects covering chromium, firefox, webkit (Safari), and edge, plus 1920px desktop, 768px tablet, and 375px mobile viewports; keep all four existing browser projects and run the scoped, selector, read-only, and empty-state journeys across them; record the browser/viewport matrix in `e2e-coverage-matrix.md`. (G5 / Constitution IV / VII)
- [X] T106 [US1] (US1 phase) Change the initial load in `updateDeacon` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/deacon/application/service/DeaconServiceImpl.java` from `getLoggedInUserChurch()` + `findByIdAndChurchId` to load-by-id (not scope-filtered), then run the T052 self-target guard, then `hasChurchScope(deacon.getChurch().getId())` with `ResourceNotFoundException` for a non-self out-of-scope deacon, so a self-target still returns `403 SELF_TARGET_FORBIDDEN` (A1 precedence) while non-self out-of-scope records stay non-disclosing (`404 NOT_FOUND`); do not rely on the single-church `getLoggedInUserChurch()` lookup. Run T096 after this task. (I3 / A1 / FR-001 / FR-046)
- [X] T107 [US1] (US1 phase) Add the contract test for the existing deacon/elder list, detail, update, and prospective-search paths `GET /api/v1/deacons` (`DEACONS:VIEW`), `GET /api/v1/elders` (`ELDERS:VIEW`), `GET /api/v1/deacons/{id}` (`DEACONS:READ`), `GET /api/v1/elders/{id}` (`ELDERS:READ`), `PUT /api/v1/deacons/{id}` (`DEACONS:UPDATE`), `GET /api/v1/deacons/search` (`DEACONS:VIEW`, required `query`), and `GET /api/v1/elders/search` (`ELDERS:VIEW`, required `query`) declared in `contracts/member-scoping.openapi.yaml`, asserting scoped pages (empty-scope totals of `0`, no out-of-scope holder across pages), `roleAuditProvenance` present on every list row, the identical `404 NOT_FOUND` for an out-of-scope or missing detail, `403 SELF_TARGET_FORBIDDEN` for a self update, and that the two prospective-search endpoints still return `MemberPage` rows without `roleAuditProvenance` (they return non-role-holders). Also add `DeaconListScopeTest.java` under `.../deacon/application/service/` and `ElderListScopeTest.java` under `.../elder/application/service/` covering `searchProspectiveDeacons` and `searchEligibleMembersForElder` scope exclusion. (G2 / G6 / I1 / U1 / FR-046 / SC-015)
- [X] T108 [US3] (US3 phase) Add a concurrent self-role test for the api-service creation paths: two parallel `createDeacon`/`makeElder` calls targeting the caller assert both deny, no `deacons`/`elders` row is written, and no `DeaconCreatedEvent`/`ElderCreatedEvent` is published; verify the existing `research.md` note that auth `assignRole` remains the canonical path for governance role mutations while api-service role creation writes its own audit row. (G7 / FR-022 / US3 AC7)
- [X] T109 [US5] (US5 phase) Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/application/service/MemberDirectoryServiceTest.java` covering the affiliation resolution order for `getDirectoryByUser` (active assignment first, then `user_church_scopes`, deterministic multi-affiliation ordering), `getDirectory` in/out-of-scope, unresolvable affiliation -> `ResourceNotFoundException`, and exactly one `MEMBER_OUTSIDE_SCOPE` denial audit for an existing but out-of-scope record. (G3 / FR-035 / FR-042)

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies; can start immediately.
- **Foundational (Phase 2)**: Depends on Setup; BLOCKS all user stories.
- **US1, US2, US3 (P1)**: Start after Foundational. They edit disjoint files except
  `MemberServiceImpl.java` and `Members.tsx`; serialize those two files.
- **US4 (P2)**: Depends on US1's scoped list/search and on Foundational's guard.
- **US5 (P2)**: Depends on US1's `404` non-disclosure and Foundational's denial handling; the
  account-only path depends on the internal auth endpoint.
- **Polish (Phase 8)**: Depends on all desired stories.
- **Analysis remediation (Phase 9)**: No separate dependency; each `T085`–`T109` executes inside the
  phase named in its description. Numeric ID order is not execution order.

### Story Dependencies

- **US1**: No story dependency; MVP.
- **US2**: No story dependency; reuses the `011` selector.
- **US3**: No story dependency; shares only the guard and error mapping.
- **US4**: Requires US1 (scoped queries) and the guard; does not change the scoped semantics.
- **US5**: Requires US1 (`404` shape) and the internal auth endpoint; does not change management detail.

### Within Each Story

- Tests first; confirm failure for the intended reason.
- Repository variants before service wiring.
- Service authorization before controller/endpoint exposure.
- Endpoint/contract before web consumption.
- Story checkpoint before the next priority.

### Parallel Opportunities

- Setup T001–T003 are independent files.
- Foundational T004/T005/T006, T009, T011/T013 are independent; T007/T008/T010/T012 serialize.
- US1 test tasks T014–T016 are parallel; T023 is parallel with backend tasks.
- US2 T026/T027/T029/T031 are parallel test tasks.
- US3 T033/T034/T035 and T039 are parallel tests; T036–T038 touch different services/files.
- US4 T042–T046 are parallel tests; T047–T053 touch different files.
- US5 T057–T062 are parallel tests; T063–T068 are independent files, T070–T073 serialize on web files.

---

## Parallel Example: User Story 1

```bash
# Tests (different files):
Task: "MemberRepositoryScopeTest in src/api/api-service/src/test/java/.../member/domain/repository/"
Task: "MemberServiceImplScopeTest in src/api/api-service/src/test/java/.../member/application/service/"
Task: "MemberScopingContractTest in src/api/api-service/src/test/java/.../member/api/"
Task: "Members.scope.test.tsx additions in src/web/src/pages/"

# Implementation after tests fail:
Task: "Add searchByChurchIdInAndIsBaptised to MemberRepository.java"
Task: "Switch searchMembers to scoped queries in MemberServiceImpl.java"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup.
2. Complete Phase 2: Foundational.
3. Complete Phase 3: US1.
4. **STOP and VALIDATE**: run the US1 independent test against two principals.
5. Demo the scope isolation before broader UI work.

The three P1 stories (US1, US2, US3) together form the security minimum; US2 and US3 are independent
of US1 and can be delivered in parallel once Foundational is green.

### Incremental Delivery

1. Setup + Foundational → guard, audit, indexes, contracts compile.
2. US1 → scoped visibility → validate and demo.
3. US2 → selector → validate and demo.
4. US3 → self-role closed → security review.
5. US4 → self-exclusion and direct self-target denial.
6. US5 → read-only directory.
7. Polish → accessibility, scale, threat model, coverage, quickstart, regression, release gate.

### Parallel Team Strategy

After Foundational:

- **Developer A**: US1 backend then US4 query/self-exclusion.
- **Developer B**: US2 selector then US3 api-service guards.
- **Developer C**: US3 auth governance then US5 auth internal endpoint.
- **Developer D**: US5 web read-only plus URL state; coordinate on `Members.tsx`, `PersonDetail.tsx`,
  `services/api.ts`, and `hooks/usePeople.ts`.

---

## Notes

- `[P]` means different files and no dependency on an incomplete task; it does not mean optional.
- Serialize edits to shared files: `MemberServiceImpl.java`, `MemberRepository.java`,
  `SecurityUtils.java`, `Members.tsx`, `PersonDetail.tsx`, `services/api.ts`, `hooks/usePeople.ts`,
  `App.tsx`, the seven locale JSON files, and `church-admin-member-scoping.spec.ts`.
- Every denial must be asserted by exact status **and** code with zero unauthorized side effects:
  `SELF_ROLE_CHANGE_FORBIDDEN` and `SELF_TARGET_FORBIDDEN` are `403`; member-id missing/out-of-scope is
  `404 NOT_FOUND` with an identical body; church-id out-of-scope stays `403 AUTHZ_FORBIDDEN`.
- Scope filtering and self-exclusion are SQL predicates before `Count`/`Pageable`; never filter a
  fetched page in memory.
- The read-only projection must never include `userId`, `isAdmin`/`userType`, roles, permissions,
  credentials, or account-administration state.
- `009` remains authoritative for hierarchy scope and `011` for the selector/onboarding; this feature
  does not rebuild either.
- Commit only with explicit per-instance approval; this task list does not authorize a commit or push.

---

## Phase 10: Convergence

- [X] T110 CRITICAL: Execute and record the live cross-stack E2E and the `009`/`010`/`011` regression journeys against `docker compose` (`quickstart.md` §3.1–§3.6), capturing real status/code and before/after state in `quickstart-evidence.md`, then remove or renew the dated live-stack exception per Constitution IV (missing).
- [X] T111 [US5] Add web unit and Playwright coverage for the account-only directory at `/members/by-user/:userId`: render identity/affiliation read-only, mount no privileged controls, and show the identical non-disclosing 404 for a missing or out-of-scope account, per US5/AC3, FR-035, T074 (partial).
- [X] T112 [US1] Add the deacon/elder HTTP contract test (`@WebMvcTest`) for list, detail, update, and prospective-search paths, asserting the scoped `{content,page}` envelope, `roleAuditProvenance` on every holder row, no marker on prospective rows, 404 parity for out-of-scope/missing ids, `403 SELF_TARGET_FORBIDDEN` for a self update, and the documented permission keys, per FR-046, SC-015, T107 (missing).
- [X] T113 [US4] Add an `actorUserId` filter (mapping to the audit actor id) to the auth `AuditLogController`/`AuditLogRepository.search` while keeping the existing actor-username filter, and assert page totals reflect the filter before pagination, per FR-026, T088 (missing).
- [X] T114 [Polish] Measure end-to-end member-list and church-selector visibility for 100 churches / 10,000 members against the 2-second target (or record a dated exception), and extend `MemberScopeScaleTest` to cover the search path and selector paging, per SC-009, T076 (missing).
- [X] T115 [Polish] Complete the backward-compatibility contract audit for the deacon/elder list envelope and the remaining pre-013 auth/member routes, asserting unchanged fields and status codes except the documented deprecated-route `403`→`404` change, per FR-043, T082 (partial).
- [X] T116 [Polish] Capture and attach the Semgrep, SCA (npm audit / OWASP Dependency-Check), and Wiz evidence from `.github/workflows/security.yml` for this branch, recording any CRITICAL/HIGH exception with owner, expiry, and remediation, per Constitution VI, T084 (missing).
- [X] T117 [Polish] Add the remaining Playwright acceptance journeys: required-church focus/`aria-invalid`/preserved values, a self-role attempt from the UI, and members-table search/filter/sort/page preservation on detail return, per T032, T041, T062, T074 (partial).
