# Announcement Service

## Purpose and Ownership
- Purpose: Manage church-scoped announcements (create, update, soft-delete, list, read, count) for authenticated callers. (`src/api/announcement/src/main/java/com/mikkytrionze/announcement/api/AnnouncementController.java:31-85`, `src/api/announcement/src/main/java/com/mikkytrionze/announcement/application/service/AnnouncementServiceImpl.java:55-173`)
- Ownership: Maven coordinates `com.mikkytrionze:announcement:0.0.1-SNAPSHOT`, Spring Boot `4.1.3`, Java `25`. (`src/api/announcement/pom.xml:5-30`)
- Runtime role: HTTP REST service on port `83` with MySQL persistence, JWT auth, Redis-backed revocation/rate-limit checks, and outbound gRPC call to church-service for church identity resolution on create. (`src/api/announcement/src/main/resources/application.properties:1-40`, `src/api/announcement/src/main/java/com/mikkytrionze/announcement/config/GrpcConfig.java:12-33`, `src/api/announcement/src/main/java/com/mikkytrionze/announcement/config/SecurityConfig.java:21-43`)

## Directory Map
- `src/api/announcement/pom.xml` — Maven build, dependencies, plugins (compiler/Lombok, Spring Boot, Checkstyle, JaCoCo, Surefire). (`pom.xml:31-281`)
- `src/api/announcement/Dockerfile` — Multi-stage build/runtime image. (`Dockerfile:1-34`)
- `src/api/announcement/src/main/resources/` — Runtime config (`application.properties`, `application.yml` CORS) and Liquibase changelogs. (`application.properties:1-56`, `application.yml:1-6`, `db/changelog/db.changelog-master.xml:1-15`)
- `src/api/announcement/src/main/java/.../api/` — REST controller, request/response DTOs, role validation annotation. (`api/AnnouncementController.java`)
- `src/api/announcement/src/main/java/.../application/` — Service implementation, feed reader, idempotency guard, gRPC client adapter. (`application/service/AnnouncementServiceImpl.java`, `application/service/AnnouncementFeedReader.java`, `application/service/AnnouncementIdempotencyGuard.java`, `application/grpc/ChurchGrpcClientImpl.java`)
- `src/api/announcement/src/main/java/.../domain/` — Model (`Announcement`, `Audience`, `Priority`), repository, service interface, validation, gRPC port. (`domain/model/Announcement.java`, `domain/repository/AnnouncementRepository.java`)
- `src/api/announcement/src/main/java/.../security/` — JWT filter, permission evaluator, scope resolution, tier/audience guards, rate limit, token revocation. (`security/*`)
- `src/api/announcement/src/main/java/.../infrastructure/audit/` — Local audit record writer/forwarder port. (`infrastructure/audit/AnnouncementAuditWriter.java`)
- `src/api/announcement/src/main/java/.../observability/` — Request timing filter. (`observability/RequestTimingFilter.java`)
- `src/api/announcement/src/main/java/.../shared/exception/` — Error envelope and global exception mapping. (`shared/exception/GlobalExceptionHandler.java`)
- `src/api/announcement/src/test/java/` — Unit/contract/security/branch-coverage/performance-budget tests (no integration test source named `*IT` present). (`src/test/java/...`)

## Architecture and Data Flow

```mermaid
flowchart LR
    Client[Client/Caller] -->|HTTP JSON + Bearer JWT| RL[RateLimitFilter]
    RL -->|Redis INCR/EXPIRE, fail-open on Redis error| JWT[JwtAuthFilter]
    JWT -->|validate/revocation/epoch checks| SEC[Spring Security @PreAuthorize @perm]
    SEC --> CTRL[AnnouncementController]
    CTRL --> SVC[AnnouncementServiceImpl]
    SVC -->|scope check| SCOPE[ScopeService]
    SCOPE -->|local JDBC identity tables when present| DB[(MySQL church_announcement_db)]
    SCOPE -->|fallback HTTP GET /api/v1/internal/scopes| API[api-service]
    SVC -->|create: getChurchByToken| GRPC[ChurchService gRPC]
    SVC -->|read/write announcements| REPO[AnnouncementRepository/JPA]
    REPO --> DB
    SVC -->|create duplicate guard in-memory map| IDEM[AnnouncementIdempotencyGuard]
    SVC -->|create audit row + after-commit forward| AUD[AnnouncementAuditWriter]
    AUD --> DB
    AUD -->|optional post-commit forward; absent => outbox pending log| LEDGER[LedgerForwarder bean optional [UNVERIFIED implementation]]
    JWT -.->|blacklist/perm epoch lookup (fail closed)| REDIS[(Redis)]
    RL -.->|counter| REDIS
    GRPC -.->|unavailable/denied/invalid| ERR[GlobalExceptionHandler 4xx/5xx mapping]
    SVC -.->|scope denied/not found| ERR
```

```mermaid
sequenceDiagram
    participant C as Client
    participant F as Filters/Security
    participant CT as AnnouncementController
    participant S as AnnouncementServiceImpl
    participant G as ChurchGrpcClient
    participant R as AnnouncementRepository
    participant A as AnnouncementAuditWriter
    C->>F: POST /api/v1/announcements (Bearer, JSON, optional Idempotency-Key)
    F->>F: RateLimitFilter budget check (Redis when available)
    F->>F: JwtAuthFilter validate JWT + revocation + epoch
    F->>CT: Authenticated principal with authorities
    CT->>S: createAnnouncement(request, authentication) (@PreAuthorize ANNOUNCEMENTS:CREATE)
    S->>S: extract Bearer token from request context
    S->>G: getChurchByToken(token)
    G-->>S: churchId, churchName
    S->>S: scope check + role/expiry normalization + idempotency key resolve
    S->>R: save Announcement (or duplicate path)
    R-->>S: saved entity
    S->>A: write AuditCommand(CREATED/DUPLICATE)
    A-->>S: audit record persisted in tx
    S-->>CT: AnnouncementResponse
    CT-->>C: 201 Created JSON
```

```mermaid
sequenceDiagram
    participant C as Client
    participant F as Filters/Security
    participant CT as AnnouncementController
    participant S as AnnouncementServiceImpl
    participant G as ChurchGrpcClient
    participant EH as GlobalExceptionHandler
    C->>F: POST /api/v1/announcements (invalid/foreign/missing token context)
    F->>CT: Authenticated request
    CT->>S: createAnnouncement(...)
    alt missing bearer token in request attributes
        S-->>EH: IllegalStateException("Could not extract Bearer token...")
        EH-->>C: 400 BAD_REQUEST {"code":"BAD_REQUEST"}
    else gRPC church lookup fails
        S->>G: getChurchByToken(token)
        G-->>EH: StatusRuntimeException
        EH-->>C: mapped 4xx/503 with grpcCode detail
    else scope denied
        S-->>EH: AccessDeniedException
        EH-->>C: 403 AUTHZ_FORBIDDEN
    end
```

## Interfaces and Contracts
- Base path: `/api/v1/announcements`. (`api/AnnouncementController.java:25-27`)
- `GET /api/v1/announcements` — paged feed (`@PageableDefault(size=20, sort=createdAt,id DESC)`). Auth: `@perm.has(authentication,'ANNOUNCEMENTS','VIEW') or @perm.isMember(authentication)`. Returns `Page<AnnouncementResponse>`. (`AnnouncementController.java:34-44`)
- `GET /api/v1/announcements/{id}` — single read. Auth: `ANNOUNCEMENTS:READ`. Returns `AnnouncementResponse`. (`AnnouncementController.java:46-51`)
- `GET /api/v1/announcements/count` — visible count. Auth: `ANNOUNCEMENTS:VIEW`. Returns `{"count":N}`. (`AnnouncementController.java:53-58`, `AnnouncementCountResponse.java:16-22`)
- `POST /api/v1/announcements` — create. Auth: `ANNOUNCEMENTS:CREATE`. Validates body (`@Valid`), returns `201` with `AnnouncementResponse`. (`AnnouncementController.java:60-65`)
- `PUT /api/v1/announcements/{id}` — update. Auth: `ANNOUNCEMENTS:UPDATE`. Returns `200`. (`AnnouncementController.java:67-72`)
- `DELETE /api/v1/announcements/{id}` — soft-delete. Auth: `ANNOUNCEMENTS:DELETE`. Returns `202` with `true`. (`AnnouncementController.java:74-79`)
- Create request fields: `title` (required), `content` (required), `priority` enum (`LOW|MEDIUM|HIGH|URGENT`, required), `rolesAllowed` (required non-empty, `@KnownRoles` closed set), `expiresAt` (required, `@FutureOrPresent`, lenient parse), `audience` optional (`ALL|TARGETED|COMMUNICANT_ONLY`), `eligibleStandard` optional boolean. (`CreateAnnouncementRequest.java:35-61`, `Audience.java:6-10`, `Priority.java:3-5`)
- Update request has same validated fields as create (`title/content/priority/rolesAllowed/expiresAt` required; `audience/eligibleStandard` optional). (`UpdateAnnouncementRequest.java:35-61`)
- Error envelope: `ErrorResponse(timestamp,status,error,code,message,path,correlationId,details)`; includes `X-Correlation-ID` header. (`ErrorResponse.java:7-8`, `GlobalExceptionHandler.java:147-156`)
- Error mappings: validation/body parse -> `400 VALIDATION_ERROR`; bad arg -> `400 BAD_REQUEST`; access denied/not-found resource -> `403 AUTHZ_FORBIDDEN` (resource-not-found is masked as forbidden); auth failures -> `401`; gRPC status mapped by code (INVALID_ARGUMENT/NOT_FOUND/PERMISSION_DENIED/UNAUTHENTICATED/ALREADY_EXISTS/others -> 503); duplicate/conflict/persistence -> `409 CONFLICT`; generic -> `500 INTERNAL_ERROR`. (`GlobalExceptionHandler.java:36-145`)
- gRPC outbound contract: `ChurchServiceBlockingStub.getChurchByToken(GetChurchRequest.token)` returns church identity used for create. (`ChurchGrpcClientImpl.java:21-30`, `ChurchGrpcClient.java:16-17`)

## Configuration, Secrets, and Feature Flags
- `server.port=83`, `spring.application.name=announcement`. (`application.properties:1-2`)
- DB config: `spring.datasource.url` default `jdbc:mysql://localhost:3309/church_announcement_db?...`, username `sa`, password `${SPRING_DATASOURCE_PASSWORD}`; JPA `ddl-auto=none`, `show-sql=true`; Liquibase enabled `classpath:db/changelog/db.changelog-master.xml`. (`application.properties:4-17`)
- JWT config: `jwt.secret=${JWT_SECRET}`, `jwt.expiration=3600000`, `jwt.refreshExpiration=86400000`. (`application.properties:19-22`)
- Redis config: `spring.data.redis.timeout=2000ms` bounds every Redis command and `spring.data.redis.connect-timeout=1s` bounds connection establishment (below the command timeout, so a half-open Redis host fails fast instead of spending the command budget on the connect); host/port come from the deployment environment (`SPRING_DATA_REDIS_HOST/PORT`, set to `redis:6379` by docker-compose). Redis is a mandatory auth dependency, not an optional cache: revocation/epoch checks fail closed, so a Redis outage 401s every bearer request (blast radius: all authenticated announcement traffic). (`application.properties:24-32`, `docker-compose.yaml:249-266`)
- gRPC config: `grpc.server.host/port=localhost:7075` and `grpc.church.server.host/port=localhost:7075`; code reads only `grpc.church.server.*` (`GrpcConfig`). (`application.properties:31-38`, `GrpcConfig.java:15-29`)
- CORS config: `cors.allowed-origins` from `application.yml` (localhost dev origins); `CorsConfig` sets `allowCredentials(false)`, methods `GET,POST,PUT,DELETE,OPTIONS`, headers `*`. (`application.yml:1-6`, `CorsConfig.java:26-45`)
- Actuator exposure: `health,info,prometheus,metrics`; request latency histogram/percentiles enabled; SQL slow logging/metrics settings present. (`application.properties:46-56`)
- Rate limit: `app.rate-limit.budget-per-minute` default `120`; Redis key `rl:ann:{remoteAddr}:{uri}`; retry `60s`. (`RateLimitFilter.java:21-59`)
- Scope fallback URL: `api.service.url` default `http://localhost:82`; calls `/api/v1/internal/scopes` with forwarded bearer token. (`ScopeClient.java:25-49`)
- Security behavior: stateless sessions, CSRF disabled, all requests authenticated at HTTP layer, JWT and rate-limit filters added before `UsernamePasswordAuthenticationFilter`. (`SecurityConfig.java:25-43`)
- Feature flags: no dedicated feature flag. `[UNVERIFIED]` no toggles beyond property presence.
- Config-to-code drift:
  - `[DRIFT]` `grpc.server.host/port` are defined in `application.properties:25-27` but no code reads them; only `grpc.church.server.*` is used by `GrpcConfig`.
  - `[DRIFT]` `application.yml` contains only CORS origins; main runtime config is in `application.properties` (two config formats mixed). 
  - `[DRIFT]` `CorsConfig` bean exists but `SecurityConfig` does not explicitly enable CORS (`http.cors(...)`) and controller/service paths rely on security filter chain; CORS enforcement path is `[UNVERIFIED]`.

## State, Storage, and Migrations
- Primary table: `announcements` (id, church_id, church_name, title, content, priority, roles_allowed TEXT JSON/string, expires_at, audit cols, deleted). (`migrations/001-create.xml:10-57`, `migrations/002-update.xml:9-39`)
- Schema evolution:
  - `002-update.xml`: adds `expires_at`, unique `(title, church_id)`. 
  - `024-announcement-idempotency.xml`: adds nullable `idempotency_key` and unique `(church_id, idempotency_key)`.
  - `025-announcement-audit.xml`: creates `announcement_audit` table + indexes.
  - `026-announcements-church-name-non-unique.xml`: drops legacy unique on `church_name` (MySQL-targeted).
  - `v2/002-add-announcement-scope-fields.xml`: adds `church_id`, `created_by_user_id` if missing.
  - `v2/020-member-classification-tiers.xml`: adds `audience`, `eligible_standard`, index `(church_id,audience)`.
- Entity model: `Announcement` uses `@SQLRestriction("deleted = false")`, enum fields (`Priority`, `Audience`), `rolesAllowed` JSON converter with CSV fallback on read, defaults `audience=ALL`, `eligibleStandard=false`, `deleted=false`. (`domain/model/Announcement.java:41-164`)
- Repository queries: active/visible/count queries filter by church ids and audience/tier flags; visible ordering `createdAt DESC, id DESC`. (`domain/repository/AnnouncementRepository.java:20-49`)
- Runtime state:
  - MySQL is source of truth for announcements and audit rows.
  - Redis is a mandatory auth dependency, not an optional cache: token revocation/permission-epoch checks fail closed when Redis is absent, unreachable, or answers garbage, so a Redis outage turns every bearer request into a 401. Rate-limit counters share the same Redis but fail open. (`TokenRevocationService.java:35-57`, `RateLimitFilter.java:43-61`)
  - In-memory idempotency cache: `ConcurrentHashMap` in `AnnouncementIdempotencyGuard` (process-local, non-persistent). (`AnnouncementIdempotencyGuard.java:31-56`)
- Audit: create path writes `announcement_audit` row in transaction; forwards after commit via optional `LedgerForwarder` bean; no forwarder logs `ANNOUNCEMENT_AUDIT_OUTBOX_PENDING`. (`AnnouncementAuditWriter.java:125-190`)
- `[TODO/GAP]` Migration `024` adds `idempotency_key` column but entity/repository/service do not read/write it; idempotency is memory-only.

## Bells, Whistles, and Hidden Behaviors
- Member feed special case: list endpoint allows member identity (`@perm.isMember`) even without portal grant; service still enforces scope, tier, audience, and per-item roles. (`AnnouncementController.java:34-37`, `AnnouncementServiceImpl.java:55-69`)
- Scope resolution: super-admin bypass; otherwise tries local DB identity/scope tables then falls back to api-service `/api/v1/internal/scopes`; on errors returns empty scope (fail-closed). (`ScopeService.java:39-101`, `ScopeClient.java:29-49`)
- Tier model: resolved per request from authorities (`TIER_*`, `SUSPENDED`, `REVOKED`); unknown/unauthenticated resolves to guest/revoked context causing empty/denied visibility. (`MemberTierResolver.java:26-48`, `MemberTier.java:6-10`)
- Audience filtering: `TARGETED` requires standard/verified-communicant and `eligibleStandard=true`; `COMMUNICANT_ONLY` requires verified communicant; suspended treated as guest; revoked sees nothing. (`TierAudienceFilter.java:24-52`)
- Role filtering: per-item `rolesAllowed` supports canonical/`ROLE_` forms and `SUPER_ADMIN` bypass. (`TierAudienceFilter.java:54-90`)
- Feed reader scans paged DB windows and applies role filter in memory, with `EntityManager.clear()` per scan page to bound memory; O(visible rows). (`AnnouncementFeedReader.java:35-71`)
- Create behavior: resolves church via gRPC using caller bearer token; validates/normalizes roles and expiry; default audience `ALL`; sets `eligibleStandard` only when true; idempotency key from `Idempotency-Key` header else `announcement:{churchId}:{trimmedTitle}`. (`AnnouncementServiceImpl.java:87-113`)
- Update behavior: enforces scope, replaces title/content/priority/expiresAt; roles/audience/eligibleStandard updated only when provided. No audit write. (`AnnouncementServiceImpl.java:116-139`)
- Delete behavior: soft-delete (`deleted=true`, save). No audit write. (`AnnouncementServiceImpl.java:141-153`)
- Expiry normalization: zoneless datetime treated as church operating zone (`Africa/Lagos` default); zoned/offset converted to zone wall time; unparsable fails with `IllegalArgumentException`. (`AnnouncementExpiryNormalizer.java:21-96`)
- Date parsing: request deserializer accepts ISO local, offset datetime, `yyyy-MM-dd HH:mm:ss`, epoch seconds/millis (logs warn for lenient formats). (`CreateAnnouncementRequest.java:63-129`, `UpdateAnnouncementRequest.java:63-129`)
- Error masking: not-found and access-denied both return `403 AUTHZ_FORBIDDEN` ("Access denied"). (`GlobalExceptionHandler.java:103-121`)
- Rate-limit filter fails open on Redis errors (`catch Exception ignored`); bearer admission fails closed. `JwtAuthFilter` denies with 401 a non-access `type`, a present-but-unusable `uid`/`perm_epoch`, a stale epoch, a blacklisted `jti`, or Redis being absent/erroring (`AUTH_TOKEN_STALE`/`AUTH_TOKEN_REVOKED`). Two epoch absences stay tolerated: a legacy token with no `perm_epoch` claim, and an epoch claim whose per-user key is missing from Redis - a permission-epoch bump that never reached Redis can therefore leave an older token accepted until natural expiry (see risk register). (`RateLimitFilter.java:54-57`, `JwtAuthFilter.java:56-81`, `TokenRevocationService.java:35-57`)
- `[DEAD CODE]`/unused signal: `grpc.server.host/port` properties are not referenced by code. `[UNVERIFIED]` whether used by external tooling.

## Local Run, Build, and Test
- Local prerequisites (from config): MySQL reachable at configured DSN, Redis reachable (mandatory for authenticated use: revocation fails closed, so an outage 401s every bearer request; rate limiting alone degrades to fail-open), JWT secret and DB password env vars required, church gRPC endpoint reachable for create. (`application.properties:4-40`)
- Run (Maven wrapper): `cd src/api/announcement && ./mvnw spring-boot:run` (requires env vars/secrets). [UNVERIFIED] no repo script documents a full local bootstrap beyond compose.
- Build: `cd src/api/announcement && ./mvnw -B verify` (runs tests + Checkstyle + SpotBugs + JaCoCo check per pom). (`pom.xml:156-280`)
- Tests present under `src/test/java` (controller/security/contract/config/exception/observability/perf budget). Surefire includes `**/*Test.java`; fails if no tests. (`pom.xml:251-263`)
- Coverage gate: JaCoCo line/branch 95% (`BUNDLE`), excludes `AnnouncementApplication` and `config/GrpcConfig`. (`pom.xml:181-249`)

## Container and Chart Binding
- Dockerfile: `src/api/announcement/Dockerfile` (multi-stage).
  - Build stage: `maven:3.10.2-eclipse-temurin-25-noble`, copies `modules/jwt` and `modules/grpc-proto`, installs shared modules, builds `announcement` with `mvn ... clean package -Dmaven.test.skip=true -Djacoco.skip=true`. (`Dockerfile:3-15`)
  - Runtime stage: `eclipse-temurin:25.0.5.1_2-jre-noble`, non-root `app` user/group, copies jar to `/app/app.jar`, `EXPOSE 83`, `ENTRYPOINT ["java","-jar","/app/app.jar"]`. (`Dockerfile:17-33`)
- docker-compose binding: service `announcement` builds `src/api/announcement/Dockerfile` with context `src/api`, depends on `announcement-db` healthy, `api-service` healthy and `redis` healthy, publishes `83:83`, sets `SERVER_PORT`, datasource/JWT/Redis (`SPRING_DATA_REDIS_HOST/PORT`)/grpc/api-service env vars, rate-limit budget, healthcheck TCP port 83. (`docker-compose.yaml:240-277`)
- docker-compose DB: `announcement-db` MySQL 8.0, db `church_announcement_db`, volume `church_announcement_db`, host port `127.0.0.1:3309:3306`. (`docker-compose.yaml:481-503`, `8-18`)
- Compose integration references: api-service env includes `ANNOUNCEMENT_SERVICE_URL: http://announcement:83`. (`docker-compose.yaml:210-213`)
- Helm chart binding (`deploy/helm/church-platform/`):
  - No dedicated announcement Deployment/Service template found in `deploy/helm/church-platform/templates` (only api/auth/audit/web components present). `[TODO/GAP]`
  - `values.yaml` contains `config.announcementServiceEnabled: false` and `config.announcementServiceUrl: ""`. (`values.yaml:83-84`)
  - `configmap-app.yaml` injects `ANNOUNCEMENT_SERVICE_URL` only when configured. (`templates/configmap-app.yaml:71-73`)
  - Web nginx config hardcodes `/api/v1/announcements` to `503` JSON "announcement service is not part of this release" and never proxies. (`templates/configmap-web-nginx.yaml:125-130`)
  - No chart values for announcement image/resources/HPA/PDB/probes/initContainers. `[TODO/GAP]`
- Drift:
  - `[DRIFT]` docker-compose deploys/runs announcement service; Helm chart does not deploy it and explicitly blocks its API path at web ingress with 503 while also exposing `announcementServiceEnabled/Url` config keys.

## Manager Risk Register

| Severity | Risk | Evidence |
|---|---|---|
| High | Announcement API is deployable in docker-compose but blocked/not deployed in Helm chart; production-like chart path returns 503 for `/api/v1/announcements`. | `docker-compose.yaml:240-276`; `deploy/helm/church-platform/templates/configmap-web-nginx.yaml:125-130`; `deploy/helm/church-platform/values.yaml:83-84`; no `announcement` workload template under `deploy/helm/church-platform/templates/`. |
| High | Idempotency is process-local only (`ConcurrentHashMap`) while DB migration adds `idempotency_key` unique constraint not used by code; duplicate protection is not durable across instances/restarts and DB-level idempotency contract is incomplete. | `application/service/AnnouncementIdempotencyGuard.java:31-56`; `db/changelog/migrations/024-announcement-idempotency.xml:32-63`; `domain/model/Announcement.java` has no idempotency field; `AnnouncementServiceImpl.java:93-113` uses header/memory guard. |
| High | Create flow depends on request-context bearer token extraction and outbound gRPC church lookup; missing header/context fails as 400 and gRPC failures map to 4xx/503, making create availability coupled to gateway/header propagation and church-service health. | `AnnouncementServiceImpl.java:164-173`, `88-92`; `GlobalExceptionHandler.java:59-91`, `103-106`. |
| Medium | Scope fallback to api-service fails closed to empty scope on errors; outage/misconfig can deny legitimate access (availability/authz dependency). | `ScopeService.java:59-69`; `ScopeClient.java:29-49`. |
| Medium | Redis is a single mandatory dependency for bearer admission: revocation checks fail closed, so a Redis outage 401s every authenticated request (full denial of the announcement API), while rate limiting alone would fail open. | `TokenRevocationService.java:35-57`; `RateLimitFilter.java:43-61`; `docker-compose.yaml:249-266` |
| Low | A missing per-user epoch key is treated as fresh, and the auth-side epoch write is best-effort (`catch Exception ignored`): a permission-epoch bump that fails to reach Redis is durably lost, so an older access token stays accepted until natural expiry. No DB fallback exists; documented, not fixed. | `TokenRevocationService.java:46-57`; `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/SessionCutoffService.java:27` |
| Medium | Feed/count paths load/filter role-eligible rows in memory (`countVisible` uses `Pageable.unpaged()` and stream count; feed scans pages). Large datasets can increase latency/memory/DB load. | `AnnouncementServiceImpl.java:156-173`, `55-69`; `AnnouncementFeedReader.java:35-71`. |
| Medium | Resource-not-found is masked as `403 AUTHZ_FORBIDDEN`, reducing observability/client correctness for missing IDs. | `GlobalExceptionHandler.java:115-118`; service throws `ResourceNotFoundException` in read/update/delete. (`AnnouncementServiceImpl.java:73-152`) |
| Low | Config drift/noise: unused `grpc.server.*` properties; mixed `application.properties`/`application.yml`; CORS bean present but security CORS wiring not explicit. | `application.properties:31-38`; `GrpcConfig.java:15-19`; `application.yml:1-6`; `CorsConfig.java:21-45`; `SecurityConfig.java:33-43`. |
| Low | Update/delete operations do not write audit records; only create writes audit. `[TODO/GAP]` if audit completeness is required. | `AnnouncementServiceImpl.java:87-153`; `AnnouncementAuditWriter.java:125-138`. |
