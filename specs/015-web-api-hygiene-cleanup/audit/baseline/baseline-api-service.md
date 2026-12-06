# Baseline — api-service (S2)

**Feature**: `015-web-api-hygiene-cleanup` (task T004) | **Date**: 2026-12-06
**Service path**: `src/api/api-service/` | **Owner**: Backend Principal
**Method**: Read-only scan of controllers, DTOs, `SecurityConfig`, `GlobalExceptionHandler`. No source file changed.
**Inventory reference**: `specs/015-web-api-hygiene-cleanup/audit/backend-inventory.md` §4.3, routes 34–85.
**Live probe target**: `http://127.0.0.1:82` (docker compose stack, 2026-12-06). Caller: E2E fixture admin `090000000001`. No credential or token value appears in this file.

## 1. Convention record (single documented convention for this service)

- **Request validation**: Jakarta `@Valid` on body DTOs. Failure returns `400 VALIDATION_ERROR` with `details.fieldErrors[]` (`field`, `message`).
- **Error body**: `ErrorResponse` with keys `timestamp, status, error, code, message, path, correlationId, details?`. Every error carries `X-Correlation-ID`. Rate-limit denials (`429 RATE_LIMITED`) also carry `Retry-After`.
- **Auth model**: Filter chain requires authentication for every request (`anyRequest().authenticated()`). Method security uses `@perm.has(authentication, 'DOMAIN', 'ACTION')`, except `SearchController` (`isAuthenticated()`), `AdminSearchReindexController` (`ROLE_SUPER_ADMIN`/`SUPER_ADMIN`), and three open-authenticated methods (dashboard, profile, internal scopes).
- **Unauthenticated denial**: `401 AUTH_UNAUTHORIZED`. **Forbidden denial**: `403 AUTHZ_FORBIDDEN`. **Missing resource**: `404 NOT_FOUND` with message `<Resource> not found ...`.

## 2. Route baseline

`LIVE` means the status code came from a real HTTP call on 2026-12-06. `STATIC` means the code or shape comes from source only.

### MemberController — base `/api/v1/members` (11 routes)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 34 | GET | `/api/v1/members/{id}` | `MEMBERS READ` | None | `MemberResponse`: `id, userId, tel, firstName, middleName, lastName, gender, emailAddress, church{...}, address, baptismRecord, admin, baptised` | 200 | 401; 403; 404 `NOT_FOUND` | LIVE missing id 404 `NOT_FOUND` |
| 35 | GET | `/api/v1/members/{id}/directory` | `MEMBERS VIEW` | None | `MemberDirectoryResponse`: `id, firstName, middleName, lastName, gender, address, tel, emailAddress, church, readOnly` | 200 | 401; 403; 404 `NOT_FOUND` | LIVE id 1 → 404 `NOT_FOUND` "Member not found with id: 1" |
| 36 | GET | `/api/v1/members/directory/by-user/{userId}` | `MEMBERS VIEW` | None | `AccountDirectoryResponse`: `userId, username, fullName, email, phoneNumber, church, readOnly` | 200 | 401; 403; 404-class | STATIC — needs live confirmation in T033 |
| 37 | GET | `/api/v1/members` | `MEMBERS VIEW` | Query `baptised?` + pageable | `Page<MemberResponse>` (`content[], page{size, number, totalElements, totalPages}`) | 200 | 401; 403 | LIVE 200 |
| 38 | GET | `/api/v1/members/church-members/{churchId}` | `MEMBERS VIEW` | Query `baptised?` + pageable | `Page<MemberResponse>` | 200 | 401; 403 | STATIC — needs live confirmation in T033 |
| 39 | GET | `/api/v1/members/church-members/{churchId}/{memberId}` | `MEMBERS READ` (`@Deprecated`) | None | `MemberResponse` | 200 | 401; 403; 404 | STATIC — needs live confirmation in T033 |
| 40 | POST | `/api/v1/members` | `MEMBERS CREATE` | `MemberRequest` (`@Valid`): `tel, lastName, middleName, firstName, gender, emailAddress, churchId, address, isBaptised, isAdmin, serialNumber, worshipCenter, bibleVerse, baptisedBy, remark, imageUri, dateOfBaptism` | `MemberCreateResponse` (extends `MemberResponse` + `credentialStatus, credential{...}, credentialError{code, message}`) | 201 | 400 `VALIDATION_ERROR`; 401; 403; 409 on conflict | LIVE `{}` 400 `VALIDATION_ERROR`; LIVE partial body 400 |
| 41 | POST | `/api/v1/members/{id}/credentials/retry` | `MEMBERS CREATE` | None | `CredentialStatusResponse`: `memberId, userId, credentialStatus` | 200 | 401; 403; 404 | STATIC — needs live confirmation in T033 (issues credential state) |
| 42 | PUT | `/api/v1/members/{id}` | `MEMBERS UPDATE` | `UpdateMemberRequest` (`@Valid`, same fields as 40) | `MemberResponse` | 200 | 400; 401; 403; 404 | STATIC — needs live confirmation in T033 (mutates member) |
| 43 | DELETE | `/api/v1/members/{id}` | `MEMBERS DELETE` | None | 204 No Content | 204 | 401; 403; 404 | STATIC — needs live confirmation in T033 (deletes member) |
| 44 | GET | `/api/v1/members/search` | `MEMBERS VIEW` | Query `query (required), baptised?` + pageable | `Page<MemberResponse>` | 200 | 400 (missing query); 401; 403 | LIVE no-match query 200 with empty `content[]` |

### ChurchController — base `/api/v1/churches` (12 routes)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 45 | GET | `/api/v1/churches` | `CHURCH VIEW` | Query `search?` (trimmed, max 100 code points) + pageable | `Page<ChurchResponse>`: `content[{id, name, address, telNumber, emailAddress, status, churchType, parentChurch, pastors[], subChurches[]}]` | 200 | 400 `BAD_REQUEST` (search too long); 401; 403 | LIVE 200; LIVE no-token 401 `AUTH_UNAUTHORIZED` |
| 46 | POST | `/api/v1/churches` | `CHURCH CREATE` | `ChurchRequest` (`@Valid`): `name, address, emailAddress, telNumber, parentChurchId, status` | `ChurchResponse` | 201 | 400 `VALIDATION_ERROR`; 401; 403; 409 `SUBCHURCH_DUPLICATE` | LIVE `{}` 400 `VALIDATION_ERROR` |
| 47 | PUT | `/api/v1/churches/{id}` | `CHURCH UPDATE` | `ChurchRequest` (`@Valid`) | `ChurchResponse` | 200 | 400; 401; 403; 404; 409 | STATIC — needs live confirmation in T033 (mutates church) |
| 48 | GET | `/api/v1/churches/{id}` | `CHURCH READ` | None | `ChurchResponse` | 200 | 401; 403; 404 `NOT_FOUND` | LIVE missing id 404 `NOT_FOUND` |
| 49 | DELETE | `/api/v1/churches/{id}` | `CHURCH DELETE` | None | 204 No Content | 204 | 401; 403; 404 | STATIC — needs live confirmation in T033 (deletes church) |
| 50 | GET | `/api/v1/churches/sub-churches/{id}` | `CHURCH VIEW` | Pageable | `Page<ChurchResponse>` | 200 | 401; 403 | STATIC — needs live confirmation in T033 |
| 51 | GET | `/api/v1/churches/{parentChurchId}/sub-churches` | `CHURCH VIEW` | Pageable | `Page<ChurchResponse>` | 200 | 401; 403 | STATIC — needs live confirmation in T033 |
| 52 | GET | `/api/v1/churches/church-admins/{churchId}` | `CHURCH UPDATE` + runtime `assertChurchScope` | Pageable | `Page<MemberResponse>` (prospective admins) | 200 | 401; 403 (out-of-scope church) | STATIC — needs live confirmation in T033 |
| 53 | GET | `/api/v1/churches/{churchId}/admin-assignments` | `CHURCH READ` | None | `SubChurchAdminAssignmentResponse[]`: `assignmentId, churchId, assigneeUserId, assigneeMemberId, status, scopeType, scopeIncludesDescendants, assignedBy, createdAt, updatedAt, removedAt` | 200 | 401; 403 | STATIC — needs live confirmation in T033 |
| 54 | POST | `/api/v1/churches/{churchId}/admin-assignments` | `CHURCH UPDATE` | `SubChurchAdminAssignmentRequest` (`@Valid`): `assigneeUserId, reason` | `SubChurchAdminAssignmentResponse` | 201 | 400; 401; 403; 409 `ASSIGNMENT_DUPLICATE` | STATIC — needs live confirmation in T033 (creates assignment) |
| 55 | PUT | `/api/v1/churches/{churchId}/admin-assignments/{assignmentId}` | `CHURCH UPDATE` | `SubChurchAdminAssignmentRequest` (`@Valid`) | `SubChurchAdminAssignmentResponse` | 200 | 400; 401; 403; 404; 409 | STATIC — needs live confirmation in T033 (mutates assignment) |
| 56 | DELETE | `/api/v1/churches/{churchId}/admin-assignments/{assignmentId}` | `CHURCH UPDATE` | None | 204 No Content | 204 | 401; 403; 404 | STATIC — needs live confirmation in T033 (removes assignment) |

### DeaconController — base `/api/v1/deacons` (5 routes)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 57 | GET | `/api/v1/deacons` | `DEACONS VIEW` | Pageable | `RoleHolderPage` | 200 | 401; 403 | LIVE 200 (empty page) |
| 58 | GET | `/api/v1/deacons/{id}` | `DEACONS READ` | None | `MemberResponse` | 200 | 401; 403; 404 | STATIC — needs live confirmation in T033 |
| 59 | POST | `/api/v1/deacons` | `DEACONS CREATE` | `MakeDeaconRequest` (`@Valid`): `memberId` | `Boolean` | 201 | 400; 401; 403; 404; 409 | STATIC — needs live confirmation in T033 (promotes member) |
| 60 | GET | `/api/v1/deacons/search` | `DEACONS VIEW` | Query `query` + pageable | `Page<MemberResponse>` (prospective deacons) | 200 | 400; 401; 403 | LIVE 200 with content |
| 61 | PUT | `/api/v1/deacons/{id}` | `DEACONS UPDATE` | `UpdateMemberRequest` (`@Valid`) | `MemberResponse` | 200 | 400; 401; 403; 404 | STATIC — needs live confirmation in T033 (mutates member) |

### ElderController — base `/api/v1/elders` (4 routes)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 62 | GET | `/api/v1/elders` | `ELDERS VIEW` | Pageable | `RoleHolderPage` | 200 | 401; 403 | LIVE 200 (empty page) |
| 63 | GET | `/api/v1/elders/{id}` | `ELDERS READ` | None | `MemberResponse` | 200 | 401; 403; 404 | STATIC — needs live confirmation in T033 |
| 64 | POST | `/api/v1/elders` | `ELDERS CREATE` or `ELDERS UPDATE` | `MakeElderRequest` (`@Valid`): `memberId` | `Boolean` | 201 | 400; 401; 403; 404; 409 | STATIC — needs live confirmation in T033 (promotes member) |
| 65 | GET | `/api/v1/elders/search` | `ELDERS VIEW` | Query `query` + pageable | `Page<MemberResponse>` (eligible members) | 200 | 400; 401; 403 | LIVE 200 with content |

### PastorController — base `/api/v1/pastors` (5 routes)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 66 | GET | `/api/v1/pastors` | `PASTOR VIEW` | Pageable | `Page<PastorResponse>`: `content[{id, lastName, middleName, firstName, emailAddress, gender, tel, pastorRole, church}]` | 200 | 401; 403 | LIVE 200 (empty page) |
| 67 | GET | `/api/v1/pastors/{id}` | `PASTOR READ` | None | `PastorResponse` | 200 | 401; 403; 404 | STATIC — needs live confirmation in T033 |
| 68 | POST | `/api/v1/pastors` | `PASTOR CREATE` | `PastorRequest` (`@Valid`): `churchId, pastorRoleId, memberId` | `PastorResponse` | 200 (note: 200, not 201) | 400; 401; 403; 404 | STATIC — needs live confirmation in T033 (creates pastor) |
| 69 | PUT | `/api/v1/pastors/{id}` | `PASTOR UPDATE` | `PastorRequest` (`@Valid`) | `PastorResponse` | 200 | 400; 401; 403; 404 | STATIC — needs live confirmation in T033 (mutates pastor) |
| 70 | DELETE | `/api/v1/pastors/{id}` | `PASTOR DELETE` | None | 204 No Content | 204 | 401; 403; 404 | STATIC — needs live confirmation in T033 (deletes pastor) |

### PastorRoleController — base `/api/v1/pastor-roles` (2 routes)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 71 | GET | `/api/v1/pastor-roles` | `PASTOR VIEW` | Pageable | `Page<PastorRoleResponse>`: `content[{id, name}]` | 200 | 401; 403 | LIVE 200 with content |
| 72 | GET | `/api/v1/pastor-roles/{id}` | `PASTOR READ` | None | `PastorRoleResponse` | 200 | 401; 403; 404 | STATIC — needs live confirmation in T033 |

### ChurchAdminController — base `/api/v1/church-admin` (2 routes, `@Deprecated`)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 73 | PUT | `/api/v1/church-admin/{id}` | `CHURCH UPDATE` | None | `Boolean` | 200 | 401; 403; 404 | STATIC — needs live confirmation in T033 (mutates admin flag) |
| 74 | GET | `/api/v1/church-admin/{id}` | `CHURCH VIEW` and `CHURCH READ` | None | `Boolean` | 200 | 401; 403; 404 | LIVE missing id 404 `NOT_FOUND` |

### UserChurchScopeController — base `/api/v1/users/{userId}/church-scopes` (3 routes)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 75 | GET | `/api/v1/users/{userId}/church-scopes` | `CHURCH VIEW` | None | Array of maps `id, userId, churchId, churchName` | 200 | 401; 403 | LIVE user 2 → 200 `[]` |
| 76 | POST | `/api/v1/users/{userId}/church-scopes` | `CHURCH UPDATE` | Map `churchId` | 204 No Content (existing scope also 204) | 204 | 401; 403; 404 `NOT_FOUND` (unknown church) | STATIC — needs live confirmation in T033 (creates scope row) |
| 77 | DELETE | `/api/v1/users/{userId}/church-scopes/{churchId}` | `CHURCH UPDATE` | None | 204 No Content | 204 | 401; 403 | STATIC — needs live confirmation in T033 (deletes scope rows) |

### SearchController — base `/api/v1/search` (1 route)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 78 | GET | `/api/v1/search` | `isAuthenticated()` (any signed-in caller) | Query `q (required), types[]?, limit=5, page=0, includeEmpty=false` | `SearchResponse`: `query, normalizedQuery, backend, degraded, tookMs, groups[{type, label, total, hasMore, results[{type, id, title, subtitle, context, targetPath, facets[]}]}]` | 200 | 400 on blank query; 401 | LIVE `q=E2E` 200 with result groups |

### AdminSearchReindexController — base `/api/v1/admin/search` (2 routes)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 79 | POST | `/api/v1/admin/search/reindex` | `ROLE_SUPER_ADMIN` or `SUPER_ADMIN` | Optional `SearchReindexRequest`: `types[], dryRun` | `SearchReindexResponse` | 200 | 403; 409-class `REINDEX_IN_PROGRESS`; 400 `INVALID_RESULT_TYPE` | LIVE `{}` as church-admin caller → 500 `INTERNAL_ERROR` (see anomaly A3) |
| 80 | POST | `/api/v1/admin/search/outbox/requeue` | `ROLE_SUPER_ADMIN` or `SUPER_ADMIN` | None | Map `requeued (int)` | 200 | 403 | STATIC — needs live confirmation in T033 (re-queues outbox rows) |

### DashboardController — base `/api/v1/dashboard` (1 route)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 81 | GET | `/api/v1/dashboard/counters` | Authenticated (filter; no method rule) | None | `DashboardResponse`: `dailyMessage, members, contributions, churches, projects, announcements, availability{...}` | 200 | 401 | LIVE 200 |

### ProfileController — base `/api/v1/profile` (2 routes)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 82 | GET | `/api/v1/profile` | Authenticated (filter; no method rule) | None | `ProfileResponse`: `firstName, middleName, lastName, email, phoneNumber, username` | 200 | 401 | LIVE 200 |
| 83 | POST | `/api/v1/profile` | Authenticated (filter; no method rule) | `ProfileRequest` (`@Valid`): `firstName, lastName, middleName, tel, emailAddress` | `ProfileResponse` | 200 | 400; 401; 409 `PROFILE_CONTACT_CONFLICT` | STATIC — needs live confirmation in T033 (mutates profile) |

### ScopeController — base `/api/v1/internal` (1 route)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 84 | GET | `/api/v1/internal/scopes` | Authenticated (filter; reads caller from security context) | None | `ScopeResponse`: `unrestricted, churchIds[]` | 200 | 401 | LIVE 200 (`unrestricted` false for fixture admin) |

### AuditLogController (api-service) — base `/api/v1/audit-logs` (1 route)

| # | Method | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|--------|------|------|---------------|----------------|---------|--------|----------|
| 85 | GET | `/api/v1/audit-logs` | `SETTINGS READ` or `ROLES READ` | Query `action?, actorUserId?, targetUserId?, correlationId?` + pageable | `Page<AuditLogEntity>`: `content[{id, occurredAt, actorUserId, actorUsername, action, resourceType, resourceId, outcome, reasonCode, correlationId, ipAddress, userAgent, beforeJson, afterJson}]` | 200 | 401; 403 | LIVE 200 |

## 3. Live anomalies (recorded, not judged)

- **A3**: `POST /api/v1/admin/search/reindex` as a non-super-admin caller returns 500 `INTERNAL_ERROR` ("An unexpected error occurred. Please try again later."), not the expected 403 `AUTHZ_FORBIDDEN`. The fixture admin may hold broader authority than assumed, or the denial path faults. T033 must re-probe with a confirmed super-admin caller and a confirmed unprivileged caller before any change here.

## 4. Gaps needing live confirmation in T033

Routes 36, 38, 39, 41–43, 47, 49–56, 58, 59, 61, 63, 64, 67–70, 72, 73, 76, 77, 80, 83 (30 routes). All are state-mutating, destructive, single-id lookups not yet probed, or admin-only. T033 must probe them against isolated fixtures and append results here before any code change, per the F1 extension rule.

## 5. F1 extension entries (append-only; added by later tasks before changing code)

### 2026-12-06 — T031 HYG-CONV-006 (Backend Principal, S2 api-service)

- **Route 75** `GET /api/v1/users/{userId}/church-scopes`: response changes representation only, from `List<Map<String, Object>>` to a typed `List<UserChurchScopeResponse>` with identical JSON keys (`id, userId, churchId, churchName`) and identical values. Success status stays `200`. No auth, validation, or ordering change.
- **Route 76** `POST /api/v1/users/{userId}/church-scopes`: request changes from raw `Map<String, Long>` to typed `AddChurchScopeRequest` (`@NotNull churchId`) with `@Valid` at the boundary. Success (`204`, including the existing-scope `204`) and unknown-church (`404 NOT_FOUND`) paths are unchanged. Invalid path changes: a missing `churchId` previously failed outside the service validation shape (null id into the repository lookup, surfacing as `500 INTERNAL_ERROR`); it now fails with `400 VALIDATION_ERROR` plus `details.fieldErrors[]` per `convention-api-service.json`. Recorded here as the formally approved contract decision for HYG-CONV-006 (FR-011 unification); T033 must confirm with before/after probes.
- **HYG-CONV-004 note**: Lombok/Builder unification only (`MemberRequest` to `@Data`, `SubChurchAdminAssignmentRequest` to `@Builder(toBuilder = true)`). The two `churchId`/`church` messages (`MEMBER_CHURCH_REQUIRED` vs `Church ID is required!`) are intentionally NOT unified: changing either message alters the `400` body and needs owner approval as a contract change (FR-010). Recorded as an intentional difference candidate for the convention record.
- **HYG-CONV-005/007/008 note**: no code change in T031. Contact format-rule asymmetry (strict `ProfileRequest` vs lenient `MemberRequest` vs unconstrained `ChurchRequest`), the `UpdateMemberRequest` tel/email omission, and the deacon-update member-shape reuse are recorded as intentional differences (FR-010 semantic-difference rule); unifying any of them would change accept/reject behavior.

### 2026-12-06 — T032 error-boundary hardening + log redaction (Backend Principal, S2 api-service)

- **LEAK-004 `503 SERVICE_UNAVAILABLE`**: `handleKafkaMessagingException` previously returned `ex.getMessage()`. The current `KafkaMessagingException` constructor fixes the text to `Kafka: Messaging failed!`, so no broker internals reach the wire today, but the handler is hardened to the fixed message `Messaging service temporarily unavailable. Please try again later.` Broker detail stays in the server log line only. No baseline probe or contract test pins the `503` body; codes and headers unchanged. Negative test: `MessagingFailureHidesBrokerDetail`.
- **LEAK-005 `400 BAD_REQUEST` (IllegalArgumentException)**: REVERTED per FR-010. An initial hardening to the fixed message `Bad request` broke the gate test `SubChurchAdminAssignmentIntegrationTest.assigneeOutsideTargetChurchSubtree_isRejectedWithNoAssignment`, which pins the service-constructed IAE message. Every current throw site uses fixed vocabulary, so the echo is bounded by construction; hardening residual framework-IAE cases needs boundary validation, recorded as a contract change for owner approval. Handler and tests restored byte-identical; recorded here as the FR-010 revert record.
- **LEAK-005 `404 NOT_FOUND` / `400 BAD_REQUEST` (BadRequestException)**: intentionally UNCHANGED per FR-010. The `404` bodies follow the documented `<Resource> not found ...` vocabulary (resource name plus the id already present in the request path; no storage internals) and are pinned by `MemberScopingContractTest` and baseline route 35. The `400` bad-request bodies use fixed throw-site vocabulary (`Search term must be 100 characters or fewer`, `MEMBER_CHURCH_REQUIRED`, `MEMBER_CHURCH_INACTIVE`, `VALIDATION_ERROR`) pinned by `ChurchListSearchContractTest`. Changing them would break gate tests with no new redaction benefit; the negative test pins the documented-vocabulary property instead.
- **LEAK-001/002/003 log redaction**: log-only changes, no wire change. `createMember` logs church scope plus the created member id; all search paths log normalized query length in code points plus result counts; deacon/elder promotion logs carry member id plus outcome only.
