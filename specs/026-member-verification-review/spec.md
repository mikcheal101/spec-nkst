# Feature Specification: Member Verification Review

**Feature Branch**: `026-member-verification-review`

**Created**: 2026-12-15

**Status**: Draft

**Input**: User description: "Create a specification for clerk and admin verification of member-submitted baptism and communicant details, executed by a 27-agent squad (5 backend: 2 principal, 3 senior; 4 frontend web: 2 principal, 1 web architect, 1 senior; 4 mobile; 3 QA: 1 principal, 2 senior; 2 UI/UX: 1 principal, 1 senior; 3 principal infra; 3 principal DBAs; 6 security: 3 red team, 3 defensive security) running up to 10 subagents or parallel workers at a time across review queue, approval/rejection workflows, feature gating, and audit logging sections on disjoint files to speed up drafting. Write all specifications, plans, and audit outputs strictly in ASD-STE100 (Simplified Technical English) with Hirekaan Micheal Hemen as sole human decision-maker."

**Decision-maker**: Hirekaan Micheal Hemen is the sole human decision-maker. No agent approves scope, security exceptions, or release. All outputs use ASD-STE100.

**Execution model**: A 27-agent squad drafts this feature. Workers run in groups of up to 10 parallel workers. Each worker owns disjoint files. One worker owns one section. No two workers edit one file at one time.

## Clarifications

### Session 2026-12-15

- Q: Who can revoke a verified status and return a member to pending for re-review? → A: Only a church admin (who can also be a pastor) can revoke verified status to pending.
- Q: Must every review queue view write an audit event to the ledger? → A: Yes, every queue view emits a full audit event with all fields.
- Q: What happens when a member edits baptism or communicant details while a review is in progress? → A: Each edit creates a new pending version that supersedes the open review.
- Q: What validation rules apply to the rejection reason text beyond non-empty? → A: Reason must hold 10 to 500 characters after trim.
- Q: Where does the idempotency key for a review action come from? → A: Client supplies one unique key per review action in the request.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Review pending submissions in church queue (Priority: P1)

An authorized clerk opens the review queue. The system shows only submissions from the clerk church. Each row shows member identity, submission type, submission time, and verification state. The clerk filters by state and date. The clerk moves through pages.

**Why this priority**: This is the core workflow. Without a scoped queue, no verification occurs.

**Independent Test**: Test this story alone. Open the queue as a clerk. Confirm that only own-church rows appear. Confirm that filter and page controls work. This delivers a usable review list.

**Acceptance Scenarios**:

1. **Given** a clerk with verification authority in Church A, **When** the clerk opens the review queue, **Then** the system shows only submissions from Church A with member identity and submission time.
2. **Given** submissions in states `pending_verification`, `verified`, and `rejected`, **When** the clerk filters by `pending_verification`, **Then** the system shows only pending rows and the totals match the filtered set.
3. **Given** an unauthenticated request to the queue, **When** the system receives the request, **Then** the system rejects the request fail-closed with no data.
4. **Given** a clerk of Church A, **When** the clerk requests a submission of Church B by direct identifier, **Then** the system rejects the request with no data and no state change. User Story 3 acceptance scenario 2 owns this case.

---

### User Story 2 - Approve or reject with mandatory reason (Priority: P1)

An authorized clerk opens one submission. The clerk inspects baptism and communicant details. The clerk selects approve or reject. For reject, the clerk enters a reason. The system saves reviewer identity, decision, time, and reason.

**Why this priority**: This is the decision step. It controls member access to restricted capabilities.

**Independent Test**: Test this story alone. Approve one submission. Reject a second submission with a reason. Confirm that saved records hold reviewer, decision, time, and reason. This delivers the full decision workflow. Edit details mid-review and confirm that a new pending version supersedes the open review.

**Acceptance Scenarios**:

1. **Given** a pending submission, **When** an authorized clerk approves it, **Then** the system marks it `verified` and saves reviewer identity and time.
2. **Given** a pending submission, **When** an authorized clerk rejects it with a valid reason, **Then** the system marks it `rejected` and saves the reason, reviewer identity, and time.
3. **Given** a pending submission, **When** a clerk submits a rejection with no reason, **Then** the system rejects the request and keeps the state as `pending_verification`.
4. **Given** a pending submission, **When** a clerk submits a rejection with whitespace-only text, **Then** the system rejects the request and keeps the state as `pending_verification`.
5. **Given** two reviewers acting on one pending submission at one time, **When** the first decision commits, **Then** the second decision receives a concurrency conflict with no silent overwrite.
6. **Given** a pending submission, **When** a clerk submits a bulk approval request, **Then** the system rejects the request and keeps the state as `pending_verification`.

---

### User Story 3 - Block unauthorized and self-review decisions (Priority: P1)

The system enforces role and scope checks on every queue view and every decision. The system blocks self-approval. The system blocks cross-church decisions. The system blocks unauthenticated decisions.

**Why this priority**: This prevents privilege abuse. It protects member data across churches.

**Independent Test**: Test this story alone. Attempt self-approval. Attempt cross-church approval. Attempt unauthenticated access. Confirm that each attempt fails closed with no state change. This delivers the security control.

**Acceptance Scenarios**:

1. **Given** a reviewer who submitted the member details, **When** the same reviewer attempts to approve the submission, **Then** the system rejects the attempt and keeps the state unchanged.
2. **Given** a clerk of Church A, **When** the clerk attempts to decide a submission of Church B, **Then** the system rejects the attempt with no state change and no data leak.
3. **Given** a user without clerk verification authority, **When** the user attempts to open the queue or decide, **Then** the system rejects the attempt fail-closed.

---

### User Story 4 - Unlock member capabilities upon approval (Priority: P2)

Upon approval, the system updates the member verification state. Verified members gain restricted capabilities. Pending and rejected members stay blocked. Rejected members see the reason. The server enforces the state on every restricted request.

**Why this priority**: This connects the review decision to member experience. It closes the access loop.

**Independent Test**: Test this story alone. Approve a member. Call a restricted capability as that member. Confirm that access succeeds. Reject a second member. Call the same capability. Confirm that access fails with clear status. This delivers gating enforcement. Revoke one verified member as church admin. Confirm that capabilities block at once.

**Acceptance Scenarios**:

1. **Given** an approved member, **When** the member calls a restricted capability, **Then** the system permits access.
2. **Given** a pending member, **When** the member calls a restricted capability, **Then** the system denies access with clear pending status.
3. **Given** a rejected member, **When** the member views status, **Then** the system shows rejected status and the rejection reason.
4. **Given** a rejected member, **When** the member resubmits corrected details, **Then** the system creates a new pending review with a new version and preserves history.
5. **Given** a verified member, **When** a church admin revokes the verified status, **Then** the system returns the member to pending, blocks restricted capabilities at once, and records the transition in the audit ledger.

---

### User Story 5 - Trace every review in the audit ledger (Priority: P2)

The system writes an audit event for each review queue view, approval, rejection, concurrency conflict, and gating state change. Each event holds actor, role, scope, church, member, submission, before-state, after-state, and correlation identifier. The ledger accepts appends only.

**Why this priority**: This provides proof. It supports incident review and compliance.

**Independent Test**: Test this story alone. Perform one queue view, one approval, one rejection, and one conflict. Read the audit ledger. Confirm that each event holds all required fields and no secrets. This delivers traceability.

**Acceptance Scenarios**:

1. **Given** a completed approval, **When** an auditor reads the ledger, **Then** one event exists with actor, role and scope, church, member, submission, before-state, after-state, and correlation identifier.
2. **Given** a completed rejection, **When** an auditor reads the ledger, **Then** the event includes the rejection reason and contains no secrets.
3. **Given** a concurrency conflict on one submission, **When** the second reviewer receives the conflict, **Then** the system writes a conflict event with before-state and after-state.
4. **Given** a clerk opens the review queue, **When** the queue renders, **Then** the system writes one queue-view event with actor, role and scope, church, query filter context, and correlation identifier. The event holds no secrets.

### Edge Cases

- Rejection arrives with no reason. The system rejects the request. State stays pending.
- Rejection arrives with whitespace-only reason. The system rejects the request. State stays pending.
- Two reviewers approve and reject one submission at one time. One decision wins. The other receives a conflict. No silent overwrite occurs.
- Member edits details during review. Each edit creates a new pending version that supersedes the open review. The reviewer reviews the newest version only. History stays intact.
- Member resubmits after rejection. The system opens a new pending review. History stays intact.
- Reviewer attempts self-approval. The system rejects the attempt. No state change occurs.
- Reviewer requests cross-church record by direct identifier. The system rejects the request. No data leaks.
- Verified status is revoked for re-review by a church admin only. The system returns the member to pending. Restricted capabilities block at once. The audit ledger records the transition.
- Restricted endpoint receives a request after approval but before cache refresh. The server checks the current state directly. Access reflects the new state at once.
- Queue page request spans more than one page of results. Totals and pages reflect the scoped set only. No unscoped row leaks through pagination.
- Audit write fails during a decision. The decision fails cleanly. No partial state remains.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The system MUST show authorized clerks and church admins a review queue scoped strictly to their authorized church.
- **FR-002**: The system MUST display member identity context, submission type, verification state, and submission time for each queued submission.
- **FR-003**: The system MUST support filtering by verification state (`pending_verification`, `verified`, `rejected`) and by submission date.
- **FR-004**: The system MUST support pagination where page contents and totals reflect only the scoped result set.
- **FR-005**: The system MUST enforce scope checks in the data query before pagination. The system MUST NOT filter scope in memory after paging.
- **FR-006**: The system MUST require explicit approve or reject actions on a single submission. The system MUST NOT provide bulk silent approval.
- **FR-007**: The system MUST require a mandatory rejection reason for every rejection. The reason MUST hold 10 to 500 characters after trim. The system MUST reject empty reasons. The system MUST reject whitespace-only reasons. The system MUST reject reasons shorter than 10 characters or longer than 500 characters.
- **FR-008**: The system MUST persist reviewer identity, decision outcome, decision time, and rejection reason (when present) for each decision.
- **FR-009**: The system MUST enforce idempotency on review actions. The client MUST supply one unique key per review action in the request. A repeated request with one key MUST produce one outcome.
- **FR-010**: The system MUST enforce optimistic concurrency locking on review actions using a version or state token. The system MUST reject stale writes with a conflict response.
- **FR-011**: The system MUST support member resubmission after rejection as a new pending version with preserved history.
- **FR-011A**: The system MUST treat each member edit to baptism or communicant details during an open review as a new pending version that supersedes the open review. The reviewer MUST review the newest version only. The system MUST preserve history.
- **FR-012**: The system MUST restrict queue views and review decisions to users with explicit clerk or admin verification authority in the target church.
- **FR-013**: The system MUST prevent self-approval where the reviewer is the submitting member. The system MUST reject such attempts fail-closed.
- **FR-014**: The system MUST reject cross-church and unauthenticated queue and decision requests fail-closed with no state change and no data leak.
- **FR-015**: The system MUST update member verification and feature-gating state atomically with the review decision.
- **FR-015A**: The system MUST restrict revocation of verified status to pending to church admins only (a church admin can also be a pastor). Clerks MUST NOT revoke verified status.
- **FR-016**: The system MUST enforce verification state in server-side authorization checks on every restricted web and mobile endpoint. The system MUST NOT rely on client-side hiding alone. Restricted capabilities in this release are the endpoints served by MemberRestrictedController, which denies any state other than verified, and operations guarded by TierAccessGuard at the VERIFIED_COMMUNICANT tier. The server MUST re-check verification state on each restricted request. The server MUST reflect the newest decision at once.
- **FR-017**: The system MUST show pending members a clear pending status. The system MUST show rejected members a clear rejected status with the rejection reason.
- **FR-018**: The system MUST write a structured, secret-free audit event to the append-only ledger for each review queue view, approval, rejection, concurrency conflict, and gating transition.
- **FR-019**: Each decision, conflict, and gating event MUST include actor identifier, role and scope, church identifier, member identifier, submission identifier, before-state, after-state, and correlation identifier. Each queue-view event MUST include actor identifier, role and scope, church identifier, query filter context, and correlation identifier. Each audit event MUST hold no secrets.
- **FR-020**: The system MUST protect the audit ledger against modification and deletion. The ledger MUST accept appends only.
- **FR-021**: The queue interface MUST meet WCAG 2.1 AA and support 375 px width with no clipped controls and no horizontal overflow.

### Key Entities

- **Verification Submission**: Member-submitted baptism and communicant details awaiting review. Attributes: submission identifier, member identifier, church identifier, submission type, payload, verification state, version token, submission time, decision time.
- **Member Verification State**: Gating state of a member. Values: `pending_verification`, `verified`, `rejected`. Controls access to restricted capabilities.
- **Review Decision**: Outcome recorded by a reviewer. Attributes: reviewer identity, decision outcome, decision time, rejection reason, idempotency key, submission version.
- **Reviewer**: Clerk or church admin with verification authority in one church. Attributes: user identifier, role, authorized church scope.
- **Audit Event**: Append-only record of a review action. Attributes: actor identifier, role and scope, church identifier, member identifier, submission identifier, before-state, after-state, correlation identifier, event time.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Clerks complete a single review (open, inspect, approve or reject) in under 3 minutes.
- **SC-002**: Zero cross-church records are visible or decidable by unauthorized reviewers during acceptance tests.
- **SC-003**: 100% of rejections without a valid reason are blocked with the submission left pending.
- **SC-004**: 100% of concurrent conflicting decisions result in one committed outcome and one explicit conflict with no silent overwrite.
- **SC-005**: 100% of self-approval attempts are blocked with no state change.
- **SC-006**: Verified members gain restricted capabilities within 1 minute of approval; pending and rejected members remain blocked.
- **SC-007**: 100% of queue views, approvals, rejections, conflicts, and gating transitions produce complete audit events with all required fields.
- **SC-008**: 95% of clerks complete a review task on first attempt without support in usability checks.

## Assumptions

- Accounts are provisioned by administrators. No public self-registration exists.
- Clerk and admin roles already exist. This feature adds verification authority checks within the target church.
- Member baptism and communicant data capture already exists. This feature covers verification only.
- One church scope per reviewer session is the default. Multi-church reviewers select one active church at one time.
- Resubmission after rejection creates a new pending version. It does not overwrite history.
- Revocation of a verified status returns the member to pending and requires a new review. Only a church admin (who can also be a pastor) can revoke. Clerks cannot revoke.
- Every review queue view emits a full audit event with all required fields. Approval, rejection, conflict, and gating events always emit audit records.
- Text language for member and clerk interfaces is English in this release unless the plan states otherwise.
- Verification gates (test coverage, lint, scans, browser checks) are defined in the plan and tasks, not in this business specification.

## Verification Gates (project constraints, not business outcomes)

- Unit, integration, contract, and E2E suites each reach >=95% coverage on in-scope code and journeys.
- Web clerk flows pass on 4 browsers. Mobile status checks pass on iOS and Android targets.
- ESLint, TypeScript strict mode, Checkstyle, SpotBugs, Semgrep SAST, SCA scans, and secret scans pass with no unaccepted CRITICAL or HIGH findings.
- Interface meets WCAG 2.1 AA and 375 px responsive checks.
