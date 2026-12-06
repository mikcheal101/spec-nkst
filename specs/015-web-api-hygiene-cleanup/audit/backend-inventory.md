# Backend Service Inventory — Web-API Hygiene Cleanup

**Feature**: `015-web-api-hygiene-cleanup` (task T003) | **Date**: 2026-12-06
**Scope**: Full audit of `src/api/`. Read-only scan. No source file changed.
**Baseline use**: The route list in section 4 is the exhaustive baseline for T004. T004 must not add or remove routes. Any route change is a defect.

## 1. Service Summary

| # | Service | Repo path | Build tool | Java target | Spring Boot parent | Module owner |
|---|---------|-----------|------------|-------------|--------------------|--------------|
| S1 | announcement | `src/api/announcement/` | Maven (`mvnw`) | 21 | 4.1.0 | Backend Senior |
| S2 | api-service | `src/api/api-service/` | Maven (`mvnw`) | 21 | 4.0.6 | Backend Principal |
| S3 | auth | `src/api/auth/` | Maven (`mvnw`) | 21 | 4.0.6 | Defensive-Security Reviewer |
| M1 | jwt-security-starter (shared library) | `src/api/modules/jwt/mikkytrionze-jwt-security-starter/` | Maven | 21 (inherits parent 4.0.6) | 4.0.6 | Defensive-Security Reviewer |
| M2 | grpc-proto (shared contract) | `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/` | Maven + protobuf plugin | 8+ (plain library, no Spring parent) | none | Backend Principal |

Note: The plan pins Java 25 LTS. All three runtime services declare Java 21 in their POM files. The T004 audit must treat Java 21 as the actual baseline and must not change the Java target as part of hygiene cleanup.

Service count: 3 runtime services plus 2 shared modules. Total route count: 85 endpoints across 27 controllers.

## 2. Persistence and Messaging Use

| Service | MySQL | Redis | Kafka | Other |
|---------|-------|-------|-------|-------|
| S1 announcement | Yes. Database `church_announcement_db`. Liquibase changelogs under `src/main/resources/db/changelog/`. | Yes. Token revocation and permission-epoch checks (`TokenRevocationService` uses `StringRedisTemplate`; keys `blacklist:{jti}` and `user:perm_epoch:{userId}`). | No. Only `ResourceNotFoundException` from the Kafka client exception package is imported. No producer or consumer exists. | gRPC client. Calls `api-service` church service at `grpc.server.host:port` (default `localhost:7075`). |
| S2 api-service | Yes. Database `church_api_db`. Liquibase changelogs including member, church, and search-outbox tables. | Yes. Declared starter plus `spring.data.redis` host and port in `application.properties`. | Yes. Producer and consumer (`spring-kafka` starter). Topics: `user-updated`, `member-created`, `member-deleted`, `church-admin-updated`, `elder-created`, `deacon-created`. Consumer group `api-service-group`. Outbox tables back member, church-admin, and search-index publishing. | Elasticsearch search backend (`spring-boot-starter-data-elasticsearch`, `search.elasticsearch.url`, index prefix, outbox lease settings, MySQL fallback gateway). gRPC server on port 7075 (`GrpcChurchService` serves `GetChurch` from `mikkytrionze-grpc-proto`). |
| S3 auth | Yes. Database `church_auth_db`. Liquibase changelogs for users, roles, permissions, refresh tokens, audit log, and governance tables. | Yes. Rate-limit store is Redis (`auth.ratelimit.store=redis`; `spring.data.redis` host, port, timeout). | Yes. Producer and consumer (`spring-kafka` starter). Same six member and church topics as S2. Consumer group `auth-service-group`. | Internal service-token filter guards `/internal/**`. No Elasticsearch. No gRPC server. |
| M1 jwt-security-starter | None. | None. | None (declares `spring-kafka` only as a dependency of the starter; no broker use inside the library). | JJWT 0.12.6 for token issue and validation. Shared by S2 and S3. |
| M2 grpc-proto | None. | None. | None. | Protobuf 3.25.5 plus gRPC 1.68.1 generated stubs. Consumed by S1 (client) and S2 (server). |

MongoDB: No service uses MongoDB. No MongoDB starter, driver, or configuration key exists under `src/api/`.

## 3. Audit Categories per Service

Each runtime service receives review for all six categories: dead-code, duplication, convention-drift, magic-value, log-leak, response-leak. Shared modules receive review for four categories. Log-leak and response-leak do not apply to shared modules because they expose no HTTP boundary and log no personal data.

| Service | dead-code | duplication | convention-drift | magic-value | log-leak | response-leak |
|---------|-----------|-------------|------------------|-------------|----------|---------------|
| S1 announcement | Applies | Applies | Applies | Applies | Applies | Applies |
| S2 api-service | Applies | Applies | Applies | Applies | Applies | Applies |
| S3 auth | Applies | Applies | Applies | Applies | Applies | Applies |
| M1 jwt-security-starter | Applies | Applies | Applies | Applies | Not applicable | Not applicable |
| M2 grpc-proto | Applies | Applies | Applies | Applies | Not applicable | Not applicable |

Category notes:

- S2 carries two audit-log controllers with overlapping purpose (S2 `shared.audit.AuditLogController` and the auth-service audit log). T004 must check for duplication across this boundary.
- S1 and S3 each define their own security configuration and permission expression style. S1 and S2 use `@perm.has(authentication, 'DOMAIN', 'ACTION')`. S3 uses `hasAuthority('...')` strings with several alias spellings for the same permission. T004 must record one convention per service and must not unify across services.
- S3 exposes internal endpoints under `/internal/**` with service-token authentication instead of user authentication. T004 must review the log and response boundaries of these endpoints with the same rules as public endpoints.

## 4. Route List (Exhaustive Baseline for T004)

Auth annotation states the method-level rule. "Authenticated only" means the filter chain requires a valid token but the method declares no fine-grained permission. "PermitAll (filter)" means the security filter chain permits the path before method security runs.

### 4.1 S1 announcement — `AnnouncementController` — 6 routes

Base path: `/api/v1/announcements`. Filter chain requires authentication for all requests.

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 1 | `announcements` | GET | `/api/v1/announcements` | `@PreAuthorize("@perm.has(authentication, 'ANNOUNCEMENTS', 'VIEW')")` |
| 2 | `announcement` | GET | `/api/v1/announcements/{id}` | `@PreAuthorize("@perm.has(authentication, 'ANNOUNCEMENTS', 'READ')")` |
| 3 | `count` | GET | `/api/v1/announcements/count` | `@PreAuthorize("@perm.has(authentication, 'ANNOUNCEMENTS', 'VIEW')")` |
| 4 | `createAnnouncement` | POST | `/api/v1/announcements` | `@PreAuthorize("@perm.has(authentication, 'ANNOUNCEMENTS', 'CREATE')")` |
| 5 | `updateAnnouncement` | PUT | `/api/v1/announcements/{id}` | `@PreAuthorize("@perm.has(authentication, 'ANNOUNCEMENTS', 'UPDATE')")` |
| 6 | `deleteAnnouncement` | DELETE | `/api/v1/announcements/{id}` | `@PreAuthorize("@perm.has(authentication, 'ANNOUNCEMENTS', 'DELETE')")` |

### 4.2 S3 auth — 27 routes across 12 controllers

#### `AuthController` — base path `/api/v1/auth` — 3 routes (PermitAll at filter)

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 7 | `authenticateUser` | POST | `/api/v1/auth/sign-in` | None (filter: permitAll for `/api/v1/auth/**`) |
| 8 | `refreshToken` | POST | `/api/v1/auth/refresh` | None (filter: permitAll for `/api/v1/auth/**`) |
| 9 | `signOutUser` | POST | `/api/v1/auth/sign-out` | None (filter: permitAll for `/api/v1/auth/**`) |

#### `StepUpController` — base path `/api/v1/auth` — 1 route

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 10 | `stepUp` | POST | `/api/v1/auth/step-up` | None (filter: permitAll for `/api/v1/auth/**`; method takes `Authentication` plus request) |

#### `FirstLoginController` — base path `/api/v1/auth/first-login` — 1 route

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 11 | `changePassword` | POST | `/api/v1/auth/first-login/change-password` | None (filter: permitAll for `/api/v1/auth/first-login/**`) |

#### `OnboardingController` — base path `/api/v1/auth/onboarding` — 2 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 12 | `status` | GET | `/api/v1/auth/onboarding/status` | None (filter: permitAll for `/api/v1/auth/onboarding/**`) |
| 13 | `updateProfile` | PUT | `/api/v1/auth/onboarding/profile` | None (filter: permitAll for `/api/v1/auth/onboarding/**`) |

#### `ProfileSecurityController` — base path `/api/v1/profile` — 1 route

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 14 | `changePassword` | POST | `/api/v1/profile/change-password` | None (filter: anyRequest authenticated; method takes `Authentication`) |

#### `MeController` — base path `/api/v1/me` — 1 route

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 15 | `permissions` | GET | `/api/v1/me/permissions` | None (filter: anyRequest authenticated; method takes `Authentication`) |

#### `RoleController` — base path `/api/v1/roles` — 4 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 16 | `fetchRoles` | GET | `/api/v1/roles` | `@PreAuthorize("hasAuthority('can_view_roles')")` |
| 17 | `getRoleById` | GET | `/api/v1/roles/{id}` | `@PreAuthorize("hasAuthority('can_read_roles')")` |
| 18 | `updateRole` | PUT | `/api/v1/roles/{id}` | `@PreAuthorize("hasAuthority('can_update_roles')")` |
| 19 | `deleteRole` | DELETE | `/api/v1/roles/{id}` | `@PreAuthorize("hasAuthority('can_delete_role')")` |

Note: The filter chain permits `/api/v1/roles/**` before method security runs. Protection of routes 16–19 depends only on the method-level `@PreAuthorize` rules above.

#### `UserGovernanceController` — base path `/api/v1/users` — 8 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 20 | `listUsers` | GET | `/api/v1/users` | `@PreAuthorize("hasAuthority('MEMBERS:READ') or hasAuthority('MEMBERS:VIEW') or hasAuthority('can_view_members') or hasAuthority('SETTINGS:READ') or hasAuthority('can_read_settings')")` |
| 21 | `getUser` | GET | `/api/v1/users/{id}` | Same rule as route 20 |
| 22 | `provisionUser` | POST | `/api/v1/users` | `@PreAuthorize("hasAuthority('MEMBERS:CREATE') or hasAuthority('can_create_members') or hasAuthority('SETTINGS:UPDATE') or hasAuthority('can_update_settings')")` |
| 23 | `resetCredential` | POST | `/api/v1/users/{id}/credential/reset` | `@PreAuthorize("hasAuthority('MEMBERS:UPDATE') or hasAuthority('can_update_members') or hasAuthority('SETTINGS:UPDATE') or hasAuthority('can_update_settings')")` |
| 24 | `assignRole` | POST | `/api/v1/users/{id}/roles/{role}` | `@PreAuthorize("hasAuthority('ROLES:UPDATE') or hasAuthority('can_update_roles')")` |
| 25 | `revokeRole` | DELETE | `/api/v1/users/{id}/roles/{role}` | `@PreAuthorize("hasAuthority('ROLES:UPDATE') or hasAuthority('can_update_roles')")` |
| 26 | `setStatus` | PATCH | `/api/v1/users/{id}/status` | `@PreAuthorize("hasAuthority('ROLES:UPDATE') or hasAuthority('can_update_roles') or hasAuthority('SETTINGS:UPDATE') or hasAuthority('can_update_settings')")` |
| 27 | `setDirectPermissions` | PUT | `/api/v1/users/{id}/permissions` | `@PreAuthorize("hasAuthority('PERMISSIONS:UPDATE') or hasAuthority('can_update_permissions')")` |

#### `SystemConfigurationController` — base path `/api/v1/system-configurations` — 2 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 28 | `list` | GET | `/api/v1/system-configurations` | `@PreAuthorize("hasAuthority('SETTINGS:READ') or hasAuthority('can_read_settings') or hasAuthority('SETTINGS:VIEW') or hasAuthority('can_view_settings')")` |
| 29 | `upsert` | PUT | `/api/v1/system-configurations/{key}` | `@PreAuthorize("hasAuthority('SETTINGS:UPDATE') or hasAuthority('can_update_settings')")` |

#### `AuditLogController` (auth) — base path `/api/v1/audit-logs` — 1 route

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 30 | `list` | GET | `/api/v1/audit-logs` | `@PreAuthorize("hasAuthority('SETTINGS:READ') or hasAuthority('can_read_settings') or hasAuthority('ROLES:READ') or hasAuthority('can_read_roles')")` |

#### `InternalCredentialController` — base path `/internal/v1/credentials` — 2 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 31 | `provision` | POST | `/internal/v1/credentials/provision` | None (filter: permitAll for `/internal/**`; service-token filter applies) |
| 32 | `relink` | POST | `/internal/v1/credentials/relink` | None (filter: permitAll for `/internal/**`; service-token filter applies) |

#### `InternalUserDirectoryController` — base path `/internal/v1/users` — 1 route

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 33 | `directoryProfile` | GET | `/internal/v1/users/{userId}/directory-profile` | None (filter: permitAll for `/internal/**`; service-token filter applies) |

### 4.3 S2 api-service — 52 routes across 14 controllers

Filter chain requires authentication for all requests (`anyRequest().authenticated()`), except where noted.

#### `MemberController` — base path `/api/v1/members` — 11 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 34 | `getMember` | GET | `/api/v1/members/{id}` | `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'READ')")` |
| 35 | `getMemberDirectory` | GET | `/api/v1/members/{id}/directory` | `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'VIEW')")` |
| 36 | `getAccountDirectory` | GET | `/api/v1/members/directory/by-user/{userId}` | `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'VIEW')")` |
| 37 | `getMembers` | GET | `/api/v1/members` | `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'VIEW')")` |
| 38 | `getChurchMembers` | GET | `/api/v1/members/church-members/{churchId}` | `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'VIEW')")` |
| 39 | `getChurchMember` | GET | `/api/v1/members/church-members/{churchId}/{memberId}` | `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'READ')")` |
| 40 | `createMember` | POST | `/api/v1/members` | `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'CREATE')")` |
| 41 | `retryCredential` | POST | `/api/v1/members/{id}/credentials/retry` | `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'CREATE')")` |
| 42 | `updateMember` | PUT | `/api/v1/members/{id}` | `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'UPDATE')")` |
| 43 | `deleteMember` | DELETE | `/api/v1/members/{id}` | `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'DELETE')")` |
| 44 | `search` | GET | `/api/v1/members/search` | `@PreAuthorize("@perm.has(authentication, 'MEMBERS', 'VIEW')")` |

#### `ChurchController` — base path `/api/v1/churches` — 12 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 45 | `getChurches` | GET | `/api/v1/churches` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'VIEW')")` |
| 46 | `createChurch` | POST | `/api/v1/churches` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'CREATE')")` |
| 47 | `updateChurch` | PUT | `/api/v1/churches/{id}` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'UPDATE')")` |
| 48 | `getChurch` | GET | `/api/v1/churches/{id}` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'READ')")` |
| 49 | `deleteChurch` | DELETE | `/api/v1/churches/{id}` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'DELETE')")` |
| 50 | `getSubChurches` | GET | `/api/v1/churches/sub-churches/{id}` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'VIEW')")` |
| 51 | `getSubChurchesByParent` | GET | `/api/v1/churches/{parentChurchId}/sub-churches` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'VIEW')")` |
| 52 | `fetchChurchAdmins` | GET | `/api/v1/churches/church-admins/{churchId}` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'UPDATE')")` |
| 53 | `listSubChurchAdminAssignments` | GET | `/api/v1/churches/{churchId}/admin-assignments` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'READ')")` |
| 54 | `assignSubChurchAdministrator` | POST | `/api/v1/churches/{churchId}/admin-assignments` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'UPDATE')")` |
| 55 | `changeSubChurchAdministratorAssignment` | PUT | `/api/v1/churches/{churchId}/admin-assignments/{assignmentId}` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'UPDATE')")` |
| 56 | `removeSubChurchAdministratorAssignment` | DELETE | `/api/v1/churches/{churchId}/admin-assignments/{assignmentId}` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'UPDATE')")` |

#### `DeaconController` — base path `/api/v1/deacons` — 5 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 57 | `getDeacons` | GET | `/api/v1/deacons` | `@PreAuthorize("@perm.has(authentication, 'DEACONS', 'VIEW')")` |
| 58 | `getDeacon` | GET | `/api/v1/deacons/{id}` | `@PreAuthorize("@perm.has(authentication, 'DEACONS', 'READ')")` |
| 59 | `makeDeacon` | POST | `/api/v1/deacons` | `@PreAuthorize("@perm.has(authentication, 'DEACONS', 'CREATE')")` |
| 60 | `search` | GET | `/api/v1/deacons/search` | `@PreAuthorize("@perm.has(authentication, 'DEACONS', 'VIEW')")` |
| 61 | `updateDeacon` | PUT | `/api/v1/deacons/{id}` | `@PreAuthorize("@perm.has(authentication, 'DEACONS', 'UPDATE')")` |

#### `ElderController` — base path `/api/v1/elders` — 4 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 62 | `elders` | GET | `/api/v1/elders` | `@PreAuthorize("@perm.has(authentication, 'ELDERS', 'VIEW')")` |
| 63 | `elder` | GET | `/api/v1/elders/{id}` | `@PreAuthorize("@perm.has(authentication, 'ELDERS', 'READ')")` |
| 64 | `makeAnElder` | POST | `/api/v1/elders` | `@PreAuthorize("@perm.has(authentication, 'ELDERS', 'CREATE') or @perm.has(authentication, 'ELDERS', 'UPDATE')")` |
| 65 | `search` | GET | `/api/v1/elders/search` | `@PreAuthorize("@perm.has(authentication, 'ELDERS', 'VIEW')")` |

#### `PastorController` — base path `/api/v1/pastors` — 5 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 66 | `getPastors` | GET | `/api/v1/pastors` | `@PreAuthorize("@perm.has(authentication, 'PASTOR', 'VIEW')")` |
| 67 | `getPastor` | GET | `/api/v1/pastors/{id}` | `@PreAuthorize("@perm.has(authentication, 'PASTOR', 'READ')")` |
| 68 | `createPastor` | POST | `/api/v1/pastors` | `@PreAuthorize("@perm.has(authentication, 'PASTOR', 'CREATE')")` |
| 69 | `updatePastor` | PUT | `/api/v1/pastors/{id}` | `@PreAuthorize("@perm.has(authentication, 'PASTOR', 'UPDATE')")` |
| 70 | `deletePastor` | DELETE | `/api/v1/pastors/{id}` | `@PreAuthorize("@perm.has(authentication, 'PASTOR', 'DELETE')")` |

#### `PastorRoleController` — base path `/api/v1/pastor-roles` — 2 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 71 | `getPastorRoles` | GET | `/api/v1/pastor-roles` | `@PreAuthorize("@perm.has(authentication, 'PASTOR', 'VIEW')")` |
| 72 | `getPastorRole` | GET | `/api/v1/pastor-roles/{id}` | `@PreAuthorize("@perm.has(authentication, 'PASTOR', 'READ')")` |

#### `ChurchAdminController` — base path `/api/v1/church-admin` — 2 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 73 | `makeChurchAdmin` | PUT | `/api/v1/church-admin/{id}` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'UPDATE')")` |
| 74 | `churchHasAdmin` | GET | `/api/v1/church-admin/{id}` | `@PreAuthorize("@perm.has(authentication, 'CHURCH', 'VIEW') and @perm.has(authentication, 'CHURCH', 'READ')")` |

#### `UserChurchScopeController` — base path `/api/v1/users/{userId}/church-scopes` — 3 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 75 | `list` | GET | `/api/v1/users/{userId}/church-scopes` | `@PreAuthorize("@perm.has(authentication,'CHURCH','VIEW')")` |
| 76 | `add` | POST | `/api/v1/users/{userId}/church-scopes` | `@PreAuthorize("@perm.has(authentication,'CHURCH','UPDATE')")` |
| 77 | `remove` | DELETE | `/api/v1/users/{userId}/church-scopes/{churchId}` | `@PreAuthorize("@perm.has(authentication,'CHURCH','UPDATE')")` |

#### `SearchController` — base path `/api/v1/search` — 1 route

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 78 | `search` | GET | `/api/v1/search` | `@PreAuthorize("isAuthenticated()")` |

#### `AdminSearchReindexController` — base path `/api/v1/admin/search` — 2 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 79 | `reindex` | POST | `/api/v1/admin/search/reindex` | `@PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','SUPER_ADMIN')")` |
| 80 | `requeueFailedOutboxRows` | POST | `/api/v1/admin/search/outbox/requeue` | `@PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','SUPER_ADMIN')")` |

#### `DashboardController` — base path `/api/v1/dashboard` — 1 route

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 81 | `getCounters` | GET | `/api/v1/dashboard/counters` | None (filter: anyRequest authenticated) |

#### `ProfileController` (api-service) — base path `/api/v1/profile` — 2 routes

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 82 | `getProfile` | GET | `/api/v1/profile` | None (filter: anyRequest authenticated) |
| 83 | `updateProfile` | POST | `/api/v1/profile` | None (filter: anyRequest authenticated) |

#### `ScopeController` — base path `/api/v1/internal` — 1 route

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 84 | `currentScopes` | GET | `/api/v1/internal/scopes` | None (filter: anyRequest authenticated; reads caller identity from security context) |

#### `AuditLogController` (api-service) — base path `/api/v1/audit-logs` — 1 route

| # | Controller method | HTTP method | Full path | Auth annotation |
|---|-----------------|-------------|-----------|-----------------|
| 85 | `list` | GET | `/api/v1/audit-logs` | `@PreAuthorize("@perm.has(authentication,'SETTINGS','READ') or @perm.has(authentication,'ROLES','READ')")` |

## 5. Risk Notes for T004

- S2 api-service is the largest service (14 controllers, 52 routes). The `MemberController` (11 routes) and `ChurchController` (12 routes) form the largest single audit surface. The Backend Principal owns S2.
- S3 auth is the most sensitive service (27 routes, credential and token handling, three internal endpoints). The Defensive-Security Reviewer owns S3 and the shared JWT starter.
- S3 uses two different authority string styles (`DOMAIN:ACTION` versus `can_verb_domain`) with alias spellings for the same permission. T004 must record the single convention for S3 without changing runtime behavior.
- S3 permits `/api/v1/auth/**` and `/api/v1/roles/**` at the filter level. Routes 16–19 rely only on method security. T004 must verify that no hygiene change weakens this arrangement.
- S1 declares Spring Boot 4.1.0 while S2 and S3 declare 4.0.6. T004 must not change versions but must note the drift.
- All three runtime services declare Java 21, not the Java 25 LTS target named in the plan. T004 must record this fact and must not change the Java target.
