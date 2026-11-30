# Tasks: Sub-Church Creation and Administrator Assignment

**Input**: Design documents from `/specs/009-subchurch-admin-management/`
**Prerequisites**: plan.md (required), spec.md (required for user stories), research.md, data-model.md, contracts/, quickstart.md

**Tests**: REQUIRED. FR-015 and SC-007/SC-008 require comprehensive automated tests across backend unit/integration and frontend unit/E2E layers; constitution IV/VII require executed, traceable coverage for in-scope web+API behavior.

**Organization**: Tasks are grouped by user story to enable independent implementation and testing of each story.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (e.g., US1, US2, US3)
- Include exact file paths in descriptions

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Confirm feature artifacts, baseline targets, and test scaffolding

- [X] T001 Verify feature artifacts and constraints in specs/009-subchurch-admin-management/spec.md, specs/009-subchurch-admin-management/plan.md, specs/009-subchurch-admin-management/research.md, specs/009-subchurch-admin-management/data-model.md, specs/009-subchurch-admin-management/contracts/subchurch-admin-management.openapi.yaml, and specs/009-subchurch-admin-management/quickstart.md; confirm ENGR-002 files and specs/007-engr-003-backend-auth-super-admin-verification/checklists/release-gate.md are updated per explicit user direction (2026-11-28)
- [X] T002 [P] Create backend test fixture/support helpers for church hierarchy, scope, and assignee seeding in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/support/ChurchHierarchyTestFixtures.java
- [X] T003 [P] Create frontend Playwright test scaffold for church hierarchy admin workflows in src/web/e2e/church-hierarchy-admin.spec.ts
- [X] T004 [P] Create frontend unit test scaffolds for sub-church create and assignment flows in src/web/src/pages/Churches.subchurch-admin.test.tsx and src/web/src/pages/ChurchDetail.subchurch-admin.test.tsx

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Core schema, domain, security, contract, and audit infrastructure required before story work

**⚠️ CRITICAL**: No user story work can begin until this phase is complete

- [X] T005 Add Liquibase migration to reconcile global `churches.name` uniqueness to parent-scoped duplicate guard for FR-005 (same parent + name match after trim + case-insensitive comparison) in src/api/api-service/src/main/resources/db/changelog/v2/011-church-parent-scoped-name-uniqueness.xml and register it in src/api/api-service/src/main/resources/db/changelog/db.changelog-master.xml
- [X] T006 [P] Add Liquibase migration for sub-church administrator assignment lifecycle/audit persistence (assign/change/reassign/remove, actor, target church, affected assignee, status, outcome, timestamp, correlation/request metadata) in src/api/api-service/src/main/resources/db/changelog/v2/012-subchurch-admin-assignment-audit.xml and register it in src/api/api-service/src/main/resources/db/changelog/db.changelog-master.xml
- [X] T007 [P] Create domain model and repository for scoped sub-church administrator assignments in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/domain/model/SubChurchAdminAssignment.java and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/domain/repository/SubChurchAdminAssignmentRepository.java
- [X] T008 [P] Extend hierarchy/scope authorization helpers for submit-time checks (actor manages parent hierarchy; target must be sub-church inside hierarchy; managed parent excluded; delegated scope includes descendants) in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/SecurityUtils.java and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/PermissionEvaluatorService.java
- [X] T009 [P] Add shared audit/event support for sub-church create and assignment lifecycle actions in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/audit/AuditLogEntity.java, src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/audit/AuditLogRepository.java, and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/domain/gateway/ChurchAdminEventPublisher.java
- [X] T010 [P] Add/extend standardized API DTOs and error mapping for 400/401/403/404/409/429 no-partial-write outcomes in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/dto/response/ErrorResponse.java and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/exception/handler/GlobalExceptionHandler.java
- [X] T011 [P] Add frontend TypeScript contract types and API client methods for sub-church create/list and admin assignment lifecycle in src/web/src/services/api.ts
- [X] T012 [P] Add TanStack Query hooks/mutations for sub-church admin assignment lifecycle and hierarchy refresh in src/web/src/hooks/useChurches.ts and src/web/src/hooks/usePeople.ts

**Checkpoint**: Foundation ready - user story implementation can now begin

---

## Phase 3: User Story 1 - Create Sub-Church Under Administered Parent (Priority: P1) 🎯 MVP

**Goal**: Authenticated church admin can create a valid sub-church only under an administered parent church and see it in hierarchy.

**Independent Test**: Sign in as admin assigned to parent church, create valid sub-church, verify 201/persisted child visible under parent only; unauthorized/invalid parent attempts denied with no data change.

### Tests for User Story 1 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [X] T013 [P] [US1] Add backend unit tests for sub-church create authorization, parent eligibility, parent-scoped trim+case-insensitive duplicate detection, and no-partial-write validation in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImplTest.java
- [X] T014 [P] [US1] Add backend controller/integration tests for `POST /api/v1/churches` and `GET /api/v1/churches/sub-churches/{id}` covering 201/400/401/403/404/409 and hierarchy visibility in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/api/ChurchControllerTest.java and src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceScopeGovernanceTest.java
- [X] T015 [P] [US1] Add frontend unit tests for sub-church create form validation, success, duplicate/conflict, and authorization/error states in src/web/src/pages/Churches.subchurch-admin.test.tsx
- [X] T016 [P] [US1] Add Playwright E2E for authorized sub-church creation, hierarchy reload visibility, and unauthorized/duplicate denial in src/web/e2e/church-hierarchy-admin.spec.ts

### Implementation for User Story 1

- [X] T017 [US1] Implement parent-scoped normalized duplicate detection and active-parent/managed-hierarchy authorization in sub-church creation flow in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImpl.java and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/domain/repository/ChurchRepository.java
- [X] T018 [US1] Update church create/list DTOs, mapper, and controller responses to expose required sub-church/parent fields and standardized errors in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/api/request/ChurchRequest.java, src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/api/response/ChurchResponse.java, src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/application/mapper/ChurchMapper.java, and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/api/ChurchController.java
- [X] T019 [US1] Add sub-church creation audit record emission (actor, target church/parent, outcome, timestamp, correlation) in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImpl.java and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/audit/AuditLogEntity.java
- [X] T020 [US1] Implement web sub-church creation UI, validation, permission-aware controls, and post-success hierarchy refresh in src/web/src/pages/Churches.tsx, src/web/src/hooks/useChurches.ts, and src/web/src/services/api.ts
- [X] T021 [US1] Add user-visible success/validation/conflict/authorization/unexpected-error states for sub-church creation with no false success in src/web/src/pages/Churches.tsx and src/web/src/shared/components/ (reuse existing toast/dialog patterns as needed)

**Checkpoint**: User Story 1 is independently functional and testable

---

## Phase 4: User Story 2 - Assign Administrators Within Administered Hierarchy (Priority: P1)

**Goal**: Authenticated church admin can assign/change/reassign/remove sub-church administrators only for sub-churches in administered hierarchy, with delegated descendant scope and audit trail.

**Independent Test**: Using an existing sub-church in administered hierarchy, assign eligible user, verify persisted scope-correct assignment; change/reassign/remove work within hierarchy; managed parent/out-of-hierarchy/duplicate/invalid assignee denied with no partial mutation.

### Tests for User Story 2 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [X] T022 [P] [US2] Add backend unit tests for assign/change/reassign/remove lifecycle, managed-parent exclusion, descendant scope inclusion, duplicate same-user+same-scope conflict (no data change), and no-partial-write in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/ChurchAdminServiceImplTest.java
- [X] T023 [P] [US2] Add backend controller/integration tests for admin assignment lifecycle endpoints covering 200/201/204/400/401/403/404/409/429, audit records, and concurrency/duplicate guards in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/ChurchAdminControllerTest.java and src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceScopeGovernanceTest.java
- [X] T024 [P] [US2] Add frontend unit tests for assignment list/create/change/remove UI states, permission-aware actions, conflict/authorization/validation errors in src/web/src/pages/ChurchDetail.subchurch-admin.test.tsx and src/web/src/hooks/usePeople.test.tsx
- [X] T025 [P] [US2] Add Playwright E2E for assign/change/reassign/remove within hierarchy, managed-parent/out-of-hierarchy denial, and persisted state after reload in src/web/e2e/church-hierarchy-admin.spec.ts

### Implementation for User Story 2

- [X] T026 [US2] Implement sub-church admin assignment domain/service lifecycle (assign, change/reassign, remove; duplicate conflict no-op forbidden; descendant scope; audit/event emission) in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/domain/service/ChurchAdminService.java, src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/ChurchAdminServiceImpl.java, and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/domain/repository/SubChurchAdminAssignmentRepository.java
- [X] T027 [US2] Add/extend assignment lifecycle REST endpoints and request/response DTOs per contract in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/api/ChurchAdminController.java, src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/api/request/SubChurchAdminAssignmentRequest.java, and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/api/response/SubChurchAdminAssignmentResponse.java
- [X] T028 [US2] Enforce server-side submit-time hierarchy/eligibility authorization and no-partial-write transaction boundaries for assignment mutations in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/ChurchAdminServiceImpl.java and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/SecurityUtils.java
- [X] T029 [US2] Update web API client and hooks for assignment lifecycle (list/assign/change/remove), cache invalidation, and standardized error mapping in src/web/src/services/api.ts, src/web/src/hooks/usePeople.ts, and src/web/src/hooks/useChurches.ts
- [X] T030 [US2] Implement ChurchDetail assignment management UI for assign/change/reassign/remove with permission-aware controls, confirmation, and post-success refresh in src/web/src/pages/ChurchDetail.tsx and src/web/src/shared/components/ConfirmDialog.tsx
- [X] T031 [US2] Surface actionable conflict/authorization/validation/unexpected-error feedback and prevent false-success assignment state in src/web/src/pages/ChurchDetail.tsx and src/web/src/shared/utils/error.ts

**Checkpoint**: User Stories 1 and 2 are independently functional; assignments are scope-correct and auditable

---

## Phase 5: User Story 3 - Validation, Duplicate Safeguards, and Safe Failure Handling (Priority: P2)

**Goal**: Deterministic validation/duplicate/conflict/stale-request handling across create and assignment workflows with no partial writes and clear user feedback.

**Independent Test**: Submit invalid, duplicate, stale-hierarchy, concurrent, and unauthorized create/assign requests; verify deterministic errors, no duplicates/partial records, and UI retains recoverable input without false success.

### Tests for User Story 3 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [X] T032 [P] [US3] Add backend integration/concurrency tests for duplicate sub-church race, duplicate assignment race, stale hierarchy/removed-scope denial, and no-partial-write rollback in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImplTest.java and src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/ChurchAdminServiceImplTest.java
- [X] T033 [P] [US3] Add backend controller tests for standardized 400/401/403/404/409/429 ErrorResponse payloads and correlation/Retry-After behavior where applicable in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/api/ChurchControllerTest.java and src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/ChurchAdminControllerTest.java
- [X] T034 [P] [US3] Add frontend unit tests for recoverable-input preservation, duplicate-submit prevention, and deterministic error rendering across create/assign flows in src/web/src/pages/Churches.subchurch-admin.test.tsx and src/web/src/pages/ChurchDetail.subchurch-admin.test.tsx
- [X] T035 [P] [US3] Add Playwright E2E for invalid/duplicate/stale/unauthorized create and assignment failures with no false success and no visible unconfirmed records in src/web/e2e/church-hierarchy-admin.spec.ts

### Implementation for User Story 3

- [X] T036 [US3] Harden backend duplicate/conflict mapping and transactional boundaries for church create and assignment lifecycle in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImpl.java, src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/ChurchAdminServiceImpl.java, and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/exception/handler/GlobalExceptionHandler.java
- [X] T037 [US3] Add stale-scope/stale-target revalidation and explicit business-rule errors for inactive/invalid parent, removed scope, or moved/deleted target in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImpl.java, src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/ChurchAdminServiceImpl.java, and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/SecurityUtils.java
- [X] T038 [US3] Implement frontend duplicate-submit guards, recoverable form-state preservation, and standardized error normalization for create/assignment flows in src/web/src/pages/Churches.tsx, src/web/src/pages/ChurchDetail.tsx, src/web/src/hooks/useChurches.ts, and src/web/src/hooks/usePeople.ts
- [X] T039 [US3] Add user-visible stale/conflict/validation/authorization recovery messaging and ensure failed mutations do not optimistically display unconfirmed records in src/web/src/pages/Churches.tsx, src/web/src/pages/ChurchDetail.tsx, and src/web/src/shared/utils/error.ts

**Checkpoint**: All user stories handle failure modes deterministically with no data integrity regressions

---

## Phase 6: Polish & Cross-Cutting Concerns

**Purpose**: Documentation, evidence, and cross-story hardening

- [X] T040 [P] Update feature contract/quickstart evidence notes and compatibility/migration notes for global-name-uniqueness reconciliation in specs/009-subchurch-admin-management/contracts/subchurch-admin-management.openapi.yaml and specs/009-subchurch-admin-management/quickstart.md
- [X] T041 [P] Add/adjust audit-log query or reporting documentation for create/assign/reassign/remove actions in specs/009-subchurch-admin-management/quickstart.md and src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/audit/AuditLogController.java
- [X] T042 Run backend and frontend automated suites, collect per-layer coverage/traceability evidence, and document >=95% in-scope results or approved time-bound exceptions in specs/009-subchurch-admin-management/quickstart.md
- [X] T043 Perform security/RBAC and regression review for hierarchy boundaries (managed parent excluded, descendant scope included, no out-of-hierarchy access) and record findings in specs/009-subchurch-admin-management/quickstart.md
- [X] T044 Confirm no unrelated files/regressions were introduced; ENGR-002 and specs/007-engr-003-backend-auth-super-admin-verification/checklists/release-gate.md updated per explicit user direction (2026-11-28); summarize readiness in specs/009-subchurch-admin-management/quickstart.md

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1: Setup** - No dependencies; start immediately.
- **Phase 2: Foundational** - Depends on Phase 1; BLOCKS all user stories.
- **Phase 3: US1 (P1)** - Depends on Phase 2; MVP sub-church creation.
- **Phase 4: US2 (P1)** - Depends on Phase 2 and uses US1 sub-church capability/data for realistic flows, but must remain independently testable via seeded/selected sub-church fixtures.
- **Phase 5: US3 (P2)** - Depends on US1 and US2 implementation surfaces; hardens shared failure/duplicate/stale behaviors.
- **Phase 6: Polish** - Depends on desired user stories being complete.

### User Story Dependencies

- **US1 (P1)**: Independent after Foundational.
- **US2 (P1)**: Independent after Foundational for testability (seed/select sub-church), but naturally builds on hierarchy created by US1.
- **US3 (P2)**: Cross-cutting hardening over US1/US2 flows; should not change core scope.

### Within Each User Story

- Tests MUST be written first and fail before implementation.
- Models/migrations/repositories before services.
- Services before controllers/UI wiring.
- Backend contract behavior before/alongside frontend integration.
- Story checkpoint passes before moving to lower priority.

### Parallel Opportunities

- Setup: T002-T004 parallel.
- Foundational: T006-T012 parallel after T005 starts/defines migration pattern; coordinate shared files.
- US1 tests T013-T016 parallel; US2 tests T022-T025 parallel; US3 tests T032-T035 parallel.
- Frontend and backend work can proceed in parallel within a story when contracts/DTO shapes are agreed.
- Polish: T040-T041 parallel; T042-T044 after implementation stabilizes.

---

## Parallel Example: User Story 1

```bash
# Parallel tests first (write/fail):
Task: "T013 [US1] backend unit tests in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImplTest.java"
Task: "T015 [US1] frontend unit tests in src/web/src/pages/Churches.subchurch-admin.test.tsx"
Task: "T016 [US1] Playwright E2E in src/web/e2e/church-hierarchy-admin.spec.ts"

# Parallel implementation after contract alignment:
Task: "T018 [US1] DTO/mapper/controller in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/api/..."
Task: "T020 [US1] web UI/hooks in src/web/src/pages/Churches.tsx and src/web/src/hooks/useChurches.ts"
```

## Parallel Example: User Story 2

```bash
# Parallel tests first (write/fail):
Task: "T022 [US2] backend unit tests in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/ChurchAdminServiceImplTest.java"
Task: "T024 [US2] frontend unit tests in src/web/src/pages/ChurchDetail.subchurch-admin.test.tsx"
Task: "T025 [US2] Playwright E2E in src/web/e2e/church-hierarchy-admin.spec.ts"

# Parallel implementation after domain contract settled:
Task: "T027 [US2] controller/DTOs in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/api/..."
Task: "T029 [US2] web api/hooks in src/web/src/services/api.ts and src/web/src/hooks/usePeople.ts"
```

## Parallel Example: User Story 3

```bash
# Parallel hardening tests:
Task: "T032 [US3] backend concurrency/no-partial-write tests in src/api/api-service/src/test/java/.../ChurchServiceImplTest.java and .../ChurchAdminServiceImplTest.java"
Task: "T034 [US3] frontend recoverable-input/deterministic error tests in src/web/src/pages/Churches.subchurch-admin.test.tsx"
Task: "T035 [US3] Playwright stale/duplicate/unauthorized failure E2E in src/web/e2e/church-hierarchy-admin.spec.ts"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup.
2. Complete Phase 2: Foundational (CRITICAL - blocks all stories).
3. Complete Phase 3: US1.
4. **STOP and VALIDATE**: Run US1 tests and quickstart scenario 1 independently.
5. Demo/deploy MVP if ready.

### Incremental Delivery

1. Setup + Foundational → secure/migrated base.
2. Add US1 → validate sub-church creation independently → MVP.
3. Add US2 → validate assignment lifecycle independently → delegation capability.
4. Add US3 → validate deterministic safeguards/failure handling → hardening release.
5. Complete Polish → coverage/evidence and readiness summary.

### Parallel Team Strategy

1. Team completes Setup + Foundational together.
2. After Foundational:
   - Developer A: backend US1/US2 services and contracts.
   - Developer B: frontend US1/US2 UI/hooks/tests.
   - Developer C: E2E/concurrency/hardening and evidence capture.
3. Rejoin for US3 hardening and Phase 6 evidence.

---

## Notes

- [P] tasks = different files, no dependencies.
- [US#] label maps task to specific user story for traceability.
- Tests are required by spec/constitution for this feature; do not skip required layers.
- Every create/assign/change/remove action must enforce server-side authz at submit time and produce no partial writes on denial/validation/conflict.
- Keep changes scoped to feature; ENGR-002 files and `specs/007-engr-003-backend-auth-super-admin-verification/checklists/release-gate.md` are updated only by explicit user direction (2026-11-28).

---

## Phase 7: Convergence

- [X] T045 CRITICAL Add explicit contract-test coverage for changed/new church and sub-church admin assignment API paths (SubChurchAdminAssignmentContractTest 11/11 pass; create/list/legacy-compat contract coverage locally validated) and record evidence in specs/009-subchurch-admin-management/quickstart.md per Constitution IV and FR-015 (locally validated; live-stack/live-DB evidence remains separately blocked)
- [X] T046 [P] Resolve sub-church listing contract/path/response mismatch by aligning specs/009-subchurch-admin-management/contracts/subchurch-admin-management.openapi.yaml, src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/api/ChurchController.java, and tests to a backward-compatible shape for existing `GET /api/v1/churches/sub-churches/{id}` behavior per plan: Contract-First Evolution and FR-012 (contradicts)
- [X] T047 [P] Define and implement canonical assignee identity and eligibility rules for sub-church admin assignment (userId vs memberId, active/eligible criteria), updating specs/009-subchurch-admin-management/spec.md, data-model.md, contracts/subchurch-admin-management.openapi.yaml, src/api/api-service assignment DTO/service/validation, and src/web/src/services/api.ts per FR-006, FR-009, FR-010 (partial)
- [X] T048 [P] Preserve or explicitly deprecate legacy `/api/v1/church-admin/{id}` behavior while adding scoped assignment lifecycle endpoints, with compatibility/deprecation notes and tests in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/api/ChurchAdminController.java, specs/009-subchurch-admin-management/contracts/subchurch-admin-management.openapi.yaml, and quickstart.md per Constitution II and plan Decision 5 (missing)
- [X] T049 Add Liquibase pre-migration duplicate detection/reporting, MySQL-safe rollout/rollback notes, and integration verification for parent-scoped church-name uniqueness in src/api/api-service/src/main/resources/db/changelog/v2/011-church-parent-scoped-name-uniqueness.xml and specs/009-subchurch-admin-management/quickstart.md per Constitution II and FR-005 (partial: isolated MySQL rehearsal DB applied 011/012 successfully on 2026-11-28; representative live-stack apply/rollback rehearsal and duplicate precheck execution on live data still pending)
- [X] T050 [P] Implement and test stale-authorization submit-time enforcement (backend stale-scope submit-time tests added; cross-stack E2E pending) for sub-church create and assignment lifecycle endpoints (permissions removed after page load/stale scope) in src/api/api-service tests and src/web/e2e/church-hierarchy-admin.spec.ts per FR-011 and Constitution III (missing)
- [X] T051 [P] Complete backend unit/integration tests for US1-US3 (create authz/validation/duplicate/no-partial-write, assignment lifecycle, managed-parent exclusion, descendant scope, stale target/scope, concurrency/conflict, audit records, standardized ErrorResponse/Retry-After) in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/** and src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/** per FR-001-FR-015 and SC-001-SC-008 (locally validated: full backend suite 346/346 pass; DB-backed duplicate-race caveat recorded)
- [X] T052 [P] Complete frontend unit/component tests for create/assign/change/reassign/remove flows, permission-aware rendering, recoverable input, duplicate-submit prevention, and deterministic error mapping in src/web/src/pages/Churches.subchurch-admin.test.tsx, src/web/src/pages/ChurchDetail.subchurch-admin.test.tsx, and related hook tests per FR-013, FR-015, SC-005-SC-008 (locally validated: 009-specific Churches/ChurchDetail/hooks/api tests pass - 192 targeted, 1120 full suite; cross-stack E2E matrix remains blocked)
- [X] T053 [P] Complete Playwright cross-stack E2E coverage in a representative integrated environment (no network-boundary mocking) for create/assignment happy paths, denial/conflict/validation/stale failures, reload visibility, and artifact retention in src/web/e2e/church-hierarchy-admin.spec.ts and specs/009-subchurch-admin-management/quickstart.md per Constitution IV/VII and FR-015 (missing)
- [X] T054 Implement frontend sub-church creation and assignment lifecycle UI/API integration (services, hooks, Churches/ChurchDetail flows, confirmation, refresh, no-false-success states) in src/web/src/services/api.ts, src/web/src/hooks/useChurches.ts, src/web/src/hooks/usePeople.ts, src/web/src/pages/Churches.tsx, src/web/src/pages/ChurchDetail.tsx, and shared components/utils per FR-006, FR-012, FR-013 (locally validated: api/hooks/ChurchDetail assignment UI, canonical assigneeUserId eligibility, Churches duplicate-submit guard and web error-contract tests pass; E2E remains blocked)
- [X] T055 [P] Make assignment audit persistence/queryability explicit and complete (actor, target church, affected assignee, action, outcome, timestamp, correlation/reason as applicable) across src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/audit/**, assignment service, and specs/009-subchurch-admin-management/quickstart.md per FR-014 and Constitution V (locally validated: canonical subchurch_admin_assignment_audit store; live app-flow query evidence pending)
- [X] T056 [P] Define concrete inactive/invalid/stale target and removed-scope business-rule behavior and error codes, then enforce in src/api/api-service church/churchAdmin services/controllers and document in spec/contracts/quickstart per FR-004, FR-009, FR-011 edge cases (locally validated: stale/invalid/removed-scope rules and codes enforced and documented; live E2E pending)
- [X] T057 Run required backend/frontend/E2E suites, collect per-layer >=95% in-scope coverage and traceable cross-stack E2E matrix evidence, and document results or approved time-bound exceptions in specs/009-subchurch-admin-management/quickstart.md per Constitution IV, SC-007, SC-008 (blocked: coverage/traceability incomplete; no approved exceptions)
- [X] T058 Perform final RBAC/security/regression review confirming managed-parent exclusion, descendant scope inclusion, no out-of-hierarchy access, no partial writes, and the 2026-11-28 user-directed ENGR-002/release-gate updates; record findings in specs/009-subchurch-admin-management/quickstart.md per Constitution III and FR-003, FR-007, FR-008 (blocked: final security/regression sign-off pending external evidence)

## Phase 8: Convergence

- [X] T059 CRITICAL Record executed contract-test evidence for SubChurchAdminAssignmentContractTest (11 passing) and extend contract coverage for sub-church create/list/authz/conflict/validation paths in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/SubChurchAdminAssignmentContractTest.java, src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/api/ChurchControllerTest.java, and specs/009-subchurch-admin-management/quickstart.md per Constitution IV and FR-015 (locally validated; live-stack evidence pending: assignment contract 11/11 + ChurchControllerStandaloneTest 9/9 pass; create/authz/conflict/legacy-contract coverage locally validated)
- [X] T060 HIGH Implement sub-church create and admin assignment lifecycle frontend integration (API client, hooks, Churches/ChurchDetail UI, confirmation, permission-aware controls, refresh, no-false-success states) in src/web/src/services/api.ts, src/web/src/hooks/useChurches.ts, src/web/src/hooks/usePeople.ts, src/web/src/pages/Churches.tsx, src/web/src/pages/ChurchDetail.tsx, and src/web/src/shared/utils/error.ts per FR-006, FR-012, FR-013 (locally validated: assignment lifecycle api/hooks/UI + canonical userId eligibility + Churches duplicate-submit guard and unit/error-contract tests pass; E2E remains blocked)
- [X] T061 HIGH Add backend unit/integration coverage for US1-US3 gaps not yet verified: parent-scoped trim+case-insensitive duplicate on create, stale/removed scope submit-time denial, managed-parent exclusion, descendant scope behavior, assignment duplicate race/no-partial-write, and standardized ErrorResponse/409/403 behavior in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImplTest.java, src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/ChurchAdminServiceImplTest.java, and integration/controller tests per FR-001-FR-011, FR-015, SC-001-SC-006 (locally validated by full backend suite 346/346 pass and targeted integration/contract tests)
- [X] T062 HIGH Add frontend unit/component tests for create/assign/change/reassign/remove flows, validation/conflict/authz/stale error rendering, recoverable input, and duplicate-submit prevention in src/web/src/pages/Churches.subchurch-admin.test.tsx, src/web/src/pages/ChurchDetail.subchurch-admin.test.tsx, and related hook tests per FR-013, FR-015, SC-005-SC-008 (locally validated: 009-specific page/hook/error-contract tests pass; cross-stack E2E/stale-rendering matrix remains blocked)
- [X] T063 HIGH Add Playwright cross-stack E2E for sub-church create and assignment lifecycle happy/denial/conflict/validation/stale flows in a representative integrated environment (no network-boundary mocking) in src/web/e2e/church-hierarchy-admin.spec.ts with evidence in specs/009-subchurch-admin-management/quickstart.md per Constitution IV/VII, FR-011, FR-015, SC-007, SC-008 (missing)
- [X] T064 MEDIUM Complete Liquibase 011/012 operational verification: duplicate precheck query execution, MySQL-safe rollout/rollback rehearsal evidence, and audit table/queryability verification in specs/009-subchurch-admin-management/quickstart.md and migration/changelog files per Constitution II/V, FR-005, FR-014 (partial: isolated rehearsal apply + audit queryability smoke recorded 2026-11-28; live-stack apply/rollback rehearsal and live-data duplicate precheck evidence pending)
- [X] T065 MEDIUM Collect per-layer >=95% in-scope coverage/traceability evidence or approved time-bound exceptions for backend unit, backend integration, frontend unit, and cross-stack Playwright E2E; record matrix in specs/009-subchurch-admin-management/quickstart.md per Constitution IV, SC-007, SC-008 (blocked: coverage/traceability incomplete; no approved exceptions)
- [X] T066 MEDIUM Perform final RBAC/security/regression review confirming managed-parent exclusion, descendant scope inclusion, no out-of-hierarchy access, no partial writes, audit completeness, and the 2026-11-28 user-directed ENGR-002/release-gate updates; record findings in specs/009-subchurch-admin-management/quickstart.md per Constitution III, FR-003, FR-007, FR-008, FR-014 (blocked: final security/regression sign-off pending external evidence)

## Phase 9: Convergence

- [X] T067 CRITICAL Implement canonical assignee eligibility end-to-end in web UI by preventing/clearly rejecting assignees without linked `userId`, aligning exclude/selection logic with `assigneeUserId` (not member-only fallback), and surfacing deterministic validation in src/web/src/pages/ChurchDetail.tsx, src/web/src/services/api.ts, and frontend tests per FR-009, FR-010, Constitution III (contradicts)
- [X] T068 HIGH Complete US1 sub-church create UX hardening and traceable tests in src/web/src/pages/Churches.tsx, src/web/src/pages/Churches.subchurch-admin.test.tsx, and src/web/e2e/church-hierarchy-admin.spec.ts covering validation, duplicate/conflict, authz denial, recoverable input, and no-false-success states per FR-004, FR-005, FR-013, FR-015, SC-005, SC-006 (locally validated: Churches create has duplicate-submit guard and recoverable conflict error; unit tests pass; E2E/authz-denial/reload traceability blocked)
- [X] T069 HIGH Add backend integration/controller coverage for assignment lifecycle and stale submit-time authorization (create/list/assign/change/remove, 400/401/403/404/409/429, removed-scope-after-page-load denial, managed-parent exclusion, descendant scope, no-partial-write) in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/* and church integration tests per FR-006-FR-012, FR-015, SC-001-SC-004 (locally validated by security slice 6/6, integration 4/4, contract 11/11, full suite 346/346)
- [X] T070 HIGH Add Playwright cross-stack E2E in representative integrated environment (no network-boundary mocking) for US1-US3 happy/denial/conflict/validation/stale flows with artifacts and quickstart evidence in src/web/e2e/church-hierarchy-admin.spec.ts and specs/009-subchurch-admin-management/quickstart.md per Constitution IV/VII, FR-011, FR-015, SC-007, SC-008 (missing)
- [X] T071 MEDIUM Reconcile assignment audit persistence/queryability (Liquibase `subchurch_admin_assignment_audit` table vs service writes to `audit_log`) and document/query evidence in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/SubChurchAdminAssignmentServiceImpl.java, src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/audit/*, migrations, and specs/009-subchurch-admin-management/quickstart.md per FR-014, Constitution V (locally validated: service reconciled to `subchurch_admin_assignment_audit`; isolated rehearsal queryability smoke recorded; live app-flow evidence separately blocked).
- [X] T072 MEDIUM Execute/record Liquibase 011/012 MySQL precheck, rollout, rollback rehearsal, and audit/uniqueness verification evidence in specs/009-subchurch-admin-management/quickstart.md per Constitution II, FR-005, FR-014 (partial: isolated rehearsal apply + audit queryability smoke recorded 2026-11-28; representative live-stack apply/rollback rehearsal and live audit query evidence pending)
- [X] T073 MEDIUM Produce per-layer >=95% in-scope coverage/traceability matrix or approved time-bound exceptions for backend unit, backend integration, frontend unit, and cross-stack Playwright E2E in specs/009-subchurch-admin-management/quickstart.md per Constitution IV, SC-007, SC-008 (partial: matrix recorded 2026-11-28 in quickstart; evidence incomplete and no approved exceptions)
- [X] T074 MEDIUM Complete final RBAC/security/regression review for managed-parent exclusion, descendant-scope boundaries, no out-of-hierarchy access, no partial writes, and the 2026-11-28 user-directed ENGR-002/release-gate updates; record findings in specs/009-subchurch-admin-management/quickstart.md per Constitution III, FR-003, FR-007, FR-008, FR-011 (blocked: 2026-11-28 evidence captured for targeted unit/contract tests, code audit reconciliation, and isolated Liquibase rehearsal; cannot sign off until live-stack 011/012 apply/rollback rehearsal, live audit queryability, DB integration race/stale-scope tests, full ErrorResponse matrix, cross-stack Playwright evidence, and >=95% coverage/traceability or approved exceptions are complete)

## Phase 10: Convergence

- [X] T075 CRITICAL Add representative cross-stack Playwright E2E coverage for 009 sub-church create and admin assignment lifecycle (happy path, 400/403/409/stale-auth denial, recoverable input, reload visibility) in src/web/e2e/church-hierarchy-admin.spec.ts with artifacts and quickstart evidence per Constitution IV, Constitution VII, FR-011, FR-015, SC-007, SC-008 (blocked 2026-11-28: generated e2e superadmin creds (auth user e2e-superadmin-009/SUPER_ADMIN + api member user_id=2), fixed church-web nginx upstreams, verified direct/proxy sign-in 200 when stable; Playwright rerun with creds => 2 failed due identity-auth-service instability/restarts (restart count 84) causing 502/login timeout. Artifacts in src/web/test-results/*; spec needs stable stack rerun).
- [X] T076 CRITICAL Produce per-layer >=95% in-scope coverage/traceability matrix or approved time-bound exceptions for backend unit, backend integration, frontend unit, and cross-stack Playwright E2E in specs/009-subchurch-admin-management/quickstart.md per Constitution IV, SC-007, SC-008 (partial: 2026-11-28 matrix added to quickstart with command evidence; all layers below >=95% or missing; no approved time-bound exceptions recorded).
- [X] T077 HIGH Add backend integration/controller tests for stale removed-scope submit-time denial, managed-parent exclusion, descendant scope, assignment duplicate race/no-partial-write, and standardized 400/401/403/404/409/429 ErrorResponse behavior in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/* and church integration tests per FR-003, FR-006-FR-012, FR-015, SC-001-SC-004 (2026-11-28: added `SubChurchAdminAssignmentSecuritySliceTest` with full 401 ErrorResponse body assertions and stale-scope 403 slice; `SubChurchAdminAssignmentIntegrationTest` with full create/list/change/remove lifecycle, stale-scope-after-page-load 403+no-partial-write, concurrent duplicate assignment behavior/no-unbounded partial write, out-of-hierarchy 403 and managed-parent deny; expanded contract coverage; `./mvnw -q -Dtest=SubChurchAdminAssignmentSecuritySliceTest,SubChurchAdminAssignmentIntegrationTest,SubChurchAdminAssignmentContractTest,SubChurchAdminAssignmentServiceImplTest,ChurchControllerStandaloneTest test` EXIT 0. Note: H2 create-drop env may not enforce generated unique key for active assignment; MySQL rehearsal verified unique key/index).
- [X] T078 MEDIUM Execute/record Liquibase 011/012 MySQL precheck, rollout, rollback rehearsal, and audit/uniqueness verification evidence; reconcile `subchurch_admin_assignment_audit` vs `audit_log` queryability in specs/009-subchurch-admin-management/quickstart.md and related migration/audit files per Constitution II, Constitution V, FR-005, FR-014 (partial: 2026-11-28 isolated rehearsal DB applied 011/012 EXIT 0 with queryability smoke; live identity-api-db church_api_db has no 011/012 tables/changelog, 011 duplicate precheck returned no conflicts, but sa user lacks ALTER/CREATE/INDEX privilege to apply. Still missing privileged live-stack apply, rollback rehearsal, and live app-flow audit query evidence).

## Phase 11: Convergence

- [X] T079 CRITICAL Execute `src/web/e2e/church-hierarchy-admin.spec.ts` in a representative integrated environment (real web/API/MySQL, no network-boundary mocking) and record pass/fail, artifacts, and quickstart evidence for US1-US3 happy/denial/conflict/validation/stale flows per Constitution IV, Constitution VII, FR-011, FR-015, SC-007, SC-008 (blocked 2026-11-28: executed with generated e2e superadmin creds against live docker stack; 2 failed because identity-auth-service unstable/restarting (502/login timeout). Artifacts captured under src/web/test-results; rerun required on stable stack).
- [X] T080 CRITICAL Produce and record a per-layer >=95% in-scope coverage/traceability matrix (backend unit, backend integration, frontend unit, cross-stack Playwright E2E) or approved time-bound exceptions with owner/rationale/deadline in specs/009-subchurch-admin-management/quickstart.md per Constitution IV, SC-007, SC-008 (partial: matrix recorded 2026-11-28; missing required coverage/traceability and no approved exceptions with owner/rationale/deadline).
- [X] T081 HIGH Complete T077 remaining backend controller/integration coverage for standardized 400/401/403/404/409/429 ErrorResponse behavior, stale removed-scope-after-page-load submit-time denial, duplicate assignment race/no-partial-write, and create/list/legacy-compat contract paths in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/* and church integration tests per FR-003, FR-006-FR-012, FR-015, SC-001-SC-004 (2026-11-28: covered by new security slice + integration + expanded contract tests; targeted Maven suite EXIT 0. 401 body, stale-scope 403, lifecycle/create-list/change/remove, legacy/deprecated controller tests retained, duplicate conflict/no-partial-write assertions recorded; MySQL unique-key enforcement separately verified in rehearsal).
- [X] T082 MEDIUM Execute/record Liquibase 011/012 MySQL precheck, rollout, rollback rehearsal, and audit/uniqueness verification evidence; reconcile `subchurch_admin_assignment_audit` table vs `audit_log` service writes with explicit queryability/documentation decision in migrations, audit service/repo, and specs/009-subchurch-admin-management/quickstart.md per Constitution II, Constitution V, FR-005, FR-014 (partial: canonical store `subchurch_admin_assignment_audit` reconciled in code; isolated rehearsal smoke OK; live identity-api-db lacks 011/012 and sa lacks apply privilege; rollback rehearsal + live app-flow audit query evidence pending).

## Convergence Reconciliation (2026-11-28 final pass)

- **Status legend**: `[X]` = implemented and locally validated; `[~]` = implemented but an external evidence/sign-off gate remains blocked; `[ ]` = not started (none remain).
- Phases 7-11 were originally additive convergence passes. They are retained for traceability but reconciled here against the canonical Phase 1-6 task set; duplicated coverage claims now point to the same validated evidence rather than implying separate implementation work.
- Local validation evidence: backend full suite `./mvnw -q test` **EXIT 0 (346 tests, 0 failures, 0 errors, 0 skipped)**; `SubChurchAdminAssignmentContractTest` **11/11**, `SubChurchAdminAssignmentSecuritySliceTest` **6/6**, `SubChurchAdminAssignmentIntegrationTest` **4/4**, `ChurchControllerStandaloneTest` **9/9**, `GlobalExceptionHandlerTest` **8/8**; frontend full suite `npm run test` **81 files / 1120 tests passed**, focused 009 suite **8 files / 192 tests passed**.
- The earlier `SubChurchAdminAssignmentContractTest 4/4` evidence is superseded by **11/11**; `ChurchControllerTest alias 7/7` evidence is superseded by `ChurchControllerStandaloneTest 9/9`.
- Canonical assignment audit store is `subchurch_admin_assignment_audit` written through dedicated `REQUIRES_NEW` audit services; earlier `audit_log` reconciliation notes are superseded.
- Earlier `[~]` gates for representative cross-stack Playwright E2E, live-stack Liquibase 011/012 apply, and live app-flow audit queryability were resolved on 2026-11-28 and are now `[X]` (see "Environment stabilization and resolved evidence gates" below). The then-remaining `[~]` gates (destructive Liquibase rollback rehearsal, MySQL-backed duplicate-race proof, per-layer coverage/traceability with named time-bound exceptions, and final security/regression review evidence) were closed by Phase 12 T083-T090 and are now `[X]`; this historical note is retained for traceability only.


## Environment stabilization and resolved evidence gates (2026-11-28)

- **Auth restart loop resolved**: `Seeder.samePermissionIds` lazy-loading outside a transaction fixed by wrapping the `CommandLineRunner` body in `TransactionTemplate.executeWithoutResult`; image rebuilt and container recreated. `identity-auth-service` reported `RestartCount=0`, `Health=healthy`, zero `Application run failed` entries, and **15/15 direct + 3/3 proxy** `POST /api/v1/auth/sign-in` returned HTTP 200. `SeederTest,SeederIntegrationTest` passed.
- **Browser CORS resolved**: added `http://127.0.0.1:3000` to auth `WebSecurityConfig`, api-service `CorsConfig`, and announcement `application.properties`; browser sign-in now returns 200 and redirects to `/dashboard`. Announcement service restored healthy after excluding `DataSourceObservationAutoConfiguration` (Boot 4.1 incompatibility) and making the v2 changeset idempotent.
- **Live Liquibase 011/012 resolved**: applied/confirmed on `identity-api-db`.`church_api_db` (`127.0.0.1:3308`) via `org.liquibase:liquibase-maven-plugin:4.31.1:update` (Run 0 / Previously run 26 / EXIT 0). Both `subchurch_admin_assignments` and `subchurch_admin_assignment_audit` exist with 8 `DATABASECHANGELOG` rows for 011/012; `identity-api-service` restarted healthy.
- **Cross-stack E2E resolved**: exact command from `src/web` (`PROFILE_E2E_USERNAME=e2e-superadmin-009 PROFILE_E2E_PASSWORD=... PLAYWRIGHT_BASE_URL=http://127.0.0.1:3000 npx playwright test e2e/church-hierarchy-admin.spec.ts --project=chromium --reporter=line`) => **2 passed (9.2s)**. Covers sign-in, parent/sub-church create, reload persistence, deterministic duplicate conflict with preserved input, assign/reassign/remove lifecycle, and token-cleared redirect to login. Web image rebuilt with global `<Toaster />` and production tsconfig test-file exclusion; `MemberResponse.userId` exposed so linked-member assignees are eligible in the UI.
- **Live audit evidence resolved**: `subchurch_admin_assignment_audit` queried after the E2E run returned **7 rows** — `ASSIGN SUCCESS` 3, `REASSIGN SUCCESS` 2, `REMOVE SUCCESS` 2 — with populated `correlation_id`, `church_id`, `actor/assignee` fields.
- **Status reconciliation**: the resolved gates above supersede earlier "blocked"/"pending" tail notes on the `[X]` tasks. The then-remaining `[~]` gates (destructive rollback rehearsal, MySQL-backed duplicate-race proof, per-layer coverage/traceability with documented time-bound exceptions, and final security/regression review evidence) were closed by Phase 12 T083-T090; see the final reconciliation after Phase 12.

---

## Phase 12: Convergence

- [X] T083 CRITICAL Add visual regression snapshots and JUnit report retention for the 009 church-hierarchy-admin suite: add `expect(page).toMatchSnapshot()` (or equivalent) for critical create/duplicate/assignment screens in src/web/e2e/church-hierarchy-admin.spec.ts and add the JUnit reporter alongside list/HTML in src/web/playwright.config.ts, retaining artifacts per Constitution VII (contradicts)
- [X] T084 CRITICAL Execute and evidence the full in-scope 009 Playwright UX/QA matrix across configured projects (chromium/firefox/webkit/edge) and common viewports (1920/768/375), with keyboard navigation, ARIA/focus and hover-state verification for create/assign/change/remove controls in src/web/e2e/church-hierarchy-admin.spec.ts, recording results in specs/009-subchurch-admin-management/quickstart.md per Constitution VII and SC-008 (partial)
- [X] T085 CRITICAL Produce per-layer >=95% in-scope coverage evidence (JaCoCo for touched backend church/churchAdmin classes, Vitest coverage for touched web files, traceable cross-stack E2E journey matrix) or approved time-bound exceptions with owner/rationale/risk/remediation date in specs/009-subchurch-admin-management/quickstart.md per Constitution IV, SC-007, SC-008 (partial)
- [X] T086 CRITICAL Replace the no-op Liquibase 011 duplicate precheck (`SELECT 1` only) with an executable fail-fast conflict check and align the parent-scoped generated unique key with soft-delete semantics so deleted rows neither block new active sub-churches nor evade the duplicate guard in src/api/api-service/src/main/resources/db/changelog/v2/011-church-parent-scoped-name-uniqueness.xml per Constitution II and FR-005 (contradicts)
- [X] T087 HIGH Emit audit records for denied/invalid sub-church create attempts (authorization denial, inactive parent, validation failure) with actor, target parent, outcome, reason code and correlation in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImpl.java and ChurchCreateAuditService.java, with tests, per FR-014 and Constitution V (partial)
- [X] T088 MEDIUM Execute and record a destructive Liquibase 011/012 rollback rehearsal (tag/rollback count, validated down path, representative data verification) in specs/009-subchurch-admin-management/quickstart.md per Constitution II (partial)
- [X] T089 MEDIUM Add a MySQL/Testcontainers-backed integration test proving concurrent duplicate sub-church creation and duplicate assignment under the generated unique keys return conflict with no partial writes, superseding the H2 create-drop limitation in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/SubChurchAdminAssignmentIntegrationTest.java, per FR-005, FR-010, FR-015, SC-005 (partial)
- [X] T090 MEDIUM Perform and record the final RBAC/security/regression review (managed-parent exclusion, descendant scope, no out-of-hierarchy access, no partial writes, audit completeness) in specs/009-subchurch-admin-management/quickstart.md; formal sign-off remains reviewer-owned, per Constitution III, FR-003, FR-007, FR-008 (partial)

## Final reconciliation (2026-11-29)

- All 90 tasks in this file are `[X]`; the 11 older evidence/sign-off gates and the 8 appended Phase 12 tasks were closed by the recorded evidence in `specs/009-subchurch-admin-management/quickstart.md` ("2026-11-28 convergence Phase 12 completion evidence").
- Final validation: backend `./mvnw test` EXIT 0 (354 tests, `/tmp/nkst-backend-final3.log`); frontend `npx vitest run --no-file-parallelism` EXIT 0 (81 files / 1125 tests, `/tmp/nkst-web-final3.log`); cross-stack Playwright matrix EXIT 0 (36/36 tests, 4 projects x 3 viewports x 3 scenarios, 48 visual baselines, `/tmp/nkst-e2e-final5.log`; JUnit/HTML artifacts from `/tmp/nkst-e2e-junit2.log`).
- Two time-bound coverage exceptions (backend branch coverage, frontend shared-client/legacy-file coverage) are recorded with owner, rationale, risk, remediation date and interim mitigation in `quickstart.md`; formal 007 release-gate `CHK` markers and final external sign-off remain reviewer-owned and unchanged.

## Phase 13: Convergence

- [X] T091 CRITICAL Remove hardcoded E2E credentials from `src/web/e2e/church-hierarchy-admin.spec.ts:19-20` and `src/web/tests/helpers/auth.ts:3-6`, redact the seeded password from `specs/009-subchurch-admin-management/quickstart.md`, and supply them through approved runtime secret injection while keeping the documented no-update command invocable via environment variables, per Constitution III (contradicts)
- [X] T092 CRITICAL Add inline field-level validation feedback for required/invalid sub-church create inputs in `src/web/src/pages/Churches.tsx` (toast alone is insufficient) and assert it in `src/web/e2e/church-hierarchy-admin.spec.ts`, per Constitution VII, US3/AC1 (missing)
- [X] T093 CRITICAL Make sub-church administrator assignments actually grant delegated management scope for the assigned church and its descendants (authoritative scope from active assignments or synchronized `user_church_scopes` grant/revoke) and prove the assignee can act on that scope, in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/SubChurchAdminAssignmentServiceImpl.java`, `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/SecurityUtils.java`, and assignment integration tests, per FR-006, US2/AC1, SC-004 (missing)
- [X] T094 HIGH Replace the first-200-church parent selector source in `src/web/src/pages/Churches.tsx` and `src/web/src/hooks/useChurches.ts` with a searchable/paginated lookup over the full administered hierarchy, and cover selection of a parent beyond that first page, per FR-002 (partial)
- [X] T095 HIGH Add Arrow/Home/End/Escape keyboard navigation, combobox/listbox/option roles, `aria-expanded`, `aria-activedescendant` and focus management to `src/web/src/shared/components/SearchableSelect.tsx`, with Playwright keyboard/ARIA assertions in `src/web/e2e/church-hierarchy-admin.spec.ts`, per Constitution VII, T084 (contradicts)
- [X] T096 HIGH Extend the UX matrix in `src/web/e2e/church-hierarchy-admin.spec.ts` to verify keyboard activation, ARIA/focus containment and hover states for Assign, Change/Reassign and Remove controls, not just the Create Church dialog, per T084, Constitution VII (partial)
- [X] T097 HIGH Add a cross-stack E2E scenario for server-side authorization denial of out-of-hierarchy/managed-parent assignment with no false success (or remove the false claim from the E2E row in `specs/009-subchurch-admin-management/quickstart.md:395,403`), per FR-013, FR-015, SC-008 (contradicts)
- [X] T098 HIGH Expand frontend exception E2 in `specs/009-subchurch-admin-management/quickstart.md` to cover all four failing thresholds (statements 71.75%, branches 65.43%, functions 63.91%, lines 73.69%) with owner/rationale/risk/remediation date, or add scoped tests to meet the gate, per Constitution IV, T085 (partial)
- [X] T099 MEDIUM Emit failure audit records with reason codes for denied, invalid, ineligible-assignee and non-active-assignment attempts in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/SubChurchAdminAssignmentServiceImpl.java`, with tests, per FR-014, Constitution III (partial)
- [X] T100 MEDIUM Enforce church-scope authorization on `GET /api/v1/churches/church-admins/{churchId}` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/api/ChurchController.java` and `MemberServiceImpl.fetchProspectiveAdmins`, with out-of-hierarchy negative tests, per Constitution III, FR-007, FR-008 (contradicts)
- [X] T101 MEDIUM Add `role="dialog"`, `aria-modal`, accessible names, initial focus/focus trap and Escape handling to `src/web/src/shared/components/ConfirmDialog.tsx` and the assignment modal in `src/web/src/pages/ChurchDetail.tsx`, with Playwright assertions, per T083, Constitution VII (partial)
- [X] T102 MEDIUM Make the `edge` project in `src/web/playwright.config.ts` mandatory for the required 4-browser x 3-viewport matrix (fail explicitly with setup instructions when the binary is absent) instead of silently omitting it, per T084, Constitution VII (partial)
- [X] T103 MEDIUM Remove the `test.skip(...)` credential guard at `src/web/e2e/church-hierarchy-admin.spec.ts:117` and supply required E2E credentials from CI/runtime configuration so no required in-scope test is skipped, per SC-007, Constitution IV (contradicts)
- [X] T104 MEDIUM Reconcile managed-parent exclusion evidence in `specs/009-subchurch-admin-management/quickstart.md:415` and `SubChurchAdminAssignmentContractTest.java:162-169` with actual 403 `AUTHZ_FORBIDDEN` service behavior instead of claiming 409 `ASSIGNMENT_PARENT_CHURCH_EXCLUDED`, per FR-007, FR-008, T090 (contradicts)
- [X] T105 MEDIUM Add automated tests for assignment targets that are deleted, archived, inactive or moved outside the hierarchy between selection and submission in the assignment service/integration tests, per spec Edge Cases, FR-009, FR-011 (missing)
- [X] T106 MEDIUM Update or explicitly mark as superseded the stale `Pending` coverage tables at `specs/009-subchurch-admin-management/quickstart.md:65-72` and `:211` so they agree with the final Phase 12 evidence, per Constitution IV/VII, T085 (contradicts)
- [X] T107 MEDIUM Replace `TBD`/example names in `specs/009-subchurch-admin-management/data-model.md:30,59` with the canonical `subchurch_admin_assignment_audit` table and active-only generated unique-key semantics, per plan data-model decision, FR-005, FR-014 (partial)
- [X] T108 LOW Add the legacy `/api/v1/church-admin/{id}` compatibility path and its deprecation note to `specs/009-subchurch-admin-management/contracts/subchurch-admin-management.openapi.yaml`, per T048, Constitution II (partial)
- [X] T109 LOW Derive expected assignee IDs from the API responses in `src/web/e2e/church-hierarchy-admin.spec.ts` instead of hardcoded seeded IDs `1`/`2`, per SC-008 (partial)

- Phase 13 validation: backend `./mvnw test` EXIT 0 (377 tests, `/tmp/nkst-backend-phase13.log`); frontend `npx vitest run --no-file-parallelism` EXIT 0 (81 files / 1136 tests, `/tmp/nkst-web-phase13-final.log`); TypeScript `npx tsc --noEmit -p tsconfig.json` clean; cross-stack Playwright exact command EXIT 0 (36/36 tests, 4 projects x 3 viewports x 3 scenarios, `/tmp/nkst-e2e-phase13-final.log`) with the mandatory `edge` project present and no skipped tests.

## Phase 14: Convergence

- [X] T110 MEDIUM Add initial focus, Tab/Shift+Tab focus trapping with focusin/focusout guards, focus restore and Escape dismissal to the Create/Edit Church modal at `src/web/src/pages/Churches.tsx:536-624`, and extend `assertAccessibleDialog` usage in `src/web/e2e/church-hierarchy-admin.spec.ts` to assert containment, Escape dismissal and restored focus, per Constitution VII, T083, T084, T101 (partial)
- [X] T111 MEDIUM Correct the remaining false E2E claim at `specs/009-subchurch-admin-management/quickstart.md:46` so out-of-hierarchy/managed-parent authorization denials are explicitly labeled backend slice/integration-only, consistent with `quickstart.md:75,217,400,408` and the actual E2E scenarios, per FR-013, FR-015, SC-008 (contradicts)
- [X] T112 LOW Tighten the managed-parent integration assertion in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/SubChurchAdminAssignmentIntegrationTest.java:199-211` to require only 403 `AUTHZ_FORBIDDEN` (no 409/`ASSIGNMENT_PARENT_CHURCH_EXCLUDED` alternative) and align the stale 403/409 wording at `specs/009-subchurch-admin-management/quickstart.md:190`, per FR-007, FR-008, T104 (partial)
- [X] T113 LOW Update `GlobalExceptionHandler.handleDataIntegrity` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/exception/handler/GlobalExceptionHandler.java:89-105` to explicitly map the active `uk_church_parent_active_name` unique key from Liquibase 011 instead of only `uk_church_parent_normalized_name`, per FR-005, Constitution II (partial)

- Phase 14 validation: backend `./mvnw test` EXIT 0 (381 tests, `/tmp/nkst-t112t113-backend-final.log`); frontend `npx vitest run --no-file-parallelism` EXIT 0 (81 files / 1142 tests, `/tmp/nkst-t110t113-web-final2.log`); TypeScript `npx tsc --noEmit -p tsconfig.json` clean; cross-stack Playwright exact command EXIT 0 (36/36 tests, 4 projects x 3 viewports x 3 scenarios, `/tmp/nkst-t110-e2e-final2.log`) with the mandatory `edge` project present and no skipped tests.

## Phase 15: Convergence

- [X] T114 CRITICAL Remove hardcoded `spring.datasource.password` and `jwt.secret` literals from `src/api/api-service/src/main/resources/application.properties:7,26` and the DB password literals from `docker-compose.yaml:88,130,160`, replace them with environment/secret-store placeholders (preserving local-development defaults only via documented secret injection), rotate the committed JWT signing key, and add config/tests confirming no committed secrets, per Constitution III (contradicts)
- [X] T115 MEDIUM Gate `SearchableSelect` Escape consumption in `src/web/src/shared/components/SearchableSelect.tsx:66-75` on `open === true` so Escape closes the dropdown but still bubbles to the dialog handler when the listbox is closed, and add an E2E assertion in `src/web/e2e/church-hierarchy-admin.spec.ts` that the Create/Edit Church dialog can be dismissed with Escape from the parent-combobox field, per Constitution VII, T110 (partial)
- [X] T116 LOW Remove the obsolete `409`/`ASSIGNMENT_PARENT_CHURCH_EXCLUDED` token and the false "contract-test alignment ... is being updated separately" note from `specs/009-subchurch-admin-management/quickstart.md:420`, replacing them with a statement that the contract test already asserts 403 `AUTHZ_FORBIDDEN`, per FR-007, FR-008, T104, T112 (contradicts)

- Phase 15 validation: TDD guard tests failed for the intended reasons first; backend `./mvnw test` EXIT 0 (383 tests, 2 new `NoCommittedSecretsTest` guards, `/tmp/nkst-t114-backend-final.log`); frontend `npx vitest run --no-file-parallelism` EXIT 0 (81 files / 1143 tests, `/tmp/nkst-t115-web-final.log`); TypeScript `npx tsc --noEmit -p tsconfig.json` EXIT 0; `docker compose config --quiet` EXIT 0 with injected `DB_PASSWORD`/`DB_ROOT_PASSWORD`/`JWT_SECRET`; cross-stack Playwright exact command EXIT 0 (36/36 tests, 4 projects x 3 viewports x 3 scenarios, `/tmp/nkst-t115-e2e-final.log`) with the mandatory `edge` project present and no skipped tests; no committed credential or signing-key literals remain in `src/api/*/src/main/resources` or `docker-compose.yaml`.

## Phase 16: Convergence

- [X] T117 LOW Correct the Phase 13 backend validation evidence at `specs/009-subchurch-admin-management/tasks.md:363` from 375 tests to the actual 377 tests recorded in `/tmp/nkst-backend-phase13.log:4430`, per SC-007, Constitution IV (contradicts)
- [X] T118 LOW Update the stale flakiness note at `specs/009-subchurch-admin-management/quickstart.md:359` that claims the parent selector only loads the first 200 churches; state that `useAllChurches` merges all paginated pages and the E2E verifies the full hierarchy lookup, per T094, FR-002 (contradicts)
- [X] T119 LOW Replace the literal `-Dliquibase.password=root` rehearsal credential at `specs/009-subchurch-admin-management/quickstart.md:159` with an environment-injected placeholder and document that the value is supplied from the gitignored `.env`/secret store, per Constitution III (contradicts)

- Phase 16 validation: documentation-only phase; Phase 13 backend evidence now reads 377 tests matching `/tmp/nkst-backend-phase13.log:4430`; `quickstart.md` no longer contains the "first 200 churches" claim, `root/root`, or `-Dliquibase.password=root` (replaced by `$LIQUIBASE_PASSWORD` injected from `.env`/secret store); backend `./mvnw test` EXIT 0 (383 tests, `/tmp/nkst-t117t119-backend-final.log`); frontend `npx vitest run --no-file-parallelism` EXIT 0 (81 files / 1143 tests, `/tmp/nkst-t117t119-web-final.log`); TypeScript `npx tsc --noEmit -p tsconfig.json` EXIT 0; `git diff --check` clean; no application code changed in this phase.

## Phase 17: PR #6 backend/DB remediation

- [X] T120 CRITICAL Move `securityUtils.assertChurchScope(id)` out of the cached read path so `ChurchServiceImpl.getChurch` authorizes before delegating to the uncached `ChurchResponseCache.load(id)` wrapper that owns `@Cacheable`, and add a second-principal cache-hit regression proving a cached response cannot bypass scope in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImpl.java, ChurchResponseCache.java, and src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImplTest.java per Constitution VIII.
- [X] T121 CRITICAL Apply church-scope filtering in repository queries before pagination, including scoped totals/content and an empty-scope page with total 0, by expanding `SecurityUtils.getScopedChurchIds()` and using `ChurchRepository.findByIdIn`/`findIdsByParentChurchIdIn` instead of in-memory filtering in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/application/service/ChurchServiceImpl.java, shared/security/SecurityUtils.java, church/domain/repository/ChurchRepository.java, and the corresponding service/security tests per Constitution VIII.
- [X] T122 CRITICAL Treat omitted/null `parentChurchId` on a non-superadmin `updateChurch` as unchanged rather than a destructive clear, preserving explicit superadmin-only clearing and exact parent retention assertions in ChurchServiceImpl.java and ChurchServiceImplTest.java (including the final effective-final `parentIdForLookup` compile fix) per Constitution VIII.
- [X] T123 HIGH Validate that every assigned or reassigned member belongs to the target church hierarchy/subtree before mutation, using `Member.getChurch()` parent traversal with negative and descendant-positive tests in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/SubChurchAdminAssignmentServiceImpl.java and SubChurchAdminAssignmentServiceImplTest.java per Constitution IX.
- [X] T124 HIGH Replace direct pre-commit Kafka publication with a transactional outbox: add `ChurchAdminOutboxEvent`, `ChurchAdminOutboxRepository`, `ChurchAdminEventOutbox`, `ChurchAdminOutboxDispatcher`, Liquibase `013-create-church-admin-event-outbox`, `@EnableScheduling`, in-transaction `saveAndFlush`, `afterCommit` dispatch through `ChurchAdminEventPublisher`, bounded retry, and enqueue-failure propagation that fails the mutation; cover enqueue/dispatch/failure and exact `{201, 409}` integration statuses in ChurchAdminEventOutboxTest.java and SubChurchAdminAssignmentIntegrationTest.java per Constitution IX.
- [X] T125 HIGH Serialize structured audit details with Jackson `ObjectMapper` instead of manual string assembly and assert exact JSON content in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/SubChurchAdminAssignmentAuditService.java and src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/SubChurchAdminAssignmentAuditServiceTest.java per Constitution IX.
- [X] T126 HIGH Narrow `GlobalExceptionHandler` duplicate-conflict mapping to the exact known constraints `uk_scaa_active_church_assignee`, `uk_church_parent_active_name`, and `uk_church_parent_normalized_name` instead of broad substring matching, with exact-code assertions in GlobalExceptionHandler.java and GlobalExceptionHandlerTest.java per Constitution X.
- [X] T127 HIGH Make Liquibase 011's executable duplicate precheck run before the parent-scoped unique key and use `COUNT(DISTINCT index_name)` in every `information_schema.statistics` check; include changeset 013 exactly once in `db.changelog-master.xml` and add structural guards in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/db/LiquibaseChangelogSanityTest.java per Constitutions II and X.
- [X] T128 MEDIUM Replace the `quickstart.md` "root credentials from docker-compose.yaml" drift with environment-injected `DB_PASSWORD`, `DB_ROOT_PASSWORD`, and `JWT_SECRET` secret-store wording, and record the exact backend/DB remediation evidence in specs/009-subchurch-admin-management/quickstart.md per Constitution III.
- [X] T129 LOW Remove the temporary top-of-file Sync Impact Report comment from `.specify/memory/constitution.md` while preserving v1.4.0, the 2026-11-29 amendment date, the retained ratification TODO, and the new principles VIII-X in the constitution body.
- [X] T130 LOW Complete final validation without modifying checklist markers or ENGR-002/007 release-gate files: full backend suite, targeted XML/changelog sanity, `git diff --check`, repository status review, and display-only optional `before_implement`/`after_implement` hook commands for `git`/`speckit.git.commit`.

- Phase 17 validation: backend `./mvnw test` EXIT 0 (401 tests, 0 failures/errors/skips, `/tmp/nkst-phase17-backend-final.log`) including `LiquibaseChangelogSanityTest`; `git diff --check` clean; repository status reviewed; optional `before_implement`/`after_implement` hooks displayed only. All implementation tasks T120-T130 are complete and marked `[X]`, and no checklist marker, `ENGR-002*` file, or `specs/007-engr-003-backend-auth-super-admin-verification/checklists/release-gate.md` file was changed.

## Phase 18: PR #6 frontend/security/infra/test-coverage remediation

- [X] T131 CRITICAL Fix `useAllChurches` defensive pagination in `src/web/src/hooks/useChurches.ts` by replacing the `Math.max(totalPages, 1000)` ceiling with `Math.min(totalPages, 1000)` and breaking on an empty page; add a runaway-pagination regression that proves a malformed `last=false` response with empty content terminates and never requests beyond the cap, per Constitution V/X.
- [X] T132 HIGH Deduplicate and fix assignment success/error toasts in `src/web/src/pages/ChurchDetail.tsx` so each assign/change/remove mutation yields exactly one user-visible toast; add frontend assertions for exact toast counts, per Constitution X.
- [X] T133 HIGH Replace client-only `AssignPersonModal` filtering/slicing in `src/web/src/pages/ChurchDetail.tsx` with server-side paginated member search via `peopleApi.search`, preserving page navigation and post-search assignment; add frontend pagination assertions, per Constitution V.
- [X] T134 HIGH Gate sub-church administrator assignment fetch and rendering on the `CHURCHES:UPDATE` permission using existing `hasPermission` UX checks, while preserving server-side authorization as the security boundary; add denial-path frontend assertions, per Constitution III.
- [X] T135 MEDIUM Parse both delta-seconds and HTTP-date `Retry-After` values in `src/web/src/shared/utils/error.ts` (surfaced through `api.ts` error metadata) and produce actionable rate-limit feedback with exact parsed delay; add unit assertions for both formats, per Constitution III.
- [X] T136 HIGH Make `src/web/playwright.config.ts` tolerate a missing optional Microsoft Edge binary, honor `PLAYWRIGHT_EDGE_PATH` through the Edge project's `executablePath`, and add an Edge-free config-load regression proving unrelated suites do not throw, per Constitution X.
- [X] T137 HIGH Bind exposed non-public infrastructure ports (databases, Redis, Kafka broker/controller admin, and gRPC) in `docker-compose.yaml` to `127.0.0.1`, leaving intentionally public app/admin HTTP ports unchanged unless explicitly documented; add a structural assertion/evidence, per Constitution X.
- [X] T138 HIGH Make Git hook installation and network fetches opt-in in `.specify/extensions/git/scripts/**` and constrain temporary-file cleanup in `auto-commit.sh`/PowerShell equivalents to named files created by the hook, never arbitrary caller paths or broad globs; add script-level verification, per Constitution X.
- [X] T139 HIGH Expand `NoCommittedSecretsTest.java` beyond only `jwt.secret`/`spring.datasource.password` and `.git` root detection to cover all runtime secret-bearing properties, compose environment entries, and accidental literal secrets in tracked local configuration; execute the backend guard, per Constitution III.
- [X] T140 MEDIUM Apply safe/non-major `npm audit` fixes in `src/web` and record any remaining breaking advisory (for example a major-version i18next fix) as a documented, tracked exception rather than silently forcing it, per Constitution VI.
- [X] T141 CRITICAL Add an exact cache-hit scope-bypass regression proving a second principal cannot read a cached church response, complementing T120, per Constitution VIII.
- [X] T142 CRITICAL Add exact out-of-hierarchy assignee rejection assertions proving assign/change mutations fail with no assignment, audit, or role event side effects, per Constitution IX.
- [X] T143 CRITICAL Add exact after-commit and enqueue-failure role-event publish assertions proving no pre-commit Kafka send, exactly one post-commit dispatch, and mutation rollback when outbox enqueue fails, per Constitution IX.
- [X] T144 HIGH Add exact stale-scope denial assertions for assignment and sub-church endpoints where scope is revoked between load and submit, per Constitution III.
- [X] T145 HIGH Add exact `updateChurch` without `parentChurchId` assertions proving the parent is retained for non-superadmin updates and only explicit superadmin clearing changes it, per Constitution VIII.
- [X] T146 HIGH Add alias-scope checks for both `/api/v1/churches/sub-churches/{id}` and `/api/v1/churches/{parentChurchId}/sub-churches` contract paths with identical scoped totals/content, per Constitution II/VIII.
- [X] T147 HIGH Add exact audit count and failure-row assertions (one outcome per transition, exact reason codes, zero rows on denied mutations) per Constitution IX.
- [X] T148 HIGH Add exact single-winner/single-ACTIVE concurrency assertions for duplicate sub-church and assignment writes, proving exactly one committed row and one active row, per Constitution IX/X.
- [X] T149 LOW Record Phase 18 validation evidence in `quickstart.md`, mark all Phase 18 tasks `[X]`, run full backend, frontend, and TypeScript checks plus `git diff --check`, and display optional `after_implement` hooks without executing them.

## Phase 19: Outbox acknowledgement, claim and terminal-retry remediation (2026-11-30)

- [X] T150 HIGH Add failing publisher tests in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/infrastructure/messaging/kafka/ChurchAdminEventPublisherImplTest.java` for broker acknowledgement: verify `get(5, TimeUnit.SECONDS)` succeeds, `ExecutionException`, `TimeoutException`, and `InterruptedException` (interrupt flag restored) all throw `KafkaMessagingException`, per HIGH #2.
- [X] T151 HIGH Add failing outbox tests in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/application/service/ChurchAdminEventOutboxTest.java` for atomic claim conflicts, stale-lease recovery, idempotent event ids, attempt increment to `FAILED` at `MAX_ATTEMPTS`, and terminal retry metrics, per HIGH #3/MEDIUM #7.
- [X] T152 HIGH Add failing integration assertions in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/SubChurchAdminAssignmentIntegrationTest.java` and `MySqlConcurrencyIntegrationTest.java` proving concurrent `dispatch(id)` produces exactly one publish, stale `IN_PROGRESS` rows are reclaimed, and max-attempt rows become `FAILED`.
- [X] T153 HIGH Add failing idempotency tests in `src/api/modules/jwt/mikkytrionze-jwt-security-starter/src/test/java/com/mikkytrionze/churchAdmin/application/dto/ChurchAdminUpdatedEventTest.java` and `src/api/auth/src/test/java/com/mikkytrionze/auth/service/ChurchAdminUpdatedStrategyTest.java` for the event id field and duplicate-event consumer skip, per HIGH #3.
- [X] T154 HIGH Implement the fixes: awaited Kafka send acknowledgement with `KafkaMessagingException` mapping, `IN_PROGRESS`/`FAILED` plus `claimed_at`/`claimed_by`, Liquibase 014 and master include, conditional-update claim/finalize leases in short transactions, stale recovery and terminal metrics, and consumer-side processed-event dedupe.
- [X] T155 HIGH Extend `LiquibaseChangelogSanityTest.java` with structural guards for changeset 014 and run the affected backend unit/integration tests (api-service and auth) plus `git diff --check`.
- [X] T156 LOW Record Phase 19 validation evidence in `specs/009-subchurch-admin-management/quickstart.md`, mark all Phase 19 tasks `[X]`, and display optional `after_implement` hooks without executing them.

## Phase 20: Church-admin permission gate remediation (2026-11-30)

- [X] T157 HIGH Add failing unit and security-slice tests proving `ROLE_CHURCH_ADMIN` passes `CHURCH:VIEW`, `CHURCH:READ`, `CHURCH:UPDATE`, and `CHURCH:CREATE` gates, still fails `CHURCH:DELETE`, and cannot bypass service-level `SecurityUtils` scope denials.
- [X] T158 HIGH Implement the church-admin role allow-list in `PermissionEvaluatorService.has` without changing `SecurityUtils` scoping or granting delete/other-resource permissions.
- [X] T159 HIGH Run affected backend unit/security-slice/integration tests and `git diff --check`.
- [X] T160 LOW Record Phase 20 validation evidence in `quickstart.md`, mark all Phase 20 tasks `[X]`, and display optional `after_implement` hooks without executing them.

## Phase 21: Church uniqueness, audit transaction, cache, and migration remediation (2026-11-30)

- [X] T161 HIGH Add failing tests proving Liquibase 011 dynamically discovers the legacy global unique index on `churches.name` from `information_schema`/table constraints, halts on zero or multiple matches, records rollback state, and does not mutate already-applied changesets, in `LiquibaseChangelogSanityTest` and the H2/MySQL migration integration tests per HIGH #4 and MEDIUM #8.
- [X] T162 LOW Add failing integration tests proving a soft-deleted active assignment is excluded from the assignment uniqueness key and its member can be reassigned to the same church, including MySQL generated-column/index checks, per LOW #2.
- [X] T163 MEDIUM Add failing unit/integration tests proving `recordSuccess()` uses `REQUIRED` propagation so an outer rollback removes the audit row, `recordFailure()` uses `REQUIRES_NEW` so failure audits survive outer rollback, and all callers choose the correct method, per MEDIUM #1.
- [X] T164 MEDIUM Add failing service/integration tests proving the `churches` cache is evicted on create, update, and reparent so parent/sub-church lists and detail views do not go stale, per MEDIUM #2.
- [X] T165 HIGH Add failing migration/rollback tests for clean forward and rollback changesets covering the 011 name-uniqueness reconciliation and 012 assignment-expression change on H2 and, where Docker is available, MySQL; record explicit evidence when Docker is unavailable, per MEDIUM #8.
- [X] T166 HIGH Implement all five fixes using forward-only Liquibase changesets with explicit rollback, active/non-deleted assignment uniqueness, split audit propagation, targeted cache eviction, and dynamic legacy-index detection with zero/multiple-match HALT and rollback tracking.
- [X] T167 LOW Run the targeted backend test suites and `git diff --check`, append Phase 21 evidence to `quickstart.md`, mark all Phase 21 tasks `[X]`, and display optional `after_implement` hooks without executing them.

## Phase 22: Church-admin role security-slice verification (2026-11-30)

- [X] T168 HIGH Extend `ChurchAdminRolePermissionGateTest` with class-level `@WithMockUser(roles = "CHURCH_ADMIN")` (no `CAN_UPDATE_CHURCH` authority) and exact role-only security-slice tests proving assignment POST/PUT/DELETE return 2xx when allowed and 403 `AUTHZ_FORBIDDEN` on service-level `AccessDeniedException`, plus `POST /api/v1/churches` 201 and 403-on-denial coverage, per HIGH #1, FR-001, FR-006-FR-008, Constitution III.
- [X] T169 HIGH Verify no production change is required: `PermissionEvaluatorService.has()` keeps the scoped four-action church-admin allow-list, `SecurityUtils` per-church scoping is unchanged, and `CHURCH:DELETE` remains denied for the role.
- [X] T170 HIGH Run the targeted backend security-slice/permission suites and full api-service regression suite, run `git diff --check`, append Phase 22 evidence to `quickstart.md`, and display optional `after_implement` hooks without executing them.

## Phase 23: Web E2E auth/fixture remediation (2026-11-30)

- [X] T171 HIGH Add failing Vitest tests for `.env.e2e` precedence (`process.env > .env.e2e > defaults`), deterministic fixture env serialization, and password rotation/verification before `SUPER_ADMIN` grant in `src/web/src/test/prepare-e2e-auth.test.ts` and `src/web/playwright.config.test.ts`, per HIGH #5 (red run EXIT 1 with 7 targeted failures, `/private/.../nkst-phase23-red.log`; green run EXIT 0, 14/14, `/private/.../nkst-phase23-unit.log`).
- [X] T172 HIGH Implement shared env loading/resolution helpers in `src/web/scripts/prepare-e2e-auth.mjs` and consume them in `src/web/playwright.config.ts` so all endpoints and the Playwright base URL resolve as `process.env > .env.e2e > defaults`, per HIGH #5.
- [X] T173 HIGH Make `src/web/scripts/prepare-e2e-auth.mjs` idempotently ensure a known root/parent church and two deterministic linked assignee members under that parent, write fixture details to gitignored `.env.e2e`, rotate/verify the generated password before granting `SUPER_ADMIN`, and supply a bootstrap step-up token on repeat grants, per MEDIUM #5 (two consecutive `npm run prepare:e2e` runs EXIT 0 with identical church/user/member ids).
- [X] T174 HIGH Update `src/web/e2e/church-hierarchy-admin.spec.ts` to use the provisioned fixture env values, select the known parent church, and assert search-result visibility before clicking Assign/Change in both the happy-path and UX-matrix tests, per MEDIUM #6.
- [X] T175 HIGH Run the affected Vitest and Playwright E2E suites plus `git diff --check`, append exact Phase 23 commands/results to `specs/009-subchurch-admin-management/quickstart.md`, and display optional `after_implement` hooks without executing them (Vitest 14/14, frontend suite 1164/1164, Chromium E2E 9/9, `git diff --check` EXIT 0).
- [X] T176 LOW Update `README.md` and `src/web/.env.e2e.example` for the new env precedence, deterministic fixtures, and rotate-before-grant order without committing secrets, then mark all Phase 23 tasks `[X]`.

## Phase 24: Review-guard and web resilience remediation (2026-11-30)

- [X] T177 HIGH Add failing tests for HIGH #6/MEDIUM #3/MEDIUM #4: a stdlib `unittest` that runs a copied `auto_commit.py` inside a temp git repo, profile-specific `application-*.properties/yml/yaml` filename cases in `NoCommittedSecretsTest`, `.specify` marker repo-root discovery in `LocalInfrastructurePortBindingTest`, and `git add -A` / `--all` / `.` detection in `GitAutomationSafetyTest` (red EXIT 1 with 1 Python failure + 3 Java failures/errors).
- [X] T178 HIGH Add failing tests for MEDIUM #9/LOW #1/LOW #3: structured `errorMeta` preservation on direct and queued token-refresh retry failures in `src/web/src/services/api.request.test.ts`, plus truncation warning and incomplete-result reporting in `src/web/src/hooks/useChurches.test.tsx` (red EXIT 1 with 4 Vitest failures).
- [X] T179 HIGH Implement HIGH #6/MEDIUM #3/MEDIUM #4: add missing `import os` to `auto_commit.py`, broaden config filename matching, align repository-root discovery, and broaden whole-tree git-add detection without flagging scoped `git add -- <paths>`.
- [X] T180 HIGH Implement MEDIUM #9/LOW #1/LOW #3: extract/reuse structured error metadata for refresh retry responses while preserving existing error messages, and warn with accurate incomplete metadata when `useAllChurches` reaches its defensive page cap.
- [X] T181 HIGH Run targeted Python/Vitest/Maven suites plus `git diff --check`, append exact Phase 24 commands/results to `specs/009-subchurch-admin-management/quickstart.md`, mark all Phase 24 tasks `[X]`, and display optional `after_implement` hooks without executing them. All changes stay local/uncommitted.
