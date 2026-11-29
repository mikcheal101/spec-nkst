# Data Model: Sub-Church Creation and Administrator Assignment

## Entities

### Parent Church / Church
- **Source**: existing `churches` table / `Church` entity.
- **Fields (relevant)**:
  - `id` (Long, PK)
  - `name` (String, required)
  - `normalized_name` or DB-normalized comparison key (derived/added as needed for case-insensitive trimmed duplicate checks; implementation detail decided in migration)
  - `address`, `telNumber`, `emailAddress`, `status`, `churchType`
  - `parent_church_id` (nullable FK to `churches.id`)
  - audit fields (`createdAt/By`, `updatedAt/By`, `deleted`)
- **Rules**:
  - `churchType=PARENT` when `parent_church_id` is null; `SUB_CHURCH` when parent set.
  - Sub-church creation allowed only when actor administers selected parent church and parent is eligible (active/valid for management).
  - Duplicate sub-church blocked when same `parent_church_id` and name matches after trim + case-insensitive comparison.
  - Global unique name constraint must be reconciled to parent-scoped rule with migration/compatibility plan.

### User Church Scope / Church Administrator Assignment (management scope)
- **Source**: existing `user_church_scopes` table / `UserChurchScope`.
- **Fields**:
  - `id`, `user_id`, `church_id`, `scope_role`/type as applicable, `created_at`/audit as needed.
- **Rules**:
  - Represents authority granted by super admin or authorized process to manage a parent church/hierarchy.
  - Actor's administered hierarchy includes assigned parent church and descendant sub-churches for management operations, except clarified restriction: actor cannot assign admin to managed parent church through this feature.
  - Assignment target must be inside actor-administered hierarchy.

### Sub-Church Administrator Assignment (lifecycle)
- **Source**: canonical `subchurch_admin_assignments` table / `SubChurchAdminAssignment` entity (migration 012).
- **Fields**:
  - `id` (UUID/Long PK)
  - `assignee_user_id` (canonical; required, FK/reference to identity user linked to eligible Member)
  - `assignee_member_id` (optional denormalized Member reference for traceability)
  - `church_id` (target sub-church FK)
  - `scope_type` (SUB_CHURCH_HIERARCHY / equivalent)
  - `status` (soft-delete lifecycle: ACTIVE, SUPERSEDED, REMOVED)
  - `assigned_by_user_id` / actor identifier
  - `assigned_at`, `changed_at`, `removed_at` (nullable by action)
  - `correlation_id` / request metadata reference (optional)
  - audit fields
- **Rules**:
  - Target church MUST be a sub-church in actor's administered hierarchy; never managed parent.
  - Assignee must be eligible: existing Member with non-null `userId`, not deleted, and resolvable to active/valid identity for assignment. Canonical API/request identity is `assigneeUserId`.
  - Same assignee + same target church active scope = duplicate conflict; no data change.
  - Active-only generated unique key `uk_scaa_active_church_assignee`: the generated value is derived from church + assignee only while the row is ACTIVE, so exactly one ACTIVE assignment per church/user is allowed; SUPERSEDED/REMOVED rows are soft-deleted lifecycle history and neither block nor evade the guard.
  - Lifecycle is soft-delete only: ACTIVE -> SUPERSEDED on reassign/change, ACTIVE -> REMOVED on removal; prior rows remain as audit-traceable history.
  - Assign/change/reassign/remove are lifecycle actions; latest active state is authoritative.
  - Delegated scope includes assigned sub-church and descendant child sub-churches; cannot escape assigning actor's hierarchy.
  - All lifecycle changes create audit records.

### Member / Eligible Assignee
- **Source**: existing `members` and identity/user records.
- **Relevant fields**:
  - `member.id`, `member.userId`, `member.church`, `member.isAdmin` (legacy), contact/name fields.
- **Rules**:
  - Assignee must exist and be eligible by business rule.
  - Legacy `isAdmin` may need compatibility mapping/synchronization, but scoped assignment record is authoritative for this feature's hierarchy behavior.

### Administration Audit Record
- **Source**: canonical `subchurch_admin_assignment_audit` table / dedicated assignment audit entity (migration 012); must support required fields.
- **Fields**:
  - `action`/`actionType` (SUBCHURCH_CREATE, SUBCHURCH_ADMIN_ASSIGN, SUBCHURCH_ADMIN_REASSIGN, SUBCHURCH_ADMIN_REMOVE)
  - `actor` identifier
  - `targetChurchId`
  - `affectedAssigneeId` (nullable for create)
  - `outcome` (SUCCESS/FAILURE/DENIED/CONFLICT)
  - `timestamp`
  - `correlationId`, reason/error code, before/after summary as appropriate
- **Rules**:
  - Created for create and assignment lifecycle actions, including denied/conflict attempts where auditability is required by governance/risk.
  - No secrets/PII beyond necessary identifiers in logs.

## Relationships

- Parent Church 1 --- 0..* Sub-Church (`Church.parentChurch`).
- User 0..* --- 0..* Church through UserChurchScope (management authority).
- Sub-Church 0..* --- 0..* User/Member through Sub-Church Administrator Assignment lifecycle records.
- Assignment lifecycle action 1 --- 0..* Audit Records.
- Actor UserChurchScope constrains which Churches can be targeted by create/assignment actions.

## State Transitions

### Sub-Church Creation
- `Requested` -> `Validated` -> `Authorized` -> `Persisted` -> `Visible in hierarchy`
- Failure edges: `ValidationError`, `AuthorizationDenied`, `DuplicateConflict`, `StaleParent/InactiveParent`, `UnexpectedError`; no partial sub-church record persisted.

### Administrator Assignment Lifecycle
- `Assign Requested` -> validate assignee/church -> authorize hierarchy/scope -> duplicate check -> persist ACTIVE assignment + audit -> success.
- `Change/Reassign Requested` -> validate/authorize -> persist new ACTIVE assignment or update target per model + mark prior as SUPERSEDED/REMOVED + audit -> success.
- `Remove Requested` -> validate/authorize -> mark ACTIVE assignment REMOVED + audit -> success.
- Duplicate same user+same church scope: `ConflictError`, no data change.
- Any denial/conflict/validation: no partial assignment mutation.

## Validation Rules

- Sub-church name required; normalized trim/case-insensitive comparison for parent-scoped duplicate.
- Parent church must exist, be eligible, and be within actor-administered hierarchy.
- Target assignment church must be sub-church within actor-administered hierarchy; managed parent excluded.
- Canonical `assigneeUserId` must resolve to an existing eligible Member with non-null `userId`, not deleted and resolvable to an active identity.
- Duplicate assignment same user+scope => conflict/error.
- All writes transactional; concurrent duplicates guarded by DB unique constraints and conflict mapping.
