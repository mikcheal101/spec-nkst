# Verification Contract — Member Mobile Onboarding

Version: 1.0.0
Status: Draft
Scope: Status read, restricted-feature gating, admin approve and reject, and member resubmit.

## 1. Rules

- The contract is versioned. Version 1.0.0 is the first release for feature 019.
- Changes are additive only. Existing fields, codes, and status codes stay unchanged.
- New fields are optional for old consumers. Old clients ignore unknown fields.
- Each member has exactly one verification status.
- Allowed status values are exactly four: `onboarding_incomplete`, `pending_verification`, `verified`, `rejected`.
- The word `unverified` is a general term for `onboarding_incomplete`. It is never a stored value.
- Restricted features are church-scoped contributions plus the restricted member directory and workflows. No other feature needs `verified` status.
- Only an admin moves a member from `pending_verification` to `verified` or `rejected`.
- A rejection requires at least one reason.
- The system validates each transition before it applies the change.
- Terms: "gate" means status-based denial. "Resubmit" means member filing after rejection.

## 2. Common shapes

### 2.1 Status object

The status object holds `status`, `effectiveTime`, `reasons`, `correctionSteps`, and `churchId`.

- `reasons` is a list with at least one item on `rejected`. It is empty otherwise.
- `correctionSteps` guides the member on `rejected`. It states wait guidance on `pending_verification`.

### 2.2 Error envelope

All errors use one shape with four fields: `status`, `error`, `message`, `requestId`. Transition errors add `currentStatus` and `requestedStatus`.

### 2.3 Common error codes

| Status | Code | Meaning |
|---|---|---|
| `401` | `UNAUTHENTICATED` | Session is missing, invalid, or expired. |
| `403` | `ROTATION_REQUIRED` | Rotation is incomplete. Rotation comes before any status action. |
| `403` | `STATUS_GATED` | Current status does not permit the restricted feature. |
| `403` | `ADMIN_ONLY` | Caller lacks admin permission for the transition. |
| `403` | `CROSS_CHURCH_DENIED` | Request targets a church outside the caller scope. |
| `422` | `VALIDATION_FAILED` | Required input is missing or invalid, including a rejection with no reason. |
| `422` | `INVALID_TRANSITION` | Requested status move is not allowed. Current status stays unchanged. |
| `429` | `RATE_LIMITED` | Too many requests. Includes `Retry-After`. |

Rate-limit layering (T130): the limiter itself writes no audit row; the calling endpoint records exactly one `rate_limited` audit event (see per-operation audit tables).

## 3. Operation V1 — Read status

### 3.1 Purpose

The operation returns the member verification status. It drives the correct status screen.

### 3.2 Request fields

No request body. The system identifies the member and church from the session.

### 3.3 Success response

- Status: `200`.
- The response returns the status object with `status`, `effectiveTime`, `reasons`, `correctionSteps`, and `churchId`.
- `pending_verification` includes wait guidance. `rejected` includes reasons and correction steps plus a resubmit action flag.
- A member with no status receives `onboarding_incomplete` guidance and a start action.

### 3.4 Error responses

- `401 UNAUTHENTICATED`, `403 ROTATION_REQUIRED`, `403 CROSS_CHURCH_DENIED`.
- `429 RATE_LIMITED` with `Retry-After`. Makes no state change.

### 3.5 Idempotency

- The operation is read-only. Retries are safe and create no state.

### 3.6 Audit emission

| Outcome | Audit event |
|---|---|
| Read | `verification.status.read` with member reference and time. No restricted data. |
| Cross-church denial | `verification.status.cross_church_denied` with member and target scope and time. |
| Rate-limited | `verification.status.rate_limited` with time and source. |

## 4. Operation V2 — Access restricted feature

### 4.1 Purpose

The operation guards contributions and the restricted member directory and workflows. It grants access only to `verified` members within their own church.

### 4.2 Request fields

| Field | Required | Format |
|---|---|---|
| `feature` | Yes | One value: `contributions`, `directory_restricted`, or `workflows_restricted`. |
| `churchId` | Yes | Target church. Must equal the member church. |

### 4.3 Success response

- Status: `200`.
- The system grants access only when status is `verified` and `churchId` matches the member church.
- The app enables restricted navigation only for `verified`. The server decision is authoritative for direct calls too.

### 4.4 Error responses

| Status | Code | When |
|---|---|---|
| `401` | `UNAUTHENTICATED` | Session is missing, invalid, or expired. App requires sign-in again and shows no restricted data. |
| `403` | `ROTATION_REQUIRED` | Rotation is incomplete. V1 requires completed rotation; only the login-flow rotation-status read is allow-listed pre-rotation. |
| `403` | `STATUS_GATED` | Status is `onboarding_incomplete`, `pending_verification`, `rejected`, missing, or unknown. App shows the status screen. |
| `403` | `CROSS_CHURCH_DENIED` | Target church differs from member church. Member of church A cannot reach church B data. |
| `429` | `RATE_LIMITED` | Too many requests. Includes `Retry-After`. |

### 4.5 Idempotency

- Denied attempts make no state change except audit.
- Retries after approval succeed without extra steps.

### 4.6 Audit emission

| Outcome | Audit event |
|---|---|
| Granted | `verification.access.granted` with member, feature, church, and time. |
| Status denial | `verification.access.status_denied` with member, feature, current status, and time. |
| Cross-church denial | `verification.access.cross_church_denied` with member, feature, target church, and time. |
| Rate-limited | `verification.access.rate_limited` with time and source. |

## 5. Operation V3 — Admin approve

### 5.1 Purpose

An admin moves a member from `pending_verification` to `verified`.

### 5.2 Request fields

| Field | Required | Format |
|---|---|---|
| `memberId` | Yes | Target member identifier. |
| `churchId` | Yes | Target church. Must sit in the admin scope. |
| `note` | No | Text. Optional approval note. |

### 5.3 Success response

- Status: `200`.
- The response returns prior status `pending_verification`, new status `verified`, actor, and effective time.
- The member gains restricted-feature access within the member church.

### 5.4 Error responses

- `401 UNAUTHENTICATED`.
- `403 ADMIN_ONLY` when the caller lacks admin permission.
- `403 CROSS_CHURCH_DENIED` when the member church sits outside the admin scope.
- `422 INVALID_TRANSITION` when current status is not `pending_verification`. Current status stays unchanged.
- `422 VALIDATION_FAILED` when identifiers are missing or malformed.
- `429 RATE_LIMITED` with `Retry-After`. Makes no state change.

### 5.5 Idempotency

- The operation accepts an optional `idempotencyKey`. Repeats with the same key return one result and record one audit event.
- Repeats without a key on an already `verified` member return `422 INVALID_TRANSITION`, not a second approval.

### 5.6 Audit emission

| Outcome | Audit event |
|---|---|
| Approved | `verification.approved` with member, actor, prior and new status, note, and time. |
| Invalid transition | `verification.transition_rejected` with member, actor, current and requested status, and time. |
| Permission denial | `verification.approve.permission_denied` with actor, member, and time. |
| Cross-church denial | `verification.approve.cross_church_denied` with actor, member, target church, and time. |
| Rate-limited | `verification.approve.rate_limited` with time and source. |

## 6. Operation V4 — Admin reject

### 6.1 Purpose

An admin moves a member from `pending_verification` to `rejected` with reasons.

### 6.2 Request fields

| Field | Required | Format |
|---|---|---|
| `memberId` | Yes | Target member identifier. |
| `churchId` | Yes | Target church. Must sit in the admin scope. |
| `reasons` | Yes | List of text. Requires at least one item. Each item states one defect. |
| `correctionSteps` | No | List of text. Guides the member fix. Recommended with every rejection. |
| `idempotencyKey` | No | Client-generated value per rejection intent. |

### 6.3 Success response

- Status: `200`.
- The response returns prior status `pending_verification`, new status `rejected`, reasons, correction steps, actor, and effective time.
- The member sees reasons, correction steps, and a resubmit action.

### 6.4 Error responses

- `401 UNAUTHENTICATED`.
- `403 ADMIN_ONLY` when the caller lacks admin permission.
- `403 CROSS_CHURCH_DENIED` when the member church sits outside the admin scope.
- `422 VALIDATION_FAILED` when `reasons` is missing or empty. Status stays `pending_verification`.
- `422 INVALID_TRANSITION` when current status is not `pending_verification`. Status stays unchanged.
- `429 RATE_LIMITED` with `Retry-After`. Makes no state change.

### 6.5 Idempotency

- Repeats with the same `idempotencyKey` return one result and record one status-change event.
- A double submission without a key still yields one `rejected` state. The second call receives `INVALID_TRANSITION`.

### 6.6 Audit emission

| Outcome | Audit event |
|---|---|
| Rejected | `verification.rejected` with member, actor, reasons, prior and new status, and time. |
| Missing reasons | `verification.reject.validation_failed` with member, actor, and time. |
| Invalid transition | `verification.transition_rejected` with member, actor, current and requested status, and time. |
| Permission denial | `verification.reject.permission_denied` with actor, member, and time. |
| Cross-church denial | `verification.reject.cross_church_denied` with actor, member, target church, and time. |
| Rate-limited | `verification.reject.rate_limited` with time and source. |

## 7. Operation V5 — Member resubmit after rejection

### 7.1 Purpose

A rejected member corrects the issues and files again. The system returns the member to `pending_verification`.

### 7.2 Request fields

| Field | Required | Format |
|---|---|---|
| `profileData` | Yes | Full corrected profile. Same field rules as profile submit. |
| `photoId` | Conditional | Required when the rejection cited the photo. Must meet photo rules and church scope. |
| `idempotencyKey` | Yes | Client-generated value per resubmit intent. A double-tap creates one pending request. |

### 7.3 Success response

- Status: `200`.
- The response returns prior status `rejected`, new status `pending_verification`, and submit time.
- The profile locks again while pending. The member sees wait guidance.

### 7.4 Error responses

| Status | Code | When |
|---|---|---|
| `401` | `UNAUTHENTICATED` | Session is missing, invalid, or expired. |
| `403` | `ROTATION_REQUIRED` | Rotation is incomplete. |
| `403` | `STATUS_GATED` | Current status is not `rejected` (for example already `pending_verification` or `verified`). Prior status stays unchanged. |
| `403` | `CROSS_CHURCH_DENIED` | Any referenced object sits outside the member church. |
| `409` | `PHONE_CONFLICT` | Corrected phone already exists. Names `phone`. |
| `409` | `EMAIL_CONFLICT` | Corrected email already exists. Names `email`. |
| `422` | `VALIDATION_FAILED` | Corrected profile is still incomplete or invalid. Lists each field. Status stays `rejected`. |
| `429` | `RATE_LIMITED` | Too many resubmits. Includes `Retry-After`. |

### 7.5 Idempotency

- Retries with the same `idempotencyKey` create one pending request and record one audit event.
- A network drop keeps the `rejected` state and shows a retry action. A safe retry then moves to `pending_verification` once.

### 7.6 Audit emission

| Outcome | Audit event |
|---|---|
| Resubmitted | `verification.resubmitted` with member, prior status `rejected`, new status `pending_verification`, and time. |
| Validation failure | `verification.resubmit.validation_failed` with field list and time. |
| Conflict | `verification.resubmit.conflict` with conflicting field (`phone` or `email`) and time. |
| Invalid transition | `verification.transition_rejected` with member, current and requested status, and time. |
| Cross-church denial | `verification.resubmit.cross_church_denied` with member and target scope and time. |
| Rate-limited | `verification.resubmit.rate_limited` with time and source. |

## 8. Operation list

- V1 — Read status.
- V2 — Access restricted feature (contributions, restricted directory, restricted workflows).
- V3 — Admin approve (`pending_verification` to `verified`).
- V4 — Admin reject (`pending_verification` to `rejected`, at least one reason required).
- V5 — Member resubmit (`rejected` to `pending_verification`, idempotent).
- Invalid transitions return `422 INVALID_TRANSITION` and keep the current status.
