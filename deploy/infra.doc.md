# Infrastructure and Deployment (deploy/)

## 1. Purpose and Ownership

- Purpose: Define local Docker Compose runtime, Helm chart for `church-platform`, observability alert tests, and deployment verification scripts.
- Ownership boundary: Platform/infra assets only. Application business logic lives under `src/*`; this directory packages, wires, verifies, and gates deployment.
- Runtime type: Container images (`src/*/Dockerfile`, `docker-compose*.yaml`) + Kubernetes manifests rendered by Helm (`deploy/helm/church-platform/`) + shell verification gates (`deploy/scripts/`).
- Evidence: `deploy/helm/church-platform/Chart.yaml` (`name: church-platform`, `type: application`, `version: 1.0.0`), `docker-compose.yaml` (`name: church-management`), `deploy/scripts/validate-helm-render.sh`.

## 2. Directory Map

| Path | Role | Evidence |
|---|---|---|
| `docker-compose.yaml` | Local/dev stack: infra (Kafka, Redis, Elasticsearch, MySQL DBs) + services (auth, api-service, announcement, contributions-service, audit-ledger-service, web). | `docker-compose.yaml:1-527` |
| `docker-compose.e2e.yaml` | E2E override: raises rate limits, adds Paystack WireMock stub + mobile API bridge, wires contributions E2E env. Merged with base compose. | `docker-compose.e2e.yaml:1-134` |
| `deploy/helm/church-platform/` | Helm chart (v2) for web, api-service, auth, mysql, redis, audit-ledger, migration/backup/restore jobs, ingress, mTLS/policies, observability. | `Chart.yaml`, `values*.yaml`, `templates/*.yaml` |
| `deploy/helm/church-platform/values.yaml` | Default contract (non-secret config, image refs, security defaults, verification contract pointer). | `values.yaml:1-710` |
| `deploy/helm/church-platform/values-dev.yaml` | Dev overlay (dev namespace/hosts/secret refs, smaller scale). | `values-dev.yaml` |
| `deploy/helm/church-platform/values-staging.yaml` | Staging overlay (TLS required, encrypted storage, restore drill enabled). | `values-staging.yaml` |
| `deploy/helm/church-platform/values-production.yaml` | Production overlay (digest-pinned images, TLS/enc/PDB/NetworkPolicy required, pagerduty alerts). | `values-production.yaml` |
| `deploy/helm/church-platform/values-local.yaml` | Local workstation overlay on top of `values-dev.yaml`; disables ingress/cert-manager/ESO/Istio/ServiceMonitor/alerts/backup. | `values-local.yaml` header |
| `deploy/helm/church-platform/values.schema.json` | JSON schema for values (enums, required blocks, digest pattern `sha256:<64hex>`). | `values.schema.json` |
| `deploy/helm/church-platform/templates/` | Rendered K8s resources (Deployments, StatefulSets, Services, Jobs/CronJob, Ingress/Gateway, NetworkPolicies, ESO ExternalSecrets, cert-manager Certificates, ServiceMonitor/PrometheusRule, PDBs, SA, ConfigMaps, NOTES). | `templates/*.yaml` |
| `deploy/observability/tests/data-service-alerts.test.yaml.tmpl` | Promtool rule test template for `ChurchPlatformDataServiceDown` (`__NAMESPACE__` / `__FULLNAME__` placeholders). | `deploy/observability/tests/data-service-alerts.test.yaml.tmpl` |
| `deploy/scripts/*.sh` | Verification/gate scripts: Helm render/security/rollout/availability/observability/secrets/backup-restore/authz/network-tls/smoke/promotion evidence. | `deploy/scripts/` |
| `deploy/scripts/lib/` | Shared shell/python helpers (`target_binding.sh`, `promotion_manifest.py`). | `deploy/scripts/lib/` |
| `deploy/scripts/tests/test-promotion-gate.sh` | Script test for promotion gate. | `deploy/scripts/tests/test-promotion-gate.sh` |
| `src/web/Dockerfile` | Web image: Node build -> `nginxinc/nginx-unprivileged:1.25-alpine`, serves SPA on 8080 as UID 101. | `src/web/Dockerfile` |
| `src/web/.dockerignore` | Web build context excludes (`node_modules`, `dist`, `.env*`, etc.). | `src/web/.dockerignore` |
| `src/api/.dockerignore` | API build context excludes (`**/target/`, VCS, `.env*`, IDE). | `src/api/.dockerignore` |
| `src/api/auth/Dockerfile` | Auth image: Maven build (installs `modules/jwt/...`) -> Temurin 25 JRE, UID/GID 10001, exposes 81. | `src/api/auth/Dockerfile` |
| `src/api/api-service/Dockerfile` | API image: Maven build (installs jwt + grpc-proto modules) -> Temurin 25 JRE, UID/GID 10001, exposes 82,7075. | `src/api/api-service/Dockerfile` |
| `src/api/announcement/Dockerfile` | Announcement image: Maven build (jwt + grpc-proto) -> Temurin 25 JRE, **named user `app`** (not numeric), exposes 83. | `src/api/announcement/Dockerfile` |
| `src/api/contributions-service/Dockerfile` | Contributions image: standalone Maven build -> Temurin 25 JRE, UID/GID 10001, exposes 85. | `src/api/contributions-service/Dockerfile` |
| `src/api/audit-ledger-service/Dockerfile` | Audit-ledger image: standalone Maven build -> Temurin 25 JRE, UID/GID 10001, exposes 86, has HEALTHCHECK + `JAVA_TOOL_OPTIONS`. | `src/api/audit-ledger-service/Dockerfile` |
| `.dockerignore` (repo root) | Root ignore (`target/`, `build/`, `node_modules/`, `.git/`, logs). | `.dockerignore` |

`[TODO/GAP]` No `docker-compose.staging.yaml` exists (requested path absent). No `deploy/helm/church-platform/templates/*` for announcement or contributions-service; compose defines them but Helm chart does not.

## 3. Architecture and Data Flow

### 3.1 Local/Dev deploy flow (Docker Compose)

```mermaid
flowchart LR
  Dev[Developer/CI] -->|docker compose -f docker-compose.yaml up -d --build| DC[Docker Compose\nchurch-management]
  DC --> Net[bridge network: church-network]
  DC --> Vols[(named volumes:\nchurch_*_db, es-data, kafka-data, redis-data)]

  subgraph Infra
    Kafka[kafka\napache/kafka:latest\n:9092 internal/:9094 host]
    Redis[redis\nredis:7-alpine\n:6379]
    ES[elasticsearch\n9.2.8\n:9200 loopback]
    AuthDB[(auth-db mysql:8.0)]
    ApiDB[(api-db mysql:8.0)]
    AnnDB[(announcement-db mysql:8.0)]
    ContribDB[(contributions-db mysql:8.0)]
    AuditDB[(audit-db mysql:8.0\ninit config audit-db-init)]
  end

  subgraph Services
    Auth[auth :81]
    Api[api-service :82/:7075]
    Ann[announcement :83]
    Contrib[contributions-service :85 loopback]
    Ledger[audit-ledger-service :86 loopback]
    Web[web nginx :3000->8080]
  end

  Auth --> AuthDB
  Auth --> Redis
  Auth --> Kafka
  Api --> ApiDB
  Api --> Redis
  Api --> Kafka
  Api --> ES
  Api -->|AUTH_SERVICE_URL http://auth:81| Auth
  Api -->|ANNOUNCEMENT_SERVICE_URL http://announcement:83| Ann
  Ann --> AnnDB
  Ann -->|grpc api-service:7075 / API_SERVICE_URL| Api
  Contrib --> ContribDB
  Contrib --> Kafka
  Ledger --> AuditDB
  Ledger --> Kafka
  Web -->|/api/v1/auth,roles,users,me,audit-logs,system-configurations| Auth
  Web -->|/api/ + nested user resources| Api
  Web -->|/api/v1/announcements| Ann
  Web -.->|no portal route: audit read is auth-owned [BY DESIGN]| Ledger

  E2E[docker-compose.e2e.yaml overlay] -.->|raises rate limits| Auth
  E2E -.->|raises rate limits| Api
  E2E -.->|Paystack stub + mTLS/header trust + context-path /api/v1| Contrib
  E2E -.->|mobile-api-bridge :8088| Api
  E2E -.->|mobile-api-bridge| Contrib
```

Notes:
- Web nginx (`src/web/nginx.conf`) proxies auth/api/announcement only; the audit-ledger upstream was removed and the portal audit read goes to auth (`/api/v1/audit-logs`). Compose web depends on auth/api-service/announcement health only - not on the ledger.
- Contributions-service is not routed by web nginx and is bound to loopback `127.0.0.1:85:85` in base compose. `[UNVERIFIED]` production/public ingress path for contributions outside E2E bridge.
- Announcement is present in compose/nginx but absent from Helm chart templates/values. `[DRIFT]`.

### 3.2 Kubernetes deploy/release flow

```mermaid
flowchart TB
  CI[CI/CD pipeline\nUNVERIFIED caller] -->|build/push images| Reg[(Image registry\nghcr.io/example default)]
  CI -->|helm lint/template/verify scripts| Helm[Helm chart\ndeploy/helm/church-platform]
  Helm -->|values.yaml + values-<env>.yaml + --set| Render[Render manifests\nvalidate-helm-render.sh]
  Render -->|failClosed checks\nno inline secrets, 16 checks, production guards| Gate{Promotion gate\nverification.requiredChecks}
  Gate -->|pass + approval per env contract| Cluster[Kubernetes cluster]

  subgraph ClusterNS[Namespace per env]
    Ingress[Ingress/Gateway\nwebHost/apiHost TLS]
    SA[ServiceAccounts per component]
    NetPol[NetworkPolicies\ndefault-deny + allowlists]
    WebDep[web Deployment]
    ApiDep[api-service Deployment]
    AuthDep[auth Deployment]
    LedgerDep[audit-ledger Deployment]
    Mysql[(mysql StatefulSet + PVC)]
    Redis[(redis StatefulSet + PVC)]
    Mig[mysql-migration Job\nrevision gate]
    Bkp[mysql-backup CronJob]
    Rst[mysql-restore Job\nmanual/drill]
    ESO[ExternalSecrets -> K8s Secrets]
    Certs[cert-manager Certificates]
    Obs[ServiceMonitor + PrometheusRule]
    HPA[HPA/PDB resources\nPDB present; HPA UNVERIFIED]
  end

  Ingress --> WebDep
  Ingress -->|/api approved prefixes| ApiDep
  WebDep --> AuthDep
  WebDep --> ApiDep
  ApiDep --> AuthDep
  ApiDep --> Mysql
  ApiDep --> Redis
  AuthDep --> Mysql
  AuthDep --> Redis
  LedgerDep -->|external audit-db + kafka [UNVERIFIED endpoints]| Mysql
  Mig --> Mysql
  Bkp --> Mysql
  Rst --> Mysql
  ESO --> ApiDep
  ESO --> AuthDep
  ESO --> Mig
```

Notes:
- Overlay precedence is explicit in request: `values.yaml -> values-<env>.yaml -> --set` (also enforced operationally by scripts; `values.schema.json`/templates do not encode precedence). `values-local.yaml` is documented as layered on top of `values-dev.yaml`.
- HPA templates are not present under `deploy/helm/church-platform/templates/`. `[TODO/GAP]` HPA is not implemented in chart; only PDBs exist (`pdb-workloads.yaml`).

### 3.3 Release/deploy sequence (happy path)

```mermaid
sequenceDiagram
  autonumber
  participant Op as Operator/CI
  participant Helm as Helm + validate-helm-render.sh
  participant K8s as Kubernetes API
  participant ESO as External Secrets Operator
  participant Mig as mysql-migration Job
  participant App as web/api/auth pods

  Op->>Helm: helm lint/template (values + env + --set)
  Helm->>Helm: Check 16 required checks, no inline secrets, prod guards
  Helm-->>Op: Render OK
  Op->>K8s: helm upgrade --install (create namespace as configured)
  K8s->>ESO: Reconcile ExternalSecrets (db/auth/backup/redis/metrics)
  ESO-->>K8s: Sync Secret objects
  K8s->>Mig: Create revision-scoped migration Job(s)
  Mig->>Mig: Wait DB ready, verify identity, apply Liquibase, write MySQL gate row
  Mig-->>K8s: Job complete (MySQL marker) / audit migration Job Complete=True
  K8s->>App: Start initContainer wait-for-migration
  App->>App: MySQL: probe gate table for Release.Revision / audit: read this release's Job status
  App-->>K8s: Init passes; readiness probes pass
  K8s-->>Op: Rollout complete
```

### 3.4 Release/deploy sequence (key failure path)

```mermaid
sequenceDiagram
  autonumber
  participant Op as Operator/CI
  participant Helm as Helm/validate script
  participant K8s as Kubernetes API
  participant Mig as mysql-migration Job
  participant App as new api/auth pods

  Op->>Helm: helm template with invalid/prod-unsafe values
  Helm-->>Op: FAIL (missing digest / plaintext DB / inline secret / missing required check)

  Note over Op,K8s: Alternate runtime failure after render passes
  Op->>K8s: helm upgrade --install
  K8s->>Mig: Run migration Job
  Mig-->>K8s: Job fails (DB not ready / SQL error / restore-user provisioning error)
  K8s->>App: New pods run initContainer wait-for-migration
  App->>App: Gate unsatisfied (no row / Job not Complete); bounded retry, then an explicit failure
  App-->>K8s: Pods not Ready (rollout blocked)
  K8s-->>Op: Previous version keeps serving / rollout incomplete [UNVERIFIED: depends on deployment strategy + prior RS]
```

## 4. Interfaces and Contracts

### 4.1 Docker Compose interfaces

| Interface | Value | Evidence |
|---|---|---|
| Compose project name | `church-management` | `docker-compose.yaml:1` |
| Network | `church-network` (bridge) | `docker-compose.yaml:3-5` |
| Kafka | `apache/kafka:latest`, ports `127.0.0.1:9092:9092`, `127.0.0.1:9094:9094`, healthcheck `kafka-broker-api-versions.sh` | `docker-compose.yaml:60-92` |
| Redis | `redis:7-alpine`, `127.0.0.1:6379:6379`, `redis-cli ping` | `docker-compose.yaml:94-107` |
| Elasticsearch | `docker.elastic.co/elasticsearch/elasticsearch:9.2.8`, `127.0.0.1:9200:9200`, single-node, xpack security disabled | `docker-compose.yaml:109-130` |
| Auth service | build `src/api/auth/Dockerfile`, container `identity-auth-service`, port `81:81`, depends on auth-db/redis/kafka healthy | `docker-compose.yaml:135-191` |
| API service | build `src/api/api-service/Dockerfile`, ports `82:82`, `127.0.0.1:7075:7075`, depends on api-db/redis/kafka/elasticsearch | `docker-compose.yaml:193-245` |
| Announcement service | build `src/api/announcement/Dockerfile`, port `83:83`, depends on announcement-db/api-service healthy | `docker-compose.yaml:247-279` |
| Contributions service | build `src/api/contributions-service/Dockerfile`, `127.0.0.1:85:85`, depends on contributions-db/kafka | `docker-compose.yaml:281-327` |
| Audit ledger service | build `src/api/audit-ledger-service/Dockerfile`, `127.0.0.1:8086:86`, depends on audit-db/kafka | `docker-compose.yaml:345-384` |
| Web | build `src/web/Dockerfile`, `3000:8080`, depends on auth/api-service/announcement healthy | `docker-compose.yaml:385-406` |
| DBs | MySQL 8.0 (`auth-db:3307`, `api-db:3308`, `announcement-db:3309`, `contributions-db:3310`, `audit-db:3311`) all loopback host bindings | `docker-compose.yaml:407-527` |
| E2E override | `docker-compose.e2e.yaml` adds `paystack-stub` (wiremock:3.13.1, `127.0.0.1:8085:8080`) and `mobile-api-bridge` (node:26.14.0-alpine, `127.0.0.1:8088:8080`) | `docker-compose.e2e.yaml:74-133` |

### 4.2 Helm release interfaces

| Interface | Value | Evidence |
|---|---|---|
| Chart | `church-platform`, appVersion `1.0.0`, kubeVersion `>=1.29.0-0` | `Chart.yaml` |
| Release components (templates) | web, api-service, auth, audit-ledger, mysql, redis, ingress-api/web, networkpolicies, serviceaccounts, externalsecrets, certs, migration/backup/restore jobs, ServiceMonitor, PrometheusRule, PDBs | `templates/` listing |
| Public ingress | Web host `ingress.webHost`, API host `ingress.apiHost`; API routes only `ingress.publicApiPaths` (default `/api`) | `values.yaml:ingress`, `templates/ingress-api.yaml` |
| Internal/private surfaces denied at edge | Regex deny for `^/(actuator|internal|api/v1/internal)(/|$)` and `/internal/` in web nginx config | `templates/configmap-web-nginx.yaml`, `templates/ingress-api.yaml` |
| Service ports (chart) | web 8080, api-service 82 + grpc 7075, auth 81, audit-ledger 8086, mysql 3306, redis 6379 | `values.yaml:workloads/mysql/redis/auditDb`, templates |
| Migration gate contract | `mysql-migration` Job writes `schema_migration_gate` rows and api/auth initContainers block until the revision is present. The audit-ledger gate is different by design: the ledger initContainer reads the revision- and content-hash-scoped `audit-ledger-migration` Job's `Complete` condition and run record through the Kubernetes API (Role scoped to that one Job), so no marker row in the external audit database is trusted. | `templates/mysql-migration-job.yaml`, `templates/audit-ledger-migration-job.yaml`, `templates/audit-ledger-gate-rbac.yaml`, `templates/api-service-deployment.yaml`, `templates/auth-deployment.yaml`, `templates/audit-ledger-deployment.yaml` |
| Secrets contract | ExternalSecrets only (`external-secrets.io/v1beta1`); `secrets.external.failClosed` defaults true; inline secret keys forbidden by helper | `templates/externalsecret-*.yaml`, `_helpers.tpl:validateNoInlineSecrets/validateSecretsMode` |
| Observability contract | ServiceMonitor scrapes api-service/auth on `/actuator/prometheus` with bearer token from metrics secret; PrometheusRule alerts for availability/errors/latency/restarts/rollout/probe/cert/secret-sync/backup/data-service-down | `templates/servicemonitor.yaml`, `templates/prometheusrule-alerts.yaml` |

### 4.3 Script entrypoints

| Script | Entry contract (from code) | Evidence |
|---|---|---|
| `deploy/scripts/validate-helm-render.sh` | `helm` required; validates 16 checks in contract/values/script; lints/templates dev/staging/production; checks required kinds and deny-by-default; keeps render with `KEEP_RENDER=true`. | `validate-helm-render.sh:1-120` |
| `deploy/scripts/smoke-deploy.sh` | Smoke deploy checks (args/env not fully inspected). `[UNVERIFIED]` full CLI. | file present |
| `deploy/scripts/verify-deployment.sh` | Deployment verification orchestrator. `[UNVERIFIED]` full CLI. | file present |
| `deploy/scripts/verify-rollout.sh` | Rollout timing/health checks. `[UNVERIFIED]` full CLI. | file present |
| `deploy/scripts/verify-availability-sli.sh` | SLI/availability verification. `[UNVERIFIED]` full CLI. | file present |
| `deploy/scripts/verify-observability.sh` | Renders/substitutes promtool test template (`__NAMESPACE__`, `__FULLNAME__`) and runs rule tests. `[UNVERIFIED]` full CLI. | script + `deploy/observability/tests/data-service-alerts.test.yaml.tmpl` |
| `deploy/scripts/verify-secrets.sh` | Secret sourcing/rotation checks. `[UNVERIFIED]`. | file present |
| `deploy/scripts/verify-authz-boundaries.sh` | Authz boundary checks. `[UNVERIFIED]`. | file present |
| `deploy/scripts/verify-network-tls.sh` | TLS/network checks. `[UNVERIFIED]`. | file present |
| `deploy/scripts/verify-backup-restore.sh` | Backup/restore readiness checks. `[UNVERIFIED]`. | file present |
| `deploy/scripts/verify-redis-recovery.sh` | Redis recovery checks. `[UNVERIFIED]`. | file present |
| `deploy/scripts/collect-promotion-evidence.sh` | Collects promotion evidence. `[UNVERIFIED]`. | file present |
| `deploy/scripts/validate-security.sh` | Security validation. `[UNVERIFIED]`. | file present |

## 5. Configuration, Secrets, and Feature Flags

### 5.1 Environment/config contract (Helm)

- Non-secret config keys allowed in `values.config` (comment-enforced): hostnames/URLs, ports, log levels, feature flags, correlation header, tracing toggles, resource tuning. `values.yaml:70-97`.
- Guard: `_helpers.tpl:church-platform.validateNoInlineSecrets` fails render if config key matches `password|passwd|secret|token|private.?key|credential|access.?key` or if `secrets.values/literals/inline/plaintext` exists.
- Feature flags: `config.featureFlags.memberSelfService` (default true), `config.featureFlags.membersProvisioningReconciliation` (default true). Exposed as `FEATURE_*` env vars in ConfigMap. `values.yaml:86-88`, `templates/configmap-app.yaml:39-40`.
- Tracing/logging: `config.tracing.enabled`, `config.tracing.otlpEndpoint`, `observability.logs.structured/format`, `OTEL_*` envs. `values.yaml`, `configmap-app.yaml`.
- CORS: `config.corsAllowedOrigins` is required in practice; dev/staging/prod/local set explicit origins. `[DRIFT]` empty CORS can produce browser 403 (documented in values files).

### 5.2 Secret references (no secret values in values)

| Secret ref key (`values.secrets.refs`) | ExternalSecret target | Used by |
|---|---|---|
| `dbPassword`, `dbRootPassword`, `dbRestorePassword` | `church-db-credentials*` | api/auth/mysql/backup/restore/migration (`DB_PASSWORD`, `DB_ROOT_PASSWORD`, `DB_RESTORE_PASSWORD`) |
| `redisPassword` | `church-redis-credentials*` | api/auth/redis (`REDIS_PASSWORD`, `SPRING_DATA_REDIS_PASSWORD`) |
| `metricsScrapeToken` | `church-metrics-credentials*` | api/auth/ServiceMonitor (`METRICS_SCRAPE_TOKEN`) |
| `jwtSecret`, `internalAuthToken`, `authBackfillLegacyRootPassword`, optional `seedInitialPassword` | `church-auth-secrets*` | auth/api (`JWT_SECRET`, `INTERNAL_AUTH_TOKEN`, `AUTH_*`) |
| `backupObjectStore`, `backupEncryptionKey` | `church-backup-credentials*` | backup/restore job envFrom secretRef |
| `auditDb.passwordRef`, `auditDb.migratorPasswordRef` | audit ExternalSecret (`externalsecret-audit.yaml`) `[UNVERIFIED keys]` | audit-ledger runtime/migrator DB auth |

Evidence: `values.yaml:220-246`, `templates/externalsecret-*.yaml`, `templates/*deployment.yaml`.

### 5.3 Docker Compose env/secrets

- Compose fails closed for required secrets using `${VAR:?message}`: `DB_PASSWORD`, `DB_ROOT_PASSWORD`, `JWT_SECRET`, `INTERNAL_AUTH_TOKEN`, `AUTH_BACKFILL_LEGACY_ROOT_PASSWORD`, `PAYSTACK_SECRET_KEY`, `PAYSTACK_WEBHOOK_SECRET`. Evidence: `docker-compose.yaml`.
- `[TODO/GAP]` `SERVER_SSL_KEY_STORE_PASSWORD` / `SERVER_SSL_TRUST_STORE_PASSWORD` default to `TEST-ONLY-changeit` in compose (contributions/audit-ledger). Comment states TLS terminates upstream and no key material exists here.
- `[TODO/GAP]` E2E override sets test-only secrets/tokens (`PAYSTACK_SECRET_KEY:-TEST-ONLY...`, `CONTRIB_AUTH_TEST_TOKENS_ENABLED=true`, `CONTRIB_MTLS_TRUST_HEADERS=true`) and must never be used for real deployment (`docker-compose.e2e.yaml` header).
- `[DRIFT]` `AUTH_SEED_INITIAL_PASSWORD` is passed empty by compose (`${AUTH_SEED_INITIAL_PASSWORD}`) and optional in Helm secret; behavior depends on external provisioning.

### 5.4 Hardcoded/non-secret config values (notable)

- Hardcoded image tags in compose: `apache/kafka:latest` `[TODO/GAP]` mutable tag; `redis:7-alpine` `[TODO/GAP]` mutable tag; `mysql:8.0` `[TODO/GAP]` mutable major tag; `elasticsearch:9.2.8` pinned; `wiremock/wiremock:3.13.1` pinned.
- Helm defaults include mutable tags (`1.0.0`, `mysql:8.0`, `redis:7-alpine`, `amazon/aws-cli:2`) and empty digests; production overlay sets placeholder digests (`sha256:000...000`) that `validate-helm-render.sh` explicitly treats as invalid for real production and substitutes synthetic digests only for render validation. `[TODO/GAP]` real production digests must be supplied at release time.
- Hardcoded service URLs/ports in compose (`http://auth:81`, `http://api-service:82`, `http://elasticsearch:9200`, `kafka:9092`).
- Web nginx upstreams hardcode compose service names/ports (`identity-auth-service:81`, etc.) in `src/web/nginx.conf`; Helm renders separate `configmap-web-nginx.yaml` with chart service DNS names. `[DRIFT]` two nginx routing configs exist (image-baked vs Helm ConfigMap).

## 6. State, Storage, and Migrations

### 6.1 Docker Compose state

| State | Type | Evidence |
|---|---|---|
| `church_auth_db`, `church_api_db`, `church_announcement_db`, `church_contributions_db`, `church_audit_ledger_db` | MySQL named volumes | `docker-compose.yaml:7-13,392-520` |
| `es-data` | Elasticsearch data volume | `docker-compose.yaml:12,115` |
| `kafka-data` | Kafka log/data volume | `docker-compose.yaml:13,67` |
| `redis-data` | Redis data volume | `docker-compose.yaml:14,100` |
| `./seed-output:/app/seed-output` | Host-mounted auth seed output (gitignored intent stated in comment) | `docker-compose.yaml:148-150,170-173` |

### 6.2 Helm state

- MySQL: StatefulSet + PVC template `data` mounted at `/var/lib/mysql`; size/storageClass/accessMode configurable; production requires `mysql.storage.encryptedAtRest=true` and uses `encrypted-gp3`. `templates/mysql-statefulset.yaml`, `values-production.yaml`.
- Redis: StatefulSet + PVC when persistence enabled; production requires encrypted-at-rest and TLS/auth. `templates/redis-statefulset.yaml`, `values.yaml:518-568`.
- Backup scratch: `mysql-backup` CronJob uses PVC (`mysql.backup.scratch.*`) and object storage upload (`aws s3 cp`); retention cleanup by `RETENTION_DAYS`. `templates/mysql-backup-cronjob.yaml`.
- Restore: manual Job rendered only when `restore.enabled && restore.sourceObject && restore.targetDatabase`; refuses overwrite of live app DB unless `allowOverwriteLive=true`; checks archive integrity and target emptiness before restore. `templates/mysql-restore-job.yaml`, `_helpers.tpl:validateRestoreTarget`.

### 6.3 Migrations

- Helm migration gate: `mysql-migration` Job (revision-scoped name) bootstraps DBs/grants, applies additive statements from `mysql.migration.statements` (default empty), provisions restore user when restore enabled, writes revision marker into `mysql.gate.database=church_control` table `schema_migration_gate`. `templates/mysql-migration-job.yaml`, `values.yaml:434-446`.
- App rollout gate: api-service and auth initContainers wait for matching revision row before becoming ready. `templates/api-service-deployment.yaml:50-97`, `templates/auth-deployment.yaml:50-97`.
- Audit ledger migration: a revision- and content-hash-scoped regular Job (`audit-ledger-migration-job.yaml`, `--migration.only=true`) applies Liquibase with the migrator identity; the hash covers every value the Job consumes so a changed Job is a new immutable object. The runtime Deployment runs with `SPRING_LIQUIBASE_ENABLED=false` and never receives that identity. Before Liquibase, the Job verifies the migrator's grants (`SHOW GRANTS`: delegation right scoped to the ledger schema or `*.*`, and global role creation) and that the runtime credential authenticates; the runtime account is pinned to `audit_app@'%'` because the changelog names it literally. Liquibase runs as an init container and the Job's main container records the run in `schema_migration_run` (release key, revision, Job name, timestamp) and grants the runtime identity SELECT; the Job's `Complete` condition therefore means Liquibase succeeded and the record exists. The ledger Deployment's `wait-for-migration` initContainer polls that Job (bounded by `auditDb.migration.waitTimeoutSeconds`, which must exceed the Job's `activeDeadlineSeconds`) through the Kubernetes API with a projected token and a Role scoped to the single Job; it exits 1 with the Job's failure reason on `Failed=True`, with a timeout diagnostic on expiry, and it refuses to admit pods unless the database holds a run record for this release, revision and Job at least as new as the Job's start (a restored or replaced database). Its DB read is bounded by client read timeouts and session statement/lock-wait limits. Marker rows in `schema_migration_gate` are not used for the ledger: a bare revision key could be inherited from a previous lifecycle, another release, or a restore. `helm rollback` across a failed migration is unsafe when non-transactional DDL was applied; restore or fix forward (see `docs/deployment/kubernetes.md`). Runtime DB user is read/append only. `values.yaml` (`auditDb.migration`), `templates/audit-ledger-migration-job.yaml`, `templates/audit-ledger-deployment.yaml`, `templates/audit-ledger-gate-rbac.yaml`.
- Compose audit DB init: inline config script creates `audit_app` (SELECT) and adjusts `audit_migrator` grants on fresh volume. `docker-compose.yaml:16-55`.

`[DRIFT]` Migration mechanism differs by component: MySQL and audit-ledger use a Helm migration Job gate with an initContainer rollout wait; compose runs one-shot migration services. No single migration runbook in this directory. `[UNVERIFIED]`.

## 7. Bells, Whistles, and Hidden Behaviors

- Helm render fails closed for production safety: requires TLS, MySQL TLS/SSLMode REQUIRED, encrypted storage (mysql/redis), redis TLS+auth, NetworkPolicy, dedicated ServiceAccount, non-root/seccomp/cap-drop, mesh STRICT when enabled. `_helpers.tpl:church-platform.validateProduction`.
- `validate-helm-render.sh` rejects literal secret-like values in rendered manifests and enforces canonical 16 verification checks across contract/values/script. `deploy/scripts/validate-helm-render.sh`.
- API ingress can render as `Ingress` (nginx) or `Gateway API HTTPRoute` (`ingress.gateway.enabled`); redirect and TLS server-snippet behavior are ingress-controller specific. `templates/ingress-api.yaml`.
- Web nginx (Helm) explicitly clears `X-Ssl-Client-Verified` / `X-Ssl-Client-CN` and blocks internal/actuator paths. `templates/configmap-web-nginx.yaml`.
- NetworkPolicies default-deny all pods, then allow only explicit ingress/egress paths; api-service gRPC 7075 is intentionally not exposed. `templates/networkpolicy-default-deny.yaml`, `templates/networkpolicy-api-service.yaml`.
- Redis TLS mode disables plaintext port (`port 0`, `tls-port` only) and uses cert-mounted config generated at container start. `templates/redis-statefulset.yaml`.
- MySQL backup/restore scripts use `set -euo pipefail`, checksum/`gzip -t`, and restore refuses non-empty target / strips `DEFINER`. `templates/mysql-backup-cronjob.yaml`, `templates/mysql-restore-job.yaml`.
- Audit ledger Docker image has in-container HEALTHCHECK (`/dev/tcp` to `/actuator/health` expects 200) and JVM container sizing env (`JAVA_TOOL_OPTIONS`). Other service Dockerfiles do not define HEALTHCHECK. `[DRIFT]`.
- Compose base stack includes `announcement` and `contributions-service`; Helm values/templates do not. `[DRIFT]`.
- Compose web depends on auth/api-service/announcement health only; the audit-ledger dependency was removed together with the portal ledger route (audit read is auth-owned).
- `docker-compose.e2e.yaml` contains E2E-only security relaxations/bypasses: very high rate limits, `CONTRIB_AUTH_TEST_TOKENS_ENABLED=true`, `CONTRIB_MTLS_TRUST_HEADERS=true`, disabled web security autoconfig for contributions-service, stubbed Paystack over HTTP. Marked test-only in file header.
- `values-production.yaml` sets placeholder digests (`sha256:000...0`) and comments “Replace at release time”. `[TODO/GAP]` not deploy-safe without replacement.
- `values-local.yaml` disables external secrets/cert-manager/mesh/network policy/backup/monitoring alerts for laptop use. `[TODO/GAP]` unsafe outside local.

## 8. Local Run, Build, and Test

### 8.1 Docker Compose

```bash
# Base local stack (requires .env/secret vars referenced by compose)
docker compose -f docker-compose.yaml up -d --build

# E2E stack (rate-limit overrides + Paystack stub + mobile bridge)
docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build

# Tear down E2E stack and volumes (fresh auth seed state)
docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml down -v
```

Evidence: `docker-compose.yaml`, `docker-compose.e2e.yaml` header.

### 8.2 Helm

```bash
# Render/lint/contract checks for dev,staging,production (default env set in script)
deploy/scripts/validate-helm-render.sh

# Keep rendered manifests for inspection
KEEP_RENDER=true deploy/scripts/validate-helm-render.sh

# Local workstation install (per values-local.yaml header)
helm upgrade --install church-platform deploy/helm/church-platform \
  --namespace church-platform-dev \
  --values deploy/helm/church-platform/values-dev.yaml \
  --values deploy/helm/church-platform/values-local.yaml
```

Evidence: `deploy/scripts/validate-helm-render.sh`, `values-local.yaml`.

### 8.3 Verification scripts

```bash
# Promotion gate script test
bash deploy/scripts/tests/test-promotion-gate.sh

# Helm render negative proofs (offline: helm only, no cluster/network).
# Breaks one guarded property per case in a throwaway chart copy and requires
# validate-helm-render.sh to reject it.
bash deploy/scripts/tests/test-helm-render-negative.sh

# Deployment/operational verification entrypoints (CLI args UNVERIFIED)
bash deploy/scripts/verify-deployment.sh
bash deploy/scripts/verify-rollout.sh
bash deploy/scripts/verify-observability.sh
bash deploy/scripts/verify-secrets.sh
bash deploy/scripts/verify-authz-boundaries.sh
bash deploy/scripts/verify-network-tls.sh
bash deploy/scripts/verify-backup-restore.sh
bash deploy/scripts/verify-redis-recovery.sh
bash deploy/scripts/verify-availability-sli.sh
bash deploy/scripts/validate-security.sh
bash deploy/scripts/collect-promotion-evidence.sh
bash deploy/scripts/smoke-deploy.sh
```

`[UNVERIFIED]` Exact required env/args for scripts other than `validate-helm-render.sh` and `tests/test-promotion-gate.sh` were not fully inspected.

## 9. Container and Chart Binding

### 9.1 Dockerfiles

| Dockerfile | Build base | Runtime base | User | Exposed ports | Healthcheck | Notable |
|---|---|---|---|---|---|---|
| `src/web/Dockerfile` | `node:26.14.0-alpine` | `nginxinc/nginx-unprivileged:1.25-alpine` | `USER 101` (explicit) | 8080 | none in Dockerfile | `npm ci` with lockfile; copies `nginx.conf`. |
| `src/api/auth/Dockerfile` | `maven:3.10.2-eclipse-temurin-25-noble` | `eclipse-temurin:25.0.5.1_2-jre-noble` | `10001:10001` | 81 | none | Installs local jwt starter before build. |
| `src/api/api-service/Dockerfile` | `maven:3.10.2-eclipse-temurin-25-noble` | `eclipse-temurin:25.0.5.1_2-jre-noble` | `10001:10001` | 82, 7075 | none | Installs jwt starter + grpc-proto modules. |
| `src/api/announcement/Dockerfile` | `maven:3.10.2-eclipse-temurin-25-noble` | `eclipse-temurin:25.0.5.1_2-jre-noble` | `app` (named) | 83 | none | `[DRIFT]/[TODO/GAP]` non-numeric user conflicts with chart `runAsNonRoot` verification comment used by other Dockerfiles. |
| `src/api/contributions-service/Dockerfile` | `maven:3.10.2-eclipse-temurin-25-noble` | `eclipse-temurin:25.0.5.1_2-jre-noble` | `10001:10001` | 85 | none | Standalone module build. |
| `src/api/audit-ledger-service/Dockerfile` | `maven:3.10.2-eclipse-temurin-25-noble` | `eclipse-temurin:25.0.5.1_2-jre-noble` | `10001:10001` | 86 | `HEALTHCHECK` TCP `/actuator/health` expects 200 | Sets `JAVA_TOOL_OPTIONS` (RAM %, ExitOnOOM, UTC). |

### 9.2 Chart workload bindings

| Workload | Image source (values) | Ports | Probes | Resources | PDB | Notes |
|---|---|---|---|---|---|---|
| web Deployment | `images.web` (`registry/repository/tag/digest`) | container 8080 | HTTP `/` startup/readiness/liveness | req 100m/128Mi, lim 500m/512Mi | minAvailable 1 (or maxUnavailable 1 when replicas<=1) | mounts nginx ConfigMap. |
| api-service Deployment | `images.apiService` | 82 http, 7075 grpc | TCP socket on `http` | req 250m/512Mi, lim 1/1Gi | minAvailable 1 | init wait-for-migration; secret env refs. |
| auth Deployment | `images.auth` | 81 http | TCP socket on `http` | req 250m/512Mi, lim 1/1Gi | minAvailable 1 | init wait-for-migration; seed-output emptyDir. |
| audit-ledger Deployment | `images.auditLedger` | 8086 http | `[UNVERIFIED]` (template not fully read) | req 250m/512Mi, lim 1/1Gi | `[UNVERIFIED]` | ConfigMap sets `SERVER_PORT=8086`; Dockerfile/compose use 86. `[DRIFT]` |
| mysql StatefulSet | `mysql.image` (default `mysql:8.0`) | 3306 | exec `mysqladmin ping` startup/readiness/liveness | req 500m/1Gi, lim 2/2Gi | maxUnavailable 1 | PVC; optional TLS args. |
| redis StatefulSet | `redis.image` (default `redis:7-alpine`) | 6379 | exec `redis-cli ping` with TLS/auth options | req 100m/128Mi, lim 500m/512Mi | maxUnavailable 1 | PVC; TLS/auth runtime config file. |
| mysql-migration Job | `mysql.migration.image` (default mysql:8.0) | n/a | n/a | req 50m/64Mi, lim 250m/256Mi | n/a | revision gate. |
| mysql-backup CronJob | `mysql.backup.image` + `uploadImage` (aws-cli:2) | n/a | n/a | dump 100m/128Mi-500m/512Mi; upload 50m/64Mi-250m/256Mi | backup PDB disabled by default | scheduled backup + retention. |
| mysql-restore Job | `restore.image` + `downloadImage` | n/a | n/a | download 50m/64Mi-500m/512Mi; restore 100m/256Mi-1/1Gi | n/a | manual/drill only. |

Evidence: `values.yaml`, `templates/*deployment*.yaml`, `templates/mysql-statefulset.yaml`, `templates/redis-statefulset.yaml`, `templates/pdb-workloads.yaml`, `templates/mysql-*.yaml`.

### 9.3 Image/tag/digest posture

- Production requires image digests and enforces in values schema/validator. `values-production.yaml`, `values.schema.json` (`digest` pattern), `validate-helm-render.sh`.
- Dev/staging/local defaults use tags (e.g., `1.0.0`, `latest`) and empty digests. `[TODO/GAP]` mutable tags in non-prod overlays can drift.
- Compose uses mutable image tags (`apache/kafka:latest`, `redis:7-alpine`, `mysql:8.0`) and local builds. `[TODO/GAP]`.

## 10. Manager Risk Register

| Severity | Area | Risk | Evidence | Status |
|---|---|---|---|---|
| High | Image provenance | Production values contain placeholder digests (`sha256:000...000`); real digests must be injected. Mutable tags (`latest`, `1.0.0`, `mysql:8.0`, `redis:7-alpine`) exist in defaults/compose. | `values-production.yaml:19-36`, `docker-compose.yaml:60,96,398,425,454,481,506`, `values.yaml` | `[TODO/GAP]` |
| High | Compose/Helm drift | Announcement and contributions-service exist in compose but have no Helm chart templates/values bindings. Web routes announcement in compose/nginx but chart nginx returns 503 for `/api/v1/announcements`. | `docker-compose.yaml:247-327`, `templates/` (no announcement/contributions), `templates/configmap-web-nginx.yaml:150-156` | `[DRIFT]` |
| High | Audit-ledger port/route drift | Compose maps audit-ledger `127.0.0.1:8086:86` and container listens 86; Helm config sets `SERVER_PORT=8086` and service/container port 8086. The portal has no ledger route (audit read is auth-owned); this is by design, not a wiring gap. | `docker-compose.yaml:345-384`, `values.yaml:285`, `configmap-app.yaml:115-127`, `src/api/audit-ledger-service/Dockerfile:35-39` | `[DRIFT]` |
| High | E2E security overrides | E2E override enables test bearer tokens and trusted mTLS headers, disables servlet security auto-config for contributions, and uses HTTP stub credentials/hosts. | `docker-compose.e2e.yaml:57-72` | `[TODO/GAP]` (must remain E2E-only) |
| Medium | Runtime identity drift | `announcement` Dockerfile uses named user `app`; other service Dockerfiles use numeric UID/GID 10001 with explicit non-root rationale. Chart enforces non-root. | `src/api/announcement/Dockerfile:27-33` vs other Dockerfiles | `[DRIFT]` |
| Medium | Nginx config drift | Web image bakes `src/web/nginx.conf` (compose service names) while Helm mounts generated ConfigMap nginx config (cluster DNS names, structured logs, correlation header). | `src/web/Dockerfile:20-23`, `src/web/nginx.conf`, `templates/configmap-web-nginx.yaml` | `[DRIFT]` |
| Medium | Secret handling defaults | Compose uses `TEST-ONLY-changeit` defaults for SSL store passwords; local Helm overlay disables external secrets and cert-manager/mesh/network policy. | `docker-compose.yaml:295-296,344-345`, `values-local.yaml:67-116` | `[TODO/GAP]` |
| Medium | Observability/test coupling | PrometheusRule alert test exists, but full script contracts and CI wiring for all verify scripts are not documented here. | `deploy/observability/tests/data-service-alerts.test.yaml.tmpl`, `deploy/scripts/*.sh` | `[UNVERIFIED]` |
| Low | Missing HPA | Values/templates provide PDBs and fixed replicas but no HPA resources. | `templates/pdb-workloads.yaml`, no `*hpa*.yaml` | `[TODO/GAP]` |
| Low | Compose plaintext/internal assumptions | Kafka/Elasticsearch/Redis/MySQL traffic in compose is plaintext; Elasticsearch xpack security disabled; several ports bound to loopback only. Acceptable only for local/dev. | `docker-compose.yaml:71-130,392-520` | `[UNVERIFIED]` for non-local use |

## 11. Docker Compose Network/Volume Diagram

```mermaid
flowchart TB
  subgraph Net[Docker network: church-network (bridge)]
    subgraph Edge[Edge]
      Web[web\nnginx-unprivileged:1.25-alpine\n3000:8080]
    end
    subgraph App[Application services]
      Auth[auth :81]
      Api[api-service :82 / grpc 7075 loopback]
      Ann[announcement :83]
      Contrib[contributions :85 loopback]
      Ledger[audit-ledger :86 loopback]
      Bridge[mobile-api-bridge :8088 loopback\nE2E only]
      Stub[paystack-stub :8085->8080\nE2E only]
    end
    subgraph Data[Stateful services]
      Kafka[kafka :9092/9094]
      Redis[redis :6379]
      ES[elasticsearch :9200]
      ADB[(auth-db :3307->3306)]
      APIDB[(api-db :3308->3306)]
      ANDB[(announcement-db :3309->3306)]
      CDB[(contributions-db :3310->3306)]
      LDB[(audit-db :3311->3306)]
    end
  end

  Web --> Auth
  Web --> Api
  Web --> Ann
  Api --> Auth
  Api --> APIDB
  Api --> Redis
  Api --> Kafka
  Api --> ES
  Api --> Ann
  Ann --> ANDB
  Ann --> Api
  Auth --> ADB
  Auth --> Redis
  Auth --> Kafka
  Contrib --> CDB
  Contrib --> Kafka
  Contrib -.E2E.-> Stub
  Ledger --> LDB
  Ledger --> Kafka
  Bridge -.E2E.-> Api
  Bridge -.E2E.-> Contrib

  Kafka --- KVol[(kafka-data)]
  Redis --- RVol[(redis-data)]
  ES --- EVol[(es-data)]
  ADB --- AVol[(church_auth_db)]
  APIDB --- APIVol[(church_api_db)]
  ANDB --- ANVol[(church_announcement_db)]
  CDB --- CVol[(church_contributions_db)]
  LDB --- LVol[(church_audit_ledger_db)]
  ADB -.init.-> InitCfg[[config: audit-db-init script]]
```

## 12. Config-to-Code / Config-to-Config Drift Summary

| Drift | Evidence | Status |
|---|---|---|
| Audit-ledger port mismatch: Dockerfile/compose use 86; Helm/configmap sets 8086. | `src/api/audit-ledger-service/Dockerfile` EXPOSE 86/HEALTHCHECK 86; `docker-compose.yaml` `SERVER_PORT: 86`, `8086:86`; `values.yaml` `workloads.auditLedger.port: 8086`; `configmap-app.yaml` `SERVER_PORT=8086` | `[DRIFT]` |
| Announcement exists in compose + web nginx image config, but Helm chart has no announcement deployment/service and chart nginx returns 503 for announcements. | `docker-compose.yaml` announcement service; `src/web/nginx.conf` announcement upstream/location; no `templates/*announcement*`; `configmap-web-nginx.yaml` returns 503 | `[DRIFT]` |
| Contributions exists in compose/E2E but not in Helm chart. | `docker-compose.yaml` contributions-service; no chart template/value workload | `[DRIFT]` |
| Web nginx config duplicated/divergent (image-baked compose names vs Helm ConfigMap cluster DNS). | `src/web/nginx.conf`, `templates/configmap-web-nginx.yaml`, `src/web/Dockerfile` copies nginx.conf | `[DRIFT]` |
| Announcement Dockerfile runs as named `app` user, not numeric UID/GID like other services. | `src/api/announcement/Dockerfile:27-33` | `[DRIFT]` |
| Audit-ledger previously pulled into compose web dependency, no portal route. | Resolved: the web `depends_on` entry and the ledger upstream were removed; audit read is auth-owned. | None remaining |
| Production digests are placeholders. | `values-production.yaml:19-36` | `[TODO/GAP]` |
| Mutable image tags in compose/default values (`latest`, `8.0`, `7-alpine`, `2`). | `docker-compose.yaml`, `values.yaml` | `[TODO/GAP]` |

## 13. Deployment/Topology (Helm) Diagram

```mermaid
flowchart TB
  CI[CI/CD\nUNVERIFIED pipeline] --> Reg[(Registry\nimages.registry default ghcr.io/example)]
  CI --> HelmCmd[helm upgrade/install]
  Values[values.yaml] --> Merge[Overlay precedence]
  Env[values-<env>.yaml] --> Merge
  Set[--set overrides] --> Merge
  Merge --> HelmCmd
  HelmCmd --> API[Kubernetes API]

  subgraph Cluster[Cluster / Namespace]
    subgraph Edge[Public edge]
      Ing[Ingress or Gateway/HTTPRoute\nTLS + redirect + HSTS]
      Cert[cert-manager Certificate\npublic-tls]
    end
    subgraph Id[Identity/Config]
      SA[ServiceAccounts per workload]
      ESO[ExternalSecrets -> Secrets]
      CM[ConfigMaps app/web-nginx]
    end
    subgraph App[Workloads]
      Web[web Deployment + Service]
      Api[api-service Deployment + Service]
      Auth[auth Deployment + Service]
      Ledger[audit-ledger Deployment + Service]
    end
    subgraph Data[State]
      MySQL[(mysql StatefulSet + PVC)]
      Redis[(redis StatefulSet + PVC)]
      MigJob[mysql-migration Job]
      BkpCron[mysql-backup CronJob]
      RstJob[mysql-restore Job]
    end
    subgraph Guard[Policy/Resilience]
      NP[NetworkPolicies default-deny + allow]
      PDB[PDBs]
      SM[ServiceMonitor/PrometheusRule]
    end
  end

  Reg --> Web
  Reg --> Api
  Reg --> Auth
  Reg --> Ledger
  Ing --> Web
  Ing --> Api
  Cert --> Ing
  ESO --> Api
  ESO --> Auth
  ESO --> Ledger
  ESO --> MySQL
  ESO --> BkpCron
  Web --> Auth
  Web --> Api
  Api --> Auth
  Api --> MySQL
  Api --> Redis
  Auth --> MySQL
  Auth --> Redis
  MigJob --> MySQL
  BkpCron --> MySQL
  RstJob --> MySQL
  NP -.controls.-> Web
  NP -.controls.-> Api
  NP -.controls.-> Auth
  NP -.controls.-> MySQL
  NP -.controls.-> Redis
  SM -.scrapes.-> Api
  SM -.scrapes.-> Auth
```

`[UNVERIFIED]` CI/CD system, registry credentials flow, and cluster controller installation (cert-manager, ESO, ingress/gateway, Prometheus Operator, Istio) are referenced by manifests/scripts but not defined in this repo.
