# Phase 0 Research: Member Mobile Onboarding

**Feature**: `019-member-mobile-onboarding` | **Date**: 2026-12-07

**Input**: `spec.md` for `019-member-mobile-onboarding`, constitution v3.1.6, prior art `specs/011-member-onboarding-hardening/` (`research.md`, `data-model.md`, `contracts/`, `threat-model.md`).

**Stack**: mobile = React Native + Expo + TypeScript strict in `src/mobile/`; backend = Java 25 LTS + Spring Boot 4 in `src/api/` (`auth`, `api-service`, `modules`); MySQL + MongoDB + Redis + Kafka.

This document resolves each unknown with Decision / Rationale / Alternatives considered. Findings are numbered R-01 to R-08. Language follows ASD-STE100.

Prior art `011` stays authoritative for shared identity mechanics: additive JWT security claims with server-side filter enforcement, one central `PasswordPolicyService`, per-principal plus per-source rate limits with non-disclosing `429` plus `Retry-After` and no state change, audit events without secrets, fail-closed denial, and canonical phone rules. Where `019` differs, this document states the change: 7-day temporary credential expiry (not 30 days), member verification status state machine, tenant-scoped media upload, Expo secure storage, and mobile test stack.

---

## R-01 — Forced-rotation gate enforcement point on mobile plus backend

**Decision**. Enforce the rotation gate in two layers.

- Backend layer: `auth` (`AuthTokenFilter` or equivalent) and `api-service` (`JwtAuthFilter`) deny every protected request when the principal carries `must_change_password = true`. The only allow-listed routes are sign-in, refresh, first-login rotation, onboarding status read, and sign-out. Denial uses the contract codes: stale or malformed claims return `401 INVALID_CREDENTIALS`; a known gate returns `403 ROTATION_REQUIRED`; missing authentication returns `401 UNAUTHENTICATED`. The contract code table is authoritative; the `011` B1 names are historical only. The gate reads authoritative database state, not token claims alone. Refresh re-evaluates state and keeps the gate on the new token. Erratum (T129): sign-in, refresh, and sign-out are pre-gate public endpoints, not limited-session allow-list entries — the limited-session allow-list is exactly A2 plus the rotation-status read per auth-contract §2.3, which wins on any conflict (T066/T068).
- Mobile layer: a route guard reads the parsed `securityState` from the sign-in response or access token. When `mustChangePassword` is true, the guard shows only the rotation screen and redirects all other routes to it. The guard is a convenience. It provides no security. The backend denies each bypass attempt through deep link, cached screen, replayed token, or direct API call.

**Rationale**.

- Spec FR-002 through FR-006 require rotation before each onboarding route, each authenticated route, and each backend endpoint. Client checks alone cannot meet FR-005 and FR-006.
- Authoritative database checks close the refresh-token gate escape: a stale token cannot outlive a resolved or new gate.
- Exact-path allow-listing prevents an adjacent route from opening by accident.
- This matches `011` Decision 4 and threat T4. It reuses the same claim names (`must_change_password`, `onboarding_required`, `onboarding_missing`, `cred_state`, `cred_epoch`, `sec_state_v`).

**Alternatives considered**.

- Mobile-only routing: rejected. It fails direct API bypass tests and violates constitution III.
- Per-request `auth` introspection from `api-service`: rejected. It adds latency and a hard runtime coupling to each request. Signed claims plus database re-check on refresh give the same safety.
- Shared Redis gate flag: rejected. Redis is non-authoritative per constitution V. It can drift from MySQL truth.

---

## R-02 — Temporary credential lifecycle: 7-day expiry, admin reprovisioning, single use

**Decision**. Set `users.temporary_password_expires_at = password_issued_at + 7 days` at each issuance for member accounts in scope of `019`. The clock starts at issuance, not at first sign-in. Failed attempts, refreshes, and token renewals never extend it.

- Sign-in or rotation with an expired temporary credential fails with `401 AUTH_TEMPORARY_CREDENTIAL_EXPIRED`. The response directs the holder to request admin reprovisioning. It discloses no account existence beyond the standard non-disclosing shape.
- Only an authorized admin reprovisioning or reset issues a new temporary credential with a new 7-day window. It bumps `credential_state_version` and writes a `CREDENTIAL_RESET` audit event.
- Rotation is single use. A successful rotation sets `must_change_password = false`, records `temporary_credential_consumed_at`, revokes other sessions, bumps `cred_epoch`, and writes `CREDENTIAL_ROTATED`. The old temporary password never authenticates again. Concurrent rotation on two devices allows only one success. The loser fails closed with an audit event.
- The `011` 30-day value stays valid for `011` accounts. `019` uses 7 days because `spec.md` clarifications fix 7 days. The implementation reads the TTL from configuration (`auth.credentials.temporary-ttl-days`) so each flow uses its own value without code change.

**Rationale**.

- A temporary credential without expiry is a permanent backdoor. Seven days matches the clarified requirement and limits the exposure window.
- Single-use invalidation plus session cut-off prevents replay of an intercepted value after rotation.
- Admin-only reprovisioning keeps recovery auditable and prevents self-service bypass.

**Alternatives considered**.

- No expiry: rejected. It contradicts the clarification and constitution III.
- Sliding expiry on each attempt: rejected. It keeps a leaked credential alive.
- Self-service reprovisioning: rejected. It allows an attacker with partial knowledge to mint a new credential.

---

## R-03 — Secure mobile credential storage in encrypted platform keystore and keychain

**Decision**. Store tokens and any cached credential only in `expo-secure-store`. `expo-secure-store` uses the iOS keychain and the Android encrypted `SharedPreferences` backed by the Android keystore. Store only the access token, the refresh token, and non-secret session metadata. Never store a plaintext password or a temporary password on the device. Add `expo-secure-store` as a pinned dependency. Access storage through one `CredentialStore` module with `saveSession`, `readSession`, and `clearSession`. Clear storage on sign-out, rotation expiry, and account ineligibility.

**Rationale**.

- Constitution mobile rules forbid unencrypted storage for sensitive data. `AsyncStorage`, plain files, and in-code constants violate FR-010 and FR-011.
- One module gives one place to test: unit tests assert no plaintext password passes through, and integration tests assert sign-out clears each key.
- Platform keystore and keychain provide hardware-backed encryption where the device supports it, with no custom cryptography.

**Alternatives considered**.

- `AsyncStorage`: rejected. It stores data unencrypted.
- Custom encrypted file: rejected. It adds custom cryptography and review burden with no benefit.
- In-memory only: rejected. It forces sign-in on each app restart and harms the SC-001 10-minute goal without improving safety.

---

## R-04 — Rate limiting on authentication and rotation endpoints

**Decision**. Apply per-principal plus per-source (IP or device) rate limits on sign-in, first-login rotation, refresh, and credential retry endpoints in `auth`. Use Redis counters with TTL as the limiter state, with fail-closed behavior: when Redis is unavailable, deny the attempt with `429` plus `Retry-After` rather than allow unlimited attempts. A limited attempt returns standard `429` plus `Retry-After`, changes no state, and discloses no account existence. Limiters run before credential comparison and before audit writes for the denied attempt, except for a rate-limit metric.

**Rationale**.

- Constitution III requires rate limiting on authentication, reset, verification, refresh, and first-login rotation endpoints with per-principal plus per-source limits.
- Redis fits because limiter state is ephemeral. MySQL stays authoritative for credential truth.
- Pre-check ordering guarantees FR-014: no password hash comparison, no session write, and no epoch change on a limited attempt.
- Standard `429` plus `Retry-After` gives the mobile client a safe retry signal without leaking whether the username exists.

**Alternatives considered**.

- In-memory limiter per instance: rejected. It fails behind multiple replicas and loses state on restart.
- Database-backed limiter: rejected. It turns each attack attempt into durable writes and risks overload.
- Disclosing `429` reason (for example "too many attempts for this user"): rejected. It discloses account existence and violates FR-015.

---

## R-05 — Tenant-scoped media upload validation and tenant-scoped object storage

**Decision**. Validate each passport photo on the client for fast feedback and again on the server as authoritative. Accept only MIME types `image/jpeg`, `image/png`, and `image/webp` (file kinds JPG, JPEG, PNG, WEBP). Enforce size bounds 10 KB minimum and 5 MB maximum, measured on raw bytes. Reject with a clear reason that states the accepted types or the violated bound. Keep the last known good draft unchanged on rejection.

Store each accepted file in tenant-scoped object storage keyed by `(churchId, memberId, assetId)`. Derive `churchId` from verified server-side principal claims, never from a client-supplied value. Check ownership on each media read and each media write: the caller church must equal the asset church, and the caller must own the asset or hold an explicit admin grant. A network drop during upload creates no visible partial media record. Submit stays idempotent with an idempotency key so a retry creates no duplicate media object and no duplicate profile.

**Rationale**.

- Double validation meets FR-111 and FR-112: the client improves speed, the server enforces safety because client checks are bypassable.
- MIME plus size checks on raw bytes block polyglot and oversized payloads before storage.
- Tenant-scoped keys plus ownership checks enforce FR-108 through FR-110 and constitution VIII: a valid identifier alone never grants access, and scope filtering happens before pagination.
- Idempotency keys prevent duplicate objects on retry after a network drop (FR-116).

**Alternatives considered**.

- Client-only validation: rejected. It is bypassable by direct API calls.
- Extension-only check: rejected. Extensions are spoofable. MIME sniffing on content plus extension allow-list is required.
- Global bucket with object ACL only: rejected. It lacks tenant isolation by key and increases cross-church disclosure risk.

---

## R-06 — Verification status state machine and gate enforcement in navigation plus backend

**Decision**. Use exactly four status values: `onboarding_incomplete`, `pending_verification`, `verified`, `rejected`. `unverified` is a general term only, not a stored value.

Allowed transitions:

| From | Event | To |
|---|---|---|
| `onboarding_incomplete` | valid complete submit | `pending_verification` |
| `pending_verification` | admin approval | `verified` |
| `pending_verification` | admin rejection with at least one reason | `rejected` |
| `rejected` | member correction plus resubmit | `pending_verification` |
| `pending_verification` | member resubmit or edit attempt | denied, state unchanged |

Rules: a `pending_verification` member cannot resubmit and cannot edit onboarding fields. A `verified` to `pending_verification` move is invalid unless an allowed path defines it; the server rejects it and keeps the current status. Admin rejection without a reason is rejected and keeps `pending_verification`. Each status change writes one audit event with actor, time, prior status, new status, and reason.

Gate enforcement:

- Mobile navigation: `onboarding_incomplete`, `pending_verification`, and `rejected` show the status screen. `pending_verification` shows wait guidance. `rejected` shows reasons, correction steps, and a resubmit action. Only `verified` opens restricted features (church-scoped contributions, restricted member directory, workflows). Missing or unknown status shows the status screen and opens no restricted feature.
- Backend: each restricted endpoint checks status plus church scope server-side before business logic. Non-`verified`, missing, or unknown status returns denial. Denial creates no state change except audit.

**Rationale**.

- A closed four-value machine makes SC-002 testable: 100% of non-verified attempts fail closed in navigation and in backend.
- Blocking edits while pending keeps the admin review target stable and prevents a member from changing data under review.
- Mandatory rejection reasons meet SC-005 and give the resubmit screen exact correction steps.

**Alternatives considered**.

- Editable while pending: rejected. It creates review races and audit gaps.
- Extra stored `unverified` value: rejected. It contradicts the clarification and adds a fifth state with no distinct behavior.
- Status check after business logic: rejected. It risks side effects before denial.

---

## R-07 — Audit event emission without plaintext passwords, tokens, or secrets

**Decision**. Emit one audit event per authentication outcome, rotation outcome, status change, upload outcome, and rate-limit denial where policy requires it. Serialize payloads with Jackson `ObjectMapper`. Never use string concatenation for audit JSON. Audit fields carry identifiers, timestamps, actor references, prior and new status, reason codes, and credential epoch. Audit fields never carry plaintext passwords, temporary passwords, hashes, access tokens, refresh tokens, internal service tokens, or media bytes. Response DTO `toString()` methods exclude secret fields. Tests scan responses, error bodies, URLs, audit rows, and captured logs for each generated secret value.

**Rationale**.

- Constitution IX requires proper JSON serialization and exactly one audit row per transition. Constitution III and V forbid secrets in logs.
- Reason codes (for example `SAME_AS_CURRENT`, `TOO_SHORT`, `ROTATION_REQUIRED`) give support staff exact causes without exposing secret material.
- Leak-scan tests make T8-style leakage a build failure, following `011` threat-model practice.

**Alternatives considered**.

- Full request logging for debug: rejected. It captures secrets and violates FR-018 through FR-020.
- Audit without reason codes: rejected. It harms diagnosis and forces staff to guess causes.
- Manual JSON string building: rejected. It produces invalid records and injection risk.

---

## R-08 — Mobile test stack for 95% coverage and contract plus integration approach

**Decision**. Use the constitution-mandated mobile tooling:

| Layer | Tool | Scope for `019` |
|---|---|---|
| Unit | Jest (primary; Vitest where the repo harness supports it) | rotation guard, status machine, validators, `CredentialStore`, retry and idempotency helpers; >=95% line and branch |
| Component | React Native Testing Library (RNTL) | rotation screen, onboarding form, photo picker states, status screens at 375 px, loading, empty, error, denial states |
| E2E mobile | Detox (primary; Maestro or Appium only with documented approval) | first login plus forced rotation, draft save plus resume, submit to pending, rejected resubmit to pending, verified access to restricted features; iOS plus Android targets |
| Contract | OpenAPI-driven contract tests against `auth` and `api-service` | success, validation error, authorization denial, idempotency on retry, backward compatibility |
| Integration | mobile-to-API against Testcontainers-backed services or approved staging harness | full request and response flow from app through API and back; no network-boundary mocks for cross-stack claims |

Rules: follow test-first practice. Cover critical happy paths, key error paths, and authorization-sensitive flows. Provide a traceable E2E matrix when quantitative E2E instrumentation is unavailable. Keep coverage reports reviewable in CI. ESLint plus TypeScript strict mode, Semgrep, SCA scans, and secret scans pass with zero unaccepted findings.

**Rationale**.

- Constitution IV fixes the mobile stack to Jest/Vitest plus RNTL for unit and integration, and Detox, Maestro, or Appium for E2E, each at >=95% for in-scope code.
- Contract tests lock the additive security claims and error codes so a backend rename cannot break the mobile guard silently.
- Real cross-stack integration tests prove the fail-closed gates that unit mocks cannot prove.

**Alternatives considered**.

- Playwright for mobile E2E: rejected. Playwright is the web E2E tool per constitution VII. Mobile E2E uses Detox, Maestro, or Appium.
- Network-mock-only integration: rejected. Constitution IV states mocks at the network boundary are insufficient for cross-stack E2E.
- Unit-only coverage: rejected. It cannot prove navigation gating, backend denial, or tenant isolation.

---

## Decision list

- R-01: two-layer forced-rotation gate; backend filters authoritative; mobile guard is convenience only.
- R-02: 7-day temporary credential expiry; admin-only reprovisioning; single-use rotation with session cut-off.
- R-03: `expo-secure-store` only; no plaintext passwords on device; single `CredentialStore` module.
- R-04: Redis per-principal plus per-source rate limits; `429` plus `Retry-After`; no state change; fail closed on limiter failure.
- R-05: client plus authoritative server MIME and size checks; tenant-scoped storage keys; ownership checks on each read and write; idempotent submit.
- R-06: four-value verification machine with fixed transition table; navigation plus backend gates; mandatory rejection reasons.
- R-07: Jackson-serialized audit events with identifiers and reason codes only; leak-scan tests.
- R-08: Jest plus RNTL plus Detox with contract and Testcontainers-backed cross-stack integration at >=95%.
