# Profile Contract — Member Mobile Onboarding

Version: 1.0.0
Status: Draft
Scope: Draft save, resume, photo upload, server validation, and submit for member onboarding.

## 1. Rules

- The contract is versioned. Version 1.0.0 is the first release for feature 019.
- Changes are additive only. Existing fields, codes, and status codes stay unchanged.
- New fields are optional for old consumers. Old clients ignore unknown fields.
- The server is authoritative. Client checks help the member but never replace server checks.
- A draft may be partial. A submit must be complete and valid.
- A submit moves the profile to `pending_verification` in a deterministic way.
- A profile that is `pending_verification` is locked. The member cannot edit or resubmit it. Only an admin decision or a rejection unlocks further action.
- The system scopes all profile and media data by church. Church scope comes from verified principal claims.
- Terms: "draft" means saved partial onboarding data. "Submit" means the final complete filing. "Photo" means the passport photo asset.

## 2. Common shapes

### 2.1 Error envelope

All errors use one shape with four fields: `status`, `error`, `message`, `requestId`. Validation errors add a `fields` map. Conflict errors add a `conflictingField` value.

### 2.2 Common error codes

| Status | Code | Meaning |
|---|---|---|
| `401` | `UNAUTHENTICATED` | Session is missing, invalid, or expired. |
| `403` | `ROTATION_REQUIRED` | Rotation is incomplete. The member must complete rotation first. |
| `403` | `STATUS_LOCKED` | Profile is `pending_verification` and rejects edits. |
| `403` | `CROSS_CHURCH_DENIED` | Request targets a church outside the member scope. |
| `409` | `PHONE_CONFLICT` | Phone already exists. Includes `conflictingField: phone`. |
| `409` | `EMAIL_CONFLICT` | Email already exists. Includes `conflictingField: email`. |
| `413` | `FILE_TOO_LARGE` | File exceeds 5 MB. |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | File type is not accepted. |
| `422` | `VALIDATION_FAILED` | One or more fields are missing or invalid. Lists each field. |
| `429` | `RATE_LIMITED` | Too many requests. Includes `Retry-After`. |

Rate-limit layering (T130): the limiter itself writes no audit row; the calling endpoint records exactly one `rate_limited` audit event (see per-operation audit tables).

## 3. Operation P1 — Save draft

### 3.1 Purpose

The operation saves partial onboarding data. It lets the member pause and resume later.

### 3.2 Request fields

All fields are optional in a draft. Omitted fields stay unchanged unless the caller clears them explicitly.

| Field | Required | Format |
|---|---|---|
| `displayName` | No | Text, 1–255 characters. |
| `phone` | No | Text. Server canonicalizes format before checks. Values are globally unique. The same value in another church is rejected. |
| `email` | No | Valid email shape, max 320 characters. System trims spaces and ignores case for duplicate checks. Values are globally unique. The same value in another church is rejected. |
| `street` | No | Text. Part of residential address. |
| `city` | No | Text. Part of residential address. |
| `state` | No | Text. Part of residential address. |
| `country` | No | Text. Selects postal-code requirement. |
| `postalCode` | No | Text. Required at submit only when the country uses postal codes. |
| `baptismStatus` | No | One value: `baptized` or `not_baptized`. |
| `baptismDate` | No | Date. Required at submit when status is `baptized`. |
| `baptismPlace` | No | Text. Required at submit when status is `baptized`. |
| `communicantStatus` | No | One value: `communicant` or `not_communicant`. |
| `communicantDate` | No | Date. Required at submit when status is `communicant`. |
| `communicantPlace` | No | Text. Required at submit when status is `communicant`. |
| `photoId` | No | Identifier from a completed photo upload. |
| `idempotencyKey` | No | Client-generated value per save intent. Recommended for retries. |

### 3.3 Success response

- Status: `200`.
- The response returns the saved draft, a `completionState` flag (`complete` or `incomplete`), and a `missingFields` list.
- A draft save never changes verification status.

### 3.4 Error responses

- `401 UNAUTHENTICATED`, `403 ROTATION_REQUIRED`, `403 STATUS_LOCKED`, `403 CROSS_CHURCH_DENIED`.
- `409 PHONE_CONFLICT` / `409 EMAIL_CONFLICT` when the phone/email already exists. Includes `conflictingField: phone` / `conflictingField: email`. The system keeps the last good draft.
- `422 VALIDATION_FAILED` for malformed present fields. The system keeps the last good draft.
- `429 RATE_LIMITED` with `Retry-After`. Makes no state change.

### 3.5 Idempotency

- Retries with the same `idempotencyKey` apply once and return one result.
- Retries without a key overwrite the same draft. They create no second profile.

### 3.6 Audit emission

| Outcome | Audit event |
|---|---|
| Saved | `profile.draft.saved` with member reference and time. |
| Validation failure | `profile.draft.validation_failed` with field list and time. |
| Locked denial | `profile.draft.locked_denied` with member reference and time. |
| Cross-church denial | `profile.draft.cross_church_denied` with member and target church references and time. |
| Rate-limited | `profile.draft.rate_limited` with time and source. |

## 4. Operation P2 — Resume draft

### 4.1 Purpose

The operation reads the latest saved draft. It restores values and the photo preview.

### 4.2 Request fields

No request body. The system identifies the member and church from the session.

### 4.3 Success response

- Status: `200`.
- The response returns all saved values, the photo preview reference when present, `completionState`, and `missingFields`.
- A member with no draft receives an empty state with all fields missing. This is still `200`.

### 4.4 Error responses

- `401 UNAUTHENTICATED`, `403 ROTATION_REQUIRED`, `403 CROSS_CHURCH_DENIED`.
- `429 RATE_LIMITED` with `Retry-After`. Makes no state change.

### 4.5 Idempotency

- The operation is read-only. Retries are safe and create no state.

### 4.6 Audit emission

| Outcome | Audit event |
|---|---|
| Read | `profile.draft.read` with member reference and time. Read events carry no field values. |
| Cross-church denial | `profile.draft.cross_church_denied` with member and target church references and time. |
| Rate-limited | `profile.draft.rate_limited` with time and source. |

## 5. Operation P3 — Upload photo

### 5.1 Purpose

The operation uploads one passport photo. It returns a `photoId` for use in draft and submit.

### 5.2 Request fields

| Field | Required | Format |
|---|---|---|
| `file` | Yes | Binary. Accepted types: JPG, JPEG, PNG, WEBP. Size: 10 KB minimum, 5 MB maximum. |
| `consent` | Yes | Boolean. Must be `true`. Confirms the member permits church use of the photo. |
| `idempotencyKey` | No | Client-generated value per upload intent. Prevents duplicate media objects on retry. |

### 5.3 Success response

- Status: `200` or `201` per version minor choice, but one fixed code per implementation. The response returns `photoId`, size, media type, and a preview reference.
- The system stores the file in tenant-scoped storage isolated by church.
- The system checks ownership on every read and every write. A member reaches only files from the member church.

### 5.4 Error responses

| Status | Code | When |
|---|---|---|
| `401` | `UNAUTHENTICATED` | Session is missing, invalid, or expired. |
| `403` | `ROTATION_REQUIRED` | Rotation is incomplete. |
| `403` | `STATUS_LOCKED` | Profile is `pending_verification`. Upload is denied. |
| `403` | `CROSS_CHURCH_DENIED` | Storage scope does not match member church. |
| `409` | `UPLOAD_ALREADY_COMPLETED` | Same `idempotencyKey` already produced a photo. Returns the first `photoId`. |
| `413` | `FILE_TOO_LARGE` | File exceeds 5 MB. States the 5 MB limit. Keeps prior draft unchanged. |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | Type is not JPG, JPEG, PNG, or WEBP. States accepted types. Keeps prior draft unchanged. |
| `422` | `VALIDATION_FAILED` | File is under 10 KB, consent is not `true`, or file is corrupt. States the minimum size or the consent need. |
| `429` | `RATE_LIMITED` | Too many uploads. Includes `Retry-After`. |

### 5.5 Idempotency

- Retries with the same `idempotencyKey` return the first `photoId` and create no second media object.
- A network drop creates no partial media record visible to the member.
- Failed uploads keep the prior valid draft unchanged.

### 5.6 Audit emission

| Outcome | Audit event |
|---|---|
| Success | `profile.photo.uploaded` with member, photo, church scope, and time. |
| Replay | `profile.photo.replayed` with member, photo, and time. |
| Type denial | `profile.photo.type_denied` with detected type and time. |
| Size denial | `profile.photo.size_denied` with size and time. |
| Locked denial | `profile.photo.locked_denied` with member reference and time. |
| Cross-church denial | `profile.photo.cross_church_denied` with member and target scope and time. |
| Rate-limited | `profile.photo.rate_limited` with time and source. |

## 6. Operation P4 — Submit profile

### 6.1 Purpose

The operation validates the full profile on the server and moves it to `pending_verification`.

### 6.2 Request fields

All submit fields are required except where stated. The server validates every field again.

| Field | Required | Format |
|---|---|---|
| `displayName` | Yes | Text, 1–255 characters. |
| `phone` | Yes | Text. Globally unique across all churches after canonicalization. |
| `email` | Yes | Valid email, max 320 characters. Globally unique across all churches after trim and lower-case. |
| `street` | Yes | Text. |
| `city` | Yes | Text. |
| `state` | Yes | Text. |
| `country` | Yes | Text. |
| `postalCode` | Conditional | Required when the country uses postal codes. Omitted otherwise. |
| `baptismStatus` | Yes | `baptized` or `not_baptized`. |
| `baptismDate` | Conditional | Required when `baptismStatus` is `baptized`. Valid date not in the future. |
| `baptismPlace` | Conditional | Required when `baptismStatus` is `baptized`. |
| `communicantStatus` | Yes | `communicant` or `not_communicant`. |
| `communicantDate` | Conditional | Required when `communicantStatus` is `communicant`. Valid date not in the future. |
| `communicantPlace` | Conditional | Required when `communicantStatus` is `communicant`. |
| `photoId` | Yes | Identifier from P3. Must exist, belong to the member, and sit in the member church scope. |
| `idempotencyKey` | Yes | Client-generated value per submit intent. Makes retries deterministic. |

### 6.3 Success response

- Status: `200`.
- The response returns `verificationStatus: pending_verification`, `profileId`, and submit time.
- The transition is deterministic: a complete and valid profile always yields `pending_verification`.
- The profile locks at once against further edits.

### 6.4 Error responses

| Status | Code | When |
|---|---|---|
| `401` | `UNAUTHENTICATED` | Session is missing, invalid, or expired. |
| `403` | `ROTATION_REQUIRED` | Rotation is incomplete. |
| `403` | `STATUS_LOCKED` | Profile is already `pending_verification`. No duplicate filing occurs. |
| `403` | `CROSS_CHURCH_DENIED` | Any referenced object sits outside the member church. |
| `409` | `PHONE_CONFLICT` | Phone already exists. Names `phone` as the conflicting field. |
| `409` | `EMAIL_CONFLICT` | Email already exists. Names `email` as the conflicting field. |
| `422` | `VALIDATION_FAILED` | Any required field is missing or invalid. Lists each missing or invalid field. Verification state does not change. |
| `429` | `RATE_LIMITED` | Too many submits. Includes `Retry-After`. Makes no state change. |

### 6.5 Idempotency

- Retries with the same `idempotencyKey` return one final result.
- A retry creates no duplicate profile and no duplicate media object.
- A network drop keeps the last known good state and permits one safe retry.

### 6.6 Audit emission

| Outcome | Audit event |
|---|---|
| Submitted | `profile.submit.success` with member, profile, prior status, new status `pending_verification`, and time. |
| Validation failure | `profile.submit.validation_failed` with field list and time. |
| Phone conflict | `profile.submit.phone_conflict` with member reference and time. No other member data. |
| Email conflict | `profile.submit.email_conflict` with member reference and time. No other member data. |
| Locked denial | `profile.submit.locked_denied` with member reference and time. |
| Cross-church denial | `profile.submit.cross_church_denied` with member and target scope and time. |
| Rate-limited | `profile.submit.rate_limited` with time and source. |

## 7. Operation list

- P1 — Save draft (partial allowed).
- P2 — Resume draft.
- P3 — Upload photo.
- P4 — Submit profile to `pending_verification` (idempotent, locks while pending).
