# Implementation Plan: Church Admin Member Visibility & Scope Isolation

**Branch**: `013-church-admin-member-scoping` | **Date**: 2026-12-04 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/013-church-admin-member-scoping/spec.md`

## Summary

Close five related authorization and usability gaps without rebuilding the scoping and selector
machinery delivered by `009-subchurch-admin-management` and `011-member-onboarding-hardening`:

1. **Scoped member visibility.** Make every church-admin member list, search, total, and detail use
   the server-derived managed scope (`user_church_scopes` ∪ active `SubChurchAdminAssignment`
   roots plus every descendant) before counting or paging. The list/detail paths already use
   `SecurityUtils.getScopedChurchIds()`; the material gap is `MemberServiceImpl.searchMembers`,
   which still resolves a single `getLoggedInUserChurch()`. Add query-level self-exclusion and
   composite database indexes for the 100-church / 10,000-member target.
2. **Scoped add-member selector.** Reuse and verify the existing `ChurchCombobox` →
   `useChurchSearch` → `GET /api/v1/churches` path. That endpoint already scopes
   `searchByIdIn`/`findByIdIn` by `getScopedChurchIds()` and returns an empty page when no scope
   exists. Add the explicit no-managed-churches state, required-church focus behaviour, and
   server-side create rejection where they are missing rather than introducing a second selector.
3. **Self-role prohibition.** Add an authoritative self-target guard to the two api-service role
   creation paths (`DeaconServiceImpl.createDeacon`, `ElderServiceImpl.makeElder`) and to the auth
   role governance paths (`UserGovernanceService.assignRole`/`revokeRole`). `DEACON`/`ELDER` remain
   the mandatory minimum, but the auth guard rejects **any** self-directed role or direct-permission
   mutation to satisfy Constitution III/VIII. Denials use one cross-service error code and produce
   no role, permission, session, or audit-success state.
4. **Self-exclusion from management lists.** For non-super-admin callers that hold management or
   role-assignment authority, exclude the caller's own member row at the SQL predicate level from
   `/api/v1/members`, `/api/v1/members/search`, **and** the church-filtered
   `/api/v1/members/church-members/{churchId}` list, so totals and pages stay consistent. The auth
   governance list returns no rows to non-super-admin church administrators instead of the
   actor-only row (pastors, treasurers, and other non-super-admin roles are unchanged), and the
   `Admins` page must degrade explicitly instead of treating every account as missing. Direct
   self-targeted management actions (member update/delete, make-church-admin, deacon update)
   are denied independently of the hidden row.
5. **Read-only church-administrator detail.** Add a directory read endpoint gated by
   `MEMBERS:VIEW` that returns only identity and church-affiliation fields for members, plus a
   `by-user` variant for administrator accounts that have no linked member record. Out-of-scope and
   nonexistent records return the same `404 NOT_FOUND` shape. The web detail page renders a
   read-only profile and never mounts Edit/Delete/Make-Admin/role controls.

The feature introduces no new service, table, role, or permission. It adds one internal
auth-to-api read-only identity lookup, one additive Liquibase index changeset, additive response
DTOs/endpoints, and front-end read-only gating. `009` remains the authority for hierarchy scope and
`011` remains the authority for onboarding, church selection, and credential handling.

## Technical Context

**Language/Version**: Java 21, Spring Boot 4.0.6 (`auth`, `api-service`); TypeScript ~5.8, React 19.0, Vite 6.3 (`web`)

**Primary Dependencies**: Spring Web/Security/Validation/Data JPA/Liquibase/Actuator/Micrometer, MySQL, Kafka, Redis; TanStack Query 5, React Router 7, react-hot-toast, i18next; JUnit 5/Mockito/MockMvc/Testcontainers; Vitest 4 + React Testing Library; Playwright 1.60. No new runtime dependency.

**Storage**: MySQL via Liquibase is authoritative for `members`, `churches`, `user_church_scopes`, `subchurch_admin_assignments`, roles, permissions, and governance audit. Redis remains non-authoritative for rate limiting and step-up tokens. No new table or datastore. The only schema change is an additive composite index changeset for scoped member reads.

**Testing**: Maven/JUnit/Mockito/Spring Boot slices/Testcontainers in `src/api/api-service` and `src/api/auth`; Vitest + RTL in `src/web`; Playwright cross-stack E2E in `src/web/e2e`. Release evidence requires >=95% line/statement and branch coverage for in-scope backend units (JaCoCo) and web modules (Vitest coverage), plus negative security tests that assert exact status and error code with zero unauthorized side effects.

**Target Platform**: Linux/Docker-hosted Spring Boot microservices behind nginx; modern desktop and mobile browsers.

**Project Type**: Web application with a microservice backend (`src/api/auth`, `src/api/api-service`) and a React frontend (`src/web`).

**Performance Goals**: Scoped member lists, searches, and the church selector return their first page within 2 seconds for a managed hierarchy of up to 100 churches and 10,000 members (SC-009). Scope filtering and self-exclusion happen in SQL before count/pagination, so page N costs the same as page 1 and totals never require loading the scoped set into memory.

**Constraints**: Server-derived scope only (no client-supplied church/user id may widen it); fail closed on missing scope; identical non-disclosing `404 NOT_FOUND` for missing and out-of-scope detail; no self-elevation by any user through any path, including self-directed role or direct-permission changes beyond `DEACON`/`ELDER`; no role/permission/credential/account-administration controls in the read-only detail; no regression to `009` hierarchy management, `010` global search/dashboard, or `011` onboarding/search; WCAG 2.1 AA for selector, lists, detail, and denial/empty states.

**Scale/Scope**: Up to 100 churches and 10,000 members per managed hierarchy; 5 user stories, 46 functional requirements, 15 success criteria; 2 backend services and 1 web app.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Gate | Status | Notes |
|------|--------|-------|
| I. Architecture Boundaries & Stack Integrity | PASS (Registered Exception CE-013-01, Expires 2027-06-30) | All work stays in the existing `auth`, `api-service`, and `web` projects. Member/church data stays in `api-service`; identity/role data stays in `auth`. The only new cross-service hop is a service-token-guarded read-only identity lookup for the no-member-record directory case, consistent with the existing internal credential client pattern. This feature introduces no new runtime dependency or CSS framework. Constitution I requires Tailwind CSS for `src/web/`; `src/web/package.json` currently has no Tailwind dependency and the app uses plain CSS. Registered exception `CE-013-01` (effective 2026-12-04, expires 2027-06-30) covers this pre-existing gap and is recorded in the constitution's Exception Register; no principle text is amended. |
| II. Contract-First Evolution & Backward Compatibility | PASS WITH PLAN | New directory endpoints/DTOs and the internal identity endpoint are additive. Existing member list/search/detail/mutation paths keep their routes, paging shape, and permission resources. `GET /api/v1/members/{id}` remains the management detail (`MEMBERS:READ`); the read-only path is a new sibling. `MemberResponse` is unchanged. No existing response field changes type or meaning. The only pre-013 status change is the documented deprecation of `GET /api/v1/members/church-members/{churchId}/{memberId}`, whose out-of-scope response changes from `403 AUTHZ_FORBIDDEN` to `404 NOT_FOUND` to match `GET /api/v1/members/{id}`; the contract and T082 assert that change explicitly. Contract tests cover old and new consumers. |
| III. Zero-Trust Security, Credential Lifecycle & RBAC Enforcement | PASS | Scope is derived from verified principal claims plus authoritative `user_church_scopes`/active assignments; client-supplied church ids are validated with `assertChurchScope` and never grant scope. Denials fail closed. Self-role and self-target guards are server-side and independent of hidden UI rows; the auth guard covers every role and direct-permission change, not only `DEACON`/`ELDER`. The internal identity endpoint requires the existing constant-time service token, is not routed through nginx, and returns only directory-safe fields. No credential is read, returned, or logged by this feature. |
| IV. Comprehensive Test Execution & 95% Coverage Mandate | PASS WITH PLAN | Layered plan: repository slice tests for query-level scope/self-exclusion predicates; service tests for scope, self-target, and non-disclosure; MockMvc contract tests for status/code/body shapes; auth governance tests for self-role and empty list; web unit tests for read-only rendering and selector states; Playwright cross-principal journeys. Targeted runs gate each task; release gate requires >=95% or a documented time-bound exception. |
| V. Observability, Operability, Data Platform & Attack Surface Discipline | PASS WITH PLAN | Structured warnings/audit for denied self-role and self-target attempts, without credentials or unnecessary PII. The internal directory endpoint is not exposed through nginx, requires the service token, and returns a minimal field set. No new metric cardinality by church/user. |
| VI. Supply Chain Security, Enforceable Vulnerability Gates & Linting | PASS | No new runtime library or transitive dependency. Existing Checkstyle/SpotBugs/Semgrep/SCA/ESLint gates remain. Only standard JDK/Spring and existing TypeScript/React primitives are used. |
| VII. Scoped Web UX/QA Automation & Negative Security Tests | PASS WITH PLAN | Playwright covers the scoped selector, no-managed-church state, self-exclusion empty state, read-only admin profile for a member/elder, denial for a principal without member-view, cross-church denial, and keyboard/screen-reader behaviour. Negative tests assert exact status/code and that no row, role, or member state changed. |
| VIII. Cache-Safe Authorization, Multi-Tenant IDOR Defense & Query-Level Scoping | PASS | `getScopedChurchIds()` is resolved per request and the resulting ids are passed into repository queries; no authorization result is cached. Self-exclusion is a SQL predicate, not an in-memory filter of a page, and applies to the main, search, and church-filtered member lists. Direct id access re-authorizes against the resolved scope and returns a non-disclosing 404. Cross-principal tests use two scopes and multi-page data. |
| IX. Transactional Consistency & Domain Validation | PASS WITH PLAN | Self-role and self-target checks run before any mutation; denial leaves no role, assignment, member, or audit-success row, and a denied-outcome audit is written in a `REQUIRES_NEW` transaction. Read-only directory endpoints are transactional reads. Existing member create/update transaction and outbox behaviour is untouched. |
| X. Fail-Safe Configuration, Tooling & Test Integrity | PASS | Missing scope or unresolved identity fails closed (empty page/404), never global fallback. The internal client treats a missing/blank token or non-2xx as unavailable and denies the directory lookup. Liquibase index creation uses `preConditions` + `onFail="MARK_RAN"` conventions already used in this repository. Tests assert exact codes and exact side-effect counts. |
| XI. Adversarial Threat Modeling & Zero-Vulnerability Engineering | PASS WITH PLAN | Threat notes cover cross-church IDOR, scope widening via request parameters, self-elevation through hidden/duplicate paths, self-targeted lockout, non-disclosure differences (status/body/timing), internal-endpoint spoofing, and stale scope during an assignment change. Every threat maps to a negative test; no unresolved high/critical finding is accepted. |

### Dated Constitution Exception — CE-013-01

| Field | Value |
|-------|-------|
| Exception ID | `CE-013-01` |
| Principle | I. Architecture Boundaries & Stack Integrity |
| Requirement | `constitution.md:31` — the web frontend MUST be built with React, TypeScript, and Tailwind CSS |
| Current state | `src/web/package.json` has no Tailwind dependency; `src/web/` uses plain CSS |
| Scope | `src/web/` only; this feature adds no CSS framework or runtime dependency |
| Rationale | `013` is a security and authorization-scoping feature; retrofitting Tailwind inside it would mix a platform-wide UI migration into security work and inflate the change and risk surface. The deviation is pre-existing and confined to presentation. |
| Risk assessment | Low — no new styling system, runtime dependency, data model, or security behavior; the app already uses plain CSS; Playwright accessibility and responsive journeys cover layout and states. |
| Effective | 2026-12-04 |
| Expiry | 2027-06-30 |
| Owner | Platform Web Lead (feature owner, `013-church-admin-member-scoping`) |
| Remediation | A dedicated follow-up spec migrates `src/web/` to Tailwind and closes this entry; remove the entry earlier if that spec completes before expiry, and re-review before the expiry date. |
| Constitution change | Exception recorded in the `.specify/memory/constitution.md` **Constitution Exception Register** as `CE-013-01`; no principle text is amended |

This exception is registered in the authoritative Exception Register with the same owner, rationale,
risk assessment, expiry, and remediation. Until it expires, constitution checks treat Gate I as
**PASS (registered dated exception)** and reference `CE-013-01`; after the migration spec completes,
the exception is removed and Gate I must pass on its own.

**Post-Design Re-check**: PASS. Phase 1 keeps authorization in the services, makes scope and
self-exclusion query-level across every member list (including the church-filtered list), keeps all
existing contracts intact, and adds only additive read surfaces. Registered exception `CE-013-01` is
recorded for the pre-existing `src/web` Tailwind gap in the constitution's Exception Register and
expires 2027-06-30. No principle text is amended.

## Project Structure

### Documentation (this feature)

```text
specs/013-church-admin-member-scoping/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── checklists/
│   └── requirements.md
└── contracts/
    ├── member-scoping.openapi.yaml
    └── identity-directory.openapi.yaml
```

### Source Code (repository root)

```text
src/
├── api/
│   ├── api-service/
│   │   ├── src/main/java/com/mikkytrionze/churchmanagement/
│   │   │   ├── shared/
│   │   │   │   ├── security/
│   │   │   │   │   ├── SecurityUtils.java                  # authority/self helpers; scope reuse from 009
│   │   │   │   │   └── SelfTargetGuard.java                # NEW: self-target + self-role denial
│   │   │   │   ├── audit/
│   │   │   │   │   ├── SecurityDenialAuditService.java     # NEW: REQUIRES_NEW denied-outcome audit
│   │   │   │   │   ├── AuditLogController.java             # query-level actor/target filters for provenance review
│   │   │   │   │   └── AuditLogRepository.java             # action + resource-id filters before pagination
│   │   │   │   └── exception/
│   │   │   │       ├── SelfRoleChangeNotAllowedException.java # NEW
│   │   │   │       ├── SelfTargetNotAllowedException.java     # NEW
│   │   │   │       └── handler/GlobalExceptionHandler.java # map denials to 403 SELF_ROLE_CHANGE_FORBIDDEN / SELF_TARGET_FORBIDDEN
│   │   │   ├── member/
│   │   │   │   ├── api/
│   │   │   │   │   ├── MemberController.java               # VIEW gates for list/detail-directory; self-target semantics
│   │   │   │   │   └── response/
│   │   │   │   │       ├── MemberDirectoryResponse.java    # NEW: safe read-only projection
│   │   │   │   │       ├── DirectoryChurch.java            # NEW: minimal id/name/address projection
│   │   │   │   │       ├── RoleHolderResponse.java         # NEW: management fields + roleAuditProvenance
│   │   │   │   │       └── RoleHolderPage.java             # NEW: page of RoleHolderResponse
│   │   │   │   ├── application/
│   │   │   │   │   ├── mapper/MemberDirectoryMapper.java   # NEW
│   │   │   │   │   └── service/MemberServiceImpl.java      # scoped search, conditional self-exclusion, 404 non-disclosure
│   │   │   │   ├── domain/repository/MemberRepository.java # scoped + self-excluded query variants
│   │   │   │   └── infrastructure/directory/IdentityDirectoryClient.java # NEW: internal auth lookup
│   │   │   ├── churchAdmin/
│   │   │   │   └── application/service/ChurchAdminServiceImpl.java # self-target + scope guard
│   │   │   ├── deacon/
│   │   │   │   ├── application/service/DeaconServiceImpl.java   # self-role + scope guard; scoped list/search
│   │   │   │   └── domain/repository/DeaconRepository.java      # scoped read/search queries
│   │   │   ├── elder/
│   │   │   │   ├── application/service/ElderServiceImpl.java     # self-role + scope guard; scoped list/search
│   │   │   │   └── domain/repository/ElderRepository.java        # scoped read/search queries
│   │   │   ├── church/
│   │   │   │   ├── application/service/ChurchServiceImpl.java # verified scoped selector (no rebuild)
│   │   │   │   └── api/ChurchController.java                  # unchanged
│   │   │   └── dashboard/application/service/DashboardServiceImpl.java # verified scoped count + self-exclusion note
│   │   └── src/main/resources/db/changelog/
│   │       ├── db.changelog-master.xml
│   │       └── v2/017-member-scope-indexes.xml              # NEW: members(church_id, deleted), members(church_id, user_id)
│   └── auth/
│       └── src/main/java/com/mikkytrionze/auth/
│           ├── user/
│           │   ├── api/InternalUserDirectoryController.java # NEW
│           │   └── application/service/
│           │       ├── UserDirectoryService.java            # NEW: safe identity projection
│           │       └── UserGovernanceService.java           # any self-role/permission guard; empty list for non-super-admin church administrator
│           ├── common/api/AuditLogController.java           # query-level actor/target filter for legacy self-assigned review
│           └── common/infrastructure/security/InternalServiceTokenFilter.java # verification only: already filters all /internal/**
├── web/
│   ├── src/
│   │   ├── pages/
│   │   │   ├── Members.tsx                                 # management-only actions, self row absent, church-filtered exclusion, empty state
│   │   │   ├── PersonDetail.tsx                            # read-only directory mode; no mutation controls; URL-state return
│   │   │   └── Admins.tsx                                  # empty/unknown governance list; no self role actions
│   │   ├── hooks/usePeople.ts                              # directory hooks
│   │   ├── services/api.ts                                 # directory endpoints/types
│   │   ├── App.tsx                                         # /members accepts MEMBERS:VIEW or READ; by-user directory route
│   │   └── components/ChurchCombobox.tsx                   # verified from 011 (no rebuild)
│   └── e2e/
│       └── church-admin-member-scoping.spec.ts             # NEW cross-principal journey
```

Test locations follow the existing layout: `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/...`,
`src/api/auth/src/test/java/com/mikkytrionze/auth/...`, `src/web/src/**/*.test.tsx`, and
`src/web/e2e/`.

**Structure Decision**: Keep the existing web + microservice layout. `api-service` owns member and
church data and remains the authorization point for member scope; `auth` owns identity and role
state. The web app extends the existing `Members`, `PersonDetail`, and `Admins` pages rather than
adding a new directory application. The church selector built in `011` is reused as-is.

## Phase 0: Outline & Research

All technical unknowns are resolved in [research.md](./research.md). Key outcomes:

- **Scope source is unchanged.** Reuse `SecurityUtils.getScopedChurchIds()` from
  `009-subchurch-admin-management`: explicit `user_church_scopes` ∪ active
  `SubChurchAdminAssignment` roots, plus every descendant via
  `ChurchRepository.findIdsByParentChurchIdIn`. An empty result is a legitimate no-access state and
  must produce an empty page / denial, never a global fallback. Legacy `Member.isAdmin` is not an
  authorization source; only explicit scope or an active assignment grants visibility.
- **The scoped-list gap is search.** `getAllMembers`, `getAllChurchMembers`, `getChurchMember`, and
  `getById` already use scoped repositories/`assertChurchScope`. `searchMembers` still calls
  `getLoggedInUserChurch()` and a single-church query, so it is switched to
  `searchByChurchIdIn(scopedIds, …)` with an empty-set short circuit and a baptised variant.
- **Self-exclusion is conditional and query-level.** A non-super-admin caller with management or
  role-assignment authority (`MEMBERS:UPDATE`/`DELETE`, `DEACONS:CREATE/UPDATE`,
  `ELDERS:CREATE/UPDATE`, `CHURCH:UPDATE`, or the equivalent authority forms) gets
  `m.id <> :selfMemberId` added to the scoped list/search predicates — including the
  church-filtered `/api/v1/members/church-members/{churchId}` list — so totals and pages match the
  manageable set. A read-only `MEMBERS:VIEW` caller keeps the unchanged management
  `MemberResponse` rows, including the church administrator, so the detail link remains usable; the
  dedicated read-only projection is only `GET /api/v1/members/{id}/directory`.
- **The auth governance list becomes empty for non-super-admin church administrators.** Today it
  returns the actor as the only row, which exposes self role/status actions on the `Admins` page. It
  should return no rows for that role; pastors, treasurers, and other non-super-admin roles keep
  their existing behavior. Their own profile remains available outside the management list.
  Because `Admins.tsx` joins that list to decide account existence, it must render an explicit
  “governance list unavailable” state instead of treating every member as accountless.
- **Self-role guards belong in both services.** api-service deacon/elder creation and auth
  `assignRole`/`revokeRole` each compare the target identity to the actor before mutation. The auth
  guard rejects **any** self-directed role or direct-permission change (Constitution III/VIII), with
  `DEACON`/`ELDER` as the feature’s explicit minimum. The denial is a `403` with code
  `SELF_ROLE_CHANGE_FORBIDDEN`, creates no role/permission/session/member change, and records a
  denied audit outcome rather than a success.
- **Legacy self-assigned roles stay reviewable.** No legacy `DEACON`/`ELDER` record is deleted.
  The scoped deacon/elder lists expose each holder’s linked user id and a `roleAuditProvenance`
  marker derived from the api-service `USER_ROLE_ASSIGNED` audit trail written by the assignment
  paths only (`createDeacon`, `makeElder`; `updateDeacon` writes no assignment row); no auth
  cross-service join is added. The auth audit list remains
  filtered by `USER_ROLE_ASSIGNED` actor/target **in the database before pagination** for governance
  assignments, so a principal holding the audit-read authority (`SETTINGS:READ` or `ROLES:READ`) can
  identify self-assigned records; records with no provenance are reported as unverified.
- **Self-targeted management actions are denied independently of row hiding.** `PUT/DELETE
  /api/v1/members/{id}`, `PUT /api/v1/church-admin/{id}`, and `PUT /api/v1/deacons/{id}` reject the
  caller's own member id with a non-disclosing `403` and no state change.
- **Missing and out-of-scope detail are indistinguishable.** `GET /api/v1/members/{id}` and
  member mutation paths resolve the row first and return the same `404 NOT_FOUND` shape for
  "does not exist" and "exists outside scope". A structured denial is recorded internally on the
  out-of-scope branch without changing the response. Church-scoped list endpoints keep `403` for a
  church the caller does not manage because the church id, not a member record, is the resource.
- **Read-only detail is a new sibling contract.** `GET /api/v1/members/{id}/directory` requires
  `MEMBERS:VIEW` and returns only id, name, gender, contact, church id/name/address, and a
  `readOnly: true` marker. `GET /api/v1/members/directory/by-user/{userId}` handles administrator
  accounts with no member row: api-service authorizes the account's church affiliation against the
  viewer's scope, then calls a service-token-guarded auth directory endpoint for safe identity
  fields. Both return `404` for missing, unscoped, or unaffiliated accounts.
- **The selector is a verification, not a rebuild.** `ChurchCombobox`, `useChurchSearch`, and
  `GET /api/v1/churches` already provide accessible, paged, scoped search with selected-value
  persistence. The plan verifies the no-managed-church state, required-field focus, and
  server-side create rejection (`assertChurchScope`) and adds only missing tests/states.
- **Dashboard, global search, and edit-mode selector are regression surfaces.** `DashboardServiceImpl`
  already uses `countByChurchIdIn` for non-super-admins and `SearchQueryService` already uses the
  scoped resolver; the plan adds verification rather than new logic. Editing an in-scope member must
  keep the saved church selected even when it is outside the first selector page.
- **Performance is protected by query shape and indexes.** The scoped id set is computed once per
  request and passed to `IN` queries before `Pageable`; an additive index changeset supports the
  100-church / 10,000-member target without changing result semantics.

## Phase 1: Design & Contracts

- [data-model.md](./data-model.md) defines the scope principal, management-list projection,
  directory projection, self-target/self-role rules, denial states, query/index plan, and the
  additive Liquibase changeset.
- [contracts/member-scoping.openapi.yaml](./contracts/member-scoping.openapi.yaml) defines scoped
  list/search, the church-filtered list with the same self-exclusion, management detail, read-only
  directory endpoints with the minimal `DirectoryChurch`, self-exclusion counts, self-target denials,
  and the church selector contract used by the add-member form.
- [contracts/identity-directory.openapi.yaml](./contracts/identity-directory.openapi.yaml) defines
  the auth governance list, any self-role/direct-permission denial, the query-level audit review, and
  the internal read-only identity endpoint.
- [quickstart.md](./quickstart.md) defines runnable validation scenarios for all five user stories,
  including cross-principal negative tests and the 100-church/10,000-member check.

### Implementation sequencing (for `/speckit.tasks`)

1. Add the shared self-target/self-role guard, error code/handler mapping, denial audit, and unit
   tests.
2. Fix scoped member search and add conditional query-level self-exclusion (main list, search, and
   church-filtered list) with repository/service tests; add the composite index changeset; verify
   dashboard and global-search counts.
3. Apply the self-role guard to deacon/elder creation and to **all** auth role/direct-permission
   mutations, with negative and concurrency tests; add the legacy self-assigned review query.
4. Apply self-target denial to member update/delete, church-admin promotion, and `updateDeacon`;
   load the deacon by id and run the self-target guard before the scope check, then enforce managed
   scope (`404` for a non-self out-of-scope record), assert scope on church-admin promotion, and
   record out-of-scope denials internally.
5. Add the read-only member/directory endpoints, safe DTO/mapper, internal auth identity lookup,
   and contract/negative tests.
6. Update auth governance list behaviour, the `Admins` page degradation, and the internal directory
   endpoint with tests.
7. Update web routes (`MEMBERS:VIEW` **or** `MEMBERS:READ` for `/members`), `Members`,
   `PersonDetail`, and `Admins` for read-only/self states and URL-state preservation; add web unit
   tests.
8. Add the cross-principal Playwright journey, accessibility assertions, FR-008/FR-017/FR-026
   coverage, and the `010` regression; run targeted suites per task, then release-gate coverage.

### Analysis remediation (2026-12-04)

The post-plan analysis found gaps now folded into `tasks.md`: general self-role/permission denial
(FR-045), church-filtered self-exclusion, `Admins` degradation, dashboard/global-search and
`010` regression, FR-008 scope-change, FR-017 edit-mode selection, FR-026 legacy review,
out-of-scope denial audit, directory church schema, route compatibility, module-correct Maven
commands, and deacon/elder list scoping (FR-046). The read-only projection is scoped to
`GET /api/v1/members/{id}/directory`; list/search/church-filtered responses stay on the existing
management `MemberResponse`. The legacy
`GET /api/v1/members/church-members/{churchId}/{memberId}` route is deprecated in favour of
`GET /api/v1/members/{id}`, and export is removed from scope because no export surface exists.
New tasks are numbered `T085`–`T109`; `T055` is retired and superseded by `T087`. Execution order is
by phase, not numeric ID. Registered exception `CE-013-01` is recorded in the constitution's
Exception Register for the pre-existing `src/web` Tailwind gap and expires 2027-06-30; no principle
text is amended by this feature.

## Complexity Tracking

> **Fill ONLY if Constitution Check has violations that must be justified**

No principle violation. The feature adds no project, service, table, role, or permission. The
internal identity lookup is a bounded read-only extension of the existing service-to-service
pattern, not a new architectural boundary. The platform-wide Tailwind migration is deferred to a
separate future spec and is not part of `013`.
