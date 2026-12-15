# Data Model: Member Verification Review

Use ASD-STE100 only. Make short sentences. Use simple words.

## 1. Verification Submission (FR-001, FR-002, FR-011)

One row holds one member submission version. A new edit makes a new row version.

| Name | Type | Rules |
|---|---|---|
| submission_id | UUID | Primary key. Never change it. |
| member_id | UUID | Required. Links to the member. |
| church_id | UUID | Required. Sets the scope. Never change it. |
| submission_type | Enum | Values: `baptism`, `communicant`. Required. |
| payload | JSON | Baptism and communicant details. No secrets. |
| state | Enum | Values: `pending_verification`, `verified`, `rejected`. Default is `pending_verification`. |
| version | Integer | Starts at 1. Add 1 for each new version. Required for writes. |
| submitted_at | Timestamp UTC | Set at creation. Never change it. |
| decided_at | Timestamp UTC, null | Set at decision time. Null when pending. |
| supersedes_id | UUID, null | Links to the old version. Null for the first version. |

Rules:

- Keep all old versions. Never delete history (FR-011).
- Show only the newest version in the queue (FR-002).
- An open review dies when a newer version exists.

## 2. Member Verification State (FR-015, FR-016, FR-017)

The state controls access to restricted capabilities.

| Name | Type | Rules |
|---|---|---|
| member_id | UUID | Primary key. One state per member. |
| church_id | UUID | Required. Scope for checks. |
| state | Enum | Values: `pending_verification`, `verified`, `rejected`. |
| updated_at | Timestamp UTC | Set at each change. |

Rules:

- Update the state in the same action as the decision (FR-015).
- Check the state on the server for each restricted request (FR-016).
- Show pending status to pending members (FR-017).
- Show rejected status plus reason to rejected members (FR-017).

## 3. State Transition Table (FR-015, FR-015A)

All other moves are rejected. The system makes no other change.

| From | To | Actor | Action |
|---|---|---|---|
| `pending_verification` | `verified` | Clerk or admin | Approve (FR-006, FR-008). |
| `pending_verification` | `rejected` | Clerk or admin | Reject with reason (FR-007, FR-008). |
| `rejected` | `pending_verification` | Member | Resubmit as a new version (FR-011). |
| `pending_verification` vN | superseded | Member | Edit makes new `pending_verification` vN+1. Old review closes. |
| `verified` | `pending_verification` | Admin only | Revoke for re-review (FR-015A). Clerks must not revoke. |

Notes:

- A resubmit keeps history and adds a new pending version.
- A revoke blocks restricted capabilities at once.
- A conflict write keeps the first result and rejects the second (FR-010).

## 4. Review Decision (FR-006, FR-008, FR-009, FR-010)

One row holds one decision attempt on one submission version.

| Name | Type | Rules |
|---|---|---|
| decision_id | UUID | Primary key. |
| submission_id | UUID | Required. Links to the submission. |
| submission_version | Integer | Must match the current version. Else reject. |
| reviewer_id | UUID | Required. This is the reviewer identity. |
| outcome | Enum | Values: `approve`, `reject`. Required. |
| reason | Text, null | Required for `reject`. Must be null for `approve`. |
| idempotency_key | String | Client gives one key per action. Unique. Required. |
| decided_at | Timestamp UTC | Set at decision time. |

## 5. Reviewer (FR-012, FR-013, FR-014)

| Name | Type | Rules |
|---|---|---|
| user_id | UUID | Primary key. |
| role | Enum | Values: `clerk`, `admin`. Pastor acts as `admin`. |
| church_scope | UUID | The one active church for this session. Required. |
| authority | Boolean | True only with verification authority in the church. |

Rules:

- Allow queue views and decisions only with authority (FR-012).
- Block self-approval when `reviewer_id` equals the submitter (FR-013).
- Block cross-church and unauthenticated requests with no change and no leak (FR-014).

## 6. Validation Rules

- Reason holds 10 to 500 characters after trim (FR-007).
- Reject empty reasons. Reject whitespace-only reasons.
- Idempotency key is unique per action (FR-009). A repeat key gives the same outcome once.
- Version must match the current version (FR-010). A stale write gets a conflict.
- Block self-approval (FR-013).
- Block cross-church acts (FR-014).
- Allow revoke by admin only (FR-015A).
- Use one action per submission (FR-006). No silent bulk approval.

## 7. Index Notes

- Index on `(church_id, state, submitted_at)` for queue paging (FR-004, FR-005).
- Apply the scope check in the query before paging (FR-005).
- Make `idempotency_key` unique across decisions (FR-009).
- Index on `(member_id, version)` for history reads.
- Index on `(church_id, member_id)` for gating checks.

## 8. Audit Event Payload (FR-018, FR-019, FR-020)

Write one event for each queue view, approval, rejection, conflict, and gating change. The ledger takes appends only. Never update or delete.

| Name | Type | Rules |
|---|---|---|
| event_id | UUID | Primary key. |
| event_type | Enum | Values: `queue_view`, `approval`, `rejection`, `conflict`, `gating_transition`, `revocation`. |
| actor_id | UUID | Required. |
| role | String | Required. Scope is included. |
| church_id | UUID | Required. |
| member_id | UUID | Required. |
| submission_id | UUID | Required. Null only if no submission exists. |
| before_state | Enum | Required. |
| after_state | Enum | Required. |
| reason | Text, null | Present for `rejection`. |
| correlation_id | UUID | Required. Links related events. |
| event_at | Timestamp UTC | Set at write time. |

Rules:

- Include all fields in each queue view event.
- Decision, conflict, and gating events carry member and submission identifiers, and queue-view events carry query filter context instead.
- Hold no secrets in any event.
- Fail the decision if the audit write fails. Leave no partial state.
