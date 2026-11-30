# Research: Sub-Church Creation and Administrator Assignment

## Decision 1: Reuse existing church and scope primitives; add explicit assignment lifecycle
- **Decision**: Reuse `Church` (`church_type`, `parentChurch`, `status`), `UserChurchScope`, existing `ChurchController`/`ChurchServiceImpl`, and existing `church-admin`/member admin mechanisms as the base. Extend them with an explicit sub-church administrator assignment lifecycle that supports assign, change/reassign, remove, duplicate-conflict detection, and audit records.
- **Rationale**: The codebase already has parent/sub-church relationships, church scope checks in `SecurityUtils`, church lifecycle/status fields, and a basic `ChurchAdminService` that toggles `Member.isAdmin` and publishes Kafka events. Reusing these primitives reduces churn and preserves boundaries, while an explicit lifecycle is required by clarified FR-006/FR-010/FR-014.
- **Alternatives considered**:
  - Build a new standalone hierarchy-admin microservice: rejected as unnecessary boundary/coupling change for current scope.
  - Keep only `Member.isAdmin` boolean as assignment model: rejected because it cannot represent hierarchy-scoped assignment lifecycle, reassignment/removal audit, and future-safe scope semantics.

## Decision 2: Authorization model is server-side, hierarchy-aware, submit-time
- **Decision**: All mutating operations re-check authz at submit time. Actor must be authenticated and have active church-admin management rights for the parent/hierarchy. Sub-church creation parent must be inside actor-administered hierarchy. Assignment target must be a sub-church inside actor-administered hierarchy and MUST NOT be the managed parent church. Assigned sub-church admin scope includes assigned sub-church and its descendant sub-churches.
- **Rationale**: Clarifications and FR-001/003/006/007/008/011 require strict hierarchy boundaries and stale-request denial. `SecurityUtils.hasChurchScope` currently checks explicit `UserChurchScope` rows and super-admin role; it must be extended or supplemented by hierarchy-aware checks for descendant sub-churches and parent-exclusion rules.
- **Alternatives considered**:
  - UI-only filtering of allowed churches: rejected (zero-trust violation).
  - Allow managed-parent assignment: rejected by clarification.
  - Limit delegated admin to single church only: rejected by clarification.

## Decision 3: Duplicate/conflict rules are deterministic and generic where specified
- **Decision**: Sub-church duplicate = same parent + normalized name match after trim and case-insensitive comparison. Duplicate administrator assignment for same user and same church scope = HTTP conflict/error, no data change. Concurrent duplicate create/assign requests must be guarded by DB uniqueness/transactional checks so only one valid record is committed.
- **Rationale**: Clarifications fixed FR-005 and FR-010 behavior. Existing `Church.name` is globally unique in entity annotation; this conflicts with parent-scoped duplicate rule and must be reconciled by migration/constraint redesign (parent-scoped uniqueness) with compatibility analysis.
- **Alternatives considered**:
  - Keep global unique church name: rejected; contradicts clarified parent-scoped duplicate rule.
  - No-op success for duplicate assignment: rejected by clarification.

## Decision 4: Assignment lifecycle is persistent and auditable
- **Decision**: Model sub-church admin assignment as a persistent lifecycle with create/change/reassign/remove operations and audit-relevant records (actor, target church, affected assignee, action type, outcome, timestamp, correlation/request metadata as available). Keep compatibility with existing member-admin/event flows where needed, but treat the scoped assignment record as authoritative for this feature.
- **Rationale**: FR-006/FR-012/FR-014/SC-004 require persisted lifecycle changes and audit trail. Existing `AuditLogEntity`/repository/controller can be reused or extended; if insufficient, add a focused assignment-audit/event persistence strategy.
- **Alternatives considered**:
  - Only mutate `Member.isAdmin` with no assignment record: rejected; cannot represent remove/reassign/scope/history cleanly.
  - Audit only via logs: rejected; insufficiently queryable/traceable for acceptance criteria.

## Decision 5: API/contracts favor additive evolution
- **Decision**: Prefer additive endpoints/contracts. Reuse `POST /api/v1/churches` for sub-church creation with stricter authz/duplicate rules. Add explicit sub-church administrator assignment endpoints under church or church-admin domain with clear request/response/error contracts. Keep existing `/api/v1/church-admin/{id}` behavior compatibility under review; deprecate/avoid expanding ambiguous legacy behavior if it conflicts with scoped assignment semantics.
- **Rationale**: Constitution II requires backward-compatible evolution, migration/impact analysis, and contract tests for changed paths. Existing church-admin endpoints are member-centric and ambiguous for hierarchy scope; new scoped endpoints can satisfy clarified behavior without breaking unrelated consumers.
- **Alternatives considered**:
  - Overload legacy `/api/v1/church-admin/{memberId}` for all new behavior: rejected due ambiguous scope semantics and compatibility risk.
  - Breaking replacement of all church-admin APIs: rejected without migration need.

## Decision 6: Frontend integration uses existing church pages/hooks with explicit admin-assignment UI states
- **Decision**: Extend existing `Churches`/`ChurchDetail` pages, `useChurches`/`usePeople` hooks, and `services/api.ts` church/people clients. Add/adjust UI flows for create-sub-church under selected administered parent and assign/change/reassign/remove sub-church admin, with success/validation/conflict/authorization/error states and post-success refresh.
- **Rationale**: Current UI already has church list/detail, sub-church rendering, and admin-assignment affordances. Extending these surfaces minimizes UX fragmentation and matches constitution VII's requirement for Playwright coverage of user-facing workflows.
- **Alternatives considered**:
  - New standalone admin console route: possible later, but unnecessary for MVP and increases scope.
  - Client-only optimistic state without server refresh: rejected; persistence/authorization truth must come from API.

## Decision 7: Testing strategy is layered and traceable
- **Decision**: Backend: unit tests for service/domain authorization, duplicate normalization, conflict/no-partial-write, and assignment lifecycle; integration tests for controller/security/transaction/persistence/audit behavior. Frontend: Vitest/RTL for form validation, state transitions, permission-aware rendering, and API error mapping; Playwright E2E for real cross-stack happy path, stale/unauthorized denial, duplicate/conflict, and lifecycle visibility after reload.
- **Rationale**: Required by FR-015, SC-007/SC-008, Constitution IV/VII. Feature crosses UI/API/DB/security boundaries and includes concurrency/duplicate safeguards.
- **Alternatives considered**:
  - Unit-only or mocked E2E-only: rejected; insufficient boundary confidence.
  - Manual QA: rejected.

## Decision 8: Data migration must resolve current global church-name uniqueness
- **Decision**: Plan a Liquibase migration that replaces/adjusts global unique `churches.name` constraint with a parent-scoped uniqueness strategy compatible with MySQL and existing data. Include pre-migration duplicate detection/reporting and expand/contract-safe rollout notes.
- **Rationale**: Current schema/model enforce global unique name (`Church.name` unique, 001-init unique constraint). Clarified FR-005 requires same-parent case-insensitive trimmed-name duplicate detection. This is a contract/schema behavior change needing compatibility analysis.
- **Alternatives considered**:
  - Enforce only in application code: rejected; race conditions/concurrent requests can bypass without DB guard.
  - Keep global uniqueness and reject spec clarification: rejected; clarification is accepted.
