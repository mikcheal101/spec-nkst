# Feature Specification: Sub-Church Creation and Administrator Assignment

**Feature Directory**: `specs/009-subchurch-admin-management`  
**Created**: 2026-11-27  
**Status**: Draft  
**Input**: User description: "As an authenticated church administrator assigned by a super admin to manage an existing parent church, I want to create and attach sub-churches under the parent church I administer and assign administrators to those sub-churches (and within my administered church hierarchy), with strict parent-church ownership/RBAC authorization, validation and duplicate safeguards, and comprehensive automated test cases across backend unit/integration and frontend unit/E2E layers."

## Clarifications

### Session 2026-11-27

- Q: When creating a sub-church under the same parent church, what information should the system use to decide that the new sub-church is a duplicate and block it? (FR-005) → A: Duplicate when parent is the same and name matches after trim + case-insensitive comparison.
- Q: If an administrator tries to assign the same person to the same church role they already have, how should the system respond? (FR-010) → A: Return a clear conflict/error and make no data change.
- Q: Can a church administrator assign someone as an administrator for the parent church they themselves manage, or only for sub-churches inside that hierarchy? (FR-007) → A: Allow assignments only to sub-churches, not the managed parent church.
- Q: When a church administrator assigns another administrator to a sub-church, should that new sub-church administrator be able to manage that sub-church’s own child sub-churches, or only that single sub-church? (FR-006) → A: Manage that sub-church and any child sub-churches under it.
- Q: After a sub-church administrator is assigned, should the assigning church administrator be able to remove or change that assignment in this feature? (FR-006) → A: Allow remove and change/reassign within the same authorized hierarchy with audit trail.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Create Sub-Church Under Administered Parent (Priority: P1)

As an authenticated church administrator assigned to manage an existing parent church, I want to create a sub-church attached to that parent church so that I can organize church operations under the correct parent hierarchy.

**Why this priority**: Creating sub-churches is the foundational capability; administrator assignment and hierarchy management depend on sub-churches existing under the correct parent.

**Independent Test**: Can be fully tested by signing in as an administrator assigned to a parent church, creating a valid sub-church, and verifying it appears under that parent church with correct ownership and visible details.

**Acceptance Scenarios**:

1. **Given** an authenticated church administrator assigned by a super admin to manage an existing parent church, **When** they submit a valid sub-church creation request for that parent church, **Then** the system creates the sub-church, attaches it to that parent church, and confirms creation with the sub-church details.
2. **Given** an authenticated church administrator managing a parent church, **When** they view the parent church hierarchy after creating a sub-church, **Then** the newly created sub-church is visible as a child of that parent church only.
3. **Given** an authenticated church administrator, **When** they attempt to create a sub-church for a parent church they do not administer, **Then** the system denies the action with an authorization error and does not create or attach any sub-church.
4. **Given** an unauthenticated user or authenticated user without church-administrator permissions, **When** they attempt to create a sub-church, **Then** the system denies the action and provides the appropriate authentication or authorization error.

---

### User Story 2 - Assign Administrators Within Administered Hierarchy (Priority: P1)

As an authenticated church administrator assigned to manage a parent church, I want to assign administrators to sub-churches I created under that parent church and within my administered church hierarchy so that operational management can be delegated safely.

**Why this priority**: Delegating administration is a core part of the requested outcome and must enforce the same ownership boundaries as sub-church creation.

**Independent Test**: Can be fully tested by creating or selecting a sub-church under an administered parent church, assigning an eligible user as administrator, and verifying the assignment is effective only within the intended hierarchy.

**Acceptance Scenarios**:

1. **Given** an authenticated church administrator managing a parent church and a sub-church attached to that parent church, **When** they assign an eligible user as administrator of that sub-church, **Then** the system records the assignment, confirms success, and the assigned user gains administrative access for that sub-church and any child sub-churches under it.
2. **Given** an authenticated church administrator managing a parent church hierarchy, **When** they assign an eligible user as administrator to a sub-church in that administered hierarchy, **Then** the system allows the assignment only when the target church is a sub-church within the administrator's administered hierarchy and is not the managed parent church.
3. **Given** an authenticated church administrator, **When** they attempt to assign an administrator to a church outside their administered parent-church hierarchy, **Then** the system denies the action with an authorization error and makes no assignment change.
4. **Given** an authenticated church administrator, **When** they attempt to assign a user who is not eligible or does not exist, **Then** the system rejects the request with a clear validation error and makes no assignment change.

---

### User Story 3 - Validation, Duplicate Safeguards, and Safe Failure Handling (Priority: P2)

As a church administrator, I want clear validation and duplicate safeguards when creating sub-churches or assigning administrators so that I can correct mistakes without creating duplicate or inconsistent church management data.

**Why this priority**: Safeguards prevent data integrity issues and confusing administrative states, but they build on the core create/assign flows.

**Independent Test**: Can be fully tested by submitting invalid, incomplete, duplicate, and conflicting create/assignment requests and verifying deterministic errors with no partial data changes.

**Acceptance Scenarios**:

1. **Given** a sub-church creation request missing required information or containing invalid field values, **When** the administrator submits it, **Then** the system rejects the request with field-level or request-level validation feedback and creates no sub-church.
2. **Given** a parent church already containing a sub-church that conflicts with duplicate-safeguard rules, **When** an administrator submits another sub-church with the same conflicting identity, **Then** the system rejects the request as a duplicate/conflict and does not create a second conflicting sub-church.
3. **Given** a user already assigned as administrator for the target church scope, **When** an administrator attempts to assign the same user again to the same scope, **Then** the system prevents duplicate assignment, returns a clear conflict/error, and makes no data change.
4. **Given** a create or assignment operation fails validation, authorization, conflict checks, or an unexpected system error after submission, **When** the user reviews the interface, **Then** the system shows an actionable error state and does not present unconfirmed data as successfully saved.

---

### Edge Cases

- What happens when an administrator's assignment to manage a parent church is removed after they load the page but before they submit create/assign actions? The system MUST re-check authorization on submission and deny stale unauthorized actions.
- How does the system handle concurrent sub-church creation requests with the same conflicting identity under the same parent church? Only one valid non-conflicting record MUST be created; others MUST receive a conflict/duplicate response.
- What happens when a target sub-church is deleted, archived, or moved outside the administrator's hierarchy between selection and assignment submission? The system MUST reject the stale assignment with a clear error and no partial update.
- How does the system handle attempts to create a sub-church under a parent church that exists but is inactive/invalid for management? The system MUST reject the request with a clear business-rule error.
- What happens when the same user is assigned administrative roles across multiple churches in the same hierarchy? The system MUST allow only assignments within the actor's administered hierarchy and MUST preserve distinct scope boundaries per church.
- How does the system handle duplicate submissions caused by repeated clicks or retries? The system MUST prevent duplicate records/assignments through duplicate-safeguard checks and safe response handling.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST allow only authenticated users with an active church-administrator assignment for an existing parent church to create sub-churches under that parent church.
- **FR-002**: System MUST attach every newly created sub-church to exactly one parent church selected from within the acting administrator's administered scope.
- **FR-003**: System MUST prevent creation or attachment of a sub-church under any parent church the acting administrator does not administer, including attempts made through direct request manipulation.
- **FR-004**: System MUST validate required sub-church information before creation and reject invalid or incomplete requests with clear, actionable validation feedback.
- **FR-005**: System MUST enforce duplicate safeguards for sub-church creation within the same parent church. A sub-church is a duplicate when its parent church is the same and its name matches an existing sub-church under that parent after trimming leading/trailing spaces and ignoring letter case. The system MUST prevent conflicting duplicate sub-church records.
- **FR-006**: System MUST allow an authorized church administrator to assign, change/reassign, and remove eligible sub-church administrators for sub-churches within the administered parent-church hierarchy. An assigned sub-church administrator's scope MUST include that assigned sub-church and any child sub-churches under it, but MUST NOT extend outside the assigning administrator's administered hierarchy. All assignment changes MUST create audit-relevant records.
- **FR-007**: System MUST allow administrator assignment only to sub-churches inside the actor's administered hierarchy; the actor MUST NOT assign administrators to the managed parent church itself through this feature.
- **FR-008**: System MUST prevent administrator assignment to the managed parent church, to any church outside the actor's administered hierarchy, and MUST make no partial assignment change on denial.
- **FR-009**: System MUST validate administrator assignment requests, including target church, assignee eligibility, and required assignment data, before applying changes. Canonical assignee identity is `assigneeUserId` (existing identity user ID linked to an eligible Member record). An eligible assignee MUST exist, MUST have a linked user account (`member.userId` not null), and MUST NOT be deleted/invalid for assignment; assignment is rejected with clear validation/not-found/conflict feedback and no data change when ineligible.
- **FR-010**: System MUST prevent duplicate administrator assignments for the same user and same church scope by returning a clear conflict/error and making no data change.
- **FR-011**: System MUST enforce authorization checks on every create and assignment operation at the time of submission, not only during page load.
- **FR-012**: System MUST persist successful sub-church creations and administrator assignment changes (assign, change/reassign, remove) and make them visible in subsequent hierarchy and administration views.
- **FR-013**: System MUST provide user-visible success, validation, conflict, authorization, and unexpected-error states for create and assignment workflows.
- **FR-014**: System MUST record sufficient audit-relevant information for sub-church create actions and administrator assignment changes (assign, change/reassign, remove), including actor, target church, affected assignee, outcome, and timestamp, consistent with project governance.
- **FR-015**: System MUST include comprehensive automated tests for this feature across backend unit and integration layers and frontend unit and end-to-end layers, covering happy paths, authorization failures, validation failures, duplicate/conflict safeguards, and regression-prone edge cases.

### Key Entities *(include if feature involves data)*

- **Parent Church**: An existing church record that can have sub-churches and can be administered by assigned church administrators.
- **Sub-Church**: A church record attached to exactly one parent church within a hierarchy; it can receive administrator assignments.
- **Church Administrator Assignment**: The authorized relationship granting a user permission to manage a specific parent church and its administered hierarchy.
- **Sub-Church Administrator Assignment**: The authorized relationship granting an eligible user administrative responsibility for a specific sub-church scope within a hierarchy, including that sub-church and any child sub-churches under it.
- **Administration Audit Record**: A traceable record of create and assignment-change actions (assign, change/reassign, remove), including actor, target church, affected assignee, action type, result, and time.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% of tested unauthorized attempts to create sub-churches outside an actor's administered parent church are denied with no data change.
- **SC-002**: 100% of tested unauthorized attempts to assign administrators outside an actor's administered hierarchy are denied with no data change.
- **SC-003**: 100% of tested valid sub-church creation requests by authorized administrators result in a persisted sub-church correctly attached to the selected parent church.
- **SC-004**: 100% of tested valid administrator assignment changes (assign, change/reassign, remove) within an authorized hierarchy result in persisted, scope-correct state visible on subsequent reload.
- **SC-005**: 100% of tested duplicate/conflict scenarios for sub-church creation and administrator assignment are blocked with clear user feedback and no duplicate records.
- **SC-006**: 100% of tested validation failures provide actionable feedback and leave no partial create/assignment records.
- **SC-007**: Automated test suites for this feature pass in CI across backend unit, backend integration, frontend unit, and frontend end-to-end layers, with no skipped required in-scope tests.
- **SC-008**: At least 95% of in-scope acceptance scenarios and edge cases identified for this feature are covered by traceable automated tests before release.

## Assumptions

- Super admins already have an existing mechanism to assign a church administrator to manage a parent church; this feature consumes that existing assignment relationship.
- Eligible assignees for sub-church administration are existing users in the system; user account creation is out of scope.
- Duplicate sub-church safeguard is evaluated within the same parent church: a sub-church name matching an existing sub-church under the same parent after trimming leading/trailing spaces and ignoring letter case is treated as a duplicate.
- A church administrator may manage sub-churches only within the parent-church hierarchy they were assigned to administer; cross-hierarchy administration is out of scope.
- Moving an existing sub-church between different parent churches is out of scope unless already supported elsewhere; this feature covers creation and attachment at creation time.
- Audit record visibility/reporting UI is out of scope unless already present; creating auditable records/events is in scope.

## Dependencies

- Existing authentication and role/permission model for super admins and church administrators.
- Existing parent church records and super-admin assignment of church administrators.
- Existing user directory/identity records for selecting eligible administrator assignees.
- Existing web interface patterns for church management and permission-aware navigation.

## Scope Boundaries

### In Scope

- Creating sub-churches under an administered parent church.
- Attaching new sub-churches to the correct parent church at creation time.
- Assigning, changing/reassigning, and removing administrators for sub-churches within the administered church hierarchy.
- Authorization, validation, duplicate/conflict safeguards, error handling, and auditable outcomes.
- Automated backend unit/integration and frontend unit/E2E test coverage for in-scope behavior.

### Out of Scope

- Super-admin workflows for initially assigning parent-church administrators.
- Creating new user accounts for assignees.
- Cross-hierarchy or global reassignment outside the acting administrator's administered scope.
- Bulk import/migration of church hierarchies.
- Redesigning unrelated church management screens beyond what is needed for this workflow.
