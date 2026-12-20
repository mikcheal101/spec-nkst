# Audit Ledger Service

## Purpose and Ownership
- Service name: `audit-ledger-service` (`src/api/audit-ledger-service/pom.xml`, `spring.application.name` in `src/api/audit-ledger-service/src/main/resources/application.yaml`).
- Purpose (code-observed): append and read immutable audit events with scoped access, redacted output, idempotent ingest, and a hash chain (`ledger.domain.AuditEvent`, `ledger.service.AuditAppendService`, `ledger.service.AuditReadService`, `ledger.service.IntegrityVerifier`).
- Ownership: `[UNVERIFIED]` (no CODEOWNERS/owner marker found in scanned module files).
- API/runtime version evidence: Maven `version` is `0.0.1-SNAPSHOT` (`pom.xml`); schema version served is `1` (`ledger.domain.EventValidator.SUPPORTED_SCHEMA_VERSION`).

## Directory Map
- `src/api/audit-ledger-service/pom.xml` — Maven build, dependencies, gates (JaCoCo/Checkstyle/SpotBugs).
- `src/api/audit-ledger-service/Dockerfile` — multi-stage build and runtime image.
- `src/api/audit-ledger-service/checkstyle.xml`, `src/api/audit-ledger-service/spotbugs-exclude.xml` — static analysis rules/exclusions.
- `src/api/audit-ledger-service/src/main/java/ledger/AuditLedgerApplication.java` — Spring Boot entry point, scheduling enabled.
- `src/api/audit-ledger-service/src/main/java/ledger/config/` — Jackson config, Liquibase migration identity wiring, error mapping/scrubbing.
- `src/api/audit-ledger-service/src/main/java/ledger/controller/` — ingest/read HTTP endpoints and page policy.
- `src/api/audit-ledger-service/src/main/java/ledger/domain/` — audit entity, validator, clock, redaction, fallback record.
- `src/api/audit-ledger-service/src/main/java/ledger/messaging/` — Kafka ingress consumer and outbox replay signal relay.
- `src/api/audit-ledger-service/src/main/java/ledger/repository/` — insert/read repository and scoped criteria query.
- `src/api/audit-ledger-service/src/main/java/ledger/security/` — mTLS filter, scope resolver, authority reader.
- `src/api/audit-ledger-service/src/main/java/ledger/service/` — append/read/idempotency/integrity/redaction/retry/grant services.
- `src/api/audit-ledger-service/src/main/resources/application.yaml` — runtime config and env placeholders.
- `src/api/audit-ledger-service/src/main/resources/db/changelog/` — Liquibase master + SQL changesets (`v1`-`v7`) and rollback SQL.
- `src/api/audit-ledger-service/src/test/java/ledger/unit/` — unit tests (controllers, services, security, validator, repository surface, etc.).
- `src/api/audit-ledger-service/src/test/resources/application.yaml` — test overrides (blank secrets/SSL off).

## Architecture and Data Flow

```mermaid
flowchart LR
    C[Client/Caller] -->|mTLS cert or proxy headers [UNVERIFIED edge: proxy trust boundary]| F[MtlsAuthFilter]
    K[Kafka ingress topic audit-ledger-ingest] -->|JSON record| CON[AuditEventConsumer]
    F --> IC[IngestController POST /internal/audit-events]
    F --> RC[AuditReadController GET /audit,/audit-events,/audit/{id}]
    F --> AC[AuditAppendController GET /internal/audit-events*]
    IC --> AS[AuditAppendService.append]
    CON --> AS
    AS --> VAL[EventValidator / command mapping]
    AS --> IDEM[IdempotencyService / repo key lookup]
    AS --> CLK[LedgerClock]
    AS --> HASH[IntegrityVerifier.chainHash]
    AS --> DB[(MySQL audit_event)]
    AS -->|DataIntegrityViolation race| IDEM
    RC --> RS[AuditReadService]
    RS --> RG[AuditReadGuard + ScopeResolver/AuthorityReader]
    RS --> SQ[ScopedAuditQuery]
    SQ --> DB
    RS --> RE[RedactionEgressHook/RedactionService]
    VER[IntegrityVerifier @Scheduled 5 min] --> DB
    OR[OutboxRelay replay signal] -->|after commit signal [UNVERIFIED: not wired to append path]| K2[Kafka topic audit-ledger-replay-signal]
    IR[IngestRetryService fallback buffer] --> DB2[(MySQL fallback_buffer)] 
    IR -->|retryable fault / exhaustion [UNVERIFIED: not wired to ingest path]| AS
```

```mermaid
sequenceDiagram
    participant Caller as mTLS Caller
    participant Filter as MtlsAuthFilter
    participant Ctl as IngestController
    participant App as AuditAppendService
    participant Repo as AuditEventRepository
    participant DB as MySQL

    Caller->>Filter: POST /internal/audit-events (Idempotency-Key, body)
    Filter->>Filter: verify cert/headers, set ROLE_SERVICE auth
    Filter->>Ctl: authenticated request
    Ctl->>App: append(body, key, subject)
    App->>App: requireInitialized + validate/map command
    App->>Repo: findByIdempotencyKey(key)
    alt duplicate key exists
        Repo-->>App: existing event
        App-->>Ctl: AppendOutcome(duplicate=true)
        Ctl-->>Caller: 200 JSON
    else new key
        App->>Repo: save(event with prior_hash/event_hash)
        Repo->>DB: INSERT audit_event
        DB-->>Repo: stored row
        App-->>Ctl: AppendOutcome(duplicate=false)
        Ctl-->>Caller: 201 JSON
    end
```

```mermaid
sequenceDiagram
    participant Caller as mTLS Caller
    participant Filter as MtlsAuthFilter
    participant Ctl as IngestController
    participant App as AuditAppendService
    participant DB as MySQL

    Caller->>Filter: POST /internal/audit-events
    alt missing/invalid identity
        Filter-->>Caller: 401 NO_IDENTITY/REVOKED_IDENTITY
    else valid identity
        Filter->>Ctl: request
        Ctl->>App: append(...)
        alt invalid body/key/schema
            App-->>Ctl: ValidationFailedException
            Ctl-->>Caller: 400 VALIDATION_FAILED (ErrorHandler)
        else DB unique conflict race
            App->>DB: INSERT
            DB-->>App: DataIntegrityViolationException
            App->>App: resolve race by idempotency key
            alt key found
                App-->>Ctl: duplicate outcome
                Ctl-->>Caller: 200 JSON
            else key missing
                App-->>Ctl: exception propagates
                Ctl-->>Caller: 500/503 mapped by ErrorHandler [DRIFT: conflict path may map to INTERNAL/RETRYABLE]
            end
        end
    end
```

## Interfaces and Contracts
- HTTP ingest (sole external write path): `POST /internal/audit-events` (`ledger.controller.IngestController.ingest`). Requires `Idempotency-Key` header and authenticated caller. Returns `201` for new append, `200` for duplicate key replay.
- HTTP read (scoped): `GET /audit`, `GET /audit-events`, `GET /audit/{id}`, `GET /audit-events/{id}` (`ledger.controller.AuditReadController`). Derives scope from `Authentication` authorities/details; requires `AUDIT:READ` authority (`AuditReadGuard.requireAuditRead`). Super-admin path requires `ROLE_SUPER_ADMIN` and active grant in `SuperAdminGrantStore`.
- HTTP read (internal facade): `GET /internal/audit-events` and `GET /internal/audit-events/{eventId}` (`ledger.controller.AuditAppendController`). Uses caller subject string and `AuditReadService` subject overload. No explicit `AUDIT:READ` authority check in controller. `[DRIFT]`/`[TODO/GAP]`: overlaps with `AuditReadController` read model and uses `unverified` subject scope path.
- Error contract: `ledger.config.ErrorHandler` maps failures to fixed codes/bodies (`VALIDATION_FAILED`, `NO_IDENTITY`, `FORBIDDEN`, `SCOPE_DENIED`, `KEY_CONFLICT`, `EVENT_ID_CONFLICT`, `RATE_EXCEEDED`, `RETRYABLE_FAULT`, `INTERNAL_FAULT`, fallback `METHOD_NOT_ALLOWED` message for default). Response shape: `code`, `message`, `correlationId`.
- Kafka consume: `@KafkaListener` topic `${ledger.kafka.ingress-topic:audit-ledger-ingest}` group `${spring.kafka.consumer.group-id:audit-ledger-service-group}` (`ledger.messaging.AuditEventConsumer.consume`). Invalid records are logged and acked; duplicates acked; retryable DB race rethrown when key not found.
- Kafka produce signal: `OutboxRelay.sendSignal` publishes `idempotencyKey`/`correlationId` to topic `audit-ledger-replay-signal` (`ledger.messaging.OutboxRelay`). `[UNVERIFIED]` runtime wiring: no reference found in append/ingest controllers/services.
- Security filter: `ledger.security.MtlsAuthFilter` (OncePerRequestFilter). Applies to non-actuator health/info paths (`shouldNotFilter` excludes `/actuator/health`, `/actuator/info`). Validates X509 chain or trusted proxy headers `X-Ssl-Client-Verified` + `X-Ssl-Client-CN`; sets `ROLE_SERVICE` pre-authenticated token.
- Actuator exposure: `health,info,prometheus,metrics` (`application.yaml`, configmap). Health probes/details config present.

## Configuration, Secrets, and Feature Flags
- Core runtime config: `src/api/audit-ledger-service/src/main/resources/application.yaml`.
- Port: `SERVER_PORT` default `86`.
- DB: `SPRING_DATASOURCE_URL` default points to `localhost:3311/church_audit_ledger_db`; `SPRING_DATASOURCE_USERNAME` default `sa`; `SPRING_DATASOURCE_PASSWORD` required (no default). Hikari pool knobs `SPRING_DATASOURCE_HIKARI_*`.
- JPA: `ddl-auto: validate`, `open-in-view: false`, UTC JDBC time zone.
- Liquibase: enabled by default (`SPRING_LIQUIBASE_ENABLED`), changelog `classpath:db/changelog/db.changelog-master.yaml`; migration identity `SPRING_LIQUIBASE_URL/USER/PASSWORD` (blank password fails closed in `LiquibaseMigrationConfig`).
- Kafka: `SPRING_KAFKA_BOOTSTRAP_SERVERS` default `localhost:9092`; consumer group `audit-ledger-service-group`; JSON deserializer trusted packages `${SPRING_KAFKA_TRUSTED_PACKAGES:ledger}`; producer idempotence enabled (`enable.idempotence=true`, `acks=all`).
- TLS/mTLS server config: `SERVER_SSL_ENABLED` default `false`, `SERVER_SSL_CLIENT_AUTH` default `need`, keystore/truststore paths/types/password envs. Keystore/truststore passwords are required placeholders (`SERVER_SSL_KEY_STORE_PASSWORD`, `SERVER_SSL_TRUST_STORE_PASSWORD`).
- mTLS filter config (code defaults only): `ledger.mtls.allowed-services`, `ledger.mtls.revoked-services`, `ledger.mtls.max-cert-age-days` (`MtlsAuthFilter` constructor defaults: empty/empty/90). `[TODO/GAP]` not present in `application.yaml`.
- Ledger policy knobs: `ledger.page-max-size` (default 100, config only; code page limit also enforced by `AuditPagePolicy`/`ScopedAuditQuery`), `ledger.ingest.max-attempts`, `ledger.ingest.backoff-ms`, `ledger.verifier.fixed-rate-ms`, `ledger.verifier.max-lag-ms`. `[DRIFT]`: `ledger.page-max-size` and `ledger.verifier.*` are defined in config but no direct code reference found in scanned Java files.
- Logging: correlation-id pattern includes `corr:%X{correlationId:-}`; secrets/payload logging avoided by scrubber/pattern (`application.yaml`, `ExceptionScrubber`).
- Feature flags: none found.
- Test config: `src/test/resources/application.yaml` blanks datasource password and SSL passwords, disables SSL.

## State, Storage, and Migrations
- Primary table: `audit_event` (JPA entity `ledger.domain.AuditEvent`, SQL `V1`/changelog `001`). Append-only intent: repository exposes save/find only (`AuditEventRepository`); DB triggers block update/delete (`v2`/`v6` trigger SQL files).
- Fallback table: `fallback_buffer` (`FallbackRecord`, `V1` + `V3` rename). Stores redacted ledger intent JSON, attempt count, next retry time, sequence.
- Hash chain: `IntegrityVerifier` computes SHA-256 over prior hash + canonical fields; `AuditAppendService` stores `prior_hash`/`event_hash` and restores chain head on init.
- Idempotency: unique `idempotency_key` and `event_id` at DB (`V1`); service checks key before save and resolves race (`IdempotencyService`, `AuditAppendService`).
- Migrations: Liquibase master `src/main/resources/db/changelog/db.changelog-master.yaml` with SQL files `v1`-`v7` under `db/changelog/sql/` (schema, append-only triggers, fallback column rename, prior-hash unique, DDL revoke, immutability triggers, runtime table revokes). Rollback script: `src/main/resources/db/rollback/R6-R7-rollback.sql`.
- Database floor: MySQL 8.0.30+ is required (`REVOKE IF EXISTS` and `IGNORE UNKNOWN USER`; 005 and 007 carry a `sqlCheck` precondition on a numeric `VERSION()` comparison and halt below it). There is no supported fallback for older servers.
- Least privilege (V7): global privileges are revoked one by one by name (static and dynamic, plus the global `GRANT OPTION`, including a grant-option-only account) whenever global metadata is readable; schema-wide privileges are all revoked, including `SELECT`/`INSERT`; schema and table `GRANT OPTION` are revoked blind before the grant-then-revoke pairs (table `GRANT OPTION` on every schema table); only non-grantable `SELECT`/`INSERT` at table or column level remains. The blind grant-then-revoke pair is not atomic: an interrupted run can leave a privilege granted until the next migration (007 is `runAlways`). If the V7 global post-check reports a remaining privilege, remove it manually (`SHOW GRANTS FOR` the grantee) and rerun the migration. Under the production schema-scoped migrator the role/proxy/routine blocks skip on 1142 (recorded residual: those stores are not certified there); `RuntimeGrantGuard` fails runtime startup when the connected runtime identity holds a direct `PROXY`, routine-level or global (other than `USAGE`) grant, checked at startup only so a grant added after boot is not detected until restart; role-held grants need a DBA review with global metadata access.
- Migration identity model: `LiquibaseMigrationConfig` resolves migrator URL/user/password; runtime DB user is separate (`audit_app`) and migrator (`audit_migrator`) used by compose/Helm.
- Retention/purge: `[TODO/GAP]` no retention/purge job or policy found in module code/config.

## Bells, Whistles, and Hidden Behaviors
- Append gate: `AuditAppendService.initializeChain()` loads latest hash/timestamp on startup (`@PostConstruct`); appends fail closed with `RetryableFaultException` when not initialized.
- Monotonic clock: `LedgerClock` enforces UTC clock and never returns time earlier than last issued/stored time.
- Redaction: `RedactionService` redacts secret-like field names and value shapes (`[REDACTED]`), depth-limited; `RedactionEgressHook` redacts response trees and embedded JSON text blobs; `RedactionIngressHook` can redact raw/body/command but is not wired into append path. `[TODO/GAP]` ingress redaction hook is not applied by `AuditAppendService`/`IngestController`.
- Read scope model: `AuditReadService` requires verified subtree scope, rejects cursor params, clamps/validates page via `AuditPagePolicy`, applies same WHERE for list/count, deduplicates by `eventId` in page while keeping total.
- Super-admin reads: `AuditReadController` allows `ROLE_SUPER_ADMIN` path but still requires `AUDIT:READ` authority (`AuditReadGuard.requireAuditRead`) and a valid in-memory grant (`SuperAdminGrantStore`); cross-church probe checks all granted churches before returning. `[UNVERIFIED]` grant issuance/revocation lifecycle outside process memory (no persistence/controller found).
- Kafka consumer behavior: manual ack on invalid/duplicate/success; throws on unresolved DB race to trigger container retry (`AuditEventConsumer`).
- Outbox/fallback components exist (`OutboxRelay`, `IngestRetryService`, `FallbackRecord`) but no wiring into ingest append flow was found. `[TODO/GAP]`/`[DEAD CODE]` candidate (usage unconfirmed beyond definitions/tests).
- Error scrubbing: `ExceptionScrubber` redacts secret-like values and limits field/correlation IDs; `ErrorHandler` logs code/correlation/field only.

## Local Run, Build, and Test
- Build (module): `cd src/api/audit-ledger-service && mvn -B verify` (includes tests, Checkstyle, SpotBugs, JaCoCo gates per `pom.xml`).
- Local run (Java): `cd src/api/audit-ledger-service && mvn spring-boot:run` (requires env for `SPRING_DATASOURCE_PASSWORD` and SSL passwords when SSL enabled; see `application.yaml`).
- Docker compose service: `audit-ledger-service` in `docker-compose.yaml` (build context `src/api`, dockerfile `audit-ledger-service/Dockerfile`, port `127.0.0.1:8086:86`, depends on `audit-db` and `kafka` healthy).
- Compose DB init: `audit-db` uses inline config `audit-db-init` to create `audit_app` and grant migrator privileges; runtime uses `audit_app`, Liquibase uses `audit_migrator`.
- Tests present: unit tests under `src/test/java/ledger/unit/` and test config under `src/test/resources/application.yaml`. `[UNVERIFIED]` no integration test run in this task.

## Container and Chart Binding
- Dockerfile: `src/api/audit-ledger-service/Dockerfile`.
  - Build stage: `maven:3.10.2-eclipse-temurin-25-noble`, copies `audit-ledger-service`, runs `mvn ... package -Dmaven.test.skip=true -Djacoco.skip=true`.
  - Runtime stage: `eclipse-temurin:25.0.5.1_2-jre-noble`, non-root user/group `10001:10001`, `WORKDIR /app`, copies `app.jar`.
  - Env: `JAVA_TOOL_OPTIONS="-XX:InitialRAMPercentage=50.0 -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC"`.
  - Exposed port: `86`. Entrypoint: `java -jar /app/app.jar`.
  - Healthcheck: bash `/dev/tcp/127.0.0.1/86` `GET /actuator/health`.
- Helm chart bindings (`deploy/helm/church-platform/`):
  - Deployment: `templates/audit-ledger-deployment.yaml` (`audit-ledger` container, image `.Values.images.auditLedger`, port `.Values.workloads.auditLedger.port` default 8086).
  - Service: `templates/audit-ledger-service.yaml` ClusterIP port/targetPort from `.Values.workloads.auditLedger.port`.
  - Config: `templates/configmap-app.yaml` `*-audit-ledger-config` sets `SERVER_PORT`, OTEL/management flags, datasource URL/user, `SPRING_LIQUIBASE_ENABLED=true`.
  - Secret: `templates/externalsecret-audit.yaml` syncs `AUDIT_DB_PASSWORD` and `AUDIT_DB_MIGRATOR_PASSWORD` into `<release>-audit-db` from `Values.auditDb.passwordRef` / `migratorPasswordRef`.
  - Values: `values.yaml` defines `images.auditLedger`, `workloads.auditLedger` (replicas 2, port 8086, resources 250m/512Mi req, 1/1Gi limit, startup/readiness/liveness probes), `auditDb.*` (host/port/db/user/migrator/password refs).
  - Network/web binding: `templates/configmap-web-nginx.yaml` routes audit upstream to audit-ledger service port; `templates/networkpolicy-audit-ledger.yaml` and `templates/networkpolicy-web.yaml` allow port from configured workload port.
- Docker compose binding: `docker-compose.yaml` sets `SERVER_PORT=86`, datasource/liquibase envs, Kafka bootstrap, healthcheck on 86, loopback publish `127.0.0.1:8086:86`.
- [DRIFT] Port/healthcheck mismatch risk: Dockerfile hardcodes `EXPOSE 86` and HEALTHCHECK to `127.0.0.1:86`; Helm sets `SERVER_PORT` to `8086` (`values.yaml`/configmap) and uses k8s HTTP probes on named container port. K8s probes are aligned to `SERVER_PORT`, but Dockerfile HEALTHCHECK would probe wrong port if image runs with `SERVER_PORT=8086` outside Helm probe control.
- [DRIFT] TLS placeholders: compose sets `SERVER_SSL_KEY_STORE_PASSWORD`/`SERVER_SSL_TRUST_STORE_PASSWORD` to `TEST-ONLY-changeit` while `SERVER_SSL_ENABLED` is not set (default false). Application requires password placeholders regardless of SSL enabled (`application.yaml` comments/state). This is functional but couples startup to dummy secret placeholders.
- [DRIFT] Config knobs declared but unused in scanned code: `ledger.page-max-size`, `ledger.verifier.fixed-rate-ms`, `ledger.verifier.max-lag-ms` in `application.yaml` have no Java references found.
- [DRIFT] Schema naming drift across artifacts: V1 SQL creates `before_ctx/after_ctx/next_retry_at/ledger_intent_seq`; V3 renames fallback columns to `next_retry_time/ledger_intent_sequence`; JPA maps `before_ctx/after_ctx` and `next_retry_time/ledger_intent_sequence`. This is migration-handled but indicates historical naming drift.

## Manager Risk Register

| Severity | Risk | Evidence | Impact |
|---|---|---|---|
| High | No explicit Spring `SecurityFilterChain`/HTTP authorization config found; access control relies on mTLS filter + controller checks. | No `SecurityFilterChain`/`authorizeHttpRequests` in module (`rg` search); only `MtlsAuthFilter` exists (`src/main/java/ledger/security/MtlsAuthFilter.java`). | Misconfiguration could expose endpoints beyond intended mTLS/auth assumptions. `[UNVERIFIED]` actual runtime security chain. |
| High | Ingest append path does not apply ingress redaction hook before persistence. | `RedactionIngressHook` exists (`service/RedactionIngressHook.java`) but no usage in `AuditAppendService`/controllers; append stores command `beforeJson/afterJson` as built. | Secret-bearing payload/context could be stored if caller sends unsanitized data, violating redaction intent. |
| High | Docker image healthcheck hardcodes port 86 while Helm runtime port is configurable/default 8086. | `Dockerfile` HEALTHCHECK/EXPOSE `86`; Helm sets `SERVER_PORT` from `.Values.workloads.auditLedger.port` (`values.yaml` 8086, `configmap-app.yaml`). | Container-level health checks can fail in environments using image HEALTHCHECK with non-86 `SERVER_PORT`. K8s probes are separate. |
| Medium | Read endpoint duplication/inconsistent guard model. | `AuditAppendController` exposes `/internal/audit-events` GETs with subject-only scope path; `AuditReadController` enforces `AUDIT:READ` and structured scope/super-admin rules. | Confusing/unsafe surface area; inconsistent authorization behavior across endpoints. `[UNVERIFIED]` intended external exposure. |
| Medium | Outbox relay and retry/fallback components appear unwired. | `OutboxRelay` and `IngestRetryService` have no references from ingest/append flow; only definitions/tests. | Replay/fallback guarantees may be non-operational despite present code. |
| Medium | Super-admin grants are in-memory only. | `SuperAdminGrantStore` uses `ConcurrentHashMap`; no persistence/controller wiring found. | Grants do not survive restart and cannot be managed via API; operationally brittle. |
| Medium | mTLS trust verification uses default JVM trust managers (`tmf.init((KeyStore) null)`). | `MtlsAuthFilter.isChainTrusted` loads default trust managers. | Trust boundary depends on runtime JVM trust store; wrong trust store can accept/reject unintended certs. `[UNVERIFIED]` deployment trust store. |
| Low | Config keys declared but not used (`ledger.page-max-size`, verifier fixed-rate/max-lag). | Present in `application.yaml`; no code references found. | Operators may tune knobs with no effect. |
| Low | Compose uses same DB password for runtime and migrator users. | `docker-compose.yaml` sets `SPRING_DATASOURCE_PASSWORD` and `SPRING_LIQUIBASE_PASSWORD` from same `DB_PASSWORD`. | Weakens credential separation in local/dev setup (not Helm). |
