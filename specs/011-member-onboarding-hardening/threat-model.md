# Threat Model — Member Onboarding & First-Login Credential Hardening

Feature: `specs/011-member-onboarding-hardening`
Scope: `auth` service, `api-service` member/credential surfaces, the web client, and the
credential-bearing internal hop. Local Docker Compose is a development/test stack with synthetic
data; deployed TLS/mTLS is a separately tracked requirement (see §9).

This threat model is a living review artifact. Each threat lists the control that mitigates it and
the negative test that fails if the control regresses.

---

## 1. Assets

| Asset | Where it lives | Sensitivity |
|-------|----------------|-------------|
| Generated temporary password (plaintext) | One-time response field only; never persisted, logged, or re-displayed | Critical |
| Password hash | `users.password` (BCrypt) | High |
| Access/refresh tokens | Client storage; signed JWTs + refresh rows | High |
| Security-state claims (`must_change_password`, `onboarding_required`, `cred_state`, `cred_epoch`, `sec_state_v`) | Signed token + authoritative DB state | High |
| Internal service token | `INTERNAL_AUTH_TOKEN` env; `X-Internal-Service-Token` header | Critical |
| Member identity data (phone, email, name, church) | `api-service` MySQL + `auth` `users` | High |
| Audit records | `audit_log` | Medium (no secrets allowed) |

## 2. Trust boundaries

1. Browser → nginx → `auth` (`/api/v1/auth/**`, `/api/v1/users/**`) and `api-service`
   (`/api/v1/members/**`, `/api/v1/churches/**`).
2. `api-service` → `auth` internal API (`/internal/v1/credentials/**`), inside the
   `church-network` Docker network only, authenticated with the shared internal token.
3. Kafka → `api-service`/`auth` event consumers (member lifecycle and credential relinking).
4. Operator → container host (reads the one-time seed credential from the gitignored
   `seed-output/` mount).

## 3. Actors

- Anonymous internet user.
- Authenticated member (least privilege, possibly gated for rotation/onboarding).
- Secondary super-admin / staff with delegated governance rights.
- Compromised or spoofing internal caller.
- Malicious or careless insider with operator access.
- Automated scanner / credential-stuffing bot.

---

## 4. Threats, controls, and negative tests

### T1 — Credential interception or replay

**Scenario.** An attacker captures the generated temporary password from a response body, proxy log,
browser console, or audit row and replays it at sign-in before the legitimate user rotates it.
Because the credential is intentionally valid until first rotation (max 30 days), interception is
equivalent to account takeover.

**Controls.**
- The plaintext exists only in the single create/provision/reset response field
  (`MemberCreateResponse.credential.temporaryPassword`, `InternalProvisionResponse.temporaryPassword`,
  `ManagedUserResponse.oneTimePassword`, `CredentialResetResponse.temporaryPassword`).
- Response record `toString()` methods omit the plaintext, so accidental logging masks it.
- `TemporaryCredentialService` never stores or re-emits the plaintext; `TemporaryCredential.toString()`
  exposes only timestamps.
- Audit writes use codes and identifiers only (`CredentialAuditService` has no secret parameter).
- Credential-bearing hops require TLS in deployed environments (tracked by `TBD-K8S-DEPLOY`).
- First-login rotation revokes other sessions and bumps `credential_state_version`.

**Negative tests.**
- `src/api/auth/src/test/java/com/mikkytrionze/auth/security/CredentialLeakageTest.java`
  (sign-in, error bodies, URLs, audit rows, captured logs).
- `TemporaryCredentialServiceTest` (uniqueness, no identity substring, masked `toString`).
- `CredentialLifecycleServiceTest` (rotation clears the gate and cuts off sessions).
- `CredentialLeakageTest` covers response `toString()` masking; add the contract-level
  `IdentityCredentialsContractTest` assertion (T027) that no unexpected field carries the
  plaintext.

**Residual risk.** HTTP interception is only fully mitigated once TLS is enforced in the deployed
environment; local Compose is plaintext by design.

---

### T2 — Temporary-credential expiry bypass

**Scenario.** A user (or attacker) presents an expired temporary credential, or manipulates client
state/timestamps, and reaches protected routes.

**Controls.**
- `CredentialLifecycleService.evaluate/assertCanAuthenticate` compares
  `temporary_password_expires_at` to server time and fails closed with
  `AUTH_TEMPORARY_CREDENTIAL_EXPIRED`.
- Expiry is enforced at sign-in, refresh, and first-login rotation; the client cannot extend it.
- The 30-day clock starts at issuance/backfill, not at first use, and is capped by
  `auth.credentials.temporary-ttl-days`.
- `SecurityStateFilter` denies every gated route from authoritative DB state, not token claims.

**Negative tests.**
- `CredentialLifecycleServiceTest` (expired state and expired-authentication rejection).
- `FirstLoginControllerTest` (expired credential cannot rotate → `401`).
- `RefreshTokenServiceImpl` tests (refresh denied for expired/gated state).
- `SecurityStateFilterTest` (gated/unknown state → `403 AUTH_SECURITY_STATE_REQUIRED`).

---

### T3 — Refresh-token gate escape

**Scenario.** A gated user holds a valid refresh token and refreshes repeatedly to obtain a token
without rotation/onboarding gates, or keeps a pre-rotation refresh token alive after rotation.

**Controls.**
- Refresh re-reads authoritative user state and calls `assertCanAuthenticate`; gated users receive a
  token that still carries the gate and remains restricted by `SecurityStateFilter`.
- Rotation/reset cut off sessions and increment `credential_state_version` / token epoch.
- Refresh tokens are single-use/rotated and blacklisted via the existing token services.
- `sec_state_v` mismatch or malformed state fails closed.

**Negative tests.**
- `RefreshTokenServiceImplTest`.
- `GatedTokenContractTest` (T029) — the B1 unknown-state matrix on every gated route.
- `AuthTokenFilterTest` (revocation/epoch rejection).

---

### T4 — Direct API calls bypassing the UI

**Scenario.** A user calls `api-service` endpoints directly, skipping the web client's redirects and
hiding the add-member form.

**Controls.**
- `auth` `SecurityStateFilter` and `api-service` `JwtAuthFilter` enforce the gate server-side on
  every route except the documented allow-list (`sign-in`, `refresh`, `first-login`,
  `onboarding/status`, `onboarding/profile`, `sign-out`).
- Denials are non-disclosing and create no state.
- The same signed-claim names are read defensively by `SecurityStateReader` in both services.

**Negative tests.**
- `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/shared/security/JwtAuthFilterTest.java`.
- `src/api/auth/src/test/java/com/mikkytrionze/auth/security/SecurityStateFilterTest.java`.
- `GatedTokenContractTest` (T029) and `MemberOnboardingContractTest` (T030).

---

### T5 — Internal-endpoint spoofing

**Scenario.** An attacker on the host or a compromised container calls
`POST /internal/v1/credentials/provision|relink` directly, minting credentials or links.

**Controls.**
- `InternalServiceTokenFilter` requires `X-Internal-Service-Token` equal to
  `INTERNAL_AUTH_TOKEN`, blank token fails closed, and comparison is constant-time.
- No nginx route exposes `/internal/**`; the port is reachable only on `church-network`.
- Provision/relink are idempotent and never accept a caller password.
- Deployed mTLS for this hop is required and tracked by `TBD-K8S-DEPLOY`.

**Negative tests.**
- `src/api/auth/src/test/java/com/mikkytrionze/auth/security/InternalServiceTokenFilterTest.java`
  (missing, blank, wrong, correct token; no state on denial).
- `IdentityCredentialsContractTest` (T028) — negative internal-token matrix.
- `DockerComposeBoundaryTest` / T134 static check (no nginx route, `church-network` only).

---

### T6 — IDOR on member/user identifiers

**Scenario.** An authenticated user changes `memberId`/`userId` in a provisioning, relink, reset, or
assignment request to act on another church's member.

**Controls.**
- Member create/search/assignment resolve scope from the authenticated principal, never from a
  client-supplied church id alone (`PermissionEvaluatorService`, scope resolvers).
- Credential reset is caller-scoped by target id **and** authorized by governance rules.
- Onboarding endpoints have no target parameter; they always act on the caller.
- Relink validates that the canonical username and member belong to the same identity boundary.

**Negative tests.**
- `MemberControllerTest`, `MemberConflictTest`, `SubChurchAdminAssignmentSecuritySliceTest`.
- `UserGovernanceServiceTest` (reset/assign authorization and step-up).
- `OnboardingControllerTest` (caller-scoped only).
- `MemberOnboardingContractTest` (T030) — cross-scope `403`/`404` cases.

---

### T7 — Provisioning races

**Scenario.** Concurrent creates for the same phone, or a create retried after a timeout/DLQ, mints
two identities or two valid credentials, or links a member twice.

**Controls.**
- Canonical username resolution (formatting-only phone normalization) makes duplicates collide.
- Unique constraints on `users.username`, `email`, `phone_number`; conflict → `409`.
- `member_processed_events` deduplication and idempotent `POST /internal/v1/credentials/relink`.
- Provisioning is transactional; the member row is committed only after credential issuance
  ordering rules are satisfied; recovery uses the reset path.
- The bounded reconciliation job (T147) links each unlinked member exactly once and never creates
  identities.

**Negative tests.**
- `MemberProvisioningTransactionTest`, `ChurchAdminEventIdempotencyServiceTest`,
  `MemberConflictTest`.
- `InternalCredentialController` tests (replay returns `ISSUED` without plaintext).
- T147 reconciliation tests (exactly-once link, no-op for linked, bounded retries).

---

### T8 — One-time credential leakage in diagnostics

**Scenario.** The plaintext reaches application logs, audit rows, error messages, URLs, or a second
response (list/get).

**Controls.**
- List/get projections always set the one-time fields to `null`.
- Error responses use stable codes/messages and never echo request secrets.
- `CredentialLeakageTest` scans responses, error bodies, URLs, audit rows, and captured logs.
- Log-scan step in `quickstart.md`
  (`docker compose logs auth api-service | grep -F '<temporary password>'`) is part of release
  evidence (T133).

**Negative tests.**
- `CredentialLeakageTest`.
- `MemberServiceImplTest` (create returns the credential once; subsequent reads do not).
- T133 manual/automated log scan.

---

### T9 — Predictable initial credentials

**Scenario.** Legacy member accounts still use the phone number as their password; re-enabling a
disabled account or ignoring old rows would restore a guessable credential.

**Controls.**
- `ExistingCredentialBackfill` compares BCrypt hashes against the canonical phone (members) or the
  legacy seeded root default, flags matches, starts a 30-day expiry, and bumps the state version
  without resetting the password.
- The job is feature-flagged, bounded, resumable, and idempotent; it never issues or changes a
  credential.
- New provisioning always generates a high-entropy temporary credential and requires rotation.

**Negative tests.**
- `ExistingCredentialBackfillTest` (match, formatted phone, rotated hash, disabled, already flagged,
  idempotent rerun, cursor/counters).

---

### T10 — Public self-registration abuse

**Scenario.** An attacker creates arbitrary accounts through `POST /api/v1/auth/sign-up` and gains
a foothold or bypasses administrator provisioning.

**Controls.**
- Public sign-up is retired (T146); only administrator-provisioned accounts exist.
- The route is removed from the controller, service contract, DTOs, and the security allow-list.
- The web client uses `POST /api/v1/users` for provisioning.

**Negative tests.**
- T146 test: `POST /api/v1/auth/sign-up` returns `404`/`405` (or a filter denial) and creates no
  account.

---

### T11 — Deployed transport security gap

**Scenario.** The public API or the internal credential hop is deployed without TLS/mTLS, allowing
on-path capture of credentials or the internal token.

**Controls.**
- Local Compose is explicitly documented as a non-deployment dev/test stack using synthetic
  credentials.
- Deployed TLS/HTTPS for the public API and TLS/mTLS for the internal hop is a required follow-up
  tracked by the reserved spec **`TBD-K8S-DEPLOY`**; enforcement is verified there, not in local
  Compose.

**Negative tests / evidence.**
- T134 verifies the internal boundary and records the TLS deferral.
- `TBD-K8S-DEPLOY` must add a transport-policy test (HTTPS redirect/HSTS, mTLS handshake) before
  production sign-off.

---

## 5. Non-disclosure rules

- Denials are indistinguishable for "not found" vs "not yours" where the resource is scoped.
- Sign-in failures do not reveal whether the username exists, whether the password was wrong, or
  whether the account is gated.
- No `429` response reveals credential material; it always carries `Retry-After`.
- Error bodies carry stable codes only; policy violations carry rule codes, not the submitted value.

## 6. Fail-closed matrix

| Condition | Response |
|-----------|----------|
| Missing/invalid access token | `401` |
| Disabled/suspended/deleted account | `401 AUTH_ACCOUNT_NOT_ELIGIBLE` |
| Unknown/unresolvable security state | `403 AUTH_SECURITY_STATE_REQUIRED` |
| Rotation or profile incomplete on a gated route | `403 AUTH_SECURITY_STATE_REQUIRED` |
| Expired temporary credential | `401 AUTH_TEMPORARY_CREDENTIAL_EXPIRED` |
| Missing/wrong internal token | `401` (no route change) |
| Duplicate canonical username / phone / email | `409` |
| Policy violation | `400 PASSWORD_POLICY_VIOLATION` with rule codes |
| Rate limit exceeded | `429` + `Retry-After` |

## 7. Test traceability

| Threat | Primary negative test |
|--------|-----------------------|
| T1 interception/replay | `CredentialLeakageTest`, `TemporaryCredentialServiceTest` |
| T2 expiry bypass | `CredentialLifecycleServiceTest`, `FirstLoginControllerTest` |
| T3 refresh gate escape | `RefreshTokenServiceImplTest`, `GatedTokenContractTest` (T029) |
| T4 direct API calls | `SecurityStateFilterTest`, `JwtAuthFilterTest`, `GatedTokenContractTest` |
| T5 internal spoofing | `InternalServiceTokenFilterTest`, `IdentityCredentialsContractTest` (T028) |
| T6 IDOR | `MemberControllerTest`, `UserGovernanceServiceTest`, `MemberOnboardingContractTest` (T030) |
| T7 provisioning races | `MemberProvisioningTransactionTest`, idempotency + T147 tests |
| T8 diagnostic leakage | `CredentialLeakageTest`, T133 log scan |
| T9 predictable credentials | `ExistingCredentialBackfillTest` |
| T10 self-registration abuse | T146 sign-up-absent test |
| T11 transport gap | T134 evidence + `TBD-K8S-DEPLOY` |

## 8. Open items

- Contract-level negative matrices (T027–T032) must land before the `T131` release gate.
- TLS/mTLS transport tests are deferred to `TBD-K8S-DEPLOY`.
- The backfill legacy root default comparison is configurable and must be reviewed per deployment;
  it is only used for equality comparison and never for authentication.
