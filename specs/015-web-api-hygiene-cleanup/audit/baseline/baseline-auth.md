# Baseline — auth service (S3)

**Feature**: `015-web-api-hygiene-cleanup` (task T004) | **Date**: 2026-12-06
**Service path**: `src/api/auth/` | **Owner**: Defensive-Security Reviewer
**Method**: Read-only scan of controllers, DTOs, `WebSecurityConfig`, `GlobalExceptionHandler`. No source file changed.
**Inventory reference**: `specs/015-web-api-hygiene-cleanup/audit/backend-inventory.md` §4.2, routes 7–33.
**Live probe target**: `http://127.0.0.1:81` (docker compose stack, 2026-12-06). Caller: E2E fixture admin `090000000001` (church-admin level, not super-admin). No credential or token value appears in this file.

## 1. Convention record (single documented convention for this service)

- **Request validation**: Jakarta `@Valid` on body DTOs. Failure returns `400 VALIDATION_ERROR` with `details.fieldErrors[]` (`field`, `message`).
- **Error body**: `ApiErrorResponse` with keys `timestamp, status, error, code, message, path, correlationId, details`. Every error carries `X-Correlation-ID`. Rate-limit denials (`429 RATE_LIMITED`) also carry `Retry-After`.
- **Auth model**: Filter chain permits `/api/v1/auth/**`, `/api/v1/roles/**`, `/api/v1/auth/first-login/**`, `/api/v1/auth/onboarding/**`, `/internal/**` before method security runs. All other paths require a valid JWT. Method security uses `hasAuthority('...')` strings in two alias styles (`DOMAIN:ACTION` and `can_verb_domain`). Internal paths additionally require a service token (`InternalServiceTokenFilter`).
- **Unauthenticated denial**: `401 AUTH_UNAUTHORIZED` ("Authentication required"). **Forbidden denial**: `403 AUTHZ_FORBIDDEN` ("Access denied").

## 2. Route baseline

`LIVE` means the status code came from a real HTTP call on 2026-12-06. `STATIC` means the code or shape comes from source only.

### AuthController — base `/api/v1/auth`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 7 | POST | `/api/v1/auth/sign-in` | None (filter permitAll) | `SignInRequest`: `username, password, isMobileAuthentication=false` | `SignInResponse`: `accessToken, refreshToken, tokenType, expiresIn, permissionsVersion, securityState{...}, mustChangePassword` | 200 | 401 `AUTH_INVALID_CREDENTIALS` (bad password); 401 `AUTH_ACCOUNT_NOT_ELIGIBLE` (inactive); 429 when rate-limited | LIVE valid 200; LIVE invalid 401 `AUTH_INVALID_CREDENTIALS` |
| 8 | POST | `/api/v1/auth/refresh` | None (filter permitAll) | `RefreshTokenRequest`: `refreshToken` | `RefreshTokenResponse`: `accessToken, refreshToken, tokenType, mustChangePassword, ...` | 200 | 401 `AUTH_INVALID_CREDENTIALS` (unknown token) | LIVE bogus token 401 |
| 9 | POST | `/api/v1/auth/sign-out` | None (filter permitAll) | `SignOutRequest`: `accessToken, refreshToken` | `Boolean` | 200 | 400 on malformed body (shape `ApiErrorResponse`) | LIVE bogus tokens 400 (code value not captured — needs live confirmation in T033) |

### StepUpController — base `/api/v1/auth`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 10 | POST | `/api/v1/auth/step-up` | Authenticated caller + password re-check; filter permitAll, method reads `Authentication` | Map `password` | Map `stepUpToken, expiresIn` (ttl 300s) | 200 | 401 `AUTH_UNAUTHORIZED` (no token); 401 `AUTH_STEP_UP_INVALID` (wrong password) | LIVE wrong password 401 (code from source); no-token case STATIC |

### FirstLoginController — base `/api/v1/auth/first-login`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 11 | POST | `/api/v1/auth/first-login/change-password` | Authenticated JWT of a gated account; no step-up permitted | `FirstLoginChangePasswordRequest`: `currentPassword, newPassword, confirmPassword` | `SecurityState`: `rotationRequired, onboardingRequired, onboardingMissing[], credentialState, <version>` | 200 | 401 `AUTH_UNAUTHORIZED`; 401 `AUTH_INVALID_CREDENTIALS`; 403 `AUTH_SECURITY_STATE_REQUIRED`; 400 `PASSWORD_POLICY_VIOLATION` with `details.violations[]` | STATIC — needs live confirmation in T033 (requires a gated fixture account; probing it would mutate credentials) |

### OnboardingController — base `/api/v1/auth/onboarding`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 12 | GET | `/api/v1/auth/onboarding/status` | Caller-scoped; filter permitAll, service resolves caller from token | None | `OnboardingStatusResponse`: `onboardingRequired, passwordChangeRequired, profileRequired, missing[], fullName, email, phoneNumber` | 200 | 401 `AUTH_UNAUTHORIZED` | LIVE 200 (all false/empty for fixture admin) |
| 13 | PUT | `/api/v1/auth/onboarding/profile` | Caller-scoped (no target id in path or body) | `OnboardingProfileRequest`: `fullName, email, phoneNumber` | `OnboardingStatusResponse` (same as 12) | 200 | 401 `AUTH_UNAUTHORIZED` | STATIC — needs live confirmation in T033 (PUT mutates profile state) |

### ProfileSecurityController — base `/api/v1/profile`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 14 | POST | `/api/v1/profile/change-password` | Authenticated + valid step-up token required | `ChangePasswordRequest`: `currentPassword, newPassword, stepUpToken` | 204 No Content | 204 | 401 `AUTH_UNAUTHORIZED`; 401 `AUTH_INVALID_CREDENTIALS` (wrong current) | STATIC — needs live confirmation in T033 (rotates the probe credential) |

### MeController — base `/api/v1/me`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 15 | GET | `/api/v1/me/permissions` | Authenticated (filter); resolves caller from token | None | Map `userId(str), permissionEpoch, roles[], permissions[]` | 200 | 401 `AUTH_UNAUTHORIZED` | LIVE 200; LIVE no-token 401 `AUTH_UNAUTHORIZED` |

### RoleController — base `/api/v1/roles`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 16 | GET | `/api/v1/roles` | `can_view_roles` | None | `RolesResponse[]`: `id, name, permissions[{id, name}]` | 200 | 403 `AUTHZ_FORBIDDEN` | LIVE 200 |
| 17 | GET | `/api/v1/roles/{id}` | `can_read_roles` | None | `RolesResponse` | 200 | 403 `AUTHZ_FORBIDDEN`; missing id currently returns 500 (see anomaly A1) | LIVE missing id 500 `INTERNAL_ERROR` |
| 18 | PUT | `/api/v1/roles/{id}` | `can_update_roles` | `RoleRequest`: `permissions[], stepUpToken` (`@Valid`) | `RolesResponse` | 200 | 400 `VALIDATION_ERROR`; 403 `AUTHZ_FORBIDDEN` | LIVE empty body 400 `VALIDATION_ERROR` with `fieldErrors` |
| 19 | DELETE | `/api/v1/roles/{id}` | `can_delete_role` | Optional step-up map | 204 No Content | 204 | 403 `AUTHZ_FORBIDDEN` | LIVE missing id 403 (fixture admin lacks `can_delete_role`; denial precedes lookup) |

Quirk Q1: `POST /api/v1/roles` has no handler. Live probe returns 500 `INTERNAL_ERROR`, not 405. Future cleanup must preserve this behavior or treat the change as a contract change.

### UserGovernanceController — base `/api/v1/users`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 20 | GET | `/api/v1/users` | `MEMBERS:READ/VIEW` or `SETTINGS:READ` (+ `can_*` aliases) | None | `ManagedUserResponse[]`: `id, username, roles[], status, churchId, permissions[], oneTimePassword, credentialStatus, credentialExpiresAt` | 200 | 403 `AUTHZ_FORBIDDEN` | LIVE 200 |
| 21 | GET | `/api/v1/users/{id}` | Same as 20 | None | `ManagedUserResponse` | 200 | 403; 404-class for unknown id (from service) | STATIC — needs live confirmation in T033 |
| 22 | POST | `/api/v1/users` | `MEMBERS:CREATE` or `SETTINGS:UPDATE` (+ aliases) | Map `username, password, status, roles[]` | `ManagedUserResponse` | 200 | 400; 403; 409 on conflict | STATIC — needs live confirmation in T033 (creates an account) |
| 23 | POST | `/api/v1/users/{id}/credential/reset` | `MEMBERS:UPDATE` or `SETTINGS:UPDATE` (+ aliases) | Optional map `stepUpToken` | `CredentialResetResponse` | 200 | 403; 404-class | STATIC — needs live confirmation in T033 (resets a credential) |
| 24 | POST | `/api/v1/users/{id}/roles/{role}` | `ROLES:UPDATE` (+ alias) | Optional map `stepUpToken` | 204 No Content | 204 | 403; 400 `ROLE_INVALID` | STATIC — needs live confirmation in T033 (mutates role grant) |
| 25 | DELETE | `/api/v1/users/{id}/roles/{role}` | Same as 24 | Optional map `stepUpToken` | 204 No Content | 204 | 403 | STATIC — needs live confirmation in T033 (mutates role grant) |
| 26 | PATCH | `/api/v1/users/{id}/status` | `ROLES:UPDATE` or `SETTINGS:UPDATE` (+ aliases) | Map `status` | 204 No Content | 204 | 403; 400 on bad status | STATIC — needs live confirmation in T033 (mutates account status) |
| 27 | PUT | `/api/v1/users/{id}/permissions` | `PERMISSIONS:UPDATE` (+ alias) | Map `permissions[], policyEnabled, stepUpToken` | 204 No Content | 204 | 403 | STATIC — needs live confirmation in T033 (mutates permissions) |

### SystemConfigurationController — base `/api/v1/system-configurations`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 28 | GET | `/api/v1/system-configurations` | `SETTINGS:READ/VIEW` (+ aliases); IP rate-limit 60/min | None | `SystemConfiguration[]` | 200 | 403; 429 | LIVE call returned 500 `INTERNAL_ERROR` (see anomaly A2) |
| 29 | PUT | `/api/v1/system-configurations/{key}` | `SETTINGS:UPDATE` (+ alias); rate-limited | Map `value, description?` | `SystemConfiguration` | 200 | 400 `VALIDATION_ERROR` (blank value); 403 | STATIC — needs live confirmation in T033 (writes configuration) |

### AuditLogController (auth) — base `/api/v1/audit-logs`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 30 | GET | `/api/v1/audit-logs` | `SETTINGS:READ` or `ROLES:READ` (+ aliases); IP rate-limit 60/min | Query `action, actor, actorUserId, targetUserId, correlationId` + pageable | Spring `Page`: `content[{id, occurredAt, actorUserId, actorUsername, action, resourceType, resourceId, outcome, reasonCode, correlationId, ipAddress, userAgent, beforeJson, afterJson}], totalElements, ...` | 200 | 403; 429 | LIVE 200 |

### InternalCredentialController — base `/internal/v1/credentials`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 31 | POST | `/internal/v1/credentials/provision` | Service token only (no user auth) | `InternalProvisionRequest`: `memberId, username, roles[]` | `InternalProvisionResponse`: `userId, username, temporaryPassword, credentialStatus, ...` | 200 | 400 `VALIDATION_ERROR`; 400 `ROLE_INVALID`; 404 `IDENTITY_NOT_FOUND`; 409 `IDENTITY_CONFLICT` / `ACCOUNT_LINK_REQUIRES_VERIFICATION` | STATIC — needs live confirmation in T033 (requires service token; creates account state) |
| 32 | POST | `/internal/v1/credentials/relink` | Service token only | `InternalRelinkRequest`: `memberId, username` | `InternalRelinkResponse`: `userId, memberId, ...` | 200 | 404 `IDENTITY_NOT_FOUND`; 409 `ACCOUNT_LINK_REQUIRES_VERIFICATION` | STATIC — needs live confirmation in T033 (requires service token; mutates link state) |

### InternalUserDirectoryController — base `/internal/v1/users`

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 33 | GET | `/internal/v1/users/{userId}/directory-profile` | Service token only | None | `DirectoryProfile` | 200 | 404-class for unknown user | STATIC — needs live confirmation in T033 (requires service token) |

## 3. Live anomalies (recorded, not judged)

- **A1**: `GET /api/v1/roles/999999` returns 500 `INTERNAL_ERROR` ("An unexpected error occurred"), not 404. Future work must reproduce this exact code or record an approved contract change.
- **A2**: `GET /api/v1/system-configurations` returns 500 `INTERNAL_ERROR` for the fixture admin caller. Cause is undetermined (permission evaluation or repository fault). Future work must re-probe with a super-admin caller before changing this code path.
- **Q1**: `POST /api/v1/roles` (undefined route) returns 500 `INTERNAL_ERROR`, not 405. The generic `Exception` handler catches the method-not-supported exception.

## 4. Gaps needing live confirmation in T033

Routes 11, 13, 14, 21–27, 29, 31–33 (14 routes). All are state-mutating, credential-related, or service-token-only. T033 must probe them in an isolated fixture (never against shared E2E state) and append results here before any code change, per the F1 extension rule.

## 5. T031 extension (2026-12-06, Defensive-Security Reviewer — appended BEFORE code change per F1)

HYG-CONV-010/011/013 remediation replaces raw `Map` request/response bodies with named DTOs. Accepted payloads, auth rules, status codes, and wire shapes are unchanged:

- **Route 22 `POST /api/v1/users`**: `ProvisionUserRequest` (`username`, `password`, `status`, `roles[]` as strings). Absent `status` still defaults to `ACTIVE`; absent `roles` still defaults to the `MEMBER_UNBAPTISED` path. Invalid `status`/`roles` enum strings are mapped explicitly in the controller to the current `500 INTERNAL_ERROR` shape (no handler maps them today; the generic handler produces that shape). Normalizing invalid values to `400` needs an owner-approved contract decision (recorded follow-up, not made here).
- **Route 23 `POST /api/v1/users/{id}/credential/reset`**: `CredentialResetBody` (`stepUpToken`, nullable, body still optional). Behavior unchanged.
- **Routes 24–25 `POST/DELETE /api/v1/users/{id}/roles/{role}`**: `StepUpTokenBody` (`stepUpToken`, nullable, body still optional). `{role}` path conversion unchanged.
- **Route 26 `PATCH /api/v1/users/{id}/status`**: `SetStatusBody` (`status` string, `stepUpToken` nullable). Invalid `status` (including absent) maps explicitly to the current `500 INTERNAL_ERROR` shape. Normalizing to `400` needs an owner-approved contract decision (recorded follow-up, not made here). The `String.valueOf` step-up quirk is preserved exactly (see code comment).
- **Route 27 `PUT /api/v1/users/{id}/permissions`**: `SetDirectPermissionsBody` (`permissions[]` strings, `policyEnabled`, `stepUpToken`). Absent `permissions` still means empty; absent `policyEnabled` still means `false` (including explicit-null, matching `getOrDefault` semantics). The `String.valueOf` step-up quirk is preserved exactly.
- **Route 10 `POST /api/v1/auth/step-up`**: `StepUpRequest` (`password`, nullable — absent still yields `401 AUTH_STEP_UP_INVALID`) and `StepUpResponse` (`stepUpToken`, `expiresIn`) with the identical JSON shape. TTL value unchanged here (externalized in T032).
- **Route 29 `PUT /api/v1/system-configurations/{key}`**: `SystemConfigUpsertRequest` (`value`, `description` with key-presence tracking). Blank `value` still yields the identical `400 VALIDATION_ERROR` (`value is required`); description key-presence semantics match `getOrDefault` exactly.
- **Route 15 `GET /api/v1/me/permissions`**: `PermissionsResponse` (`userId`, `permissionEpoch`, `roles`, `permissions`) with the identical JSON shape.
- **ChangePasswordRequest (HYG-CONV-012)**: unchanged. The missing-confirmation asymmetry is proposed as an intentional difference (mandatory first-login rotation needs confirmation; authenticated self-service uses step-up). Adding a field is a contract change per FR-010.
- **RoleController + dual authority styles (HYG-CONV-009)**: unchanged per owner ruling 2026-12-06 (KEEP-AND-DOCUMENT, follow-up specification owns the defect-or-intended ruling).
