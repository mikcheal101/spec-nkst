# API Service (`api-service`) Service Documentation

## Purpose and Ownership
- Purpose: Spring Boot service that manages church, member, leadership, profile, dashboard, search, and admin-scope operations for the NKST platform. Evidence: `src/api/api-service/pom.xml` (artifact `church`, Spring Boot 4.0.10), `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/ChurchManagementApplication.java`.
- Ownership: Code ownership is not declared in repository files inspected. `[UNVERIFIED]`
- Runtime role: HTTP API on port `82` and gRPC port `7075` (`Dockerfile`, `application.properties`, Helm/Compose config).

## Directory Map
- `src/api/api-service/pom.xml` - Maven build, dependencies, quality/test plugins.
- `src/api/api-service/Dockerfile` - Multi-stage build and runtime image.
- `src/api/api-service/src/main/resources/application.properties` - Base runtime config (DB/Redis/Kafka/JWT/actuator/search/dashboard defaults).
- `src/api/api-service/src/main/resources/application.yml` - Additional typed config (CORS, auth-service client, reconciliation, dashboard/announcement/search defaults, multipart limits).
- `src/api/api-service/src/main/resources/db/changelog/` - Liquibase master and migrations (`db.changelog-master.xml`, `migrations/*`, `v2/*`).
- `src/api/api-service/src/main/resources/elasticsearch/mappings/` - `churches-v1.json`, `members-v1.json`.
- `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/` - Application code by domain:
  - `church/api|application|domain|infrastructure` - church CRUD, sub-church/admin assignment endpoints.
  - `churchAdmin/...` - sub-church admin assignment and outbox publisher/dispatcher.
  - `member/api|application|domain|infrastructure` - member CRUD/search/directory/verification/tier/profile flows.
  - `deacon/`, `elder/`, `pastor/` - leadership role APIs/services.
  - `dashboard/api|application|domain|infrastructure` - dashboard counters and provider aggregation.
  - `search/api|application|domain|infrastructure` - search query, ES gateway/fallback, outbox, reindex, health indicator.
  - `profile/` - profile API.
  - `shared/` - security, config, audit, exception handling, util.
- `src/api/api-service/src/test/java/` - Unit/integration/contract/architecture tests (present; not exhaustively enumerated). `[UNVERIFIED]` (coverage not measured in this task).

## Architecture and Data Flow

```mermaid
flowchart LR
  C[Client/Caller] -->|HTTP :82 /api/v1/*| N[Nginx/Ingress -> api-service Service]
  N --> A[api-service\nSpring Boot]
  A -->|JPA/Liquibase| M[(MySQL\nchurch_api_db)]
  A -->|cache/rate-limit| R[(Redis)]
  A -->|produce/consume events| K[(Kafka)]
  A -->|index/query derived read model| E[(Elasticsearch)]
  A -->|internal auth calls| AU[Auth Service]
  A -->|dashboard announcement count| AN[Announcement Service]

  E -.->|degraded/unavailable| F[Fallback/circuit + outbox retry\n[UNVERIFIED exact fallback behavior]]
  K -.->|publish/dispatch failure| O[Outbox rows + scheduled retry/terminal state]
  AU -.->|timeout/error| X[Request fails or reconciliation retries\n[UNVERIFIED endpoint-specific outcome]]
```

```mermaid
sequenceDiagram
  autonumber
  participant Client
  participant API as api-service Controller
  participant Sec as Security/RateLimit/Perm
  participant Svc as Domain Service
  participant DB as MySQL
  participant OB as Outbox/Search Dispatcher

  Client->>API: GET /api/v1/members?...
  API->>Sec: JWT/authn + @PreAuthorize/@perm + rate limit
  Sec-->>API: allowed
  API->>Svc: getAllMembers(...)
  Svc->>DB: scoped query
  DB-->>Svc: page result
  Svc-->>API: MemberResponse page
  API-->>Client: 200 JSON

  Note over Client,API: Key failure path (auth/rate limit)
  Client->>API: GET /api/v1/search?q=...
  API->>Sec: rate-limit / auth check
  alt over budget
    Sec-->>Client: 429 RATE_LIMITED + Retry-After
  else unauthenticated (protected non-permitAll)
    Sec-->>Client: 401 AUTH_UNAUTHORIZED
  else search backend/index issue
    API->>Svc: search(...)
    Svc-->>API: SearchException / degraded path [UNVERIFIED exact case]
    API-->>Client: mapped 4xx/5xx error envelope
  end
```

Notes:
- `SecurityConfig` enforces stateless JWT security and method security; `/api/v1/members/me/verification/**` and `/api/v1/members/verification/**` are `permitAll` at HTTP layer so controllers return contract envelopes (`SecurityConfig.java`).
- Rate limiting uses Redis key `rl:api:{actor}:{uri}` when Redis is available; failures in Redis increment/expire are swallowed (`RateLimitFilter.java`), which fails open on Redis errors. The whole Redis operation is bounded by `app.rate-limit.redis-timeout-ms=150ms` (not one command): the filter runs INCR plus at most one EXPIRE on a virtual thread and waits at most 150 ms, so a hanging Redis releases the request thread instead of stacking commands. The first hit and every over-budget request arm the TTL; a below-budget request arms it only when it is missing (`EXPIRE NX`). A failed EXPIRE is swallowed and never deletes the key (a delete could drop the TTL a concurrent request just armed): a key that lost its TTL is healed by the next request, so no actor is locked out permanently while traffic continues (if all traffic stops, the stale key remains until the next request). `[DRIFT]` (availability protection vs. fail-closed expectation is not documented).
- Token revocation is the opposite policy: `TokenRevocationService` (used by `AccessTokenGate` on both the HTTP and gRPC edges) fails closed, and Redis commands time out after 2000 ms (`spring.data.redis.timeout`, same value as auth; Lettuce's default is 60 s) with a 1000 ms TCP connect timeout (`spring.data.redis.connect-timeout`, Lettuce default 10 s). During a Redis outage or timeout every token-bearing request is denied: on the HTTP edge with `401 AUTH_TOKEN_REVOKED` (blacklist lookup failed) or `401 AUTH_TOKEN_STALE` (permission-epoch lookup failed), on the gRPC edge with the equivalent transport error. The blast radius is the entire authenticated surface (HTTP and gRPC), not just rate limiting - accepted to never admit revoked tokens. In the same outage the rate limiter above fails open, so throttling is lost while legitimate traffic is denied. A present `perm_epoch` whose `user:perm_epoch:<uid>` key is missing allows the token (indistinguishable from an evicted key or a swallowed cutoff write); documented residual that needs a database fallback to close.
- Redis per-request arithmetic (worst case, commands are sequential). Request-thread ceiling: 150 ms for the bounded rate-limit wait plus the two fail-closed revocation checks, each bounded by the 2000 ms command timeout and, when the connection must be re-established, the 1000 ms connect timeout, i.e. 0.15 + 2 x (2.0 + 1.0) = 6.15 s pathological and 0.15 + 2 x 2.0 = 4.15 s with healthy connections (the typical half-open path). Total Redis command time, counting the rate limiter's virtual-thread task (INCR plus at most one EXPIRE, not awaited by the request thread) as well, adds 2 x (2.0 + 1.0) = 6.0 s, i.e. about 12.15 s in the pathological case. Unauthenticated traffic is bounded by the 150 ms rate-limit budget. A cross-filter per-request Redis budget is not implemented: the fail-open limiter and the fail-closed revocation checks have opposite policies, so a shared budget would couple them. The 150 ms task may linger on its virtual thread until the Lettuce timeout, but no Tomcat thread waits for it.

## Interfaces and Contracts
- HTTP base: `/api/v1/*` (controllers under `church`, `member`, `deacon`, `elder`, `pastor`, `profile`, `dashboard`, `search`, `shared/audit`, `shared/security`).
- Representative endpoints (from controllers):
  - Churches: `GET/POST /api/v1/churches`, `GET/PUT/DELETE /api/v1/churches/{id}`, sub-church and admin-assignment routes (`ChurchController.java`).
  - Members: `GET/POST/PUT/DELETE /api/v1/members...`, directory/search, guest creation, credential retry (`MemberController.java`).
  - Dashboard: `GET /api/v1/dashboard/counters` (`DashboardController.java`, no explicit `@PreAuthorize` on method; class relies on global auth except permitAll paths). `[UNVERIFIED]` intended access policy beyond global auth.
  - Search: `GET /api/v1/search` (`SearchController.java`, `@PreAuthorize("isAuthenticated()")`).
  - Admin search: `POST /api/v1/admin/search/reindex`, `POST /api/v1/admin/search/outbox/requeue` (`AdminSearchReindexController.java`, super-admin only).
  - Internal scope API: `GET /api/v1/internal/scopes` (`ScopeController.java`) for sibling services; exposes unrestricted flag or scoped church IDs.
  - Audit logs: `GET /api/v1/audit-logs` (`AuditLogController.java`, exactly `AUDIT:READ` plus legacy aliases `CAN_READ_AUDIT`/`can_read_audit`; no role bypass - `ROLE_SUPER_ADMIN`/`SUPER_ADMIN`, `SETTINGS:READ`/`ROLES:READ` are all rejected; installation-wide read with no church predicate, matching the auth-owned endpoint for the same path under FR-043a).
- gRPC: server port configured (`grpc.server.port: 7075` / `GRPC_SERVER_PORT`), but gRPC service implementations are not documented in this file. `[UNVERIFIED]`
- Error contracts:
  - Global JSON envelope via `GlobalExceptionHandler` + `ErrorResponse` (codes include `NOT_FOUND`, `BAD_REQUEST`, `VALIDATION_ERROR`, `AUTHZ_FORBIDDEN`, `AUTH_UNAUTHORIZED`, `RATE_LIMITED`, `CONFLICT`, etc.).
  - Profile endpoints use `MemberProfileErrorEnvelope` on selected auth/rate-limit paths.
  - Search errors map through `SearchException`/`SearchErrorCode`.

## Configuration, Secrets, and Feature Flags
- Core config files: `src/api/api-service/src/main/resources/application.properties`, `application.yml`.
- Secrets / sensitive env vars (must be injected; do not commit): `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET`, `INTERNAL_AUTH_TOKEN`, `SEARCH_ELASTICSEARCH_PASSWORD` (code supports binding in `SearchProperties`), `METRICS_SCRAPE_TOKEN` (filter).
- Selected env/config keys:
  - DB: `SPRING_DATASOURCE_URL/USERNAME/PASSWORD`, `spring.jpa.hibernate.ddl-auto=update` (base properties).
  - Redis: `SPRING_DATA_REDIS_HOST/PORT`, command timeout `spring.data.redis.timeout=2000ms`, connect timeout `spring.data.redis.connect-timeout=1000ms` (and SSL/password via Helm config/secret env).
  - Kafka: `SPRING_KAFKA_BOOTSTRAP_SERVERS`, topics (`spring.kafka.topic.*`), consumer group `api-service-group`.
  - Auth integration: `services.auth.url`, `services.auth.internal-token`, timeout settings (`application.yml`).
  - Announcement/dashboard: `ANNOUNCEMENT_SERVICE_URL`, dashboard provider toggles/URLs/timeouts.
  - Search: `search.elasticsearch.*`, `search.index.*`, `search.outbox.*`, `search.fallback.circuit-open-ms`.
  - Rate limit: `APP_RATE_LIMIT_BUDGET_PER_MINUTE`, `APP_RATE_LIMIT_SEARCH_BUDGET_PER_MINUTE`, `APP_RATE_LIMIT_REDIS_TIMEOUT_MS` (default 150 ms, bounds the whole rate-limit Redis operation).
  - Feature flags: `church.features.memberSelfService` / `FEATURE_MEMBER_SELF_SERVICE`, `FEATURE_MEMBERS_PROVISIONING_RECONCILIATION`, outbox/reconciliation toggles.
  - Actuator: exposed endpoints are health, info, prometheus and metrics (`management.endpoints.web.exposure.include`), plus health probes/search group settings.
- CORS defaults: localhost origins in `application.yml` (`CorsProperties`); Helm configmap sets `CORS_ALLOWED_ORIGINS` from values.

## State, Storage, and Migrations
- Primary state: MySQL schema `church_api_db` (Compose/Helm/config). JPA entities/repositories exist across domains. `[UNVERIFIED]` full table inventory.
- Migrations: Liquibase enabled (`spring.liquibase.enabled=true`), changelog `classpath:db/changelog/db.changelog-master.xml`.
- Migration scope (from master): member/church init and updates, user church scopes, church lifecycle/name uniqueness, admin assignment/audit/outbox, search outbox, member event outbox/scope indexes/role uniqueness, member verification/tier changes (v2 020-025).
- Caches: Redis used for Spring cache (`CacheConfig`, caches `churches`, `pastors`) and rate limiting (`RateLimitFilter`).
- Messaging/state side effects: Kafka producer/consumer configured; outbox dispatchers exist for church-admin, member, and search (`*OutboxDispatcher` classes).
- Derived read model: Elasticsearch indexes for churches/members (`resources/elasticsearch/mappings/*`, search infrastructure).

## Bells, Whistles, and Hidden Behaviors
- Scheduling enabled (`@EnableScheduling`): search outbox dispatcher (`fixedDelayString=${search.outbox.poll-ms:1000}`), church-admin outbox dispatcher, member outbox dispatcher, member credential reconciliation job (per code search).
- Search outbox dispatch uses after-commit event trigger plus scheduled polling; interactive dispatch runs on a dedicated daemon thread to avoid `refresh=wait_for` latency on request path (`SearchOutboxDispatcher.java`).
- Search index health indicator is custom (`searchIndexHealth`) and readiness group excludes Elasticsearch health by config (`application.properties` comment).
- Metrics scrape endpoint `/actuator/prometheus` has a dedicated token auth filter (`MetricsScrapeAuthFilter`) with constant-time comparison and fixed 401 envelope.
- Rate-limit filter returns profile-specific envelope for `/members/me/profile/**` paths and global envelope elsewhere.
- `SecurityUtils` resolves caller identity by JWT `uid` claim first, then safe fallback; supports scoped church hierarchy and active sub-church assignments.
- `GlobalExceptionHandler` maps data-integrity conflicts to fixed codes/messages for known assignment/church-name constraints.
- `.DS_Store` files exist under resources/db paths. `[TODO/GAP]` remove non-source artifacts from resources.

## Local Run, Build, and Test
- Local prerequisites (from config): Java 25, Maven wrapper, MySQL, Redis, Kafka, Elasticsearch; auth/announcement services for integrated flows. `[UNVERIFIED]` minimal local profile without all dependencies.
- Build (service folder): `cd src/api/api-service && ./mvnw -B verify` (CI-shaped full verify; required before push for backend module per repo rules).
- Local run (raw): `cd src/api/api-service && ./mvnw spring-boot:run` (requires env vars/secrets and dependency services). `[UNVERIFIED]`
- Docker/Compose: `docker compose -f docker-compose.yaml up -d --build` or E2E override `docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build` (repo root; see `AGENTS.md`).
- Tests present under `src/api/api-service/src/test/java` (architecture, controller, service, repository, integration). No test execution performed in this task.

## Container and Chart Binding
- Dockerfile: `src/api/api-service/Dockerfile`.
  - Multi-stage: build from `maven:3.10.2-eclipse-temurin-25-noble`, runtime from `eclipse-temurin:25.0.5.1_2-jre-noble`.
  - Builds local modules first (`modules/jwt/mikkytrionze-jwt-security-starter`, `modules/grpc-proto/mikkytrionze-grpc-proto`) then packages `api-service` with tests/checks skipped in image build (`-Dmaven.test.skip=true -Djacoco.skip=true`).
  - Runtime: non-root user/group `10001:10001`, copies `app.jar`, exposes `82 7075`, `ENTRYPOINT ["java","-jar","/app/app.jar"]`.
- Docker Compose binding (`docker-compose.yaml`, `api-service` service): builds `src/api` + `api-service/Dockerfile`; ports `82:82`, `127.0.0.1:7075:7075`; depends on `api-db`, `redis`, `kafka`, `elasticsearch` health; injects datasource/JWT/internal token/auth-service/announcement/ES/rate-limit env vars.
- Helm chart:
  - Deployment: `deploy/helm/church-platform/templates/api-service-deployment.yaml` (`apps/v1`, rolling update, serviceAccount, config checksum annotation, optional migration initContainer wait, TCP startup/readiness/liveness probes on HTTP port).
  - Service: `deploy/helm/church-platform/templates/api-service-service.yaml` (ClusterIP ports `http` and internal `grpc`).
  - Config: `deploy/helm/church-platform/templates/configmap-app.yaml` (`*-api-config` sets `SERVER_PORT`, `GRPC_SERVER_PORT`, datasource/redis/auth/announcement/elasticsearch/management env).
  - Values: `deploy/helm/church-platform/values.yaml` (`workloads.apiService` replicas/resources/probes/PDB config; image config under `images.apiService`; secrets refs).
  - NetworkPolicy: `deploy/helm/church-platform/templates/networkpolicy-api-service.yaml` allows ingress from gateway/ingress namespace/web/monitoring on HTTP only; egress to DNS/auth/mysql/redis (and Istio control plane when enabled). gRPC not exposed.
- Resources/probes/PDB/HPA:
  - Resources (values): requests `250m/512Mi`, limits `1/1Gi`.
  - Probes (values + deployment): TCP startup/readiness/liveness on `http` port.
  - PDB: values define `workloads.apiService.pdb.enabled=true`, `minAvailable=1`, but no `api-service-pdb.yaml` template exists. `[TODO/GAP]`
  - HPA: no `api-service-hpa.yaml` template found. `[TODO/GAP]`

## Manager Risk Register

| Severity | Risk | Evidence | Impact |
|---|---|---|---|
| High | Rate limiter fails open when Redis errors occur | `src/api/api-service/src/main/java/.../shared/security/RateLimitFilter.java` catches Redis increment/expire exceptions and continues filter chain; the operation is bounded to 150 ms and a failed EXPIRE is swallowed (the next request re-arms the missing TTL) | Abuse/traffic spike can bypass API rate limiting during Redis degradation |
| Medium | Token revocation fails closed with no Redis fallback: a Redis outage 401s all authenticated traffic | `TokenRevocationService.java` denies on Redis absence/timeout; `application.properties` sets `spring.data.redis.timeout=2000ms` and `spring.data.redis.connect-timeout=1000ms` | Full authenticated-surface outage (HTTP+gRPC) during Redis degradation; accepted tradeoff over admitting revoked tokens. Request-thread ceiling 6.15 s worst case (4.15 s with healthy connections); ~12.15 s total Redis command time including the rate-limiter task |
| Low | A missing `user:perm_epoch:<uid>` key allows a present-epoch token | `TokenRevocationService.isEpochStale` returns `false` when the key is absent; indistinguishable from eviction or a swallowed cutoff write | A revoked token can pass after key eviction/flush until the epoch is rewritten; documented residual, needs a DB fallback |
| High | DB schema auto-update enabled while Liquibase is also enabled | `application.properties`: `spring.jpa.hibernate.ddl-auto=update`, `spring.liquibase.enabled=true` | Schema drift/unintended DDL at runtime; migration discipline weakened |
| Medium | PDB configured in values but no api-service PDB template rendered | `deploy/helm/church-platform/values.yaml` (`workloads.apiService.pdb.*`), no `deploy/helm/church-platform/templates/api-service-pdb.yaml` | Expected disruption protection may not exist in cluster |
| Medium | HPA not defined for api-service | No `deploy/helm/church-platform/templates/api-service-hpa.yaml`; values contain no `apiService` autoscaling block | Manual scaling only; capacity risk under load |
| Medium | Actuator/metrics exposure relies on network controls and app auth filters; probes use TCP only | `application.properties` actuator exposure + security comments; `MetricsScrapeAuthFilter` protects `/actuator/prometheus`; deployment uses TCP probes | Misconfiguration could expose operational endpoints or weaken health signaling semantics |
| Medium | Image build skips tests and quality gates in Docker build stage | `src/api/api-service/Dockerfile` uses `-Dmaven.test.skip=true -Djacoco.skip=true` in module install/package | Buildable image does not prove correctness; relies on separate CI enforcement |
| Low | Internal gRPC surface exists but contract/ownership is unclear in docs | `Dockerfile`/service/config expose 7075; no gRPC controller/service doc in this file | Operational and security review ambiguity |
| Low | Non-source `.DS_Store` files in resources | `src/api/api-service/src/main/resources/db/.DS_Store`, `.../migrations/.DS_Store` | Noise in source artifact; minor hygiene risk |

**[DRIFT] notes (config/contract mismatches):**
- `application.properties` uses local defaults (`localhost` DB/Redis/Kafka/ES, `ddl-auto=update`) while Compose/Helm inject service DNS/env-based settings. This is expected for local base config but creates environment drift risk if defaults are used outside local dev.
- Helm values declare `workloads.apiService.pdb` but no api-service PDB template exists (config-to-template drift).
- `RateLimitFilter` comment says "production defaults" but it silently allows requests when Redis errors occur (behavioral drift from strict rate-limiting expectation). `[UNVERIFIED]` intended fail-open policy.
