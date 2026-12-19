# Purpose and Ownership

- Service: `church-auth-service` (Spring Boot 4.0.10, Java 25, Maven). Root package: `com.mikkytrionze.auth` (`src/api/auth/src/main/java/com/mikkytrionze/auth/ChurchManagementApplication.java`).
- Purpose (code-observed): authentication, credential lifecycle (temporary credential, first-login, forced rotation), refresh-token rotation, onboarding/profile gating, user governance/directory internal APIs, role/permission lookup, audit/config endpoints, and Kafka-driven member/church-admin role event handling.
- Ownership: not declared in code/manifests. `[UNVERIFIED]` (no CODEOWNERS/service owner metadata in `src/api/auth`).

# Directory Map

- `pom.xml` - Maven coordinates (`com.mikkytrionze:church:0.0.1-SNAPSHOT`), dependencies, Checkstyle/SpotBugs/JaCoCo gates.
- `Dockerfile` - multi-stage build/runtime image.
- `src/main/java/com/mikkytrionze/auth/` - application code.
  - `user/` - auth, first-login, onboarding, step-up, governance, internal credential/directory controllers; auth/credential/rate-limit services; security filters/config; JPA entities/repos.
  - `common/` - shared API exceptions/handler, audit/config controllers, Kafka config/consumer/dispatcher/strategies, observability, policy constants.
  - `roles/` - role/permission API, services, mappers, domain models/repos.
- `src/main/resources/application.properties` - default datasource/JWT/Redis/Kafka/actuator/rate-limit properties.
- `src/main/resources/application.yml` - CORS allow-list and `auth.*` credential/rate-limit/internal token properties.
- `src/main/resources/db/changelog/` - Liquibase master (`db.changelog-master.xml`) and v1/v2 changesets (`001`-`022`).
- `src/test/java/com/mikkytrionze/auth/` - JUnit tests (architecture/contract/controller/integration/security/service/etc.).
- Deploy bindings (outside module): `docker-compose.yaml` (`auth` service), `deploy/helm/church-platform/templates/auth-*.yaml`, `configmap-app.yaml`, `externalsecret-auth.yaml`, `values.yaml`.

# Architecture and Data Flow

```mermaid
flowchart LR
  Client[Client/Caller] -->|HTTP :81 /api/v1/auth/**| AuthSvc[Auth Service\nSpring Boot]
  Internal[Internal service caller\nsame network] -->|HTTP /internal/** + X-Internal-Service-Token| AuthSvc
  AuthSvc -->|JPA/Liquibase JDBC| MySQL[(MySQL auth DB)]
  AuthSvc -->|rate limit / token blacklist / counters| Redis[(Redis)]
  AuthSvc -->|consume member/church-admin/elder/deacon events| Kafka[(Kafka topics)]
  AuthSvc -->|produce user-updated event via KafkaTemplate config| Kafka
  AuthSvc -->|actuator metrics/health/info/prometheus| Ops[Prometheus/Scrape caller]
  MySQL -.->|connection/query failure| AuthSvc
  Redis -.->|unavailable => 429 fail-closed for member limiter| AuthSvc
  Kafka -.->|consume failure/retry semantics| AuthSvc
  AuthSvc -.->|DB lock/contention on refresh rotate| RetryFailClosed[Fail closed / reuse-style denial]
```

Notes:
- Kafka producer bean exists (`KafkaConfig.producerFactory` / `KafkaTemplate`), and publish use is implied by code/docs/comments (e.g. internal credential controller comment "only ... user-updated publisher"); concrete publish call sites were not fully traced. `[UNVERIFIED]`
- Consumer retry/DLQ behavior is not explicitly configured in module properties/code shown; Spring/Kafka defaults apply. `[UNVERIFIED]`

```mermaid
sequenceDiagram
  participant C as Client
  participant F as AuthToken/Security Filters
  participant AC as AuthController/AuthServiceImpl
  participant DB as MySQL
  participant R as Redis

  C->>AC: POST /api/v1/auth/sign-in (username,password)
  AC->>R: checkSignIn (per-principal + per-source, atomic INCR+EXPIRE)
  R-->>AC: allowed
  AC->>DB: load user + authenticate + evaluate credential state
  DB-->>AC: user/state
  AC->>DB: create refresh token record
  AC-->>C: 200 SignInResponse (tokens, securityState, rotationRequired)

  Note over C,AC: Key failure path (rate limit / Redis unavailable)
  C->>AC: POST /api/v1/auth/sign-in
  AC->>R: checkSignIn
  R-->>AC: unavailable/error or limit exceeded
  AC->>DB: audit AUTH_SIGN_IN DENIED RATE_LIMITED (best effort path in code)
  AC-->>C: 429 RATE_LIMITED + Retry-After
```

# Interfaces and Contracts

- Public HTTP (Spring MVC):
  - `POST /api/v1/auth/sign-in`, `/refresh`, `/sign-out` (`user/api/AuthController.java`).
  - `POST /api/v1/auth/first-login`, `/api/v1/auth/first-login/change-password` (`user/api/FirstLoginController.java`).
  - `/api/v1/auth/onboarding/*` (`user/api/OnboardingController.java`; GET status, PUT profile).
  - Additional auth/user controllers present: `StepUpController`, `ProfileSecurityController`, `MeController`, `UserGovernanceController`, `InternalCredentialController`, `InternalUserDirectoryController` (endpoint details in those classes). `[UNVERIFIED]` for full route inventory.
  - Role/audit/config controllers: `roles/api/RoleController.java`, `common/api/AuditLogController.java`, `common/api/SystemConfigurationController.java`.
- Security/contract behavior (code):
  - Stateless Spring Security (`WebSecurityConfig`): CSRF disabled; CORS enabled from `cors.allowed-origins`; `/api/v1/auth/first-login/**`, `/api/v1/auth/onboarding/**`, `/internal/**`, `/api/v1/auth/**`, `/api/v1/roles/**` are `permitAll()` at HTTP layer, with method-level/filters adding checks.
  - Filter chain: `RequestTimingFilter` before auth; `InternalServiceTokenFilter` and `AuthTokenFilter` before `UsernamePasswordAuthenticationFilter`; `MetricsScrapeAuthFilter` before `AuthTokenFilter`; `SecurityStateFilter` after `AuthTokenFilter`.
  - `InternalServiceTokenFilter` protects `/internal/**` (including encoded/normalized path checks) with `X-Internal-Service-Token`; blank configured token fails closed with 401 `AUTH_UNAUTHORIZED`.
  - `AuthTokenFilter` validates JWT signature/claims, blacklist (`TokenBlacklistService`), required security claims, credential epoch, and permission epoch; returns 401 `AUTH_TOKEN_REVOKED`/`AUTH_TOKEN_STALE`.
  - `SecurityStateFilter` enforces DB-authoritative gate: rotation-gated accounts get 403 `ROTATION_REQUIRED` except allow-listed paths (`GET /api/v1/auth/onboarding/status`, `POST /api/v1/auth/first-login/change-password`, `/api/v1/auth/refresh`, `/api/v1/auth/sign-out`, `/api/v1/auth/sign-in`); profile-only gated blocks except `PUT /api/v1/auth/onboarding/profile`; non-active account -> 401 `AUTH_ACCOUNT_NOT_ELIGIBLE`.
  - Error envelope: `ApiErrorResponse` / `GlobalExceptionHandler` (`X-Correlation-ID` preserved/generated; Retry-After for 429/503 when `retryAfterSeconds` present).
- Messaging contracts (Kafka):
  - Consumed topics (properties): `member-created-topic`, `member-deleted-topic`, `church-admin-updated-topic`, `user-updated-topic` (configured), `elder-created-topic`, `deacon-created-topic`.
  - Consumer group: `${spring.kafka.consumer-group-id}` = `auth-service-group`.
  - Listener class: `KafkaEventConsumer` handles member-created/deleted, church-admin-updated, elder-created, deacon-created. No listener found for `user-updated-topic` in this module. `[DRIFT]`/`[TODO/GAP]` (topic configured but no consumer in auth module).
  - Trusted JSON packages configured: `com.mikkytrionze.member.application.dto,com.mikkytrionze.churchAdmin.application.dto,com.mikkytrionze.elder.application.dto,com.mikkytrionze.deacon.application.dto`.
  - Strategy handling: `KafkaEventDispatcher` dispatches by event class; `MemberCreatedStrategy` is idempotent (`MemberEventIdempotencyService`), bounded retry for link resolution (8 attempts, capped exponential backoff), refuses auto-link when account not provisioned for member; `MemberDeletedStrategy` disables/clears roles+permissions, cuts sessions, removes link, marks processed after commit.

# Configuration, Secrets, and Feature Flags

- Runtime config (selected):
  - Port: `server.port=81` (`application.properties`); Docker/Helm also set `SERVER_PORT=81`.
  - DB: `spring.datasource.url/username/password`, `spring.jpa.hibernate.ddl-auto=none`, Liquibase enabled (`spring.liquibase.change-log=classpath:db/changelog/db.changelog-master.xml`).
  - JWT: `jwt.secret`, `jwt.expiration=3600000`, `jwt.refreshExpiration=86400000`.
  - Redis: `spring.data.redis.host/port/timeout`.
  - Kafka bootstrap/topics/group/deserializers (`application.properties`).
  - CORS: `cors.allowed-origins` in `application.yml` (localhost dev origins).
  - Internal/service auth: `auth.internal.service-token` (`INTERNAL_AUTH_TOKEN`).
  - Credential lifecycle: `auth.credentials.temporary-ttl-days/member-ttl-days/governance-ttl-days`, `auth.access-token.ttl-minutes`, `auth.refresh-token.ttl-days` (property present), `auth.stepup.ttl-seconds`, `auth.backfill.credentials.*`, `auth.seed.*`.
  - Rate limits: `auth.ratelimit.*` (signin/refresh/reset-otp/stepup-governance/first-login/reset; store=redis).
  - Observability: Actuator exposure `health,info,prometheus,metrics`; histogram percentiles; SQL slow-query logging/hibernate stats enabled.
- Secrets/env (code/config/manifest observed):
  - `SPRING_DATASOURCE_PASSWORD` / `DB_PASSWORD` (compose/Helm secret).
  - `JWT_SECRET`.
  - `INTERNAL_AUTH_TOKEN` (required; filter fails closed when blank).
  - `METRICS_SCRAPE_TOKEN` (Helm env/secret ref; metrics scrape filter exists).
  - `AUTH_BACKFILL_LEGACY_ROOT_PASSWORD` (Helm/compose required).
  - `AUTH_SEED_INITIAL_PASSWORD` (optional).
  - `AUTH_SEED_ROTATION_OUTPUT` path.
  - Redis password/tls envs are conditionally set in Helm (`SPRING_DATA_REDIS_PASSWORD`, SSL bundle) when enabled.
- Feature/behavior flags:
  - `auth.backfill.credentials.enabled` (`AUTH_BACKFILL_CREDENTIALS_ENABLED`).
  - `AUTH_SEED_RECONCILIATION_REPORT_PATH`/`auth.seed.reconciliation-report-path` (default in properties/constants).
  - `auth.ratelimit.fail-open-enabled` default false (constant) - fail-closed default. `[UNVERIFIED]` no production value shown outside code default.

# State, Storage, and Migrations

- Primary store: MySQL (`users`, refresh tokens, roles/permissions, audit/config/member-link/processed-event tables inferred by entities/repos/migrations). JPA + Liquibase; `ddl-auto=none`.
- Migrations: `db/changelog/db.changelog-master.xml` includes v1 `001-008` and v2 `009-022` (users/roles/permissions/refresh tokens/join tables/sequences, governance fields, audit log, processed-event tables, credential onboarding fields/backfill state, member-user-link + uniqueness, audit-log indexes, provisioned-member-id, pending-role-grants).
- Redis state: member sign-in/first-login rate-limit counters (`rl:019:*` keys, atomic Lua INCR+EXPIRE) and token blacklist service integration (`TokenBlacklistService`, Redis implementation in codebase).
- In-memory/derived: security context per request; no persistent local business state.
- Migration/seed risk: seeder/reconciliation report path exists in config (`auth.seed.reconciliation-report-path`) and Helm mounts `/app/seed-output`; behavior/details not fully reviewed. `[UNVERIFIED]`

# Bells, Whistles, and Hidden Behaviors

- Rotation gate is authoritative in DB-backed `SecurityStateFilter` (not token claim alone for gate decision); token claims are still validated for shape/epoch in `AuthTokenFilter`.
- Refresh token rotation is transactional and lock-based (`findByTokenForUpdate`); reuse/lock timeout fails closed as generic 401 and revokes family.
- Member sign-in/refresh/first-login use fail-closed Redis limiter with per-principal + per-source buckets and `Retry-After`; limiter denies before state change.
- `MemberCreatedStrategy` never logs credentials/usernames; logs truncated hash; bounded retry before failing with `MemberLinkRetryExhaustedException`.
- `MemberDeletedStrategy` offboards by disabling account, clearing roles/permissions, bumping credential version, cutting sessions, deleting link; marks idempotency after commit.
- Internal endpoints are fail-closed by shared token and path-normalization checks (`/internal/**`).
- Actuator endpoints are exposed in config (`health,info,prometheus,metrics`) but security/filters include metrics scrape auth filter and authenticated chain behavior. `[UNVERIFIED]` exact external exposure posture in non-local environments.

# Local Run, Build, and Test

- Build/test (module): `cd src/api/auth && ./mvnw -B verify` (runs tests + Checkstyle + SpotBugs + JaCoCo per `pom.xml`).
- Local run (module): `cd src/api/auth && ./mvnw spring-boot:run` (requires MySQL/Redis/Kafka and env secrets/properties). `[UNVERIFIED]` no profile-specific run script in module.
- Compose (repo root): `docker compose -f docker-compose.yaml up -d --build` (or include `docker-compose.e2e.yaml` for E2E shape). Auth service depends on `auth-db`, `redis`, `kafka` healthy.
- Tests present under `src/api/auth/src/test/java/com/mikkytrionze/auth` (unit/integration/contract/security/architecture/hygiene). Some integration tests use Testcontainers dependencies (MySQL/Testcontainers in pom).

# Container and Chart Binding

- Dockerfile: `src/api/auth/Dockerfile`.
  - Multi-stage: build `maven:3.10.2-eclipse-temurin-25-noble` (installs local JWT starter from `modules/jwt/mikkytrionze-jwt-security-starter`, then packages `auth/pom.xml` with `-Dmaven.test.skip=true -Djacoco.skip=true` in image build).
  - Runtime: `eclipse-temurin:25.0.5.1_2-jre-noble`, creates non-root user/group `10001:10001`, copies `app.jar`, `USER 10001:10001`, `EXPOSE 81`, `ENTRYPOINT ["java","-jar","/app/app.jar"]`.
- Docker Compose (`docker-compose.yaml`, `auth` service): builds `src/api` / `auth/Dockerfile`; port `81:81`; mounts `./seed-output:/app/seed-output`; env wires DB/Redis/Kafka/JWT/internal token/backfill/seed/rate-limit overrides; healthcheck TCP to `127.0.0.1:81`.
- Helm chart: `deploy/helm/church-platform` (shared chart).
  - Auth templates: `templates/auth-deployment.yaml`, `templates/auth-service.yaml`, `templates/auth-hpa.yaml` (not read here), plus shared `configmap-app.yaml`, `externalsecret-auth.yaml`, `externalsecret-db.yaml` (not read), `migration-job.yaml` etc.
  - Values mapping (`values.yaml`): `workloads.auth.*` (replicas/port/resources/probes/podAnnotations/nodeSelector/tolerations/affinity/topologySpreadConstraints), `images.auth.*`, `serviceAccount.*`, `config.*`, `mysql.*`, `redis.*`, `secrets.*`, `observability.metrics.*`, `mesh.*`.
  - Deployment wiring: container port from `workloads.auth.port`; envFrom shared/app configmaps + `*-auth-config`; secrets from auth/db/metrics secret refs; optional migration wait initContainer (`mysql.migration.enabled`) gates on `schema_migration_gate` row; TCP startup/readiness/liveness probes; `runAsNonRoot` pod/container security contexts; seed output `emptyDir` mounted at `/app/seed-output`.
  - Service: ClusterIP on `workloads.auth.port` targeting `http`.
  - ConfigMap `*-auth-config`: sets `SERVER_PORT`, datasource URL/user, Redis host/port/TLS, Kafka bootstrap, `AUTH_BACKFILL_CREDENTIALS_ENABLED=false`, backfill page size.
  - ExternalSecret (`externalsecret-auth.yaml`): maps `JWT_SECRET`, `INTERNAL_AUTH_TOKEN`, `AUTH_BACKFILL_LEGACY_ROOT_PASSWORD`, optional `AUTH_SEED_INITIAL_PASSWORD`.

# Manager Risk Register

| Severity | Risk | Evidence | Status |
|---|---|---|---|
| High | Kafka topic configured but no auth consumer for `user-updated-topic` observed. Event may be ignored or indicate contract drift. | `application.properties` defines `spring.kafka.topic.user-updated=user-updated-topic`; `KafkaEventConsumer.java` has listeners for member-created/deleted/church-admin-updated/elder-created/deacon-created only. | [DRIFT] |
| High | CORS config key drift risk: app binds `cors.allowed-origins` (YAML) but Helm configmap sets `CORS_ALLOWED_ORIGINS` env name only; no property mapping confirmed. | `CorsProperties.java` (`@ConfigurationProperties(prefix = "cors")`), `application.yml` uses `cors.allowed-origins`; `configmap-app.yaml` sets `CORS_ALLOWED_ORIGINS` under shared config. | [DRIFT] |
| High | Auth actuator endpoints are exposed by config (`health,info,prometheus,metrics`); exposure is intended behind auth but misconfiguration could leak operational data. | `application.properties` `management.endpoints.web.exposure.include=health,info,prometheus,metrics`; `WebSecurityConfig` permits `/api/v1/auth/**`/`/internal/**` generally and relies on filters; metrics scrape filter exists (`MetricsScrapeAuthFilter`). | [UNVERIFIED] |
| Medium | Docker image build skips tests and coverage (`-Dmaven.test.skip=true -Djacoco.skip=true`) while CI gates are defined in Maven. Build artifact can be produced without test/gate execution in image layer. | `Dockerfile` build stage `mvn ... clean package -Dmaven.test.skip=true -Djacoco.skip=true`; `pom.xml` enforces Checkstyle/SpotBugs/JaCoCo in verify. | [TODO/GAP] |
| Medium | SQL logging/statistics and slow-query datasource proxy logging enabled by default properties; may log sensitive query metadata in non-local environments. | `application.properties` sets `spring.jpa.show-sql=true`, `hibernate.generate_statistics=true`, `datasource-proxy...enable-logging=true`. | [UNVERIFIED] |
| Medium | Default/dev credentials and localhost endpoints are present in `application.properties` (DB password placeholder empty by env lookup style, Redis/Kafka localhost). Risk if used outside controlled dev. | `application.properties` datasource `localhost:3307...username=sa`, redis localhost, kafka localhost; compose/helm override for deployed environments. | [DRIFT] |
| Medium | `user-updated-topic` publish path is claimed in comment but not fully evidenced in inspected classes. Could create false assumption about outbound contract. | `InternalCredentialController` comment: "only account/credential creation path and the only `user-updated` publisher"; no publish call traced in this review. | [UNVERIFIED] |
| Low | JaCoCo check excludes multiple auth classes from coverage gate (documented baseline). This leaves real behavior under-covered despite bundle threshold. | `pom.xml` JaCoCo `<excludes>` list includes `AuthTokenFilter`, `AuthController`, `RefreshTokenServiceImpl`, etc. | [TODO/GAP] |
| Low | Service ownership/on-call metadata missing in module. | No owner file in `src/api/auth`. | [TODO/GAP] |
