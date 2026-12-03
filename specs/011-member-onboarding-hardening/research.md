# Phase 0 Research: Member Onboarding & First-Login Credential Hardening

**Feature**: `011-member-onboarding-hardening` | **Date**: 2026-12-02

**Input**: [spec.md](./spec.md), [plan.md](./plan.md), and the existing `auth`, `api-service`, and `web` code.

This document records the decisions that resolve every open technical question before design. Each
decision states the choice, why it was made, and which alternatives were rejected. Decisions are
numbered and referenced from `plan.md` and `data-model.md`.

---

## Decision 1 — Credential provisioning transport: synchronous, authenticated internal `auth` call made after the member commit

**Decision**. `api-service` creates the member, commits the member row, and then calls an internal
`auth` endpoint (`POST /internal/v1/credentials/provision`) over the private compose network. The
call is authenticated with a shared service secret header (`X-Internal-Service-Token`) compared in
constant time. The request carries the member id (audit correlation only), the canonical username,
and the intended roles. `auth.users` is the source of truth and the canonical username is the
repeat discriminator: a repeat returns the existing account with no new credential and no plaintext.
`auth` generates the temporary password, persists only its hash plus lifecycle metadata, and returns
the plaintext once in the response. `api-service` places that plaintext in the member-create
response only.

**Rationale**.

- The credential must be displayed exactly once in the creation confirmation (FR-028, FR-029), so
  the value has to travel back to the creating request. A Kafka-only flow cannot return a value.
- Publishing the plaintext credential on Kafka would put a secret on a durable, replayable bus and
  in broker logs, violating FR-029/FR-055 and Constitution III.
- Calling after the member commit satisfies Constitution IX: a provisioning failure leaves a saved
  member without a credential (a truthful, recoverable state) instead of a rolled-back member with
  an orphaned identity.
- A synchronous call keeps the create request's outcome deterministic enough to report within the
  SC-004 2-second budget when healthy.

**Alternatives rejected**.

- *Kafka `member-created` carries the password*: durable secret exposure; no request-scoped return
  channel.
- *Frontend calls `auth` directly after member creation*: makes the browser orchestrate a
  multi-service transaction, allows partial states, and needs a second authorization decision.
- *`api-service` generates and hashes the password*: splits credential ownership across services;
  `auth` must own the policy, expiry, and audit.
- *Provision before commit*: can issue a credential for a member that never commits.

**Failure behaviour**. If provisioning times out or fails, the member remains saved and the create
response reports `credentialStatus: PENDING` (or `FAILED` with a reason code). The web app offers a
retry; the retry endpoint re-invokes provisioning for the same canonical username and never creates
a second identity or re-displays plaintext. The create response never claims sign-in readiness in that state (FR-026).

---

## Decision 2 — One-time display and lost-response recovery

**Decision**. The plaintext temporary password exists in exactly two places: the in-memory value
inside the provisioning response and the member-create response body. It is never persisted,
cached, logged, echoed in errors, or re-issued by a read endpoint. If the operator loses the
response, the documented recovery is an authorized credential reset that replaces the temporary
credential and returns a new one-time value.

**Rationale**. Any "show it again" endpoint would require storing the secret or a reversible
representation, contradicting FR-029 and SC-007. Reset is already an auditable, authorized action
with a clear actor, so it is the safe recovery path.

**Implementation notes**.

- Response DTO fields are write-once and excluded from `toString()`.
- Audit records contain the user id, actor, outcome, and timestamp — never the password.
- The web dialog keeps the value in component state only; it is cleared on close, and the UI warns
  that it will not be shown again.
- HTTP access logs and error handlers are verified by tests that scan responses and logs for the
  generated value.

**Alternatives rejected**: encrypted-at-rest retrieval (still a retrievable secret), a short-lived
Redis copy (creates a second disclosure window and a cache-invalidation problem), email/SMS
delivery (explicitly out of scope).

---

## Decision 3 — Temporary credentials expire 30 days after issuance

**Decision**. `users.temporary_password_expires_at` is set to `password_issued_at + 30 days` at
issuance and never extended. The clock starts at `password_issued_at`, recorded when the credential
is generated (including backfill), not at first sign-in. Sign-in with an expired temporary credential
is denied with a non-disclosing `AUTH_TEMPORARY_CREDENTIAL_EXPIRED` response that directs the holder
to request an authorized reset. A reset clears the expiry, issues a fresh temporary credential, and
re-enters rotation-required with a new 30-day window.

**Rationale**. A temporary credential that never expires is a permanent backdoor for accounts that
are never activated. Thirty days matches the clarified requirement and gives operators a realistic
hand-over window without creating an indefinite exposure.

**Implementation notes**.

- Expiry is evaluated in `auth` against the authoritative row before a session is issued; the
  filter also rejects an existing session whose credential state has since expired (fail closed).
- Expiry is not extended by failed attempts, refreshes, or re-issued access tokens.
- Expired accounts are counted in a metric so operators can see stale provisioning.

**Alternatives rejected**: no expiry (contradicts the clarification), 7 days (too tight for
out-of-band hand-over in low-connectivity contexts), sliding expiry on each sign-in attempt (keeps
a leaked credential alive).

---

## Decision 4 — Security state is exposed as additive JWT claims and enforced by filters in both services

**Decision**. Access and refresh responses gain a `securityState` object, and the access token gains
additive claims:

| Claim | Type | Meaning |
|-------|------|---------|
| `must_change_password` | boolean | Account is in rotation-required |
| `onboarding_required` | boolean | Account must complete required profile fields |
| `onboarding_missing` | array<string> | `PASSWORD`, `PROFILE`, or both |
| `cred_state` | string | `TEMPORARY`, `ACTIVE`, `EXPIRED` |
| `cred_epoch` | number | Monotonic credential-state version |
| `sec_state_v` | number | Security-state claim-schema version; used to distinguish current tokens from legacy tokens |

Both `auth` (`AuthTokenFilter`) and `api-service` (`JwtAuthFilter`) reject protected requests when
the claims indicate a gate, with one exception: the allow-listed rotation/onboarding endpoints. The
filters fail closed if the claims are absent or malformed on a current token (detected via
`sec_state_v`), and they re-derive state from the database on refresh so a stale access token cannot
outlive a resolved gate. The exact status/error matrix is in `data-model.md` §5: malformed/absent
claims and stale epochs return `401 AUTH_TOKEN_STALE`, a known gate or undeterminable state returns
`403 AUTH_SECURITY_STATE_REQUIRED`, and missing authentication returns `401 AUTH_UNAUTHORIZED`.
Unknown state is never permissive.

**Rationale**.

- The gate must apply to every entry point, including direct API calls and a second service
  (FR-031, FR-048, FR-054). UI-only hiding is explicitly insufficient.
- Additive claims keep old consumers working and avoid a synchronous `auth` call on every request.
- Refresh-time re-evaluation bounds the staleness window to one access-token TTL (15 minutes) and
  keeps fail-closed behaviour on unknown state.

**Implementation notes**.

- `auth` remains the source of truth; `api-service` trusts signed claims but denies on gate flags.
- The rotation/onboarding endpoints are matched by exact path and method, not a prefix, so no
  adjacent administrative route is accidentally allow-listed.
- Denials follow the B1 matrix: `401 AUTH_TOKEN_STALE` for stale/unknown claims, `403
  AUTH_SECURITY_STATE_REQUIRED` for a known gate, and `401 AUTH_TEMPORARY_CREDENTIAL_EXPIRED` for
  expiry, with no resource identifiers and no side effects.
- A credential change bumps `cred_epoch` and `permission_epoch`, revokes other sessions, and the
  next refresh mints a clean token.

**Alternatives rejected**: per-request `auth` introspection (adds latency and a hard runtime
coupling to every request), UI-only routing (fails FR-048/FR-054), a shared Redis gate flag
(non-authoritative and can drift from MySQL).

---

## Decision 5 — First-login rotation uses a dedicated endpoint that does not require step-up

**Decision**. `POST /api/v1/auth/first-login/change-password` requires the current temporary
password, the new password, and its confirmation. It does not require a step-up token. The normal
`POST /api/v1/profile/change-password` keeps its existing step-up requirement, but must delegate to
`PasswordPolicyService`; the current direct-encode path is a policy bypass and is closed by C1.

**Rationale**. The current change-password flow requires a step-up token, and step-up itself
requires a password confirmation that is usable, so an account in forced rotation would deadlock:
it cannot reach the only endpoint that would clear the gate. FR-032 explicitly forbids requiring a
factor the holder cannot yet satisfy. Possession of the temporary credential plus its current
password is the correct proof for this one transition.

**Security controls**. Per-principal and per-IP rate limiting, the full password policy, rejection
of the temporary password/identity values, audit for success and failure, session cut-off on
success, and a gate that still blocks every other route. The endpoint is allow-listed by exact
path in both filters.

**Alternatives rejected**: relaxing step-up on the normal endpoint (weakens every password change,
including privileged ones), issuing a step-up token automatically for gated users (turns the gate
into a formality), a separate unauthenticated reset link (needs delivery, which is out of scope).

---

## Decision 6 — One server-side password policy applied to every password-setting flow

**Decision**. `PasswordPolicyService` validates: minimum 12 characters; at least one upper-case,
one lower-case, one number, and one symbol; not in an embedded common-password denylist; and not
equal to or containing the username, phone number, email local part, full name tokens, or the
current/temporary password. It is invoked by member provisioning, admin/staff provisioning,
self-service change, first-login rotation, and reset. Generated temporary passwords are produced by
a `SecureRandom` generator that satisfies the same policy by construction.

**Rationale**. FR-033 requires one policy everywhere; divergent checks are how weak paths appear.
A pure service with deterministic inputs is easy to unit test to the 95% gate and easy to reuse.

**Implementation notes**.

- The denylist is a small classpath resource (`security/common-passwords.txt`), lower-cased at load;
  no network dependency and no new runtime library.
- Symbol set is explicit and documented in the error message so guidance is actionable.
- Validation returns structured violations (`TOO_SHORT`, `MISSING_UPPER`, `MISSING_LOWER`,
  `MISSING_NUMBER`, `MISSING_SYMBOL`, `COMMON_PASSWORD`, `CONTAINS_IDENTITY`, `MISMATCH`,
  `SAME_AS_CURRENT`) so the UI can render field-level guidance.
- Identity comparison is case-insensitive and ignores separators for phone/name variants.

**Alternatives rejected**: a passphrase-only policy (contradicts the clarification), per-flow
policies (drift), a zxcvbn-style library (new dependency, heavier than needed).

---

## Decision 7 — Phone canonicalization is a deterministic formatter duplicated in `auth` and `api-service`

**Decision**. Add `PhoneNumberNormalizer` to both services with the same algorithm and the same
table-driven test vectors: trim; strip ASCII spaces, `-`, `.`, `(`, `)`, `[`, `]`; strip one leading
`+`; preserve all other dialled digits including a leading `0`; reject empty or non-digit results
where a phone is required. Apply it before storage, uniqueness checks, username derivation, and
sign-in lookup, and reuse it in backfill comparisons.

**Rationale**. The normalizer is a small pure function. Extracting a shared module would change the
Maven module graph and every service Docker build for a few lines, with more operational risk than
duplication. Identical test vectors keep the copies honest; a contract test asserts both produce the
same output for the same inputs.

**Implementation notes**.

- `auth` normalizes the submitted username at sign-in for lookup; the stored username is already
  canonical from creation.
- `api-service` normalizes `tel` on member create/update and derives the account username from it.
- Canonicalization is formatting-only: `+233 20 000 0001` and `0200000001` remain distinct values,
  as stated in the spec assumptions.
- Conflict detection compares canonical values and returns `409 USERNAME_ALREADY_EXISTS` without
  disclosing the other account.

**Alternatives rejected**: a new shared `identity-common` artifact (module/build churn), normalizing
only in the frontend (bypassable), aggressive E.164 conversion (changes identity semantics and would
merge distinct values).

---

## Decision 8 — Credential and onboarding state live as additive columns on `users`

**Decision**. Extend `users` with the columns listed in [data-model.md](./data-model.md). No
separate credential table is introduced. The state machine is derived from these columns:
rotation-required when `must_change_password = true`, profile-required when `profile_required = true`
**and** any required profile field is null/blank (the flag defaults to `false`, so members and
non-super-admins are never profile-gated), and expired when `temporary_password_expires_at < now`.

**Rationale**. Each account has exactly one active credential lifecycle, so a 1:1 table adds joins
and migration risk for no modelling benefit. Additive nullable columns are backward compatible and
allow a rolling deploy where the old code ignores them.

**Implementation notes**.

- `password_issued_at`, `password_issued_by`, and `temporary_credential_consumed_at` give the audit
  and expiry trail without storing the secret.
- `profile_completed_at` records the transition, while completeness is re-derived for accounts with
  `profile_required = true` so an explicit clear of a required field re-triggers the gate (FR-053).
  Only the seeded root super-admin is created with the flag enabled; the migration default is `false`.
- A `credential_state_version` integer backs the `cred_epoch` claim and permits conditional updates.

**Alternatives rejected**: a `user_credentials` table (extra join, split transaction), a generic
JSON state blob (unqueryable for backfill and metrics), reusing `last_security_change_at` alone
(cannot distinguish rotation-required from an ordinary password change).

---

## Decision 9 — Contract compatibility matrix and consumer tests

**Decision**. Every contract change is additive. The matrix below is enforced by schema tests and by
running the old and new consumer fixtures against the new producers.

| Surface | Change | Old consumer impact | Verification |
|---------|--------|---------------------|--------------|
| `users` table | new nullable/defaulted columns | none; old code selects known columns | Liquibase precondition + JPA mapping test |
| `POST /api/v1/auth/sign-in` response | adds `securityState`, `mustChangePassword` | none; unknown fields ignored | old fixture parses response; new fixture asserts fields |
| `POST /api/v1/auth/refresh` response | adds the same fields | none | same |
| Access JWT | adds claims | none; old filters ignore unknown claims | token round-trip test |
| `POST /api/v1/members` response | adds `credentialStatus`, `credential` (one-time), `userId` | none; existing fields unchanged | old `MemberResponse` fixture still parses |
| `POST /api/v1/users` response | adds `oneTimePassword`, `credentialStatus` | none | governance fixture |
| `GET /api/v1/churches` | unchanged shape and scoping | none | existing search tests stay green |
| `/api/v1/auth/onboarding/**` | new paths | none | additive contract test |
| `/internal/v1/credentials/**` | new, not routed by nginx | none | network-scope test |
| Error bodies | new codes added; existing codes unchanged | none | error catalogue test |

**Rationale**. FR-058 and Constitution II require unaffected behaviour to stay identical. An
explicit matrix prevents an accidental rename or type change from slipping through as "additive".

**Implementation notes**. Response DTOs use nullable additive fields and keep existing getters
(including the legacy `getToken()` on `SignInResponse`). Jackson is configured to ignore unknown
properties, which is already the case for the web client.

**Alternatives rejected**: versioned `/v2` endpoints (unnecessary for additive fields and doubles
the surface), a breaking rename to a cleaner shape (violates the constitution).

---

## Decision 10 — Rollout backfill flags predictable credentials with an idempotent runtime job

**Decision**. An `ApplicationRunner` (`ExistingCredentialBackfill`) runs once per deployment behind
an operational switch (`auth.backfill.credentials.enabled`, default on in non-test profiles). It pages
through active accounts and, for each, compares the stored BCrypt hash against the predictable
initial value for that account (canonical phone in `username` for member accounts; the seeded
default for the root super-admin). A match sets `must_change_password = true`, records
`password_issued_at`, and sets `temporary_password_expires_at = password_issued_at + 30 days`; a
non-match is left untouched. Progress is tracked in a small `credential_backfill_state` table so
restarts resume instead of rescanning.

**Rationale**. FR-039 requires existing affected accounts to rotate without forcing a mass reset,
which would lock people out. Comparing hashes verifies the credential is still the predictable value
without ever knowing or storing the plaintext. A resumable cursor keeps the job bounded on large
datasets and safe to re-run.

**Implementation notes**.

- Page size is configurable (default 500) and each page is its own transaction.
- The job never changes a password and never issues a credential.
- Accounts already rotated do not match and are skipped.
- A summary audit event and metric report scanned/matched/skipped counts.
- Disabled accounts are still flagged, so re-enabling them cannot restore a predictable credential.

**Alternatives rejected**: a SQL-only migration (BCrypt comparison is not expressible in portable
Liquibase SQL), a mass reset (locks out users and loses data), an offline script (not deployable with
the service).

---

## Decision 11 — Super-admin profile is owned by `auth` under `/api/v1/auth/onboarding`

**Decision**. `GET /api/v1/auth/onboarding/status`, `PUT /api/v1/auth/onboarding/profile`, and the
first-login password route live in `auth`. The web app calls them through the existing
`/api/v1/auth/**` nginx route.

**Rationale**. The seeded super-admin has no member record and no church, and the existing profile
endpoint in `api-service` is member-oriented (FR-050 forbids requiring a member record). Identity
profile data belongs with the identity service. Using the existing nginx prefix avoids a routing
change and keeps the new endpoints reachable only where intended.

**Implementation notes**.

- `full_name`, `email`, and `phone_number` are stored on `users`; `profile_required` (default
  `false`) scopes the gate to the seeded root super-admin.
- Validation reuses the phone normalizer and a standard email validator.
- Completeness is derived only when `profile_required = true`, and `profile_completed_at` is set when
  all three are valid; the flag clears on completion.
- Changes after onboarding are audited; an explicit empty value clears a required field and re-arms
  the gate only while the profile is complete, and is rejected with `PROFILE_CLEAR_NOT_ALLOWED` when
  already incomplete.
- The internal credential endpoint lives under `/internal/**`, which nginx does not proxy, so it is
  reachable only on the private compose network.

**Alternatives rejected**: extending the member profile endpoint (requires a member row), a new
profile service (unnecessary), exposing onboarding under `/api/` (would route to `api-service`).

---

## Decision 12 — The church selector reuses the existing scoped search endpoint

**Decision**. Replace `useAllChurches(200)` in the add-member dialog with a `useChurchSearch`
hook that calls `GET /api/v1/churches?search=...&page=...&size=...` with debounced input and
incremental fetching. Results render name, address, and parent church. The current selection is
kept outside the result list and always rendered by name, so it survives query changes.

**Rationale**. `ChurchServiceImpl.getChurches(pageable, search)` already applies authorization scope
in SQL before pagination (`searchAll` / `searchByIdIn`) and matches name, address, parent name, and
email (FR-001, FR-004, FR-006, FR-009). Reusing it avoids new backend surface and keeps the scoping
guarantee in one place. The previous 200-item lookup was the actual defect; it is not an API limit.

**Implementation notes**.

- Empty/blank query loads the first page; the selector offers "load more" (or intersection-observer
  incremental loading) while `last === false`, so no fixed cap exists (FR-002).
- Totals come from the server page metadata and are described as scoped totals (FR-003).
- A failed request shows an inline retry and preserves query and selection (FR-008).
- Edit mode resolves the member's church via `GET /api/v1/churches/{id}` when it is not in the
  current page, so it is named before any search (FR-011).
- Keyboard/ARIA behaviour follows the WAI-ARIA combobox pattern; tests assert roles, announcements,
  and focus.
- The hook caps page size (for example 50) and retries only on explicit user action.

**Alternatives rejected**: a new dedicated search endpoint (duplicates scoping logic), client-side
filtering of all churches (unbounded payload, leaks scope), a typeahead service (out of scope).

---

## Decision 13 — E2E bootstrap completes onboarding and rotates fixture credentials through the new flow

**Decision**. `src/web/scripts/prepare-e2e-auth.mjs` is updated to: sign in with the seeded
super-admin; complete super-admin onboarding when the environment is freshly seeded (rotate the
initial password via `/api/v1/auth/first-login/change-password` and submit the required profile via
`/api/v1/auth/onboarding/profile`); then create fixtures; then rotate each generated fixture
credential through the first-login endpoint before using it. The rotated values are written to
`.env.e2e`.

**Rationale**. The current script assumes `super-admin`/`super-admin` can immediately create
churches and members and then rotates a generated password through the step-up-protected profile
endpoint. Under this feature both assumptions fail: the seeded account is gated, and a
generated-credential account cannot obtain step-up before rotation. Updating the bootstrap keeps the
existing suite runnable without weakening the gates.

**Implementation notes**.

- The script detects the gate from the sign-in response (`securityState`) rather than guessing.
- It reads the generated credential from the new member-create response, never from storage.
- Credentials are masked in logs and only written to the git-ignored `.env.e2e`.
- CI can inject explicit secrets; in that case provisioning is skipped as today, but the script still
  asserts the account is not gated before proceeding.
- The Playwright spec covers the gated journeys explicitly, including direct navigation and direct
  API calls.

**Alternatives rejected**: disabling the gates for E2E (would not test the feature and risks a
production misconfiguration), a separate seed bypass account (a permanent backdoor), keeping the
step-up rotation path (deadlocks gated accounts by design).

---

## Open questions

None. All clarifications from `/speckit.clarify` are reflected above and in the plan.
