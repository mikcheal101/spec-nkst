# Purpose and Ownership

- Service: `contributions-service` (Maven artifact `com.mikkytrionze:contributions-service`, `0.0.1-SNAPSHOT`, Java 25, Spring Boot `4.0.10`). Evidence: `src/api/contributions-service/pom.xml`.
- Purpose (from code): accept member contribution intents, initialize Paystack checkout or dedicated virtual accounts, settle or fail intents from verified Paystack webhooks, expose member history/receipt reads, and expose admin category/reporting/reconciliation/audit endpoints. Evidence: `src/main/java/contrib/controller/*`, `src/main/java/contrib/service/*`, `src/main/java/contrib/webhook/PaystackWebhookController.java`.
- Ownership: `[UNVERIFIED]` (no CODEOWNERS/owner metadata found in this service directory).

# Directory Map

- `Dockerfile` - multi-stage container build.
- `pom.xml` - Maven build, dependencies, gates (Surefire UTC, JaCoCo 95%, Checkstyle on main sources).
- `checkstyle.xml`, `spotbugs-exclude.xml` - static analysis config.
- `src/main/java/contrib/ContributionsApplication.java` - Spring Boot entry point; enables scheduling.
- `src/main/java/contrib/config/` - runtime config/bindings (`JacksonConfig`, `ContributionPagingProperties`, `VirtualAccountIssuanceConfig`, `ErrorHandler`, `ExceptionScrubber`).
- `src/main/java/contrib/controller/` - HTTP facades (`ContributionController`, `BankTransferController`, `AdminCategoryController`, `AdminReconciliationController`, `AdminReportingController`, `AdminAuditController`, `CallerBinding`, `HistoryParams`).
- `src/main/java/contrib/domain/` - entities/enums/validators (`Contribution`, `ContributionCategory`, `ContributionAuditEvent`, `PaymentReconciliation`, `ContributionChannel`, `ContributionValidator`).
- `src/main/java/contrib/gateway/` - gateway ports/adapters (`CheckoutGateway`, `PaystackCheckoutAdapter`, `PaystackVirtualAccountAdapter`).
- `src/main/java/contrib/messaging/` - outbox relay and webhook settlement engine (`OutboxRelay`, `ContributionWebhookConsumer`).
- `src/main/java/contrib/repository/` - Spring Data/JPA query repositories (`ContributionRepository`, `ContributionCategoryRepository`, `ContributionAuditEventRepository`, `PaymentReconciliationRepository`, `ContributionHistoryQuery`).
- `src/main/java/contrib/security/` - caller/scope/role guards (`MtlsAuthFilter`, `ScopeResolver`, `AuthorityReader`, `MemberEligibilityGuard`, `CategoryGuard`, `SuperAdminGrantStore`).
- `src/main/java/contrib/service/` - business services (`ContributionService`, `BankTransferService`, `CategoryService`, `IdempotencyService`, `PaystackClient`, `VirtualAccountService`, `SettlementTimeoutService`, `ReversalService`, `ReceiptService`, `ReportingService`, `TotalsPresenter`, `ReconciliationReviewService`, `AuditTrailService`, `AdminRoleGuard`).
- `src/main/java/contrib/webhook/` - Paystack webhook ingress (`PaystackWebhookController`).
- `src/main/resources/application.yaml` - runtime config.
- `src/main/resources/db/changelog/` - Liquibase master + changesets `001-contributions.yaml`, `002-contribution-scope.yaml`, `003-member-idempotency-and-gbp.yaml`.
- `src/test/java/contrib/` - unit/contract/integration/repository/service/controller tests (example files: `LiquibaseBaselineTest.java`, `MigrationConstraintTest.java`, `RepositoryScopeTest.java`, integration/contract packages).

# Architecture and Data Flow

```mermaid
flowchart LR
    Client[Member/Admin Caller] -->|HTTP JSON + Bearer/Auth headers| API[contributions-service :85]
    Paystack[Paystack Gateway/Webhook] -->|POST /internal/webhooks/paystack + X-Paystack-Signature| API
    API -->|JPA/Liquibase MySQL| DB[(MySQL church_contributions_db)]
    API -->|KafkaTemplate send contribution-events| Kafka[(Kafka topic contribution-events)]
    API -->|HTTPS API calls /transaction/initialize,/verify,/dedicated_account/assign| PaystackAPI[Paystack API base-url]
    API -->|after-commit outbox publish| Kafka
    API -.->|mTLS cert/header identity path [UNVERIFIED runtime wiring]| Peer[Internal service caller]
    Peer -.->|NO_IDENTITY/REVOKED on fail-closed filter| API
```

- Notes: `MtlsAuthFilter` exists and denies fail-closed, but no `SecurityFilterChain`/`@EnableWebSecurity` class was found in service code (`rg` found none). How filter ordering and endpoint authorization are wired at runtime is `[UNVERIFIED]`.
- Notes: `OutboxRelay` publishes to Kafka topic `contribution-events` after transaction commit; it does not read/write a `contribution_outbox` table. The `contribution_outbox` table exists in migration `001` but no repository/writer/dispatcher code references it (`rg "Outbox"` shows relay/service use only). `[DRIFT]/[DEAD CODE]` risk.

```mermaid
sequenceDiagram
    participant C as Member Client
    participant S as contributions-service
    participant G as Paystack
    participant D as MySQL
    participant K as Kafka

    C->>S: POST /contributions (Idempotency-Key, body, Authorization)
    S->>S: MemberEligibilityGuard.requireEligible + CallerBinding.caller/scopeOf/memberOf
    S->>D: Load category by church_id+id; validate amount/currency/key
    S->>D: Save Contribution(PENDING) + audit event
    S->>G: POST /transaction/initialize (PaystackClient)
    G-->>S: authorization_url/reference
    S->>D: Commit transaction
    S->>K: After commit publish "pending" to contribution-events
    S-->>C: 201 (or 200 replay) + contribution JSON
```

```mermaid
sequenceDiagram
    participant P as Paystack
    participant S as contributions-service
    participant D as MySQL
    participant K as Kafka

    P->>S: POST /internal/webhooks/paystack (raw body + X-Paystack-Signature)
    S->>S: HMAC SHA-512 verify (webhook secret)
    alt invalid/missing signature or secret
        S-->>P: 401 NO_IDENTITY (zero settlement side effect)
    else valid signature
        S-->>P: 200 OK (ack fast)
        S->>S: async settler thread parses event
        S->>D: resolve church by gateway reference; dedupe by (church_id,gateway_event_id)
        S->>G: GET /transaction/verify/{reference} [for charge.success]
        G-->>S: status/amount/currency
        alt match + verified success
            S->>D: transition PENDING->SETTLED/FAILED, save reconciliation MATCHED, save audit
            S->>K: publish status event after commit
        else amount/currency mismatch
            S->>D: save reconciliation MISMATCHED, keep contribution pending
        else unmatched reference
            S->>D: save reconciliation UNMATCHED
        end
    end
```

# Interfaces and Contracts

- Member HTTP endpoints (`ContributionController`, base path implicit):
  - `POST /contributions` - create pending checkout contribution. Requires `Idempotency-Key` header and JSON body (`category_id`, `amountMinor`, `currency`, optional `email`). Returns 201 new / 200 replay. Uses `MemberEligibilityGuard`, `CallerBinding`.
  - `GET /contributions/categories` - lists active categories in caller church scope.
  - `GET /contributions` - paged caller-owned history; filters `categoryId,status,currency,from,to,page,size`; page size capped by `ContributionPagingProperties` and hard max 50 in controller.
  - `GET /contributions/{id}` - reads one owned contribution.
  - `GET /contributions/{id}/receipt` - returns receipt for settled contribution only; unsettled returns 409 (`ReceiptService`).
- Bank transfer endpoint (`BankTransferController`):
  - `POST /contributions/bank-transfer/initiate` - creates pending `DEDICATED_VIRTUAL_ACCOUNT` contribution and issues virtual account. Returns 201/200.
- Admin endpoints:
  - `POST/GET/PUT/DELETE /admin/categories` (`AdminCategoryController`) - category CRUD/deactivate; reason code via `reason_code` query param; caller resolved from auth/test token seam.
  - `GET /admin/reconciliations` (`AdminReconciliationController`) - reconciliation queue read.
  - `GET /admin/contributions`, `GET /admin/contributions/totals` (`AdminReportingController`) - scoped reporting reads.
  - `GET /admin/audit-events` and `/api/v1/admin/audit-events` (`AdminAuditController`) - scoped audit trail reads.
- Internal webhook endpoint (`PaystackWebhookController`):
  - `POST /internal/webhooks/paystack` header `X-Paystack-Signature` (HMAC SHA-512 hex), raw body parsed as JSON event.
- Kafka outbound:
  - Topic constant `contribution-events` (`OutboxRelay.TOPIC`).
  - Event statuses allowed: `pending`, `settled`, `reversed`, `failed`.
  - Key: `audit.entityId` string. Payload: serialized object map (not schema-validated in code). `[UNVERIFIED]` external schema contract beyond event names.
- Paystack outbound (`PaystackClient`):
  - `POST {base}/transaction/initialize`, `GET {base}/transaction/verify/{reference}`, `POST {base}/dedicated_account/assign`.
  - Auth: `Authorization: Bearer <paystack.secret-key>`.
  - Base URL allowlist enforced by `PaystackHostAllowlist` (`paystack.base-url`/`paystack.allowed-stub-hosts`).
- Error contract (`ErrorHandler.ErrorResponse`): `code`, `message`, `correlationId`. Codes include `VALIDATION_FAILED`, `NO_IDENTITY`, `REVOKED_IDENTITY` (mTLS deny), `FORBIDDEN`, `SCOPE_DENIED`, `KEY_CONFLICT`, `REFERENCE_CONFLICT`, `CONTRIBUTION_FINAL`, `CONTRIBUTION_NOT_SETTLED`, `RATE_EXCEEDED`, `RETRYABLE_FAULT`, `VIRTUAL_ACCOUNT_UNAVAILABLE`, `INTERNAL_FAULT`, and framework status-name fallback. A 409 keeps its precise reason code with a non-retryable message (`ErrorCatalog`).

# Configuration, Secrets, and Feature Flags

- Main config file: `src/main/resources/application.yaml`.
- Server: `SERVER_PORT` (default `85`), `server.forward-headers-strategy=framework`.
- TLS/mTLS server config: `SERVER_SSL_ENABLED` (default `false`), `SERVER_SSL_CLIENT_AUTH` (`need`), key/trust store/type/path envs; `SERVER_SSL_KEY_STORE_PASSWORD` and `SERVER_SSL_TRUST_STORE_PASSWORD` are mandatory placeholders (no default). `[DRIFT]` docker-compose sets test defaults for these passwords while YAML marks them mandatory.
- Datasource: `SPRING_DATASOURCE_URL` default `jdbc:mysql://localhost:3310/church_contributions_db?...UTC...`, `SPRING_DATASOURCE_USERNAME` default `sa`, `SPRING_DATASOURCE_PASSWORD` mandatory placeholder, Hikari pool envs.
- JPA/Liquibase: `ddl-auto: validate`, UTC JDBC time zone, Liquibase enabled by default (`SPRING_LIQUIBASE_ENABLED`) with classpath changelog.
- Kafka: `SPRING_KAFKA_BOOTSTRAP_SERVERS` default `localhost:9092`, consumer group `contributions-service-group`, JSON deserializer trusted packages `contrib`, producer acks all/idempotence true.
- Contributions policy: `CONTRIBUTIONS_PAGE_MAX_SIZE` (100), ingest `CONTRIBUTIONS_INGEST_MAX_ATTEMPTS`/`CONTRIBUTIONS_INGEST_BACKOFF_MS`, verifier `CONTRIBUTIONS_VERIFIER_FIXED_RATE_MS`/`CONTRIBUTIONS_VERIFIER_MAX_LAG_MS`.
- Auth/test seam: `CONTRIB_AUTH_TEST_TOKENS_ENABLED` (default false) gates `CallerBinding.TestTokens` and `AdminRoleGuard` test-token handling.
- mTLS filter config: `CONTRIB_MTLS_TRUST_HEADERS` (default false), `CONTRIB_MTLS_ALLOWED_SERVICES` (empty denies), `CONTRIB_MTLS_REVOKED_SERVICES`, `CONTRIB_MTLS_MAX_CERT_AGE_DAYS` (90).
- Paystack: `PAYSTACK_BASE_URL` (default `https://api.paystack.co`), `PAYSTACK_ALLOWED_STUB_HOSTS`, dedicated account envs (`PAYSTACK_DVA_*`), `paystack.secret-key` used by `PaystackClient` (property/env binding expected; env name not declared in YAML), `paystack.webhook-secret` used by `ContributionWebhookConsumer`, timeout/retry properties `paystack.timeout-ms/max-attempts/backoff-ms` read by code.
- Settlement timeout: `contributions.settlement-timeout.church-ids`, `contributions.settlement-timeout.enabled` (default true), `contributions.settlement-timeout.sweep-delay-ms` (3600000).
- Super-admin seed: `SuperAdminGrantStore` reads `contrib.super-admin.seed` (code) while compose provides `CONTRIB_SUPER_ADMIN_SEED`. `[DRIFT]` property name mismatch likely prevents seeding.
- Logging: console/file pattern includes `corr:%X{correlationId:-}`; secrets/payloads not intentionally logged (code uses codes/correlation only).

# State, Storage, and Migrations

- Database: MySQL (`spring.jpa.database-platform MySQLDialect`, JDBC URL defaults to `church_contributions_db`).
- Schema ownership: Liquibase (`db/changelog/db.changelog-master.yaml`) includes `001..003` legacy-baseline changesets; Hibernate validates (`ddl-auto: validate`).
- Tables created by migrations:
  - `contribution_category` (church-scoped category/type/currency/active/bounds/timestamps, indexes).
  - `contribution` (church/category/member/amount_minor/currency/idempotency_key/status/gateway_reference/channel/version/timestamps; unique and indexes evolve in 002/003).
  - `payment_reconciliation` (church/contribution/gateway refs/event/match_result/expiry/received/processed/version; dedupe key evolves in 002).
  - `contribution_audit_event` (append-only audit facts; no update/delete path in migrations).
  - `contribution_outbox` (church/aggregate/event/payload/headers/published/created_at). `[TODO/GAP]` no code writer/dispatcher found; table may be unused.
- Important constraints/rules in schema:
  - Money/status/currency CHECKs (`001`/`002`/`003`) and GBP support in `003`.
  - Idempotency key unique per `(church_id, member_id, idempotency_key)` in `003` (replaces church-only key).
  - Webhook dedupe unique per `(church_id, gateway_event_id, gateway_reference)` in `002`.
  - Foreign keys use `RESTRICT` (`contribution.category_id -> contribution_category.id`, `payment_reconciliation.contribution_id -> contribution.id`).
- In-memory state:
  - `InMemoryIssuanceStore` stores issuance/expiry by reference in-process (`ConcurrentHashMap`). Default bean unless overridden.
  - `ContributionWebhookConsumer` uses in-process `ExecutorService` (4 daemon threads) for async settlement.

# Bells, Whistles, and Hidden Behaviors

- Idempotency: `IdempotencyService` replays same payload for same church/member/key; different payload throws `REFERENCE_CONFLICT`. Gateway reference is excluded from payload comparison because it is server-generated.
- Virtual-account replay: a stored intent replays before the NGN-only new-submission policy. A recorded issuance returns as-is; a lost issuance (restart, scale-out) re-issues only when the rail can still carry the currency, otherwise the pending intent is kept and the caller gets 409 `VIRTUAL_ACCOUNT_UNAVAILABLE` - never a currency 422.
- Optimistic locking: `Contribution` and `PaymentReconciliation` have `@Version`; services map `ObjectOptimisticLockingFailureException` to `RETRYABLE_FAULT`.
- Webhook security: `PaystackWebhookController`/`ContributionWebhookConsumer.verifySignature` require non-blank secret and `X-Paystack-Signature`; verifies raw-body HMAC SHA-512 with constant-time compare before parsing/settling.
- Webhook behavior: valid request is acked `200` immediately; settlement is async. Duplicate gateway event per church is skipped (`isDuplicate` + reconciliation unique key). Amount/currency mismatch records `MISMATCHED` and keeps contribution pending.
- Refund handling: only `refund.processed` (`ReversalService.REFUND_EVENT_NAME`) can reverse settled records; replay on reversed is idempotent; wrong-state refund throws.
- Settlement timeout: scheduled sweep (`SettlementTimeoutService`) marks stale pending contributions failed after 24h and releases virtual account. Disabled/unconfigured scope logs warnings; empty church-id list sweeps all pending.
- Virtual account lifecycle: issue deduped by reference in store; deactivation retries 3 times on release and counts metric `contrib.virtual_account.deactivate_failures` when `MeterRegistry` exists.
- Member eligibility: `MemberEligibilityGuard` denies guest role/tier and `onboarding_required=true`; unknown present tier fails closed; absent tier claim is allowed.
- Scope model: `ScopeResolver` fail-closes on missing/ambiguous/unverified/mismatched church scope. `CallerBinding` accepts test bearer tokens only when `contrib.auth.test-tokens-enabled=true`.
- Admin gates: `AdminRoleGuard` and `CategoryService` allow `church-admin` in same church or `super-admin` (including `SuperAdminGrantStore` grant). `AdminCategoryController` also has local role/scope parsing.
- Error/log hygiene: `ErrorHandler` returns fixed messages/codes; the correlation id is resolved once per request (`CorrelationResolver`, sanitized by `ExceptionScrubber.safeCorrelationId`) and shared by the mTLS filter, gateway/audit/outbox logs, and error bodies; it is never taken from Authorization. Logs use codes/correlation IDs.
- `[DEAD CODE]/[DRIFT]`: `contribution_outbox` table exists but no code writes/reads it; `OutboxRelay` publishes directly to Kafka after commit.
- `[UNVERIFIED]`: no Spring `SecurityFilterChain` bean in code; endpoint authentication/authorization beyond controller guards and filter bean presence is not fully provable from this service alone.

# Local Run, Build, and Test

- Build (from service dir): `./mvnw -B verify` (runs tests, Checkstyle on main sources, JaCoCo report/check, SpotBugs per pom). Evidence: `pom.xml` plugins (`maven-surefire-plugin`, `jacoco-maven-plugin`, `maven-checkstyle-plugin`, `spotbugs-maven-plugin`).
- Package without tests (as Docker build does): `mvn -q -f contributions-service/pom.xml clean package -Dmaven.test.skip=true -Djacoco.skip=true` (used by `Dockerfile`).
- Local run prerequisites (from config): reachable MySQL and Kafka; required envs include `SPRING_DATASOURCE_PASSWORD`, `SERVER_SSL_KEY_STORE_PASSWORD`, `SERVER_SSL_TRUST_STORE_PASSWORD` even when TLS disabled by defaults; Paystack secret/key needed for real gateway/webhook flows. Evidence: `application.yaml`.
- Default local ports/URLs: app `SERVER_PORT=85`; datasource default localhost `3310/church_contributions_db`; Kafka default `localhost:9092`.
- Tests present: unit/service/controller/repository/integration/contract/Liquibase tests under `src/test/java/contrib/`. `[UNVERIFIED]` exact runtime pass/fail in this environment (not executed).

# Container and Chart Binding

- Dockerfile: `src/api/contributions-service/Dockerfile`.
  - Multi-stage: build `maven:3.10.2-eclipse-temurin-25-noble` -> runtime `eclipse-temurin:25.0.5.1_2-jre-noble`.
  - Build copies `contributions-service` only and runs Maven package with tests/JaCoCo skipped.
  - Runtime creates numeric non-root user/group `10001:10001`, copies `app.jar`, `chown`s `/app`, runs as `USER 10001:10001`.
  - Exposes `85`. Entrypoint: `["java", "-jar", "/app/app.jar"]`.
- Docker Compose binding: `docker-compose.yaml` service `contributions-service` (container `identity-contributions-service`) builds `src/api` + `contributions-service/Dockerfile`, publishes `127.0.0.1:85:85`, depends on `contributions-db` and `kafka` health.
  - Compose envs: `SERVER_PORT`, SSL password placeholders, datasource URL/user/password, Kafka bootstrap, `JWT_SECRET`, `INTERNAL_AUTH_TOKEN`, `PAYSTACK_*`, `CONTRIB_SUPER_ADMIN_SEED`.
  - Healthcheck: TCP connect to `127.0.0.1:85`.
- Helm binding: no dedicated `contributions-service` chart/template/value entry found under `deploy/helm/church-platform/` (`rg "contribution"` returned no matches). `[TODO/GAP]` no chart mapping/probes/resources/HPA/PDB for this service in the checked chart.

# Manager Risk Register

| Severity | Risk | Evidence | Impact |
|---|---|---|---|
| High | Webhook settlement runs after HTTP ack in in-process executor with no persisted delivery queue/retry state. | `ContributionWebhookConsumer.receiveWebhook` returns 200 then `CompletableFuture.runAsync`; async `settleAsync` catches exceptions and logs `SETTLE_DEFERRED`. No outbox-consumer for webhooks. | Process crash/restart or transient failure after ack can delay or drop settlement work until another webhook/event arrives. |
| High | `contribution_outbox` table exists but no code writes/dispatches it; `OutboxRelay` publishes directly to Kafka after commit. | Migration `001-contributions.yaml` creates `contribution_outbox`; `OutboxRelay.publishNow` sends directly via `KafkaTemplate`; no repository/use of outbox table in `src/main/java`. | Event publication is not durable/outbox-backed as schema suggests; DB commit and Kafka publish can diverge. |
| Medium | No Spring `SecurityFilterChain`/web-security config found; auth relies on manual controller guards and a `MtlsAuthFilter` bean. | `rg` for `SecurityFilterChain/@EnableWebSecurity/authorizeHttpRequests` in service code returned none; controllers call guards manually. | Endpoint protection may be incomplete or depend on external wiring; risk of accidental unauthenticated exposure on new endpoints. `[UNVERIFIED]` |
| Medium | Config-to-code drift for super-admin seeding and some env naming. | `SuperAdminGrantStore` reads `contrib.super-admin.seed`; compose sets `CONTRIB_SUPER_ADMIN_SEED`. `PaystackClient` reads `paystack.secret-key` but YAML does not declare it. | Super-admin bootstrap and Paystack config may silently be missing in some deployments. |
| Medium | Virtual-account issuance dedupe/expiry is in-memory by default. | `VirtualAccountIssuanceConfig` provides `InMemoryIssuanceStore`; `VirtualAccountService` stores issuance in process map. | Multi-instance deployments can issue duplicates after restart/scale-out and lose expiry tracking. |
| Medium | Settlement timeout sweep can skip work when disabled or misconfigured. | `SettlementTimeoutService` logs `SETTLEMENT_SWEEP_DISABLED` when disabled; empty `church-ids` means all pending sweep, but config is operator-controlled. | Stale pending contributions may remain pending longer than intended. |
| Low | Docker/compose TLS password placeholders conflict with "mandatory placeholder" config intent. | `application.yaml` requires `SERVER_SSL_KEY_STORE_PASSWORD`/`SERVER_SSL_TRUST_STORE_PASSWORD`; compose provides `TEST-ONLY-changeit` defaults. | Can mask missing secret configuration in non-prod and create insecure defaults if reused. |
| Low | Helm chart has no contributions-service binding. | `rg "contribution"` in `deploy/helm/church-platform` returned no matches. | Deployment parity risk between compose and Kubernetes/Helm environments. |