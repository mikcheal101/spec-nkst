# Phase 0 Research: Church Admin Member Visibility & Scope Isolation

**Feature**: `013-church-admin-member-scoping` | **Date**: 2026-12-04

**Input**: [spec.md](./spec.md), [plan.md](./plan.md), and the existing `auth`, `api-service`, and `web` code.

This document resolves the open technical questions behind the five user stories. It deliberately
builds on `009-subchurch-admin-management` (hierarchy scope and assignments) and
`011-member-onboarding-hardening` (church selector and member onboarding) instead of replacing
either. Each decision states the choice, why it was made, and the alternatives rejected.

---

## Decision 1 — Managed scope is the existing `getScopedChurchIds()` union, resolved per request

**Decision.** Keep `SecurityUtils.getScopedChurchIds()` as the single source of managed scope.
It unions explicit `user_church_scopes` rows and active `SubChurchAdminAssignment` roots, then
walks every descendant with `ChurchRepository.findIdsByParentChurchIdIn` until the frontier is
empty. The result is de-duplicated and passed to repository `IN` queries before `Pageable` is
applied. An empty set is a valid no-access state and must produce an empty page, an empty selector,
or a non-disclosing `404` — never a global query.

**Rationale.**

- `009` already made active assignments authoritative and made every descendant visible without
  requiring the actor to be the direct manager of each child church.
- The scope is per-request, so a removed assignment or re-parented church is reflected on the next
  request without cache invalidation or stale authorization.
- Query-level `IN` filtering satisfies Constitution VIII and keeps page/count semantics correct.

**Alternatives rejected.**

- *Filter fetched pages in memory*: leaks out-of-scope counts and can miss matches on later pages.
- *Trust a client-supplied `churchId`*: violates zero-trust and FR-005.
- *Add an implicit "member's own church" fallback for legacy `isAdmin` rows*: the clarified spec
  says no assignment means no access. A legacy `Member.isAdmin` flag is presentation/legacy state,
  not an authorization grant. Any legacy admin without an explicit scope or active assignment
  correctly sees the empty state; remediation is to create the assignment.

**Implementation notes.**

- `SecurityUtils.getScopedChurchIds()` is reused unchanged; no second hierarchy walker is added.
- `MemberServiceImpl.getAllMembers` already short-circuits an empty scope; keep that shape.
- `ChurchServiceImpl.getChurches(Pageable, String)` already uses `searchByIdIn` / `findByIdIn` and
  returns an empty `PageImpl` for an empty scope; no selector backend rewrite is required.

---

## Decision 2 — Scoped member search: replace the single-church path with `searchByChurchIdIn`

**Decision.** Change `MemberServiceImpl.searchMembers(query, pageable, baptised)` for non-super
admins from `securityUtils.getLoggedInUserChurch()` plus `findByChurchIdAndName` to
`securityUtils.getScopedChurchIds()` plus `searchByChurchIdIn`. Add a baptised variant of the
repository query (or extend the existing JPQL with an optional `:baptised` predicate) so filtering
and counting remain database-side. Short-circuit an empty scope to an empty page.

**Rationale.**

- This is the one material scope gap left in `api-service`. A church admin who manages a parent and
  several sub-churches currently searches only the church attached to their own member row, so
  results from assigned descendants are missing and the result shape differs from the list.
- Reusing the existing `searchByChurchIdIn` JPQL keeps the same name/phone/email matching rules as
  global search and applies `m.church.id IN :churchIds` before pagination.
- `baptised` must be part of the same query; filtering after paging would make totals wrong.

**Alternatives rejected.**

- *Call `getAllMembers` then filter in memory*: breaks pagination/count correctness.
- *Union per-church result pages*: cannot produce a stable global sort or total.
- *Keep the single-church path and document it*: violates FR-001/FR-003 and SC-001.

**Failure behaviour.** If scope cannot be resolved, return an empty page with total 0 and log a
warning. No fallback to `searchAll`.

---

## Decision 3 — Self-exclusion is conditional on management-viewer authority and applied in SQL

**Decision.** For a non-super-admin caller who holds any authority that a management row exposes
(`MEMBERS:UPDATE`/`DELETE`, `DEACONS:CREATE`/`UPDATE`, `ELDERS:CREATE`/`UPDATE`, or
`CHURCH:UPDATE`), add `m.id <> :selfMemberId` to the scoped list and search predicates — including
the church-filtered `/api/v1/members/church-members/{churchId}` list. Determine `selfMemberId` from
`SecurityUtils.getCurrentMemberOrNull()`. Read-only `MEMBERS:VIEW` callers (for example an elder)
do not get the predicate, so the directory still shows the church administrator and the row remains
openable. If the caller has no member row, no exclusion is possible and no row can match the caller.

**Rationale.**

- The clarified definition of "inappropriate" is a management list whose rows expose actions that
  can target the viewer. A read-only directory is explicitly outside that definition (FR-030).
- Applying the predicate in SQL keeps `totalElements` equal to the visible manageable set
  (FR-028/FR-029) and avoids the classic "page shows 9 of 10" bug.
- Permission-derived behaviour is server-controlled; no client flag can widen or narrow the scope.

**Alternatives rejected.**

- *Always exclude self for every non-super-admin*: hides the administrator from read-only viewers,
  contradicting FR-030 and breaking US5.
- *Hide the row only in React*: counts stay wrong and a direct request exposes the row.
- *Fetch then drop the row in the service*: violates Constitution VIII and breaks totals.

**Implementation notes.**

- Add repository variants or optional `:excludeMemberId` predicates for
  `findAllByChurchIdIn`, `findAllByChurchIdInAndIsBaptised`, `searchByChurchIdIn`, the baptised
  search variant, `findAllByChurchId` (church-filtered list), and
  `findAllByChurchIdAndIsBaptised`. A single nullable predicate keeps one query per case.
- `getCurrentMemberOrNull()` already resolves by identifier and falls back to the `uid` claim.
- `MemberRepository.countByChurchIdIn` used by the dashboard is a separate surface; the dashboard
  counter is a scoped total, not a management list, and is not self-excluded. This is intentional:
  the spec only requires self-exclusion from lists whose rows expose self-targetable actions.
  The difference is documented so it is not mistaken for a leak; the dashboard must still be scoped.

---

## Decision 4 — The auth governance list returns no rows to non-super-admin church administrators

**Decision.** Change `UserGovernanceService.listUsers()` so a non-super-admin **church administrator**
receives an empty list instead of `List.of(actor)`; pastors, treasurers, and other non-super-admin
roles keep their existing behavior. Keep `getUser(targetUserId)` self-only for non-super-admins
unless a separately authorized directory path is used. The church administrator's own profile
remains available through the profile/session surfaces, not through the management list.

**Rationale.**

- The current actor-only list is exactly the US4 problem: the `Admins` page renders the actor as a
  manageable row with role assign/revoke actions.
- Returning an empty list is the safest interim boundary because `auth` has no church hierarchy and
  cannot authorize a broader user directory. It also keeps cross-tenant protection.
- Super admins still see every account (FR-031).

**Alternatives rejected.**

- *Exclude the actor and return all other users*: would turn the governance list into a cross-tenant
  directory for a church-scoped operator.
- *Add church scope to auth*: duplicates `api-service` hierarchy ownership and expands the feature
  far beyond its five gaps.

**Implementation notes.**

- Empty list shape remains `[]`, so the existing client handles it without a transport change.
- `Admins.tsx` currently joins `useUsers()` to decide account existence and role buttons. With an
  empty list it must render an explicit “governance list unavailable” state and must not offer
  “Create account” for every member row; the members-derived list remains for directory context.
- `assignRole`/`revokeRole` remain `ROLES:UPDATE`-gated; church admins do not hold that permission
  in the canonical baseline, so they cannot mutate another account even if a future list exposes it.

---

## Decision 5 — One self-role guard in each service, one cross-service error code

**Decision.** Introduce a small `SelfTargetGuard` in `api-service` and the equivalent private check
in `UserGovernanceService` in `auth`:

- `api-service`: `DeaconServiceImpl.createDeacon` and `ElderServiceImpl.makeElder` compare the target
  `Member.userId` with `SecurityUtils.getCurrentUserIdOrNull()` before loading/creating the role
  record, and assert the target church is in scope. Also apply the guard to the deacon update path
  (`PUT /api/v1/deacons/{id}`), which mutates the member.
- `auth`: `assignRole` and `revokeRole` compare `actor.getId()` with `targetUserId` and reject **any**
  self-directed role change, not only `DEACON`/`ELDER`, to satisfy Constitution III/VIII. The same
  rule applies to self `setDirectPermissions`.
- Both throw a `403` with code `SELF_ROLE_CHANGE_FORBIDDEN` and a clear, non-disclosing message.
  The denial is recorded as exactly one denied audit outcome and never as a successful change.

**Rationale.**

- Hiding the button is not a control. The api-service paths create the deacon/elder records and
  publish role events; the auth paths mutate the authoritative role set. Both must reject.
- One error code keeps the UI and contract tests deterministic across services.
- The guard runs before any repository save or event publication, so denied attempts have zero
  side effects.

**Alternatives rejected.**

- *Only guard the UI*: fails FR-022/FR-032 and is trivially bypassed.
- *Only guard auth*: the api-service create path publishes an event and can grant the role without
  going through `assignRole`.
- *Use a generic `AccessDeniedException` message*: FR-023 asks for a clear explanation; a specific
  code is also easier to assert in negative tests.

**Concurrency.** The check is deterministic and runs before the write. Two concurrent self-directed
requests both read the same actor identity and both fail; no optimistic-lock retry can turn a denial
into a grant. Cross-user duplicate assignment continues to use the existing duplicate rules.

---

## Decision 6 — Self-targeted management actions are denied independently of row hiding

**Decision.** Reject the caller's own member id on:

- `PUT /api/v1/members/{id}` and `DELETE /api/v1/members/{id}`;
- `PUT /api/v1/church-admin/{id}` (make church admin);
- the deacon update path (`PUT /api/v1/deacons/{id}`) that mutates the member record.

Return `403 SELF_TARGET_FORBIDDEN` with no state change for a self-targeted request; use
`403 AUTHZ_FORBIDDEN` only for a separate out-of-scope church check (for example make-admin). The
member row is hidden from the management list for the same caller, but the direct request is denied
independently.

**Rationale.**

- FR-032 explicitly requires the direct path to be denied even when the row is hidden.
- Self-delete and self-promotion are lockout/escalation paths; a hidden row is only a usability aid.

**Alternatives rejected.**

- *Return 404 for self-target*: the caller is known and in scope, so a clear denial is more accurate
  and does not create a misleading "record disappeared" state.
- *Allow self-edit for convenience*: profile editing already exists separately; management-endpoint
  self-edit is not required and creates accidental privilege/church changes.

**Implementation notes.**

- `ChurchAdminServiceImpl.setChurchAdmin` currently has no scope assertion. Add
  `securityUtils.assertChurchScope(member.getChurch().getId())` before any mutation, then the
  self-target guard, then the existing admin-replacement logic.
- `updateMember` already asserts scope for both the current and target church; add the self-target
  guard before mutating fields.
- `deleteMember` already asserts scope; add the guard before setting `deleted`.

---

## Decision 7 — Non-disclosure: missing and out-of-scope member details share one `404` shape

**Decision.** For member-by-id read and mutation endpoints, resolve the member first. If it does not
exist, throw `ResourceNotFoundException` as today. If it exists but its church is outside the
caller's scope, throw the same `ResourceNotFoundException` with the same status, code, message
shape, and correlation-id behaviour. Do not use `AccessDeniedException` for a member-id resource.
Church-scoped list endpoints (`/church-members/{churchId}`) keep `403 AUTHZ_FORBIDDEN` for an
out-of-scope church because the resource being addressed is the church, not a member record.

**Rationale.**

- FR-038 and SC-013 require the two conditions to be indistinguishable in status, message, and data.
- The existing `GlobalExceptionHandler` already maps `ResourceNotFoundException` to `404 NOT_FOUND`
  with a stable `ErrorResponse` shape, so no handler change is required for this part.
- Keeping `403` for church-scoped endpoints avoids pretending a church does not exist when the
  caller simply does not manage it, and matches existing `009` semantics.

**Alternatives rejected.**

- *Return `403` for out-of-scope detail*: lets a caller probe whether a member id exists.
- *Return `404` for out-of-scope church lists*: would break existing `009` contract and confuse
  hierarchy management.

**Out-of-scope denial audit.** The out-of-scope branch records one structured denial
(`outcome = "DENIED"`, reason `MEMBER_OUTSIDE_SCOPE`, actor, target member id, correlation id) through
a `REQUIRES_NEW` audit writer so the denial survives even if the request transaction rolls back. It
must not create a member/role/outbox success row and must not alter the `404` response in any way
(status, code, message, or body keys stay identical to the missing-row case). The denial row is
internal; it is never returned to the caller. This satisfies FR-039 and the Constitution VIII/IX
audit requirements without weakening non-disclosure.

**Timing.** Both paths perform the same primary lookup and the same scope resolution; the response
construction is identical. Tests assert status, code, and body keys, not just status, and assert that
the out-of-scope branch produces exactly one denial audit row while the missing-row branch produces
none.

---

## Decision 8 — Read-only detail is an additive sibling endpoint with a safe projection

**Decision.** Add:

- `GET /api/v1/members/{id}/directory` — requires `MEMBERS:VIEW`; returns `MemberDirectoryResponse`
  with id, first/middle/last name, gender, email, phone, church `{id,name,address}`, and
  `readOnly: true`. It excludes `userId`, `isAdmin`, `userType`, baptism/role/credential fields, and
  all mutation affordances.
- `GET /api/v1/members/directory/by-user/{userId}` — requires `MEMBERS:VIEW`; resolves an
  administrator account that has no linked member row. It authorizes the account's church
  affiliation (active assignment or `user_church_scope`) against the caller's `getScopedChurchIds()`,
  then fetches safe identity fields from `auth` through the internal endpoint in Decision 9.
- Both return `404 NOT_FOUND` for a missing record, an out-of-scope record, or an account with no
  resolvable church affiliation.

Keep `GET /api/v1/members/{id}` as the management detail requiring `MEMBERS:READ` and returning the
existing `MemberResponse`. The web app chooses the directory endpoint when the caller lacks
`MEMBERS:READ`/management authority.

**Rationale.**

- It is additive: existing management consumers and response shapes are untouched.
- A dedicated projection is the clearest way to guarantee FR-034's withholding requirement without
  nulling fields in `MemberResponse` or teaching the client to ignore them.
- `MEMBERS:VIEW` is the permission the spec names ("member-view permission") and is already the gate
  for the member list. Requiring `READ` for the read-only view recreates the original bug for elders,
  whose canonical role has `MEMBERS:VIEW` but not `MEMBERS:READ`.

**Alternatives rejected.**

- *Relax `GET /members/{id}` to `MEMBERS:VIEW` and return the full response*: exposes `userId`,
  `isAdmin`, and management metadata to read-only viewers, and blurs the management contract.
- *Reuse `MemberResponse` with a `readOnly` flag and null fields*: changes an existing schema and
  makes it easy for a future client to render withheld data.
- *Build a second front-end page*: unnecessary; `PersonDetail` can render a read-only branch.

**Front-end behaviour.**

- `/members` route permission changes from `can_read_members` to `can_view_members` so viewers with
  only `MEMBERS:VIEW` can reach the directory; management actions remain gated by
  `MEMBERS:UPDATE`/`DELETE`/`CREATE` (already implemented in `Members.tsx`).
- `/members/:id` keeps `can_view_members`. `PersonDetail` fetches `peopleApi.get` only when the
  viewer has `MEMBERS:READ`; otherwise it fetches the directory projection and hides Edit, Delete,
  Make Church Admin, deacon/elder controls, and church loading.
- Add `/members/by-user/:userId` for account-only administrators surfaced by governance/assignment
  views, rendering the same read-only profile.

---

## Decision 9 — Account-only administrators use a service-token internal identity lookup

**Decision.** Add `GET /internal/v1/users/{userId}/directory-profile` to `auth`, guarded by the
existing `InternalServiceTokenFilter` and shared service token. It returns only `userId`,
`username`, `fullName`, `email`, and `phoneNumber` (`users.full_name` is the only stored name field).
`api-service` calls it
from a small `IdentityDirectoryClient` only after its own scope check succeeds. A timeout, non-2xx,
missing token, or malformed body causes a non-disclosing `404` (fail closed).

**Rationale.**

- An administrator provisioned directly in `auth` may have a `user_church_scope` but no member row,
  so api-service cannot render a name or contact from `members`.
- The browser must not call the auth governance API for another account: `getUser` is self-only for
  non-super-admins, and the governance list now returns empty for a non-super-admin church
  administrator (other non-super-admin roles are unchanged).
- The internal route is not exposed through nginx and follows the existing
  `CredentialProvisioningClient` service-token pattern, so it does not widen the public attack
  surface.

**Alternatives rejected.**

- *Store identity copies in `user_church_scopes`*: duplicates PII and creates a sync problem.
- *Let the viewer call `/api/v1/users/{id}`*: auth cannot authorize church hierarchy and the
  existing self-only rule would deny it.
- *Return only "Church administrator" with no name*: does not satisfy "identify and contact".

**Failure behaviour.** If affiliation cannot be resolved, or the auth lookup fails, return the same
`404 NOT_FOUND` used for a missing member. Log only the correlation id and outcome, never the
returned PII.

---

## Decision 10 — The add-member selector is reused, then verified against the spec

**Decision.** Keep `ChurchCombobox` → `useChurchSearch` → `GET /api/v1/churches` as the selector.
Verify and, only where missing, add:

1. Exact managed scope (assigned churches + all descendants) from `getScopedChurchIds()`;
2. Paged/infinite reachability with no 200-item cap and no unmanaged church;
3. Selected-chip persistence for an existing in-scope church outside the first page;
4. Explicit no-managed-churches state and blocked submission;
5. Required-church focus and preservation of other entered values;
6. Accessible names, live result counts, loading/empty/error states, and keyboard operation.

`saveMember` already asserts `assertChurchScope(memberRequest.getChurchId())` before creating, so a
manipulated request cannot file a member under an unmanaged church. Add a negative test proving no
member row is created.

**Rationale.**

- `011` already rebuilt this flow and `ChurchServiceImpl` already applies the same scoped
  `searchByIdIn`/`findByIdIn` queries. A second selector would duplicate code and risk drift.
- The remaining work is test coverage and explicit empty/required states, which are smaller and
  safer than a rewrite.

**Alternatives rejected.**

- *Load every church into a `<select>`*: reintroduces the 200-item cap and the original UX defect.
- *Add a new selector endpoint*: duplicates an already-correct scoped contract.

---

## Decision 11 — Performance: scoped `IN` queries plus additive composite indexes

**Decision.** Keep the scope set as an `IN` list and add an additive Liquibase changeset:

- `idx_members_church_deleted (church_id, deleted)`
- `idx_members_church_user (church_id, user_id)`

Both are created with `preConditions` and `onFail="MARK_RAN"`, matching the repository's migration
convention. No query changes its result semantics.

**Rationale.**

- The target is 100 churches and 10,000 members per hierarchy (SC-009), with 2-second visibility.
  The current foreign key gives a single-column `church_id` index; the composite indexes support
  `church_id IN (...) AND deleted = false` and the self-exclusion/user lookups without a filesort on
  the full table.
- The scope set is bounded by the hierarchy size and is computed once per request.

**Alternatives rejected.**

- *Denormalize a scope table*: adds consistency and invalidation cost for a bounded hierarchy.
- *Cache scoped ids*: stale authorization after assignment changes violates FR-008 and
  Constitution VIII.

**Verification.** A repository/performance test seeds 100 churches and 10,000 members, asserts the
first page and total, and checks that page 2 does not scan or filter in memory. Timing assertions
follow the existing `performance` test conventions and remain evidence, not a unit-test gate.

---

## Decision 12 — Test strategy and exact denial assertions

**Decision.** Cover the feature with:

- **Repository slices**: scoped `IN` predicates, self-exclusion predicate, counts, and query plan
  shape for list/search.
- **Service tests**: empty scope, scoped search, conditional self-exclusion, self-target/self-role
  denial before mutation, 404 non-disclosure, and directory projection field allow-list.
- **Contract/MockMvc tests**: exact status, error code, and body keys for `200`, `403`, and `404`;
  no mutation on denial; no out-of-scope data in any page/total.
- **Auth tests**: non-super-admin church administrator list is empty, while pastor/treasurer
  behavior is unchanged; self role assign/revoke for `DEACON`/`ELDER` and
  for any other role, plus self `setDirectPermissions`, is `403 SELF_ROLE_CHANGE_FORBIDDEN`;
  super-admin cross-user assignment still succeeds; internal endpoint rejects missing/invalid service
  token; audit filters apply before pagination.
- **Web unit tests**: `Members` route/actions for `MEMBERS:VIEW`-only, `PersonDetail` read-only branch
  with no Edit/Delete/Make-Admin and no church fetch, `Admins` empty state.
- **Playwright**: two principals with disjoint scopes, direct-id and paged-search negatives, selector
  scope, self-role denial from both API and UI, read-only admin profile for member and elder, and
  keyboard/axe assertions.

**Rationale.** Constitution IV and VII require layered evidence and exact negative assertions; a
generic "not 200" or a DOM-only check would not prove the security property.

**Coverage gate.** >=95% line/statement and branch for changed backend and web modules, or a
documented time-bound exception approved under the constitution's exception process. `CE-013-01` is
the only registered constitution exception and covers only the Tailwind mandate; it does not waive
coverage.

---

## Decision 13 — Legacy self-assigned roles are reviewable, never auto-deleted

**Decision.** No pre-existing `DEACON`/`ELDER` assignment is deleted or rewritten by this feature.
Instead:

- The scoped deacon/elder list responses include each holder's linked member id and user id so a
  reviewer can see who holds the role.
- The auth and api-service audit lists (each exposed as `GET /api/v1/audit-logs` in its own service)
  apply `action`, `actorUserId`, `targetUserId`, and `correlationId` filters **in the repository
  query before `Pageable`**, so a reviewer can list `USER_ROLE_ASSIGNED` rows where
  `actor_user_id = targetUserId` without fetching and filtering a page in memory.
- The deacon/elder list marker is derived from the api-service trail written by the assignment
  paths `createDeacon` and `makeElder` only (`updateDeacon` changes member fields and writes no
  assignment row); a holder with no matching row in that trail is reported as `UNVERIFIED` rather
  than assumed valid.
- The review path is read-only and requires the existing audit-read authority (`SETTINGS:READ` or
  `ROLES:READ`); it mutates no role.

**Rationale.** FR-026 requires detecting and reviewing existing self-assigned records without
destroying data, and Constitution VIII prohibits post-fetch filtering. The current
`AuditLogController` filters in memory after the page is loaded, so it must be moved into the
repository query as part of this feature.

**Alternatives rejected.** *Delete self-assigned rows on deploy*: destroys historical data and offers
no review trail. *Assume every existing row is valid*: hides the very condition FR-026 asks to
surface.

---

## Decision 14 — Route compatibility and the directory church schema are additive

**Decision.** Two compatibility rules keep the change from breaking existing clients:

- The web `/members` route accepts **either** `MEMBERS:VIEW` **or** `MEMBERS:READ`
  (`can_view_members || can_read_members`). Existing `MEMBERS:READ` users keep access; new
  `MEMBERS:VIEW`-only users gain the read-only directory. `App.tsx` must not replace `READ` with
  `VIEW`, which would lock out current management users.
- The directory responses use a new minimal `DirectoryChurch` schema
  (`id`, `name`, `address`). They do **not** reuse the selector's `ChurchSummary`, which carries
  `parentChurchName` and other management fields. Both directory endpoints share this schema.

**Rationale.** INC5 and INC2 from the analysis: an OR gate preserves the existing contract while
widening access, and a dedicated schema prevents accidental field growth in a read-only projection
that FR-034 requires to be minimal.

**Alternatives rejected.** *Replace `READ` with `VIEW` on the route*: a regression for current users.
*Reuse `ChurchSummary`*: leaks extra church fields and couples the read-only projection to the
management selector contract.

---

## Decision 15 — Build and test commands target the module, not a non-existent aggregator

**Decision.** All `quickstart.md` and task commands run from the concrete module directory:

- Backend api-service: `cd src/api/api-service && ./mvnw ...`
- Backend auth: `cd src/api/auth && ./mvnw ...`
- Web: `cd src/web && npm ...`

There is no `src/api/mvnw` and no aggregator POM, so any `src/api/mvnw` invocation would fail. CI and
docs use the same module-scoped commands.

**Rationale.** UND3 from the analysis: the quickstart referenced a wrapper that does not exist,
making the validation steps unrunnable.

**Alternatives rejected.** *Add an aggregator POM*: introduces build structure the repository does not
use and is out of scope for a security-scoping feature.

---

## Decision 16 — Scope the read-only projection, retire export, and deprecate the legacy detail route

**Decision.**

- "Member-view permission" is the concrete `MEMBERS:VIEW` authority; the management detail stays on
  `MEMBERS:READ`, and the `/members` route accepts either. Tests assert the key names, not only the
  `can_*` aliases.
- The read-only projection is the dedicated `GET /api/v1/members/{id}/directory` (and its
  account-only sibling). List, search, and church-filtered responses stay on the unchanged management
  `MemberResponse`; FR-030/FR-034 are scoped accordingly.
- Export is removed from FR-009/FR-040 because the repository has no export surface; adding one is a
  separate feature.
- `GET /api/v1/members/church-members/{churchId}/{memberId}` is deprecated in favour of
  `GET /api/v1/members/{id}`. For one release it returns `MemberResponse` for an in-scope record and
  the same non-disclosing `404 NOT_FOUND` as its replacement; the old `403 AUTHZ_FORBIDDEN` for an
  out-of-scope church is retired.
- Deacon and elder list/detail reads use the same managed scope as member reads (FR-046), and their
  list rows carry `roleAuditProvenance = VERIFIED | UNVERIFIED` so legacy self-assigned roles are
  reviewable without deletion. Provenance is read from the api-service `USER_ROLE_ASSIGNED` audit
  trail written by the assignment paths only (`createDeacon`, `makeElder`); no auth cross-service
  join is added.
- The auth governance list is emptied only for a non-super-admin **church administrator**; other
  non-super-admin roles keep their existing behavior.

**Rationale.** I1, I4, I5, I6, G2, U1, U2 from the analysis: one projection must own the read-only
field allow-list, the deprecated route must not disclose existence differently from its replacement,
and role provenance must be recorded in the api-service audit trail and surfaced as a response field
rather than inferred or fetched through a new cross-service hop.

**Alternatives rejected.** *Keep list endpoints as the read-only projection*: contradicts
`MemberResponse` and FR-034. *Add an export surface now*: expands scope beyond the five feature gaps.
*Delete the legacy route immediately*: breaks existing callers without a migration window.

**Concurrency ownership.** Auth `assignRole`/`revokeRole` is the canonical path for governance role
mutations; api-service `createDeacon`/`makeElder` is a separate scoped path that writes its own
`USER_ROLE_ASSIGNED` audit row and guards deterministically. T102 exercises the auth path in
parallel, and T108 exercises the api-service creation paths in parallel so both self-role surfaces
meet US3 AC7.

