# Auth Contract — Member Mobile Onboarding

Version: 1.0.0
Status: Draft
Scope: First login, forced rotation, and standard login for the member mobile app.

## 1. Rules

- The contract is versioned. Version 1.0.0 is the first release for feature 019.
- Changes are additive only. Existing fields, codes, and status codes stay unchanged.
- New fields are optional for old consumers. Old clients ignore unknown fields.
- The system derives church scope from verified principal claims on every request.
- The system never returns a temporary password except once at provisioning time.
- The system never stores or logs plaintext passwords, tokens, or secrets.
- The temporary password expires 7 days after provisioning. This differs from prior 30-day admin credential expiry and applies only to member mobile onboarding.
- Terms: "member" means the mobile user. "Temporary password" means the provisioned one-time password. "Rotation" means replacement of the temporary password with a member-chosen password. "Rotation gate" means the enforced block before rotation completes.

## 2. Common shapes

### 2.1 Error envelope

All errors use one shape with four fields: `status`, `error`, `message`, `requestId`.

- `status` repeats the numeric status code.
- `error` is a stable machine code.
- `message` is a human sentence. It discloses no account existence.
- `requestId` supports support tracing.

### 2.2 Rate limit

- The system rate-limits login attempts and rotation attempts per principal and per source.
- A rate-limited request returns `429` with a `Retry-After` header. The header states wait time in seconds.
- A rate-limited request makes no state change. The limiter itself writes no audit row (fail-closed Redis counters only); the calling endpoint (A1/A2 `FirstLoginController`, A3 `AuthServiceImpl`, refresh `RefreshTokenServiceImpl`) records exactly one `rate_limited` audit event (see §§3.6/4.6/5.6).
- A rate-limited response discloses no account existence. It uses the same shape for known and unknown usernames.

### 2.3 Rotation gate

- A member who has not completed rotation receives a limited session. The session reaches only the rotation operation (A2) and the rotation-status read of the login flow.
- Any other authenticated call returns `403 ROTATION_REQUIRED`. It makes no state change except audit.
- The gate applies on every backend operation. The client also blocks navigation, but the server decision is authoritative.
- Refresh re-evaluates rotation state against authoritative data. When rotation is incomplete, the new token keeps the gate. Refresh never clears the gate.

### 2.4 Non-disclosing errors

- Wrong username and wrong password return the same `401` response and message.
- Responses do not state whether the username exists.
- Audit events record outcomes without plaintext passwords or tokens.

## 3. Operation A1 — First login with temporary password

### 3.1 Purpose

The operation authenticates a provisioned member with username plus temporary password. It starts the forced-rotation flow.

### 3.2 Request fields

| Field | Required | Format |
|---|---|---|
| `username` | Yes | Text. The system trims surrounding spaces. Comparison is case-insensitive where the system defines usernames as case-insensitive. |
| `temporaryPassword` | Yes | Text. Exact match. The system does not trim internal characters. |

### 3.3 Success response

- Status: `200`.
- The response returns a limited session token pair plus `rotationRequired: true` and `credentialState: TEMPORARY`.
- The response contains no profile data and no access to onboarding routes except rotation.
- The app shows the rotation screen.

### 3.4 Error responses

| Status | Code | When |
|---|---|---|
| `401` | `INVALID_CREDENTIALS` | Username is wrong, temporary password is wrong, or temporary password was already replaced. Message is generic. |
| `401` | `TEMPORARY_PASSWORD_EXPIRED` | Credentials are otherwise correct but the 7-day window has passed. Message directs the member to request admin re-provisioning. |
| `422` | `VALIDATION_FAILED` | A required field is missing or blank. |
| `429` | `RATE_LIMITED` | Too many attempts. Includes `Retry-After`. Makes no state change. |

### 3.5 Idempotency

- The operation is safe to retry. Retries do not create accounts and do not extend expiry.
- Each attempt emits one audit event, including rate-limited attempts.

### 3.6 Audit emission

| Outcome | Audit event |
|---|---|
| Success | `auth.first_login.success` with member reference, time, source. No password. |
| Wrong credentials | `auth.first_login.denied` with time and source. No username-existence signal. |
| Expired temporary password | `auth.first_login.expired` with member reference and time. |
| Validation failure | `auth.first_login.validation_failed` with time and source. |
| Rate-limited | `auth.first_login.rate_limited` with time and source. |

## 4. Operation A2 — Forced rotation

### 4.1 Purpose

The operation replaces the temporary password with a member-chosen password. It closes the rotation gate.

### 4.2 Request fields

| Field | Required | Format |
|---|---|---|
| `currentPassword` | Yes | The active temporary password. |
| `newPassword` | Yes | Minimum 12 characters. Must include one upper-case letter, one lower-case letter, one digit, and one special character. Must not equal the temporary password. |
| `confirmPassword` | Yes | Must match `newPassword` exactly. |
| `idempotencyKey` | No | Client-generated unique value per rotation intent. The system recommends it for retries after network loss. |

### 4.3 Success response

- Status: `200`.
- The response returns `rotationRequired: false` and `credentialState: ACTIVE`.
- The temporary password is invalidated at once. Other sessions from the temporary password are revoked.
- Only one concurrent rotation succeeds. The other attempt fails closed.
- The app opens onboarding.

### 4.4 Error responses

| Status | Code | When |
|---|---|---|
| `401` | `UNAUTHENTICATED` | Session is missing, invalid, or expired. |
| `401` | `INVALID_CREDENTIALS` | Limited session is valid but `currentPassword` is wrong or expired. Message is generic. |
| `403` | `ROTATION_NOT_REQUIRED` | Account already completed rotation. The caller must use the standard password-change path. |
| `409` | `ROTATION_ALREADY_COMPLETED` | A concurrent rotation already succeeded. The caller must sign in with the new password. |
| `422` | `VALIDATION_FAILED` | New password breaks complexity, equals the temporary password, or confirmation does not match. Response lists each violation. Gate stays active. |
| `429` | `RATE_LIMITED` | Too many rotation attempts. Includes `Retry-After`. Makes no state change. |

### 4.5 Idempotency

- Retries with the same `idempotencyKey` return one result and apply one rotation.
- Retries without a key are safe but may report `ROTATION_ALREADY_COMPLETED` after success. The member then signs in with the new password.
- Failed validation makes no state change and permits retry with corrected input.

### 4.6 Audit emission

| Outcome | Audit event(s) |
|---|---|
| Success | **Exactly 2 rows:** `auth.rotation.success` with member reference and time (the single rotation-outcome row, FR-016/FR-017) **plus** `AUTH_SESSION_CUTOFF` with member reference, `CREDENTIAL_ROTATED` reason, and time (the session-revocation row). |
| Wrong current password | Exactly 1 row: `auth.rotation.denied` with member reference and time. |
| Not-required call | Exactly 1 row: `auth.rotation.not_required` with member reference and time. |
| Concurrent loser | Exactly 1 row: `auth.rotation.conflict` with member reference and time. |
| Validation failure | Exactly 1 row: `auth.rotation.validation_failed` with violation codes and time. No passwords. |
| Rate-limited | Exactly 1 row: `auth.rotation.rate_limited` with time and source. |

Rationale (T100): a successful rotation must revoke every other session issued from the
temporary password (permission-epoch bump plus refresh-token revocation). That revocation
is recorded as `AUTH_SESSION_CUTOFF`, a session-revocation event owned by the
session-cutoff service — not a second rotation-outcome vote. FR-016/FR-017 still hold:
exactly one `auth.rotation.*` outcome row is written per attempt (by `FirstLoginController`;
`CredentialLifecycleService` writes no `auth.rotation.*` rows), and success adds the one
expected `AUTH_SESSION_CUTOFF` revocation row (2 rows total). The cutoff row must never be
suppressed silently: it is the security evidence that pre-rotation sessions cannot survive
rotation.

## 5. Operation A3 — Standard login with rotated credentials

### 5.1 Purpose

The operation authenticates a member who already completed rotation.

### 5.2 Request fields

| Field | Required | Format |
|---|---|---|
| `username` | Yes | Text. Same canonical rules as A1. |
| `password` | Yes | The rotated member-chosen password. |

### 5.3 Success response

- Status: `200`.
- The response returns a full session token pair plus `rotationRequired: false` and the current verification status reference.
- Access to other operations still depends on verification status and church scope.
- Note (T161): the gated-true (`rotationRequired: true`) limited-session shape is documented in the §5.4 decision paragraph below.

### 5.4 Error responses

| Status | Code | When |
|---|---|---|
| `401` | `INVALID_CREDENTIALS` | Username is wrong, password is wrong, or the credential lifecycle denies (expired temporary credential, ineligible account). One generic message and shape for all cases; nothing discloses which check failed (T108, FR-015). |
| `422` | `VALIDATION_FAILED` | A required field is missing or blank. |
| `429` | `RATE_LIMITED` | Too many attempts. Includes `Retry-After`. Makes no state change. |

Decision (T107): A3 never emits `403 ROTATION_REQUIRED`. A rotation-pending
account that presents valid credentials receives the `200` success shape with
`rotationRequired: true` (a limited, gated session — §5.3 describes the rotated
case with `rotationRequired: false`). The authoritative `403
ROTATION_REQUIRED` gate stays enforced by the filters on every protected route
(contract §2.3), and refresh re-evaluates rotation state without ever clearing
the gate. Rationale: denying at sign-in would strand rotation-pending members
with no limited session to reach A2, and would break the A2 limited-session
flow that signs in to obtain its token. Owner sign-off GRANTED 2026-12-07:
Hirekaan Micheal Hemen; review 2027-03-07. Pinned by `MemberAuthContractTest`
(`a3_rotationPending_returnsGatedSuccessAndFilterStillEnforces403`) and
`AuthServiceImplTest`
(`authenticateUser_whenRotationPending_returnsGatedSuccessNever403`).

### 5.5 Idempotency

- The operation is safe to retry. It creates no persistent state except audit.
- Rate-limited retries wait for the `Retry-After` interval.

### 5.6 Audit emission

| Outcome | Audit event |
|---|---|
| A3 success | `AUTH_SIGN_IN` `SUCCESS` with member reference and time. |
| A3 wrong credentials or lifecycle denial | `AUTH_SIGN_IN` `DENIED` with time and source. The wire code is always `INVALID_CREDENTIALS`; the audit reason keeps the internal code (`INVALID_CREDENTIALS`, `CREDENTIAL_EXPIRED_DENIED`, or `ACCOUNT_NOT_ELIGIBLE`). No member reference, no username — no existence signal (T125). |
| A3 validation failure | `AUTH_SIGN_IN` `DENIED` `VALIDATION_FAILED` with time and source. No username (T125). |
| A3 rate-limited | `AUTH_SIGN_IN` `DENIED` `RATE_LIMITED` with time and source. Endpoint-recorded; the limiter itself writes no audit row (T095). |
| Refresh success | `AUTH_REFRESH` `SUCCESS` with member reference and time. |
| Refresh denial (unknown, reused, or expired token; unknown or ineligible owner; lifecycle denial) | `AUTH_REFRESH` `DENIED` with time and source. The wire code is always `INVALID_CREDENTIALS`; the audit reason keeps the internal code (`INVALID_CREDENTIALS`, `CREDENTIAL_EXPIRED_DENIED`, or `ACCOUNT_NOT_ELIGIBLE`). No token/user-existence signal. |
| Refresh rate-limited | `AUTH_REFRESH` `DENIED` `RATE_LIMITED` with time and source. Endpoint-recorded; the limiter itself writes no audit row (T095). |

Rationale (T126/T150): the A1/A2 tables use the dotted `auth.first_login.*` /
`auth.rotation.*` actions because those endpoints were built for 019, while A3
and refresh reuse the pre-019 service actions `AUTH_SIGN_IN` / `AUTH_REFRESH`.
This table records the actual emitters (contract wins on wire codes; audit
action names stay as-implemented under the additive-only rule) instead of the
aspirational `auth.login.*` names, which no emitter ever wrote. Exactly one
audit row is recorded per A3/refresh attempt at the endpoint layer (T095
catch-record; the limiter itself writes no row), and rotation-outcome
cardinality (§4.6, T100) is untouched. Sign-off on this `AUTH_*` vs dotted
amendment is GRANTED 2026-12-07: owner Hirekaan Micheal Hemen; review 2027-03-07
(T150 — emitters are NOT renamed; additive rule holds). A future
alias table (`AUTH_SIGN_IN` ↔ `auth.login.sign_in`, `AUTH_REFRESH` ↔
`auth.login.refresh`) may be added as additive documentation only, with no
emitter or wire-code change.

Denial-privacy rule (T125/T137, FR-015): A3/refresh denial and validation rows carry
a null member reference and a null username — presented usernames are never
stored on denial — while IP and source are kept for abuse correlation. Success
rows keep the member reference. Rotation-pending A3 attempts are successes
(gated, §5.4), so no `rotation_required` denial row exists; rotation-gate
denials on protected routes are recorded by the filters as
`SECURITY_STATE_DENIED` / `GATED_ROUTE`. Scoping decision (T137): T125 nulling
is explicitly scoped to A3/refresh only and does NOT extend to A1/A2 denial
rows. A1 denials for known accounts keep the member reference (the temporary
lifecycle needs it for expiry-vs-denied forensics and admin reprovisioning),
and A2 denials keep the authenticated actor (the caller presents a limited
session, so accountability requires the actor; SC-007 transition rows keep
actor+time+reason intact). Pinned by `AuthDenialIdentityScopeIT`
(`a1_wrongPasswordDenial_keepsMemberReference_whileA3Denial_nullsIt`).

Scope note (T099/T124, FR-015): the residual `AUTH_*` codes below are
explicitly scoped as pre-019 surfaces and retained unchanged under the
additive-only rule — pre-019 consumers pin them, and the 019 mobile client
treats any filter-level 401 on a protected route as session-expiry and only
matches `status 403 + code ROTATION_REQUIRED` for the gate. 019 A1/A2/A3
operations emit only the bare contract codes in §§3.4/4.4/5.4:
`AuthTokenFilter` `AUTH_TOKEN_REVOKED` / `AUTH_TOKEN_STALE` (token-integrity
signals), `SecurityStateFilter` `AUTH_SECURITY_STATE_REQUIRED` /
`AUTH_ACCOUNT_NOT_ELIGIBLE` (profile-only/undeterminable state and
ineligible-account denials), `GlobalExceptionHandler` framework fallbacks
(`AUTH_INVALID_CREDENTIALS`, `AUTH_ACCOUNT_NOT_ELIGIBLE`, `AUTH_UNAUTHORIZED`,
`AUTHZ_FORBIDDEN`), and the step-up/governance `AUTH_STEP_UP_INVALID` /
`STEP_UP_*` family. Step-up wrong-password and unknown-account share one
`401 AUTH_STEP_UP_INVALID` / `Invalid credentials` response (T124 collapse), so
the two cases stay indistinguishable on the wire. Trusted-surface acceptance
(T138, FR-015): step-up is reachable only with a valid authenticated session,
so unknown-account (token/user desync) throws before rate-limit/audit with no
row while wrong-password records one `AUTH_STEP_UP` `DENIED` row with the
authenticated actor — the presenting identity is the token subject, not
attacker-chosen input, so no enumeration oracle exists; wire parity is the
pinned guarantee (`StepUpUnknownVsWrongPasswordTest`), and the audit asymmetry
is admin-only accountability under SC-007.

Authorization boundary (T127, FR-021): auth enforces self-only plus the
rotation/profile gates — A3 authenticates the presenting principal's own
credential, the filters gate on that principal's authoritative database state,
and no church claim is derived in auth. Church-scope enforcement lives in
api-service, which derives scope from the verified principal claims on every
request.

## 6. Operation list

- A1 — First login with temporary password.
- A2 — Forced rotation.
- A3 — Standard login with rotated credentials.
