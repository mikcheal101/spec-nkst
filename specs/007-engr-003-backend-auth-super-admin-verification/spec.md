# Feature Specification: Backend Auth Verification & Super Admin Governance

**Feature Branch**: `ENGR-003-backend-auth-super-admin-verification`  
**Created**: 2026-11-21  
**Status**: Draft  
**Input**: User description: "Create a new specification ENGR-003-backend-auth-super-admin-verification (creating and switching to its feature branch from gitspec, without modifying ENGR-002) by inspecting the existing backend controllers, services, security/RBAC guards, and frontend routes to cover: 1. Missed Backend Authentication Verification (closing the ENGR-002 gap): Credential validation, token/session issuance, token refresh rotation, and logout invalidation; Standardized HTTP error contracts (400, 401, 403, 429) for invalid credentials, expired/revoked tokens, and rate limiting. 2. Super Admin Capabilities (Full-Stack): Super admin login, privilege verification, and session persistence; Organization/tenant creation, updates, suspension, and lifecycle management; User management, role/permission assignment, and revocation; System configuration and audit log inspection; Strict RBAC boundary enforcement (denying non-super-admin roles at both the API and UI levels). 3. Super Admin Capability Gap Analysis: Audit existing backend endpoints and frontend routes against standard Super Admin governance (such as self-lockout/last-super-admin protection, audit logging on privilege changes, and unguarded routes); Document any missing or incomplete Super Admin abilities in a dedicated \"Identified Gaps & Recommendations\" section."

## Clarifications

### Session 2026-11-21

- Q: When a user has `CHURCH` permissions for a parent church, should those same permissions automatically apply to its sub-churches? (FR-021) → A: Explicit per scope - permissions apply only to the specific church/sub-church where assigned.
- Q: After a Super Admin changes a role or permission in the database/UI, how quickly must the new access rules take effect for users who are already signed in? (FR-018) → A: Immediate in-session - active sessions reflect changes right away, including already-open pages/actions.
- Q: If a Super Admin tries to remove, disable, or demote the last active Super Admin, what should the system do? (FR-029) → A: Option A (refined): Any active Super Admin may suspend/demote/remove a secondary Super Admin with step-up password confirmation and a security audit event. No one can delete/disable/demote the canonical Root Super Admin or reduce active Super Admin count below 1 via API/UI; attempts return 403 and log a security alert. Root Super Admin recovery is restricted to server/DB seeder bootstrap.
- Q: When a permission is revoked from a signed-in user, should their existing access token/session be cut off immediately, or only blocked on the next permission check? (FR-018, FR-029) → A: Immediate cutoff - revoke/expire active sessions or tokens so access stops right away.
- Q: How should the system capture the "exact current DB state" for users, roles, and the 5-action permission matrix as the canonical seeder baseline? (FR-012) → A: Hybrid - export the live DB snapshot once, then maintain future changes only through reviewed seed/migration updates.

### Session 2026-11-30 — Release-Gate Requirement Clarifications

These clarifications close the reviewer-raised requirement-quality gaps in `checklists/release-gate.md`. They are normative and supplement the referenced functional requirements.

| Clarification | Release-gate item | Primary requirement surface |
|---|---|---|
| CL-006 | CHK006 | Immediate permission propagation and access cutoff (FR-005, FR-018) |
| CL-014 | CHK014 | Standardized `400/401/403/429` error envelope and code mapping (FR-010) |
| CL-016 | CHK016 | Canonical/seeded Root Super Admin identity (FR-029, Key Entities) |
| CL-017 | CHK017 | Step-up password confirmation semantics (FR-029, Edge Cases) |
| CL-021 | CHK021 | Frontend safe-denial behavior for `401` vs `403` (FR-032, User Story 3) |
| CL-042 | CHK042 | Concurrent refresh/replay deterministic outcomes (FR-004, GAP-003) |
| CL-043 | CHK043 | Account-state and tenant-state outcomes/non-enumeration (FR-001, FR-011) |
| CL-044 | CHK044 | Last/Root Super Admin edge cases and safeguard responses (FR-029) |
| CL-046 | CHK046 | Audit-storage unavailability/incompleteness (FR-030, GAP-010) |
| CL-052 | CHK052 | External dependency inventory and validation expectations (Dependencies) |
| CL-053 | CHK053 | One-time baseline capture source, approval, and drift reconciliation (FR-012, Assumptions) |
| CL-054 | CHK054 | Latency-baseline environment bounds and comparability (SC-007, FR-033–FR-035, Assumptions) |
| CL-055 | CHK055 | Identity/role naming reconciliation and canonical Super Admin terminology (FR-029, Key Entities, Assumptions) |
| CL-056 | CHK056 | Exhaustive governance-critical account-state trigger enumeration (FR-005, FR-018) |
| CL-057 | CHK057 | Canonical permission keys, alias resolution, and conflict precedence (FR-017, GAP-016) |
| CL-058 | CHK058 | Protected-role/self-lockout safeguards versus routine matrix editing (FR-024, FR-029, GAP-020) |
| CL-059 | CHK059 | Immediate-cutoff observability, technical bounds, and fail-closed fallback (FR-005, FR-018, SC-007) |
| CL-060 | CHK060 | Requirement/acceptance/gap ID traceability and sign-off convention (SC-008, Gap) |

#### CL-006 — Immediate propagation and access cutoff (FR-005, FR-018)

- **Governance-critical triggers** are: role grant/revoke or direct-permission change affecting any user; account status change to any non-`ACTIVE` state; tenant/church status change to `SUSPENDED`/`INACTIVE`/`ARCHIVED`; password or security-credential change; explicit logout; and any administrative session revocation.
- **Propagation timing**: on commit of the governance mutation, effective permissions MUST be current for every subsequent authorization decision. No later than the next protected request, the server MUST resolve permissions from the active DB state (or an equivalent cache invalidated transactionally); a stale permission cache MUST NOT authorize the request.
- **Access-cutoff mechanism**: the same transaction (or a synchronously invoked, transactionally consistent step) MUST (a) increment the user's permission epoch (`permission_epoch`) so access tokens minted with an older epoch fail with `401 AUTH_TOKEN_STALE`, and (b) revoke all refresh-token families for the user with a reason code (`ROLE_REVOKED`, `ACCOUNT_STATUS_CHANGED`, `DIRECT_PERMISSIONS_CHANGED`, `TENANT_SUSPENDED`, `SECURITY_CHANGE`, `LOGOUT`). Access tokens whose JTI is known MUST be blacklisted for their remaining lifetime. Revocation MUST be durable before the mutation is reported successful.
- **Already-open UI**: an in-flight or already-open page MUST stop offering revoked actions and MUST surface session-expiry/denial on the next authorization-sensitive interaction. The UI MUST NOT rely on cached permissions once `401 AUTH_TOKEN_STALE`, `401 AUTH_TOKEN_REVOKED`, or `403` is observed.
- **Failure behavior**: if cutoff/revocation cannot be durably recorded, the governance mutation MUST fail (no partial success) with a standardized error; the system MUST NOT report success while stale access remains usable.
- **Exclusions**: ordinary reads of unrelated users, and non-governance profile fields, do not trigger cutoff; a user's own read-only queries remain subject to normal permission checks.

#### CL-014 — Standardized error contract (FR-010)

All `400`, `401`, `403`, and `429` responses from auth and governance services MUST use this JSON envelope with the same field names in both services:

| Field | Type | Required | Semantics |
|---|---|---|---|
| `timestamp` | ISO-8601 UTC string | yes | Server time the error was produced |
| `status` | integer | yes | HTTP status code, repeated in the body |
| `error` | string | yes | HTTP reason phrase (e.g., `Unauthorized`) |
| `code` | string | yes | Stable machine-readable code; never localized |
| `message` | string | yes | Safe human-readable summary; no secrets, credentials, tokens, or stack traces |
| `path` | string | yes | Request URI without query secrets |
| `correlationId` | string | yes | Same value returned in `X-Correlation-ID`; generated if absent |
| `details` | object or null | no | Structured context only when safe (e.g., `fieldErrors`, `retryAfterSeconds`) |

Status/code mapping (minimum required set):

| Status | Code | When |
|---|---|---|
| 400 | `VALIDATION_ERROR` | Missing/malformed fields, type errors, constraint violations |
| 400 | `AUTH_INVALID_REFRESH_TOKEN` | Sign-out body references an unknown refresh token |
| 401 | `AUTH_INVALID_CREDENTIALS` | Wrong password, unknown username, or malformed credential submission on sign-in |
| 401 | `AUTH_ACCOUNT_NOT_ELIGIBLE` | Credentials verified but account not `ACTIVE` |
| 401 | `AUTH_UNAUTHORIZED` | Missing/invalid authentication on a protected endpoint |
| 401 | `AUTH_TOKEN_REVOKED` | Access-token JTI is blacklisted/revoked |
| 401 | `AUTH_TOKEN_STALE` | Access-token `perm_epoch` predates the user's current epoch |
| 401 | `AUTH_INVALID_REFRESH_TOKEN` | Refresh request references an unknown/malformed refresh token |
| 401 | `AUTH_REFRESH_EXPIRED` | Refresh token past expiry |
| 401 | `AUTH_REFRESH_REUSE_DETECTED` | Consumed/rotated refresh token presented again |
| 401 | `AUTH_STEP_UP_INVALID` | Wrong password at the step-up confirmation endpoint |
| 403 | `AUTHZ_FORBIDDEN` | Authenticated actor lacks required authority/permission |
| 403 | `STEP_UP_REQUIRED` | Governance mutation requires step-up and none was supplied |
| 403 | `STEP_UP_INVALID` | Step-up token unknown, expired, consumed, or bound to another user |
| 403 | `STEP_UP_UNAVAILABLE` | Step-up store unavailable, so confirmation cannot be proven |
| 403 | `ROOT_SUPER_ADMIN_IMMUTABLE` | Attempt to delete/disable/demote the canonical Root Super Admin |
| 403 | `LAST_SUPER_ADMIN_PROTECTED` | Attempt to reduce active Super Admin count below 1 |
| 429 | `RATE_LIMITED` | Rate limit exceeded |

`429` MUST include `Retry-After` (seconds) and `details.retryAfterSeconds`. `400` validation MUST include `details.fieldErrors` (array of `{field,message}`) or an equivalent documented structure. `details` MUST NOT echo passwords, tokens, raw credentials, or internal exception text. Cross-service consumers MUST be able to branch solely on `status` + `code`; the web client MUST treat an absent/unrecognized body as a generic failure without leaking content.

#### CL-016 — Canonical Root Super Admin identity (FR-029)

- **Identity**: the canonical Root Super Admin is the single seeded account with `username = "super-admin"` and the persisted `User.rootSuperAdmin = true` (`is_root_super_admin` column). The canonical baseline manifest records this username under `metadata.rootSuperAdminUsername`; the seeder MUST reconcile the flag to that account.
- **Distinguishing rules**:
  - The Root Super Admin is identified by the immutable root flag, not merely by holding the `SUPER_ADMIN` role. Other accounts may hold `SUPER_ADMIN` (secondary Super Admins) but MUST have `rootSuperAdmin = false`.
  - Exactly one active Root Super Admin MUST exist after seeding. The seeder MUST fail startup/reconciliation (or emit a blocking reconciliation error) if the canonical root account is missing, inactive, or the flag is absent/duplicated.
  - The root flag MUST NOT be settable, transferable, or clearable through any API/UI; it is owned by reviewed seed/migration updates only.
  - Root identity is stable across environments by username + flag, not by database numeric id.
- **Recovery**: restoring or replacing the Root Super Admin is restricted to server/DB seeder/bootstrap; no API/UI path may recreate, promote, or recover it.

#### CL-017 — Step-up password confirmation semantics (FR-029)

- **When required**: any mutation by an active Super Admin that suspends, demotes, removes the `SUPER_ADMIN` role from, changes account status of, or changes direct permissions of a *secondary* Super Admin. Step-up is not required to read, and it is not a substitute for normal RBAC (the actor must still hold the governing permission). Root Super Admin mutations are always denied regardless of step-up.
- **How confirmation is obtained**: the actor calls `POST /api/v1/auth/step-up` with their own current password while authenticated. On success the server returns `{ stepUpToken, expiresIn }`; the token is an opaque single-use value bound to the actor's user id.
- **What counts as successful confirmation**: the supplied password matches the actor's current credential, the request is within the step-up rate limit, and the resulting token is (a) unexpired (TTL 300 seconds), (b) bound to the same actor id, and (c) not previously consumed. The mutation request MUST supply the token; the server validates and consumes it atomically before applying the mutation.
- **Failure/expiry behavior**:
  - Missing token → `403 STEP_UP_REQUIRED`, no mutation, audited denial.
  - Unknown/expired/already-consumed token or wrong actor → `403 STEP_UP_INVALID`, no mutation, audited denial.
  - Wrong password at `/step-up` → `401 AUTH_STEP_UP_INVALID`, no token issued, audited denial.
  - Step-up store unavailable → `403 STEP_UP_UNAVAILABLE` (fail closed), no mutation.
  - A token is single-use: a second use of the same token MUST fail `STEP_UP_INVALID` even if the first mutation later failed.
  - Step-up failures MUST NOT reveal whether the target is a Super Admin or whether the actor's password was close; messages remain generic.
- **Audit**: issuance, success, and every denial are recorded with actor, target/action, outcome, reason code, IP, and user agent.

#### CL-021 — Frontend safe denial behavior (FR-032, User Story 3)

| Situation | Observable UI behavior | Must not happen |
|---|---|---|
| No valid session / `401 AUTH_UNAUTHORIZED` | Clear local tokens/permission cache; redirect to `/login`; show session-expired or sign-in-required message | Render governed page content; retry with a stale token in a loop |
| `401 AUTH_TOKEN_STALE` / `AUTH_TOKEN_REVOKED` / `AUTH_ACCOUNT_NOT_ELIGIBLE` after refresh fails | Clear session state; redirect to `/login`; show re-authentication message | Keep showing privileged data; silently continue |
| Authenticated but lacks route permission (`403`/guard deny) | Keep the session; redirect to a safe landing page (dashboard) or render an in-page access-denied state; show a non-blocking access-denied notice; hide/disable the action | Flash privileged content; expose route data via prefetch; imply the user is unauthenticated |
| Authenticated but API returns `403 AUTHZ_FORBIDDEN` for an action | Surface an access-denied notice; leave data unchanged; re-evaluate/hide the action after permission refresh | Retry the mutation automatically; treat as logout |
| Unauthenticated direct URL to a protected route | Redirect to `/login` without preserving privileged state | Render the route shell with sensitive data |
| UI route hidden/disabled but API called directly | Backend still enforces and returns `401`/`403`; UI must not rely on hiding | Assume client-side hiding is authorization |

- Denial states MUST be distinguishable: `401` leads to re-authentication; `403` leads to in-session denial without destroying the session.
- Safe denial MUST NOT leak resource existence, counts, or names in the denial message.
- After a permission change, the next navigation/action evaluation MUST use refreshed effective permissions; stale UI state MUST NOT re-enable a revoked action.

#### CL-042 — Concurrent refresh and replay (FR-004, GAP-003)

- **Single-use invariant**: at most one successful rotation may result from a given refresh token value, even under concurrent presentation.
- **Serialization requirement**: refresh rotation MUST be serialized per token (row-level lock on the stored refresh row and/or atomic compare-and-set on `rotated_at`/`revoked_at`) inside the refresh transaction.
- **Deterministic outcomes** (identical for sequential replay and concurrent duplicates):
  1. First valid presentation of an unrotated, unrevoked, unexpired token: `200` with a new access token and new refresh token; the old row is marked `rotated_at`/`revoked_at = ROTATED` and linked via `replaced_by_jti`.
  2. Any later or concurrent presentation of that same consumed token: `401 AUTH_REFRESH_REUSE_DETECTED`; the whole token family is revoked (`REUSE_DETECTED`); a security audit event is emitted. This applies even when the caller is the legitimate client retrying.
  3. Presentation after logout/revocation: `401 AUTH_INVALID_REFRESH_TOKEN` (or `AUTH_REFRESH_REUSE_DETECTED` if it was already rotated); no new token is issued.
  4. Presentation after expiry: `401 AUTH_REFRESH_EXPIRED`; the row is marked revoked with reason `EXPIRED`.
  5. Unknown/malformed token: `401 AUTH_INVALID_REFRESH_TOKEN`.
- **No double issuance**: the system MUST NOT return two independently usable refresh tokens for one rotation; if serialization cannot be guaranteed, the request MUST fail closed rather than risk double issuance.
- **Verification contract**: tests MUST assert exactly one success for N concurrent presentations and `401` for the rest, and MUST assert that the family is unusable afterwards.

#### CL-043 — Account-state and tenant-state outcomes (FR-001, FR-011)

| State | Sign-in outcome | Refresh outcome | Existing access token | Response/code |
|---|---|---|---|---|
| `ACTIVE` | Allowed if credentials valid | Allowed if token valid | Allowed subject to permission/epoch | `200` |
| `DISABLED` | Denied | Denied | Rejected | `401 AUTH_ACCOUNT_NOT_ELIGIBLE` |
| `LOCKED` | Denied | Denied | Rejected | `401 AUTH_ACCOUNT_NOT_ELIGIBLE` |
| `SUSPENDED` | Denied | Denied | Rejected | `401 AUTH_ACCOUNT_NOT_ELIGIBLE` |
| `DELETED` | Denied | Denied | Rejected | `401 AUTH_ACCOUNT_NOT_ELIGIBLE` |
| Tenant/church `SUSPENDED` (user otherwise active) | Denied for tenant-scoped users | Denied | Rejected/cut off | `401 AUTH_ACCOUNT_NOT_ELIGIBLE` (or a tenant-specific policy code that does not reveal tenant existence to unauthenticated callers) |

- **Non-enumeration**: a caller that cannot present valid credentials MUST receive the same `401 AUTH_INVALID_CREDENTIALS` response whether the username exists or not; account-state-specific outcomes such as `AUTH_ACCOUNT_NOT_ELIGIBLE` MUST only be returned after the submitted credential has been successfully verified. Status, message shape, and avoidance of state-specific hints MUST NOT let an unauthenticated caller distinguish existing from non-existing accounts.
- **Access-token enforcement**: every protected request re-checks current account status and permission epoch; a token issued before a status change MUST fail on next use.
- **Tenant suspension**: suspending a tenant MUST cut off active tenant-scoped sessions per CL-006 and MUST block new tenant-scoped sign-ins.
- **Authorization vs authentication**: non-`ACTIVE`/suspended states produce authentication denial (`401`), not silent authorization success; `403` is reserved for an authenticated, eligible actor lacking a permission.

#### CL-044 — Last/Root Super Admin edge cases (FR-029)

| Scenario | Required outcome |
|---|---|
| Actor tries to delete/disable/demote the Root Super Admin (self or peer) | `403 ROOT_SUPER_ADMIN_IMMUTABLE`; no state change; security audit alert |
| Actor tries to remove the last active `SUPER_ADMIN` (including self) | `403 LAST_SUPER_ADMIN_PROTECTED`; no state change; security audit alert |
| Active Super Admin suspends/demotes/removes a secondary Super Admin with valid step-up | Allowed; session cutoff for target (CL-006); `USER_ROLE_REVOKED`/`USER_STATUS_CHANGED` audit with actor, target, and reason |
| Same as above without or with invalid/expired step-up | `403 STEP_UP_REQUIRED` / `STEP_UP_INVALID`; no state change; audited denial |
| Step-up succeeds but the mutation then fails (e.g., last-admin guard) | No state change; step-up consumed; denial audited; a new step-up is required to retry |
| Actor tries to demote self as the only Super Admin | `403 LAST_SUPER_ADMIN_PROTECTED` (or `ROOT_SUPER_ADMIN_IMMUTABLE` if root); no self-lockout |
| Concurrent attempts by two Super Admins to demote each other | At least one active Super Admin MUST remain; the guard MUST re-evaluate the active count within the transaction; the losing request returns `403 LAST_SUPER_ADMIN_PROTECTED` |
| Root account missing/inactive/duplicated at seed time | Seeder/reconciliation MUST fail closed (blocking report) rather than start with an unrecoverable governance state |

- All `403` safeguards MUST use the CL-014 envelope with the listed stable codes, MUST NOT mutate state, and MUST emit a security audit event distinguishable from ordinary authorization denials (for example, the action includes the safeguard code/reason). Security-alert records MUST include actor, target, attempted action, timestamp, correlation id, and outcome.

#### CL-046 — Audit storage unavailability/incompleteness (FR-030, GAP-010)

- **Durability rule**: a privileged governance mutation (role/permission change, account status change, tenant lifecycle change, system configuration change, security-sensitive profile change, or Root/last-admin denial) MUST NOT be reported successful unless its audit record is durably persisted.
- **Failure behavior**: if the audit store is unavailable or the audit write fails, the mutation MUST abort (fail closed) and return a standardized `5xx`/`503` error (for example, `AUDIT_UNAVAILABLE`) with no state change. The caller may retry; retries MUST remain idempotent or clearly report the prior outcome.
- **Authentication events**: where audit unavailability would block all sign-ins, the implementation MUST choose and document a fail-closed policy for security-critical denials; it MUST NOT silently drop them. Read-only non-governance requests may continue without audit.
- **Incomplete/partial audit reads**: the audit inspection API MUST return only persisted records; if storage is degraded it MUST return a standardized error or an explicit partial-result indicator, never fabricated or silently truncated success. Pagination metadata MUST be accurate.
- **Traceability**: every audit record MUST carry actor, action, target type/id, outcome, reason code, timestamp, correlation id, and (where safe) before/after summary. Correlation ids MUST match the request `X-Correlation-ID` to allow reconstruction.
- **Redaction**: audit payloads MUST NOT store passwords, raw tokens, secrets, or unnecessary sensitive personal data.

#### CL-052 — External dependency inventory and validation expectations (Dependencies)

The dependencies named in §Dependencies are in scope and MUST be validated as follows. A dependency that cannot satisfy its validation expectation is a release blocker for the governed behavior that relies on it; security-critical paths MUST fail closed rather than degrade silently.

| Dependency | Required capability | Validation expectation | Unavailable behavior |
|---|---|---|---|
| Auth service (`src/api/auth`) | Sign-in, token issue/refresh/rotation, logout, account-status and permission-epoch enforcement | Contract + integration tests for `200`/`400`/`401`/`403`/`429`, refresh reuse, stale epoch, and non-`ACTIVE` denial | Protected requests denied (`401`/`503`); no governance mutation reported successful |
| JWT + token blacklist/repository | Signed access tokens with `jti`; revocation lookup; refresh-family persistence | Post-logout, post-cutoff, and post-reuse rejection tests; blacklist write/read verified | Revocation-required mutation aborts; authorization falls back to DB epoch/status check |
| DB, migrations, seeder | Users, roles, permissions, role-permission matrix, church scope, audit tables | Seed twice and compare content hash to approved manifest; migration smoke test on a copy; constraint/uniqueness checks | Startup/reconciliation fails closed in non-dev profiles; no destructive overwrite |
| Web guards/routes (`src/web/`) | Route guard, action visibility/disablement, `401` vs `403` handling | Unit tests plus Playwright direct-URL, hidden-action, session-expiry, and permission-change journeys | Backend still enforces authorization; UI shows safe denial |
| Audit/event storage | Durable append-only governance/security records | Durability, fail-closed, correlation-id, pagination, and redaction tests | Privileged mutation aborts per CL-046; auth events use the documented fail-closed policy |
| Rate limiting | Configurable counters for sign-in/refresh/reset/step-up | Threshold, `429`, `Retry-After`, `details.retryAfterSeconds`, and fallback-mode tests | Sensitive endpoints fail closed or apply the configured in-memory fallback for local/test only |
| Latency/query measurement harness | Repeatable timing, percentile, and query-count capture | Runs under the CL-054 environment profile and emits p50/p95/max plus query counts | Verification is `INCOMPLETE`; budgets cannot be signed off |
| ENGR-002 web auth E2E baseline | Existing non-overlapping auth journeys | Cross-reference check that coverage is complementary, not duplicated or contradictory | Gap logged; no silent claim of coverage |

Each dependency MUST be recorded with its version/profile or capability probe in the verification evidence. Cross-service contracts (auth ↔ web ↔ api-service) MUST be exercised against the same schema/contract version used at release.

#### CL-053 — One-time baseline capture, approval, and drift reconciliation (FR-012, Assumptions)

- **Authoritative capture source (one time)**: the live database after the Settings -> Roles & Permissions UI state has been reviewed, captured at an explicit cutover timestamp. The capture includes users' identity/role assignments, roles (name/key/protected metadata), the full 5-action permission set, role-permission mappings, and church/sub-church scope assignments.
- **Capture artifact**: a normalized, reviewed manifest (currently `src/api/auth/src/main/resources/seed/canonical-baseline.json` and its codified seed/migration). It MUST carry `schemaVersion`, `capturedAt`, a non-secret source-environment identifier, `rootSuperAdminUsername`, and a deterministic content hash.
- **Approval mechanism**: the manifest and any seed/migration change land through a reviewed pull request with at least one governance owner approval. The approved content hash is recorded; an unapproved hash is not deployable as the canonical baseline.
- **One-time boundary**: after approval, the approved manifest/seed/migration is authoritative. The live DB/UI is no longer the baseline source; runtime UI edits are operational state and MUST be exported into a new reviewed migration before they can become baseline.
- **Drift handling**: startup/test reconciliation compares live state to the approved manifest. Missing required roles/permissions or `rootSuperAdmin` mismatch is a blocking error in non-dev profiles; extra/changed entries are reported as drift and require a reviewed migration. Reconciliation is idempotent and MUST NOT delete required governance data.
- **Re-capture**: only via a new approved migration with a new hash and timestamp; no automatic or schedule-driven re-capture.

#### CL-054 — Latency-baseline environment bounds and comparability (SC-007, FR-033–FR-035)

- **Bounded environment profile**: measured runs MUST record the CI runner/container class, CPU/memory limits, OS, JVM and Node versions, DB engine/version, Redis presence, dataset fixture size, and service configuration. External identity providers, email/SMS, and the public internet MUST be excluded from the measured path.
- **Measurement protocol**: 1 warmup run excluded, >=20 measured backend samples per endpoint/flow, and >=20 Playwright runs or >=10 CI runs for UI transitions. Report p50/p95/max and query counts; use the same clock/collection harness across compared runs. Debug logging, profilers, and coverage agents MUST be off for the recorded run.
- **Comparability rule**: results are comparable only within the same recorded profile and dataset fixture. A profile change requires a re-baseline; comparisons across local/CI profiles are advisory and MUST NOT be used to pass or fail a gate.
- **Budget semantics**: SC-007 values are absolute upper bounds in the recorded profile; CI runs are the authoritative gate, local runs are diagnostic. Any exceedance or >20% p95 regression against the recorded baseline MUST be logged as a gap with the profile and evidence.
- **Exclusions**: cold-start/class-loading, one-time migration, and dependency-outage runs are excluded from budgets but MUST be reported separately.

#### CL-055 — Identity/role naming reconciliation (FR-029, Key Entities, Assumptions)

- **Canonical role key**: `SUPER_ADMIN` (the `ERole.SUPER_ADMIN` enum value and persisted role name) is the single authoritative role token used by seeds, APIs, and authority checks.
- **Display label**: `SUPER ADMIN` is a UI/presentation label only. It MUST NOT be persisted or compared as the authorization identity.
- **Recognized aliases**: `ROLE_SUPER_ADMIN`, `SUPER ADMIN`, `SUPERADMIN`, and `super_admin` may be normalized for read/compatibility comparison only. Normalization is trim + uppercase with `_`/space treated equivalently for display; writes, migrations, and new grants MUST use `SUPER_ADMIN`.
- **Root Super Admin is a flag, not a role**: the Root Super Admin is the `username = "super-admin"` account with `rootSuperAdmin = true`. There is no `ROOT_SUPER_ADMIN` role; a seed or migration attempting to create one is invalid. Secondary Super Admins hold `SUPER_ADMIN` with `rootSuperAdmin = false`.
- **Reconciliation**: the seeder/canonical manifest uses `SUPER_ADMIN` and `metadata.rootSuperAdminUsername`; any environment whose stored role name differs is reconciled to the canonical key or reported as a blocking mismatch. New aliases require a reviewed migration and MUST NOT create a second grant path.

#### CL-056 — Exhaustive governance-critical account-state changes (FR-005, FR-018)

A change is **governance-critical** and MUST trigger the CL-006 cutoff/epoch treatment when it can alter a user's effective access. The exhaustive trigger list is:

1. Grant or revoke any role on a user.
2. Grant or revoke any direct permission on a user.
3. Change a role-permission matrix entry where the change alters the effective permission set of at least one user holding that role.
4. Any account-status transition, including `ACTIVE -> DISABLED|LOCKED|SUSPENDED|DELETED` and any transition back to `ACTIVE`.
5. Account deletion, soft-delete, or restore.
6. Password change/reset (self-service or administrative) and any security-credential change (for example MFA/secret rotation).
7. Explicit logout, administrative session revocation, or "sign out everywhere".
8. Tenant/church status transition to `SUSPENDED`, `INACTIVE`, or `ARCHIVED` for tenant-scoped users.
9. Add or remove a user's church/sub-church scope assignment.
10. Any change to the immutable root flag (seeder/bootstrap only) or to a user's Super Admin governance status.

Rules:
- A role-matrix edit that leaves every holder's effective permission set unchanged is audited but does not require cutoff.
- Multiple triggers in one transaction coalesce to one epoch increment and one refresh-family revocation set; revocation is durable before success is reported.
- Reactivation or restore does not reinstate pre-change tokens; the user must authenticate again.
- **Not governance-critical**: non-security profile fields (display name, phone, avatar), ordinary reads, and changes to unrelated users. These are audited where applicable but do not cut off access.

#### CL-057 — Canonical permission keys and alias resolution (FR-017, GAP-016)

- **Canonical key grammar**: `RESOURCE:ACTION`, uppercase, where `RESOURCE` is one of `CHURCH`, `MEMBERS`, `ANNOUNCEMENTS`, `ROLES`, `PERMISSIONS`, `SETTINGS`, `PASTORS`, `DEACONS`, `ELDERS`, `PROJECTS` and `ACTION` is one of `CREATE`, `READ`, `VIEW`, `UPDATE`, `DELETE`.
- **One canonical key per governed action**: each API/UI action maps to exactly one canonical key. Aliases are read-compatibility projections and MUST NOT become an independent grant source.
- **Recognized alias forms**: legacy `CAN_<ACTION>_<RESOURCE>` and `can_<action>_<resource>`, plus role authority tokens `ROLE_SUPER_ADMIN`/`SUPER_ADMIN` for the documented Super Admin bypass. Matching normalizes trim/case and compares canonical first, then registered aliases.
- **Resolution algorithm**: allow when the canonical key or a registered alias is present; otherwise deny. Unknown, unmapped, or ambiguous aliases deny and are logged as configuration defects (fail closed). No wildcard permissions are implied.
- **Conflict precedence**: an exact canonical key wins; an alias registered to two canonical keys is a configuration error that MUST fail seeding/startup validation; removing a permission also removes its alias resolution.
- **UI contract**: the Settings Roles & Permissions matrix is API/DB-driven and the web client consumes returned canonical keys; hardcoded permission groups MUST NOT be an authorization source.
- **Scoped exception**: the documented church-admin scoped behavior (CHURCH `VIEW`/`READ`/`UPDATE`/`CREATE` subject to server-side church scope; `DELETE` remains Super Admin-only) is a scope rule, not a global alias, and MUST be tested.

#### CL-058 — Protected-role/self-lockout safeguards versus routine matrix editing (FR-024, FR-029, GAP-020)

Role protection protects role **identity/lifecycle**, not the permission matrix. The resolution matrix is:

| Operation | Protected role (`isProtectedRole`) | `SUPER_ADMIN` role | Ordinary role |
|---|---|---|---|
| Read/view matrix | Allowed per governing permission | Allowed per governing permission | Allowed per governing permission |
| Create role | Not applicable (seeded) | Not applicable (seeded) | Allowed with `ROLES:CREATE` |
| Rename/change canonical key | Denied `ROLE_PROTECTED` | Denied `ROLE_PROTECTED` | Allowed only with reviewed migration and no dangling references |
| Delete role | Denied `ROLE_PROTECTED` | Denied `ROLE_PROTECTED` | Allowed with `ROLES:DELETE` and no active holders |
| Edit permission matrix | Allowed, audited, cutoff on effective change | Allowed with step-up, audited, cutoff on effective change | Allowed, audited, cutoff on effective change |
| Remove core governance permissions from the last active Super Admin | Denied `LAST_SUPER_ADMIN_PROTECTED` | Denied `LAST_SUPER_ADMIN_PROTECTED` | Not applicable |
| Demote/disable/delete self when it would leave fewer than 1 active Super Admin | Denied `LAST_SUPER_ADMIN_PROTECTED` | Denied `LAST_SUPER_ADMIN_PROTECTED` | Denied if it would orphan a required governance role |

- **No conflict**: routine matrix edits (adding permissions, or removing non-core permissions while another active Super Admin retains core governance access) are allowed; protected/last-admin rules only block operations that remove recoverability.
- **Guard order**: root immutability (`ROOT_SUPER_ADMIN_IMMUTABLE`) first, then last-admin (`LAST_SUPER_ADMIN_PROTECTED`), then protected-role lifecycle (`ROLE_PROTECTED`). The active-count check MUST run inside the same transaction so concurrent attempts cannot both succeed.
- **Required controls**: protected status is seeded metadata (not UI-settable); `SUPER_ADMIN` matrix edits require step-up (CL-017), audit (CL-046), and cutoff for affected users (CL-006); every denial emits a security audit alert.

#### CL-059 — Immediate-cutoff observability, bounds, and fallback (FR-005, FR-018, SC-007)

- **Observable definition**: "immediate cutoff" means no later than the next authorization decision on the next protected request after the governance mutation commits. It does not require network-level token erasure or push revocation to an offline client.
- **Authoritative mechanism**: every protected request re-checks current account status and permission epoch against the DB (or a transactionally invalidated cache) and consults the JTI blacklist where available. The DB state is the source of truth; Redis/blacklist is an accelerator.
- **Durable steps**: epoch increment, refresh-family revocation, and audit are committed before the mutation reports success. If any required step cannot be durably committed, the mutation aborts (CL-006/CL-046).
- **Fallback order**: (1) epoch/status DB check denies stale access even if the blacklist is unavailable; (2) if refresh-family revocation cannot be persisted, the mutation fails; (3) if the authorization datastore is unavailable, protected requests fail closed (`401`/`503`) rather than allow stale access. Access-token TTL (15 minutes default) is an outer bound only for tokens already issued, not a substitute for cutoff.
- **Bounded verification**: tests MUST assert `200 -> 401 AUTH_TOKEN_STALE`/`AUTH_TOKEN_REVOKED` (or `AUTH_ACCOUNT_NOT_ELIGIBLE`) on the next request after each CL-056 trigger, and UI `401` handling on the next action. Latency of the authorization check is governed by SC-007/CL-054.
- **UI bound**: already-open pages MUST deny on the next authorization-sensitive interaction; background polling/websockets are not required, but cached permissions MUST be discarded on `401`/`403`.
- **Exclusions**: already-expired tokens, offline clients until reconnect, and non-security profile edits (CL-056).

#### CL-060 — Requirement/acceptance/gap traceability and sign-off convention (SC-008, Gap)

- **ID grammar**: `FR-NNN` functional requirement; `SC-NNN` success criterion; `GAP-NNN` gap-register entry; `CHK-NNN` release-gate checklist item; `CL-NNN` clarification; and verification IDs `T-NNN` (or task/test IDs used by `tasks.md`). IDs are stable and never reused; new items append.
- **Required links**: every normative requirement links to at least one success criterion or verification hook; every `CHK` links to the requirement surface it reviews (`FR`/`SC`/`GAP`/`CL`); every `GAP` links to a recommendation and, when closed, to evidence (test class, command, or artifact); every `CL` names the `FR`/`CHK` it resolves.
- **Traceability artifact**: the CL→CHK table above plus the `GAP` register and the quickstart evidence matrix form the bidirectional map `CHK -> CL -> FR -> SC -> evidence`. New checklist items and gaps MUST be added to the same map.
- **Sign-off rule**: a `CHK` may be marked `[x]` only when its linked requirement text and verification evidence exist and no unresolved conflict remains in the linked `CL`. Unresolved items stay `[ ]`; a marker is never used to assert implementation completion alone.
- **Change control**: requirement/acceptance ID text changes are reviewable diffs; superseded items are marked, not silently renumbered. Gap status/severity and closure evidence are updated in the same change that closes them.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Secure Authentication Lifecycle Verification (Priority: P1)

As a platform operator, I need the backend authentication lifecycle to be verifiably correct and consistently enforced so that only valid credentials create sessions, tokens can be safely refreshed and revoked, and clients receive predictable error responses for every authentication failure mode.

**Why this priority**: Authentication is the trust boundary for all protected capabilities. ENGR-002 verified web behavior but left backend verification gaps; closing them prevents silent security and session regressions.

**Independent Test**: Can be fully tested by exercising sign-in, refresh, sign-out, and protected-resource access with valid, invalid, expired, revoked, and rate-limited scenarios, and verifying the resulting session state and HTTP error contracts without implementing super-admin governance features.

**Acceptance Scenarios**:

1. **Given** a registered active user with valid credentials, **When** they submit a sign-in request, **Then** the system validates credentials, issues an access token and refresh token/session artifact, and returns a success response with the contract required by clients.
2. **Given** a sign-in request with wrong password, unknown username, missing required fields, or malformed payload, **When** the request is processed, **Then** the system rejects it with the standardized error contract for the applicable condition (`400` for validation/malformed input, `401` for invalid credentials) and issues no usable session.
3. **Given** a valid refresh token/session, **When** the client requests token refresh, **Then** the system issues a new access token according to the rotation policy, invalidates or supersedes prior refresh state as defined, and rejects reuse of rotated/revoked refresh tokens. Concurrent presentations of the same token follow CL-042: rotation is serialized, exactly one request succeeds, and all others fail with `401`.
4. **Given** an expired, revoked, malformed, or missing access token, **When** a client calls a protected endpoint, **Then** the system returns a standardized `401` error contract and does not expose protected data.
5. **Given** an authenticated user with valid tokens, **When** they sign out, **Then** the access token is invalidated for its remaining lifetime, the refresh token/session is invalidated, and subsequent protected or refresh attempts using those tokens fail with standardized `401`.
6. **Given** a client exceeds the allowed authentication attempt or sensitive-auth request threshold, **When** further attempts are made within the limit window, **Then** the system returns a standardized `429` error contract with retry guidance and does not reveal whether credentials were otherwise valid.

---

### User Story 2 - Dynamic DB-Driven Permission Enforcement (Priority: P1)

As a Super Admin, I need roles and permissions to be loaded from the canonical database state and enforced at runtime so that granting or revoking a permission through the Roles & Permissions UI immediately changes what I can do, without code changes or redeploys.

**Why this priority**: The permission model is the control plane for every governed module. If permissions are hardcoded, stale, or not immediately enforced, UI toggles become misleading and privileged operations become unsafe.

**Independent Test**: Can be fully tested by signing in as Super Admin, toggling a specific resource/action permission in Settings -> Roles & Permissions, then immediately retrying the corresponding API mutation and UI action; success/failure must match the current DB permission state.

**Acceptance Scenarios**:

1. **Given** the logged-in Super Admin has an action permission (`CREATE`, `READ`, `VIEW`, `UPDATE`, or `DELETE`) for a governed resource in the active DB role matrix, **When** they perform the corresponding action via UI or API, **Then** the operation succeeds and the observable result reflects the authorized mutation or read. The same per-action success outcome MUST hold for each of the five actions across governed resources, and the UI action MUST be visible/enabled after permission refresh.
2. **Given** the logged-in Super Admin has a permission removed/toggled off in DB or via the Roles & Permissions UI, **When** they attempt the corresponding API operation, **Then** the backend returns standardized `403 Forbidden` and no mutation occurs.
3. **Given** the same permission was removed, **When** the Super Admin views or interacts with the frontend, **Then** the affected action is hidden, disabled, or blocked with safe denial behavior immediately after permission refresh, without requiring code change or redeploy.
4. **Given** the system evaluates permissions for `CREATE`, `READ`, `VIEW`, `UPDATE`, and `DELETE` across governed resources, **When** authorization is resolved, **Then** decisions are based on active DB role/permission mappings and effective user assignments, not hardcoded role names or static frontend-only rules.

---

### User Story 3 - Super Admin Full-Stack Governance Across Modules (Priority: P1)

As a Super Admin, I need exclusive, permission-aware governance across churches/sub-churches, members, announcements, roles/permissions, and my profile/security controls so that I can operate the platform safely with auditable boundaries.

**Why this priority**: These are the core governance modules exposed by the platform. They must be verified against active DB permissions and Super Admin safeguards.

**Independent Test**: Can be fully tested by exercising each module as Super Admin with required permissions, then removing relevant permissions or using non-super-admin actors to confirm API/UI denial and audit behavior.

**Acceptance Scenarios**:

1. **Given** an active Super Admin account, **When** they sign in, **Then** the system issues a valid session, resolves effective DB permissions, and preserves the session across permitted reload/restart flows.
2. **Given** an authenticated Super Admin with active `CHURCH` permissions, **When** they create/update/suspend/reactivate/review a parent church or sub-church, **Then** the change is applied only when allowed, sub-church scope/inheritance rules are enforced, and an audit event is recorded.
3. **Given** an authenticated Super Admin with active `MEMBERS` permissions, **When** they manage baptised and non-baptised members, **Then** list/filter/status transitions and mutations are enforced against active DB permissions and member state rules.
4. **Given** an authenticated Super Admin with active `ANNOUNCEMENTS` permissions, **When** they create, view/read, update, or delete announcements, **Then** operations and church/sub-church visibility scoping follow active DB permissions.
5. **Given** an authenticated Super Admin with active `ROLES`/`PERMISSIONS`/`SETTINGS` permissions, **When** they edit role matrices, role protection controls, or system settings, **Then** changes propagate at runtime, are audited, and self-lockout/last-Super-Admin safeguards prevent unrecoverable governance states.
6. **Given** an authenticated Super Admin, **When** they view/update their profile and security controls (password change, session/token invalidation), **Then** the system enforces required permission/policy checks, invalidates affected sessions as specified, and records audit events.
7. **Given** a non-super-admin or unauthenticated user, **When** they attempt a Super Admin/governed API endpoint or UI route/action, **Then** the API returns standardized `401` (not authenticated/eligible) or `403` (authenticated but unauthorized) as appropriate, the UI applies the safe-denial behavior in CL-021, and no privileged mutation occurs.

---

### User Story 4 - Governance Gap Audit & Performance Verification (Priority: P2)

As a security and platform reviewer, I need a documented audit of dynamic permission enforcement, module coverage, and auth/permission latency so that missing protections and slow DB-driven authorization paths are visible and actionable.

**Why this priority**: Dynamic DB authorization can introduce unguarded endpoints, stale caches, or slow lookups. A gap and latency audit prevents false confidence.

**Independent Test**: Can be fully tested by reviewing the gap analysis against inspected code surfaces and by executing timed verification scenarios for auth endpoints, permission resolution, mutations, and UI transitions.

**Acceptance Scenarios**:

1. **Given** the current backend endpoints, DB seeders/migrations, permission services, and frontend routes, **When** they are audited against the dynamic 5-action model, **Then** the specification documents gaps with evidence, risk, severity, and recommendation.
2. **Given** auth and permission-sensitive operations, **When** timed verification runs, **Then** results are evaluated against explicit latency budgets and slow DB permission lookups/N+1 patterns are flagged.
3. **Given** an endpoint or route that appears protected, **When** audited, **Then** the result distinguishes true enforcement, partial enforcement, stale/hardcoded enforcement, and unguarded/overly permissive access.

---

### Edge Cases

- What happens when a refresh token is presented after logout, after access-token revocation, after expiry, or after rotation has already replaced it? Required deterministic outcomes: logout/revocation → `401 AUTH_INVALID_REFRESH_TOKEN`; expiry → `401 AUTH_REFRESH_EXPIRED`; a rotated/replayed token → `401 AUTH_REFRESH_REUSE_DETECTED` with whole-family revocation and audit (CL-042).
- How does the system handle concurrent refresh requests using the same refresh token during rotation? Rotation MUST be serialized per token so exactly one request succeeds; all others return `401 AUTH_REFRESH_REUSE_DETECTED` and the family is revoked (CL-042).
- What happens when a sign-in attempt targets a disabled, locked, suspended, or deleted account? Sign-in and refresh MUST be denied with `401 AUTH_ACCOUNT_NOT_ELIGIBLE`; existing access tokens MUST be rejected on next use; responses MUST not reveal account state to unauthenticated callers (CL-043).
- How does the system respond when authentication rate limits are exceeded from the same user, IP, device, or distributed source?
- What happens when a Super Admin attempts to remove their own Super Admin role, disable their own account, demote/suspend a secondary Super Admin, or target the canonical Root Super Admin/last remaining Super Admin? Secondary Super Admin incident-response changes require step-up confirmation and audit logging (CL-017); Root Super Admin or last-Super-Admin removal attempts are blocked with `403 ROOT_SUPER_ADMIN_IMMUTABLE` or `403 LAST_SUPER_ADMIN_PROTECTED` and a security alert, with no state change (CL-044).
- How does the system handle privilege changes for a user with an active session? Effective permissions MUST refresh immediately in-session, and governance-critical changes MUST cut off access via permission-epoch increment plus refresh-family revocation; no stale cache may authorize a subsequent request (CL-006).
- What happens when an organization/tenant is suspended while users belonging to it are signed in or attempting sign-in? Active tenant-scoped sessions MUST be cut off immediately (CL-006) and new tenant-scoped sign-ins/refreshes MUST be denied with `401 AUTH_ACCOUNT_NOT_ELIGIBLE` without disclosing tenant existence (CL-043).
- How does the system handle audit log inspection requests when audit storage is unavailable or incomplete? Governance mutations MUST fail closed if their audit record cannot be durably written; inspection MUST return a standardized error or explicit partial-result indicator, never fabricated or silently truncated success (CL-046).
- What happens when a frontend route is hidden but the corresponding API endpoint is directly called by a non-super-admin user? The backend MUST still return `401`/`403`; UI hiding is never authorization (CL-021).
- How does the system handle malformed tokens, missing claims, unsupported token type, or tokens signed with unexpected keys?
- What happens when a permission is toggled off in the DB/UI while a Super Admin is mid-session or has stale frontend permission state? The system must apply the change immediately in-session, cut off affected active access immediately, and block any subsequent action/UI operation (CL-006, CL-021).
- How does the system handle sub-church permission scoping when a user has `CHURCH` permission at parent scope but not for a specific sub-church context (or vice versa)? The system must deny the sub-church action unless the user has explicit permission assigned for that sub-church scope.
- What happens when a role is locked/protected but an admin attempts to edit/delete it, or when role matrix edits would remove required governance permissions? Protected-role edits MUST be denied with `403` and audited; edits that would remove required governance permissions MUST be rejected before mutation, consistent with CL-044.
- How does the system handle baptised vs. non-baptised member status transitions when the actor lacks `UPDATE` or specific workflow permission?
- What happens when DB permission lookup latency spikes or an N+1 query occurs during authorization for high-frequency endpoints?

## Requirements *(mandatory)*

### Functional Requirements

#### Authentication, Session, and Error Contracts

- **FR-001**: The system MUST validate sign-in credentials against authoritative user identity state and reject invalid, missing, or malformed credential submissions without creating a session. Account-state and tenant-state outcomes (including `DISABLED`, `LOCKED`, `SUSPENDED`, `DELETED`, and tenant suspension) MUST follow CL-043, with no account-state disclosure to unauthenticated callers.
- **FR-002**: The system MUST issue an access token and refresh token/session artifact only after successful authentication and authorization-context resolution for an eligible active account.
- **FR-003**: The system MUST define and enforce token/session lifetimes, including access-token expiry and refresh-token/session expiry. Defaults: access token TTL = 15 minutes, refresh token/session TTL = 7 days (configurable per environment); expired tokens MUST be rejected with standardized `401` and never extended silently.
- **FR-004**: The system MUST support refresh-token rotation or equivalent one-time-use refresh protection so that a refresh token cannot be reused indefinitely after rotation, logout, or revocation. Concurrent and replay presentations MUST follow the deterministic outcomes in CL-042: at most one rotation succeeds per token value, rotation is serialized per token, reuse revokes the whole family, and no double issuance is permitted.
- **FR-005**: The system MUST invalidate refresh tokens/sessions on logout and MUST invalidate or reject access tokens for their remaining lifetime according to the revocation strategy. The same immediate-cutoff revocation strategy MUST apply to governance-critical permission/role revocations and account-state changes, with the triggers, timing, mechanisms, and failure behavior defined in CL-006; the exhaustive trigger list is CL-056 and the observable bounds/fallback are CL-059.
- **FR-006**: The system MUST protect all non-public endpoints with authentication checks and return a standardized `401` response for missing, expired, malformed, revoked, or otherwise invalid authentication.
- **FR-007**: The system MUST enforce authorization checks for privileged endpoints and return a standardized `403` response when an authenticated actor lacks required privilege.
- **FR-008**: The system MUST return a standardized `400` response for invalid request syntax, missing required fields, or request validation failures on authentication and governance endpoints.
- **FR-009**: The system MUST apply rate limiting or equivalent abuse protection to sensitive authentication endpoints and return a standardized `429` response when limits are exceeded. Default configurable thresholds: sign-in = 5 attempts / username+IP / 15 min; refresh = 30 requests / IP / 15 min; password-reset/request-OTP = 3 requests / IP / 15 min; step-up/sensitive governance mutations = 10 requests / user+IP / 15 min. Limits MUST be externalized via config, enforced via Redis token bucket/counter with in-memory fail-safe fallback for local/test only, and responses MUST include `Retry-After` and `details.retryAfterSeconds`.
- **FR-010**: The standardized error contract for `400`, `401`, `403`, and `429` MUST include machine-readable error identity, human-readable message, timestamp, request/correlation identifier where available, and relevant retry/validation details without leaking secrets or sensitive internal state. The exact envelope fields, required semantics, and status/code mapping are defined in CL-014 and MUST be identical across auth and governance services.
- **FR-011**: The system MUST ensure authentication and governance responses do not disclose whether a username, phone number, account state, or token identifier exists beyond what is necessary for the standardized contract. Non-enumeration and the account/tenant-state outcome matrix are defined in CL-043.

#### Canonical Seeder & DB Role/Permission Baseline

- **FR-012**: The system MUST inspect existing user, role, and permission seeders/migrations and the current database state updated via Settings -> Roles & Permissions UI, export that live DB snapshot once as the authoritative baseline, and codify it into idempotent seed/migration definitions. After baseline capture, future role/permission/user baseline changes MUST be maintained only through reviewed seed/migration updates so the canonical seed baseline remains reproducible. The one-time capture boundary, approval mechanism, content-hash reconciliation, and drift handling are defined in CL-053.
- **FR-013**: The canonical seed baseline MUST include the current role set (including `SUPER ADMIN`, `CHURCH ADMIN`, `PASTOR`, `ELDER`, and any other active DB roles) and their 5-action permission mappings (`CREATE`, `READ`, `VIEW`, `UPDATE`, `DELETE`) across all governed resources.
- **FR-014**: The seeder MUST be idempotent so subsequent startups and test runs reliably initialize or reconcile to the exact updated role and permission matrix without duplicate records, unintended privilege drift, or destructive loss of required governance roles.

#### Dynamic Content-Driven Permission Evaluation

- **FR-015**: The system MUST load roles and 5-action permission dimensions (`CREATE`, `READ`, `VIEW`, `UPDATE`, `DELETE`) from the active DB state at runtime for authorization decisions; permission evaluation MUST NOT be hardcoded in backend business logic or frontend-only guards.
- **FR-016**: When a permission is granted in DB/UI for the logged-in Super Admin, the corresponding operation MUST succeed if otherwise valid; when a permission is removed/toggled off in DB or via the Roles & Permissions UI, the backend MUST immediately enforce `403 Forbidden` and the frontend MUST immediately restrict/hide/disable the action without requiring code change or redeploy.
- **FR-017**: The permission model MUST cover governed resources including `CHURCH`, `MEMBERS`, `ANNOUNCEMENTS`, `ROLES`, `PERMISSIONS`, `SETTINGS`, `PASTORS`, `DEACONS`, `ELDERS`, and `PROJECTS`, and MUST define how resource/action aliases used by API/UI map to canonical DB permissions. The canonical `RESOURCE:ACTION` grammar, recognized aliases, deterministic resolution, conflict precedence, and no-hardcoded-UI rules are defined in CL-057.
- **FR-018**: The system MUST define a permission-refresh/propagation behavior so active sessions receive updated effective permissions immediately in-session, including already-open pages/actions. When permissions/roles are revoked or governance-critical account state changes, the system MUST immediately cut off active access by revoking/expiring affected sessions or tokens; stale permission caches MUST NOT authorize any request after revocation. The complete trigger list, epoch/refresh-revocation mechanism, UI obligations, and fail-closed behavior are defined in CL-006; the exhaustive trigger enumeration is CL-056 and the technical feasibility bounds/fallback are CL-059.

#### Domain Modules Evaluated Against Active DB Permissions

- **FR-019**: The system MUST allow Super Admin users to authenticate through the same secure sign-in lifecycle while receiving Super Admin authorization context and effective DB permissions required for governance actions.
- **FR-020**: The system MUST persist Super Admin sessions according to secure token/session rules while preserving Super Admin authorization boundaries and effective permission checks on every protected request.
- **FR-021**: Churches & Sub-Churches (organization/tenant lifecycle mapping): The system MUST enforce active `CHURCH` permissions for parent church and sub-church create/read/view/update/delete/lifecycle operations. **Domain mapping**: `Church`/tenant entity (`churches`) with `id` PK, `parent_church_id` FK nullable, `name` string, `status` enum `ACTIVE,SUSPENDED,INACTIVE,ARCHIVED`, `type` `PARENT,SUB_CHURCH`. APIs: `/api/v1/churches`, `/api/v1/churches/{id}`, `/api/v1/churches/{id}/status`, `/api/v1/churches/{id}/sub-churches` (or equivalent) in `src/api/api-service`. UI: `src/web/src/pages/Churches.tsx`, `src/web/src/pages/ChurchDetail.tsx`. Allowed status transitions: `ACTIVE<->SUSPENDED`, `ACTIVE->INACTIVE`, `SUSPENDED->ACTIVE|INACTIVE`, `INACTIVE->ARCHIVED`; `ARCHIVED` is read-only unless explicit restore policy is approved. Tenant suspension MUST block new sign-ins for tenant-scoped users and trigger immediate session/token cutoff for active tenant-scoped sessions (FR-005). Sub-church permissions are explicit per scope: permissions apply only to the specific church/sub-church where assigned and do not automatically inherit from a parent church.
- **FR-022**: Members (Baptised & Non-Baptised): The system MUST enforce active `MEMBERS` permissions for member workflows, including baptised vs. non-baptised filtering/status transitions and mutations, and MUST prevent unauthorized state transitions. **Domain mapping**: `Member`/`members` with `church_id`, `is_baptised`, and optional `baptism_record_id`; APIs `/api/v1/members`, `/api/v1/members/church-members/{churchId}`, `/api/v1/members/search`, `/api/v1/members/{id}` in `src/api/api-service`; UI `src/web/src/pages/Members.tsx`. **Filtering**: list/church-list/search endpoints MUST accept `baptised=true|false` and apply the predicate server-side before pagination; non-super-admin list results MUST be constrained to the caller's explicit church scope. **Transitions**: `false -> true` MUST require a complete baptism record (positive serial number, non-future baptism date, worship center, bible verse, baptised by); `true -> false` MUST clear the linked baptism record; invalid transitions MUST be rejected before any field mutation. **Authorization**: every mutation MUST require the active `MEMBERS` action permission (e.g. `MEMBERS:UPDATE`) and church scope; unauthorized or out-of-scope mutations MUST return `403 Forbidden` without persisting a partial state change.
- **FR-023**: Announcements: The system MUST enforce active `ANNOUNCEMENTS` permissions for creation, viewing/reading, updating, deleting, and church/sub-church visibility scoping.
- **FR-024**: Roles & Permissions Management: The system MUST enforce active `ROLES`/`PERMISSIONS`/`SETTINGS` permissions for editing role matrices across `CREATE`, `READ`, `VIEW`, `UPDATE`, `DELETE`, role lock/protection controls, and runtime propagation of permission changes. Protected-role identity/lifecycle controls versus routine matrix editing, guard precedence, and self-lockout resolution are defined in CL-058.
- **FR-025**: Super Admin Profile Page: The system MUST enforce permission/policy checks for viewing/updating personal info and security controls (password change, session/token invalidation), and MUST invalidate affected sessions/tokens when security-sensitive profile changes require it.
- **FR-026**: The system MUST provide Super Admin-only organization/tenant lifecycle management capabilities, including creation, update, suspension, reactivation, status visibility, and lifecycle governance. **Explicit mapped alias**: in the current platform, FR-026 is fulfilled by FR-021 Church/Sub-Church tenant lifecycle (same `churches`/`user_church_scopes` domain, `CHURCH:*` permissions, lifecycle transitions, audit events, and suspension cutoff behavior). No separate tenant entity/endpoint set is introduced unless approved; any future non-church tenant type MUST reuse this lifecycle contract and be mapped by an approved follow-up spec.
- **FR-027**: The system MUST provide Super Admin-only user management capabilities, including listing/viewing users, provisioning authorized accounts, assigning/revoking roles and direct permissions as policy allows, disabling/enabling/reactivating accounts, and safeguard checks. **Domain mapping**: `UserAccount` (`users`/roles/user_permissions) in `src/api/auth`; APIs `/api/v1/users`, `/api/v1/users/{id}`, `/api/v1/users/{id}/status`, `/api/v1/users/{id}/roles` (or equivalent) in auth/governance service; UI `src/web/src/pages/Admins.tsx` or Settings Admin Users section. All mutations require server-side RBAC, audit logging, and immediate cutoff when governance-critical (FR-005/FR-018).
- **FR-028**: The system MUST provide Super Admin-only system configuration management and audit log inspection capabilities, with read access scoped to authorized governance actors. **Domain mapping**: `SystemConfiguration` (`system_configurations`: `id`, `key`, `value`, `scope`, `description`, `updated_by`, `updated_at`, version/optimistic lock as needed) and `AuditLog` (`audit_log`) in governed backend service; APIs `/api/v1/system-configurations`, `/api/v1/system-configurations/{key}` (or id), `/api/v1/audit-logs`; UI `src/web/src/pages/Settings.tsx` configuration section and `AuditLogs` view/section. Configuration changes and audit-log access MUST be RBAC-enforced, audited, redacted where sensitive, and paginated.

#### Governance Safeguards & Auditability

- **FR-029**: The system MUST prevent governance actions that would create an unrecoverable platform state. Any active Super Admin MAY suspend, demote, or remove a secondary Super Admin for incident response only after step-up password confirmation, and the action MUST record a security audit event. No actor (including the Root Super Admin or any peer Super Admin) may delete, disable, or demote the canonical/seeded Root Super Admin, or reduce the active Super Admin count below 1, through API/UI; such attempts MUST return standardized `403 Forbidden`, MUST NOT mutate state, and MUST log a security alert. Root Super Admin recovery is restricted to server/DB seeder/bootstrap procedures. The canonical Root Super Admin identity and distinguishing rules are defined in CL-016; step-up confirmation semantics (when required, success criteria, single-use, expiry/failure) are defined in CL-017; the last/root Super Admin edge-case matrix is defined in CL-044; naming reconciliation is defined in CL-055; and protected-role/self-lockout conflict resolution is defined in CL-058.
- **FR-030**: The system MUST record audit events for privileged governance actions, including authentication/session security events where applicable, organization/tenant lifecycle changes, user governance changes, role/permission changes, system configuration changes, and security-sensitive profile/session changes. Audit durability, fail-closed behavior when storage is unavailable, partial-read handling, traceability fields, and redaction requirements are defined in CL-046.
- **FR-031**: The system MUST enforce RBAC boundaries server-side for every governed capability; UI route hiding or client-side checks MUST NOT be treated as sufficient authorization.
- **FR-032**: The frontend MUST restrict governed routes/actions to authorized users based on effective DB permissions and provide safe denial behavior for unauthorized authenticated users. The observable behavior for `401` versus `403`, direct-URL access, hidden-but-called actions, and permission-refresh transitions is defined in CL-021.

#### Latency & Performance Verification

- **FR-033**: Verification MUST include explicit response-time/latency assertions for backend auth endpoints (sign-in, refresh, sign-out, password/session-sensitive operations), dynamic permission resolution, and permission-gated API mutations. Measurement: controlled CI/local baseline, 1 warmup run excluded, >=20 measured samples per endpoint/flow, report p50/p95/max; p95 budgets per SC-007.
- **FR-034**: Verification MUST include explicit latency/assertions for frontend UI transitions affected by permission checks (route guard resolution, action visibility/disablement after permission change, and module page load for governed views). Measurement: Playwright timing/assertion over >=20 runs or >=10 CI runs with documented baseline; propagation/action-visibility <=2s p95.
- **FR-035**: Verification MUST detect or flag slow DB permission lookups and N+1 query patterns in permission resolution and governed list/mutation flows; findings MUST be recorded in gap analysis when thresholds are exceeded or query patterns are inefficient. Harness: datasource-proxy/Hibernate statistics in integration profile with max-query-count thresholds per endpoint (defined in plan/tests), fail or gap-log on exceedance.

#### Gap Analysis Deliverable

- **FR-036**: The specification MUST include an "Identified Gaps & Recommendations" section that documents missing or incomplete dynamic 5-action permission checks, unguarded endpoints, sub-church permission scoping gaps, stale-permission propagation gaps, missing Super Admin safeguards, and latency/performance risks, with evidence, risk, severity, and recommendation.

### Key Entities *(include if feature involves data)*

- **User Account**: Identity record used for authentication; includes credential verifier, account status (`ACTIVE`, `DISABLED`, `LOCKED`, `SUSPENDED`, `DELETED`), organization/tenant association, assigned roles/permissions, permission epoch, and governance flags. The canonical Root Super Admin is the single seeded account with `username = "super-admin"` and `rootSuperAdmin = true` (`is_root_super_admin`); secondary Super Admins hold the `SUPER_ADMIN` role with `rootSuperAdmin = false`. Root identity, uniqueness, immutability, and recovery rules are defined in CL-016.
- **Authentication Session / Refresh Token**: Server-tracked refresh/session artifact tied to a user and token identifier; includes issuance time, expiry, family identifier, rotation/revocation state (`ROTATED`, `LOGOUT`, `REUSE_DETECTED`, `EXPIRED`, governance reason), replacement linkage (`replaced_by_jti`), and invalidation reason. Concurrent/replay behavior follows CL-042.
- **Access Token**: Short-lived authorization credential presented to protected endpoints; includes subject, authorization claims, expiry, and token identifier used for revocation checks.
- **Role**: Named governance role (e.g., `SUPER ADMIN`, `CHURCH ADMIN`, `PASTOR`, `ELDER`) with active/inactive state, protection/lock metadata, and assigned permission set. Canonical role key is `SUPER_ADMIN`; `SUPER ADMIN` is a display label, and Root Super Admin is a flag rather than a role (CL-055).
- **Permission**: Canonical action-resource capability using 5-action model (`CREATE`, `READ`, `VIEW`, `UPDATE`, `DELETE`) scoped to governed resources (`CHURCH`, `MEMBERS`, `ANNOUNCEMENTS`, `ROLES`, `PERMISSIONS`, `SETTINGS`, `PASTORS`, `DEACONS`, `ELDERS`, `PROJECTS`).
- **Role-Permission Matrix**: Effective mapping of roles to permission actions/resources; canonical seed baseline and runtime authorization source.
- **Organization / Tenant (Church / Sub-Church)**: Managed organizational unit with lifecycle state (active, suspended, inactive/archived as defined), parent/sub-church relationship, and scoped visibility/governance rules.
- **Member Record**: Person record with membership/baptism state (baptised/non-baptised), church/sub-church association, and governed mutation history.
- **Announcement**: Communication record with content, publication/update state, author/actor metadata, and church/sub-church visibility scope.
- **System Configuration**: Governance-controlled setting affecting platform behavior; includes key, value, scope, last changed metadata, and audit trace.
- **Audit Log Entry**: Immutable or append-only governance record capturing actor, action, target, outcome, reason code, timestamp, correlation/request context, and relevant before/after metadata where safe. Durability, fail-closed behavior, partial-read handling, and redaction rules are defined in CL-046.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% of defined authentication lifecycle scenarios (valid sign-in, invalid credentials, refresh, refresh reuse/revocation, logout invalidation, expired/invalid token access) pass automated verification with the expected outcome, including concurrent duplicate refresh presentations where exactly one rotation succeeds and the rest return `401` (CL-042).
- **SC-002**: 100% of authentication and governance error scenarios covered by this spec return the standardized contract for `400`, `401`, `403`, or `429` as applicable, using the CL-014 envelope fields and status/code mapping, with no secret leakage.
- **SC-003**: 100% of in-scope governed endpoints and UI actions enforce active DB permissions for `CREATE`, `READ`, `VIEW`, `UPDATE`, `DELETE`; permission revocation causes backend `403` and frontend restriction without redeploy.
- **SC-004**: The canonical seeder is idempotent and reproducibly initializes the exact current DB role/permission/user baseline across repeated startup/test runs with no drift.
- **SC-005**: 100% of privileged governance mutations covered by this spec produce an audit log record containing actor, action, target, timestamp, and outcome, and no privileged mutation is reported successful when its audit record cannot be durably persisted (CL-046).
- **SC-006**: 100% of identified Super Admin-only/gov-guarded endpoints and UI routes deny access to unauthenticated and unauthorized actors in verification tests.
- **SC-007**: Auth and permission-sensitive verification scenarios meet explicit latency budgets: p95 <= 500 ms for sign-in/refresh/sign-out in test environment baseline, p95 <= 300 ms for permission-gated API mutations/reads excluding external dependencies, and <= 2 s for immediate in-session UI permission propagation/action-visibility updates after a role/permission change; any exceedance is documented as a gap with evidence. Measurement environment and comparability bounds are defined in CL-054.
- **SC-008**: Reviewers can trace every identified governance/permission/latency gap in this specification to a concrete inspected code surface and a recommended remediation action. The ID grammar, required bidirectional links, and sign-off rule are defined in CL-060.

## Assumptions

- ENGR-002 remained unchanged at specification time; this specification closes backend verification and governance gaps and may reference ENGR-002 behavior without modifying its scope. **Superseded 2026-11-28:** ENGR-002 files were updated by explicit user direction.
- "Super Admin" corresponds to the existing highest-privilege governance role concept in the platform (`SUPER_ADMIN` / `SUPER ADMIN`) unless product governance defines an equivalent replacement. Canonical key versus display-label reconciliation, aliases, and the Root Super Admin flag distinction are defined in CL-055.
- The current web client is the primary UI in scope; mobile-specific behavior is out of scope except where shared backend contracts are affected.
- Organization/tenant lifecycle management maps to church/sub-church governance in the current domain; where entities/endpoints are incomplete, the gap analysis must document the missing capability and implementation plan must resolve it.
- Audit log inspection means authorized read access to security/governance audit records; immutable external audit storage is desirable but not assumed unless already present.
- Rate limiting may be implemented at service or edge layer, but externally observable `429` contract and enforcement behavior are in scope.
- The "current DB state updated via Settings -> Roles & Permissions UI" is the authoritative source for the initial canonical baseline capture; after that one-time export/codification, reviewed seed/migration updates are the authoritative mechanism for future baseline evolution. Capture artifact, approval, content hash, and drift reconciliation are defined in CL-053.
- Latency budgets are verification baselines for local/CI test environments and should be calibrated during implementation if environment characteristics differ; regressions beyond budget require gap/remediation tracking. The environment profile, sample protocol, comparability rule, and regression threshold are defined in CL-054.

## Identified Gaps & Recommendations *(mandatory)*

| ID | Surface | Current Behavior (Evidence) | Risk | Severity | Recommendation |
|---|---|---|---|---|---|
| GAP-001 | Auth error contracts | `AuthEntryPoint.commence` returns `sendError(401, "Error: Unauthorized!")`; auth `GlobalExceptionHandler` only handles `MethodArgumentNotValidException` and returns plain `String` body; api-service uses `ErrorResponse` but auth service does not consistently use a structured contract. | Clients receive inconsistent error shapes; 401/403/429 cannot be reliably handled; security observability is weak. | Critical | Define a single structured error contract for auth and governance services, map 400/401/403/429 consistently, include correlation/timestamp/error code, and add contract tests. |
| GAP-002 | Invalid credential handling | `AuthController.authenticateUser` delegates to `AuthenticationManager`; no explicit mapping for `BadCredentialsException`/disabled/locked cases in auth exception handler. | Invalid credentials may surface as generic 500/undescribed failures; error contract and security semantics are ambiguous. | Critical | Map authentication failures to standardized `401` (or policy-defined account-state code) without credential enumeration; add negative integration tests. |
| GAP-003 | Refresh rotation/reuse protection | `RefreshTokenServiceImpl.getRefreshToken` finds token, checks expiry, issues new access token via `jwtUtil.generateToken(username)` but does not rotate refresh token, persist rotated state, detect reuse, or revoke old token; response returns only `refreshToken` field name while carrying access token. | Refresh token reuse and stolen-token replay risk; contract mismatch breaks clients and verification. | Critical | Implement rotation with one-time-use refresh tokens, persist replacement/revocation metadata, reject reuse, and align response contract with client expectations; add concurrency/replay tests. **Requirement clarified (2026-11-30)**: CL-042 mandates per-token serialization and deterministic outcomes (one success, reuse revokes the family, no double issuance). |
| GAP-004 | Logout invalidation completeness | `AuthServiceImpl.logOutUser` blacklists access token JTI best-effort and deletes refresh token row; on blacklist failure it logs warning and continues. | Logout may appear successful while access token remains usable until expiry. | High | Make revocation failures explicit per policy, return auditable failure or retry-safe compensation, and verify post-logout token rejection in integration/E2E tests. |
| GAP-005 | Rate limiting / 429 | No rate limiting/filter/interceptor for auth endpoints found in `src/api/auth` or `src/api/api-service`; no `429` handling. | Credential stuffing, OTP abuse, and brute-force attempts are not consistently throttled. | Critical | Add rate limiting for sign-in, refresh, password reset request/confirm, and sensitive governance endpoints; return standardized `429` with retry metadata. |
| GAP-006 | Role endpoint exposure | `WebSecurityConfig` in auth service permits `/api/v1/roles/**` (`permitAll`) while `RoleController` also has method-level `@PreAuthorize`. | Misconfiguration can expose role-management endpoints if method security is bypassed/misconfigured; defense-in-depth is weak. | Critical | Remove overly permissive route match, require authentication by default, and enforce explicit Super Admin/governance authorities server-side. |
| GAP-007 | Auth service authorization model | `RoleController` uses `can_view_roles`/`can_read_roles`/`can_update_roles`/`can_delete_role`; no `SUPER_ADMIN` authority checks. | Fine-grained permissions may be granted to unintended roles; no explicit Super Admin governance boundary. | High | Define Super Admin governance policy: either require `SUPER_ADMIN` for governance endpoints or formally document and test delegated permission model with least privilege. |
| GAP-008 | Super Admin lifecycle governance endpoints | No tenant/organization lifecycle, suspension, system configuration, audit-log inspection, or Super Admin user-management controllers found in inspected API modules. | Spec-required Super Admin capabilities are missing/incomplete; governance cannot be operated end-to-end. | Critical | Add dedicated governance APIs with RBAC, audit logging, pagination/filtering, and contract tests; document migration/compatibility impacts. |
| GAP-009 | Self-lockout / last Super Admin protection | No checks found preventing removal/disablement/demotion of last active Super Admin. | Platform can become irrecoverable, requiring manual database intervention. | High | Add domain invariant checks before role revocation, suspension, deletion, or privilege downgrade; cover with unit/integration tests. **Requirement clarified (2026-11-30)**: CL-058 resolves protected-role/self-lockout conflicts and guard precedence. |
| GAP-010 | Audit logging for privilege/governance changes | `Auditable` base classes exist, but no audit-log inspection endpoint and no evidence of comprehensive security/governance audit events for role/permission/config changes. | Privileged actions lack traceability and incident response evidence. | High | Implement audit event model/store, emit events for auth and governance mutations, provide authorized read/query API, and redact sensitive fields. **Requirement clarified (2026-11-30)**: CL-046 defines fail-closed behavior, partial-read handling, traceability fields, and redaction. |
| GAP-011 | Frontend Super Admin boundary | Web routes are guarded by `ProtectedRoute`/`PermissionRoute` permission strings; there is no explicit Super Admin route guard or dedicated governance area. `PermissionRoute` redirects unauthorized users to dashboard with toast but does not model 401 vs 403 consistently. | Unauthorized users may discover route existence; privileged governance UX may be inconsistently protected. | Medium | Add explicit Super Admin route guard, align UI denial behavior with API 401/403 semantics, and add E2E tests for direct URL access and hidden-action protection. **Requirement clarified (2026-11-30)**: CL-021 defines observable safe-denial behavior for `401` versus `403`, direct URLs, and hidden-but-called actions. |
| GAP-012 | Dashboard/ungoverned endpoints | `DashboardController.getCounters` has no `@PreAuthorize` and class has no explicit authority guard; security config requires authentication but not fine-grained authorization. | Authenticated low-privilege users may access data beyond intended scope. | Medium | Review all controllers for least-privilege authorization, add explicit authority/role guards, and maintain an endpoint authorization matrix. |
| GAP-013 | Auth endpoint response contract mismatch | `AuthController` returns `SignInResponse {token, refreshToken}`, `register` returns `Boolean`, `sign-out` returns `Boolean`; web `api.ts` expects different shapes (`accessToken`, `refreshToken`, `tokenType`, `expiresIn`, `data.message`). | Client/server contract drift causes fragile auth flows and complicates verification. | High | Publish versioned auth contracts, add contract tests against web/mobile consumers, and provide compatibility adapters during migration. |
| GAP-014 | Session revocation on privilege change | No evidence that role/permission revocation, account suspension, or tenant suspension invalidates active sessions/tokens. | Demoted or suspended users may retain access until token expiry. | High | Define revocation policy (immediate blacklist, token versioning, or session invalidation) and enforce on governance changes with tests. **Requirement clarified (2026-11-30)**: CL-006 defines triggers, epoch increment, refresh-family revocation, UI obligations, and fail-closed cutoff behavior. |
| GAP-015 | Seeder drift from current DB role/permission state | `Seeder.java` seeds roles/permissions/users, but it is not verified to mirror the exact current DB state updated through Settings -> Roles & Permissions UI; no evidence of idempotent reconciliation to a canonical exported matrix. | Environments/tests may initialize with stale or incorrect permissions, causing false positives/negatives and privilege drift. | Critical | Inspect current DB state and seeder/migrations; generate canonical idempotent seed baseline for users/roles/5-action permission mappings; add startup/test idempotency verification. |
| GAP-016 | Hardcoded/static permission evaluation | Frontend `Settings.tsx` contains hardcoded `permissionGroups` and action model; backend authorization uses mixed `@PreAuthorize` authority strings and role-name checks in places. | Permission toggles may not reflect true runtime enforcement; code changes/redeploys may be required for policy updates. | Critical | Move permission definitions and effective-permission resolution to DB-driven runtime model; map UI/API actions to canonical permission keys; add tests proving no-redeploy runtime enforcement. **Requirement clarified (2026-11-30)**: CL-057 defines canonical `RESOURCE:ACTION` keys, alias resolution, conflict precedence, and the prohibition on hardcoded UI authorization. |
| GAP-017 | Sub-church permission scoping | Church endpoints enforce coarse `can_*_church` authorities; no explicit evidence of parent/sub-church scope inheritance rules in `ChurchController`/service contracts. | Users may gain or be denied access incorrectly across parent/sub-church boundaries. | High | Define and enforce sub-church scope model (inherit, explicit, or hybrid) in domain/service/API; add tests for parent/sub-church create/read/update/delete/suspend visibility. |
| GAP-018 | Baptised/non-baptised member workflow enforcement | Member endpoints use coarse `can_*_members` authorities; no explicit evidence in controller layer for baptised/non-baptised filtering/status-transition authorization rules. | Unauthorized member state transitions or visibility leaks may occur. | High | Model member baptism/status transitions as governed operations; enforce active `MEMBERS` action permissions and state rules server-side; add API/UI tests for baptised and non-baptised flows. **Remediation evidence**: `MemberController` and `MemberServiceImpl` now accept server-side `baptised` filters on list/church-list/search, constrain global listing to `SecurityUtils.getScopedChurchIds()`, centralize `BaptismStateRules` validation before mutation, clear or create the baptism record on valid transitions, and assert church scope in update/delete/register paths; `MemberServiceImplTest`, `MemberControllerTest`, `DeaconServiceImplTest`, and `GovernanceScopeLifecycleIntegrationTest` cover filtering, valid transitions, `403` denial, and unchanged state after rejection. |
| GAP-019 | Announcement visibility scoping | Announcement module not fully inspected in this pass; governance requires church/sub-church visibility scoping against active `ANNOUNCEMENTS` permissions. | Announcements may leak across church boundaries or allow unauthorized mutations. | High | Audit announcement endpoints/services/UI for 5-action checks and church/sub-church scope; add contract/integration/E2E coverage. |
| GAP-020 | Role lock/protection & self-lockout safeguards | No evidence of role lock/protection controls or last-Super-Admin/self-lockout invariant checks in role/user management paths. | Admins may lock system by deleting/demoting last Super Admin or editing protected roles. | Critical | Add protected-role metadata, invariant checks, and audited denial responses for unsafe governance mutations; cover with unit/integration tests. **Requirement clarified (2026-11-30)**: CL-058 defines the protected-role-versus-routine-edit matrix, guard precedence, and self-lockout resolution. |
| GAP-021 | Permission propagation latency/staleness | No explicit permission versioning/cache invalidation/refresh contract observed; frontend may hold stale permission state until reload/token refresh. | Revoked permissions may remain effective in UI or active sessions beyond acceptable window. | High | Define propagation SLA and mechanism (token claims version, permission fetch, cache invalidation); add timed tests for revocation propagation. **Requirement clarified (2026-11-30)**: CL-006 requires immediate next-request enforcement, permission-epoch invalidation, and refresh-family cutoff. |
| GAP-022 | Auth/permission latency & N+1 risk | No explicit latency budgets or query-count assertions for auth endpoints, permission resolution, or governed mutations; dynamic DB permission checks can introduce N+1 lookups. | Slow authorization paths degrade UX and can cause timeouts under load; regressions go unnoticed. | Medium | Add latency budgets, query-count/performance assertions, and profiling in CI for auth/permission-critical flows; optimize with bounded caching/batching where safe. |

## Dependencies

Each listed dependency MUST satisfy the validation expectation and fail-closed behavior in CL-052.

- Existing auth service endpoints in `src/api/auth/` and security filters/configuration.
- Existing JWT/security starter and token blacklist/repository infrastructure.
- Existing user/role/permission seeders, migrations, and DB state managed through Settings -> Roles & Permissions.
- Existing web authentication routes, guards, auth context, and governed module pages in `src/web/`.
- ENGR-002 web auth E2E verification baseline for non-overlapping coverage alignment.
- Audit/event storage capability for governance and security event traceability.
- Rate-limiting capability at service or edge layer with observable response metadata.
- Test environment capable of measuring API latency, UI transition timing, and query/query-count behavior.

## Scope Boundaries

### In Scope

- Backend authentication lifecycle verification for sign-in, refresh, logout, invalidation, protected access, and `400/401/403/429` error contracts.
- Canonical idempotent seeder synchronization for the exact current DB users/roles/5-action permission matrix.
- Dynamic DB-driven runtime permission evaluation and immediate propagation across API and web UI.
- Super Admin governance across churches/sub-churches, members (baptised/non-baptised), announcements, roles/permissions management, and Super Admin profile/security controls.
- Explicit latency/performance verification for auth endpoints, permission resolution, permission-gated mutations, and permission-driven UI transitions.
- Codebase audit and documented governance/permission/latency gaps and recommendations.

### Out of Scope

- Mobile-specific UX implementation details beyond shared backend contract impact.
- Redesign of unrelated business domains not required for Super Admin governance.
- Replacing the existing identity stack unless required by an approved follow-up decision.
- Production load/stress testing beyond targeted latency/regression verification for in-scope flows.

