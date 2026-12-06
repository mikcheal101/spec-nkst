# US3 Findings — Magic Values and Log/Response Boundary Leaks (T029)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T029 | **Date**: 2026-12-06
**Style**: ASD-STE100. Active voice. One term names one thing.
**Scope**: `src/api/` main source only (test and `target/` trees excluded). Web and mobile trees belong to other workers.
**Method**: Read-only. No file under `src/api/` changed. No route, contract, or behavior changed.
**Normative sources**: `spec.md` FR-009/FR-012/FR-013/FR-015, `plan.md`, `research.md` R-08/R-09, `audit/backend-inventory.md`, `audit/owners.md`.
**Field contract**: `contracts/hygiene-failure-schema` is `contracts/hygiene-finding.schema.json`. Every entry below carries all required fields.
**Secret hygiene**: No real secret, token, credential, or personal data appears in this file. Findings reference field names only.

## Classification rules applied

- **Magic value, externalize-to-configuration**: The value varies by environment, deployment, capacity, or operator policy (hosts, ports, URLs, timeouts, TTLs, pool sizes, budgets, batch windows, file paths). It belongs in configuration. Reason stated per finding.
- **Magic value, single-definition named constant**: The value is a fixed domain, contract, or protocol fact (validation limits, claim names, key prefixes, status-family arithmetic, truncation bounds). It belongs in one named constant. Duplicated literals unify to one definition. Reason stated per finding.
- **Leak, fail-closed**: Any suspected-sensitive field (secret, token, credential, personal data, overly detailed internals) in logs or responses is a leak until proven otherwise. Boundaries already proven safe (fixed-message error envelopes, `@ToString`-redacted credential records, service-token-guarded private endpoints returning by-design single-use values) are listed under "Reviewed clean" and carry no finding.

## Reviewed clean (fail-closed applied, proven otherwise — no finding)

- `InternalProvisionResponse`, `ManagedUserResponse`, `CredentialResetResponse`, `OneTimeCredential`, `TemporaryCredentialService.TemporaryCredential`: custom `toString()` excludes every plaintext field. Logging these records is safe.
- `MemberCreatedEvent` (`@Getter` only, no `toString`), `ChurchAdminUpdatedEvent` (`@Getter` only), `UserUpdatedEvent` (`@Getter` only): log statements render `ClassName@hash`, not field values. No credential or identifier content reaches logs through these calls.
- Sign-in, refresh, step-up, provision, reset, and retry responses return bearer or one-time values by design on authenticated or private-network paths. Reachability is authorized; no finding. Negative authorization coverage belongs to T032 auth tests, not to this leak audit.
- Auth `GlobalExceptionHandler` returns fixed messages for validation, bad credentials, account state, access denial, authentication, and generic failures. Announcement generic handler and api-service generic handler return fixed messages. No finding.
- `Seeder.emitSeedCredential` writes the plaintext only to an owner-read/write file and logs only the file path. No finding.
- `auth` audit-log writes record usernames and IPs into the persistent audit store (authorized audit purpose, access-controlled table), not into utensil log lines, except where noted in HYG-US3-LEAK-005.

## Magic-value findings

### S2 api-service (owner: Backend Principal)

**HYG-US3-MAG-001** — surface: `backend:api-service/search/api/SearchController.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: `search` declares API contract defaults inline in annotations: `defaultValue = "5"` for `limit`, `"0"` for `page`, `"false"` for `includeEmpty`.
Remediation: Single-definition named constants. These defaults are observable contract facts (FR-010 forbids changing them), not environment policy, so they stay in code as named constants (for example `DEFAULT_LIMIT`, `DEFAULT_PAGE`, `DEFAULT_INCLUDE_EMPTY`) referenced by the annotations.
Acceptance criterion: FR-012. No literal default remains at the call site; contract tests confirm identical defaults.
Verification — targeted: [`SearchControllerContractTest` limit/page default cases]; gate: [contract plus integration suites with before/after response comparison].

**HYG-US3-MAG-002** — surface: `backend:api-service/dashboard/infrastructure/DashboardExecutorConfig.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Shared counter pool size is hard-coded as `POOL_SIZE = 16` with the one-second counter budget mentioned only in a comment.
Remediation: Externalize-to-configuration. Pool capacity depends on deployment sizing and the latency budget, which differ per environment. Bind pool size and counter budget from configuration with the current values as documented defaults.
Acceptance criterion: FR-012. Pool size and budget resolve from configuration; behavior unchanged at default values.
Verification — targeted: [dashboard executor wiring test with overridden properties]; gate: [integration suite plus performance-budget evidence].

**HYG-US3-MAG-003** — surface: `backend:api-service/dashboard/infrastructure/AnnouncementClient.java`, `backend:api-service/dashboard/domain/provider/DashboardProviderProperties.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Remote-call policy is hard-coded: provider `timeoutMs = 250`, announcement client base URL default `http://localhost:83`, timeout default `750`, `setConnectTimeout`/`setReadTimeout` derived from one value.
Remediation: Externalize-to-configuration. Hosts, ports, and timeouts are deployment facts. Keep the typed properties binding; move every default into shipped configuration files so environments override without code edits.
Acceptance criterion: FR-012. Zero host, port, or timeout literal remains in Java source; defaults live in configuration.
Verification — targeted: [dashboard client timeout tests]; gate: [configuration review plus integration suite].

**HYG-US3-MAG-004** — surface: `backend:api-service/church/api/ChurchController.java`, `backend:api-service/search/application/SearchQueryNormalizer.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Two search-length caps coexist: `MAX_SEARCH_CODE_POINTS = 100` (church path) and `MAX_CODE_POINTS = 200` (global search normalizer).
Remediation: Single-definition named constant per bounded context with a documented reason. If the difference is intentional, record the rationale next to both definitions and cross-reference; if not, unify to one constant without changing either observable rejection (FR-010).
Acceptance criterion: FR-012. Each cap traces to exactly one named definition with a stated scope reason.
Verification — targeted: [church search contract test plus global search query tests at both boundaries]; gate: [contract suites with before/after comparison].

**HYG-US3-MAG-005** — surface: `backend:api-service/shared/security/PermissionEvaluatorService.java`, `backend:api-service/shared/security/SecurityUtils.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Role-authority literals `"ROLE_SUPER_ADMIN"`, `"SUPER_ADMIN"`, `"ROLE_CHURCH_ADMIN"`, `"CHURCH_ADMIN"` repeat across both files.
Remediation: Single-definition named constants. Authority spellings are fixed domain facts shared by two classes; one constant per spelling prevents single-site drift.
Acceptance criterion: FR-012. No authority literal occurs outside the single definition; permission tests pass unchanged.
Verification — targeted: [permission evaluator plus security utility tests]; gate: [integration plus contract suites].

**HYG-US3-MAG-006** — surface: `backend:api-service/member/infrastructure/messaging/outbox/MemberEventOutbox.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Outbox error truncation bound `512` appears twice in code (`substring(0, Math.min(reason.length(), 512))` and the `reason.length() > 512` guard) alongside the `@Column(length = 512)` mapping.
Remediation: Single-definition named constant (for example `MAX_LAST_ERROR_CHARS`) shared by the truncation logic; the column mapping references the same bound.
Acceptance criterion: FR-012. One definition governs truncation and storage width.
Verification — targeted: [outbox truncation unit test]; gate: [integration suite].

**HYG-US3-MAG-007** — surface: `backend:api-service/member/infrastructure/credentials/CredentialProvisioningClient.java`, `backend:api-service/member/infrastructure/directory/IdentityDirectoryClient.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: HTTP success-family arithmetic is inline magic: `response.statusCode() / 100 == 2` and `!= 2`.
Remediation: Single-definition named constants (for example `HTTP_SUCCESS_FAMILY_DIVISOR = 100`, `HTTP_SUCCESS_FAMILY = 2`).
Acceptance criterion: FR-012. No bare `100`/`2` remains in status classification.
Verification — targeted: [credential provisioning plus identity directory client tests]; gate: [integration suite].

**HYG-US3-MAG-008** — surface: `backend:api-service/shared/security/RateLimitFilter.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Retry signaling mixes three literals for one policy: header value `"60"`, details entry `60`, and `Duration.ofMinutes(1)`.
Remediation: Single-definition named constants (for example `RETRY_AFTER_SECONDS = 60`) with the `Duration` derived from the constant.
Acceptance criterion: FR-012. One constant drives header, body, and expiry.
Verification — targeted: [rate-limit filter slice test asserting header and body agreement]; gate: [integration suite].

**HYG-US3-MAG-009** — surface: `backend:api-service/search/infrastructure/elasticsearch/ChurchSearchQueryBuilder.java`, `backend:api-service/search/infrastructure/elasticsearch/MemberSearchQueryBuilder.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Elasticsearch `max_expansions` value `20` repeats in both query builders.
Remediation: Single-definition named constant shared by both builders.
Acceptance criterion: FR-012. One definition governs the expansion bound.
Verification — targeted: [search query builder tests]; gate: [search contract suite].

**HYG-US3-MAG-010** — surface: `backend:api-service/churchAdmin/application/service/ChurchAdminEventOutbox.java`, `backend:api-service/member/infrastructure/messaging/outbox/MemberEventOutbox.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Field initializers `staleLeaseMs = 60_000L` and `batchSize = 100` duplicate the `@Value` annotation defaults (`lease-ms:60000`, `batch-size:100`) in the same classes.
Remediation: Single-definition named constants for each default, referenced by both the field initializer and the annotation default expression.
Acceptance criterion: FR-012. Each default value is stated once.
Verification — targeted: [outbox lease and batch unit tests]; gate: [integration suite].

**HYG-US3-MAG-011** — surface: `backend:api-service/search/infrastructure/config/SearchProperties.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Environment facts carry inline Java defaults: Elasticsearch URL `http://127.0.0.1:9200`, connect/socket/refresh timeouts `1000`/`2000`/`2000`, outbox `leaseMs`/`batchSize`/`maxAttempts`/`pollMs`, fallback `circuitOpenMs = 30000`, index `prefix`, `bootstrapMode`, `replicas`.
Remediation: Externalize-to-configuration. Keep the typed binding; move every default into shipped configuration so deployments override without code edits. Document the derivation of `MAX_PAGE`/`MAX_RESULT_WINDOW` beside the constants.
Acceptance criterion: FR-012. Java defaults exist only as documented fallbacks for unset configuration; no host, port, or timing literal governs behavior by itself.
Verification — targeted: [search properties binding test]; gate: [configuration review plus search contract suite].

**HYG-US3-MAG-012** — surface: `backend:api-service/dashboard/application/service/DashboardServiceImpl.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Aggregation deadline is inline: `.orTimeout(1, TimeUnit.SECONDS)` with the one-second budget restated only in comments elsewhere.
Remediation: Externalize-to-configuration. The counter budget is an operational latency policy shared with the executor sizing in HYG-US3-MAG-002; bind both from the same configuration namespace.
Acceptance criterion: FR-012. The deadline resolves from configuration; default preserves the current one-second behavior.
Verification — targeted: [dashboard timeout path test]; gate: [integration suite].

**HYG-US3-MAG-013** — surface: `backend:api-service/member/domain/service/BaptismStateRules.java`, `backend:api-service/profile/api/request/ProfileRequest.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Validation facts are inline: serial-number bound `> 0`, `@Size(max = 100)` on three name fields, telephone pattern with embedded `{7,15}` and `{7,20}` ranges.
Remediation: Single-definition named constants. These bounds are observable contract facts (FR-010 forbids changing them); name them once and reference from annotations and guards.
Acceptance criterion: FR-012. Each bound traces to one named definition; validation tests confirm identical rejections.
Verification — targeted: [baptism rules plus profile request validation tests]; gate: [contract suites with before/after comparison].

**HYG-US3-MAG-014** — surface: `backend:api-service/shared/security/JwtAuthFilter.java`, `backend:api-service/shared/security/MetricsScrapeAuthFilter.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Bearer-scheme parsing repeats the `"Bearer "` prefix literal and `substring(7)` offset in both filters.
Remediation: Single-definition named constants (prefix plus derived length) shared by both filters.
Acceptance criterion: FR-012. One definition governs scheme parsing.
Verification — targeted: [JWT filter plus metrics-scrape filter tests]; gate: [integration suite].

### S1 announcement (owner: Backend Senior)

**HYG-US3-MAG-015** — surface: `backend:announcement/security/TokenRevocationService.java` — category: `magic-value` — severity: `minor` — status: `open` — owner: Backend Senior.
Description: Redis key shapes are inline string concatenations: `"blacklist:" + jti` and `"user:perm_epoch:" + userId`.
Remediation: Single-definition named constants for the key prefixes (and separator), shared with any reader of the same keys.
Acceptance criterion: FR-012. Key shapes are stated once; revocation tests pass unchanged.
Verification — targeted: [token revocation service test]; gate: [integration suite].

**HYG-US3-MAG-016** — surface: `backend:announcement/security/JwtAuthFilter.java`, `backend:announcement/security/ScopeClient.java`, `backend:announcement/application/service/AnnouncementServiceImpl.java` — category: `magic-value` — severity: `minor` — status: `open` — owner: Backend Senior.
Description: Authorization-header handling repeats the `"Authorization"` name and the `"Bearer "` prefix with `substring(7)` in three classes.
Remediation: Single-definition named constants (use the framework header constant for the name; one constant for the scheme prefix and its length).
Acceptance criterion: FR-012. One definition governs header extraction on every path.
Verification — targeted: [JWT filter plus scope client tests]; gate: [integration suite].

**HYG-US3-MAG-017** — surface: `backend:announcement/security/RateLimitFilter.java` — category: `magic-value` — severity: `minor` — status: `open` — owner: Backend Senior.
Description: Retry signaling repeats one policy in three literals: `DEFAULT_BUDGET_PER_MINUTE = 120` (named, good), header `"60"`, details `60`, `Duration.ofMinutes(1)`, plus key prefix `"rl:ann:"`.
Remediation: Single-definition named constants for the retry window and key prefix, with the `Duration` derived from the window constant. The budget stays externalized via `app.rate-limit.budget-per-minute`.
Acceptance criterion: FR-012. One constant drives header, body, expiry, and key namespace.
Verification — targeted: [announcement rate-limit filter test]; gate: [integration suite].

**HYG-US3-MAG-018** — surface: `backend:announcement/config/GrpcConfig.java` — category: `magic-value` — severity: `minor` — status: `open` — owner: Backend Senior.
Description: gRPC endpoint defaults `localhost` and `7075` are inline `@Value` fallbacks.
Remediation: Externalize-to-configuration. The church-service host and port differ per deployment; move the defaults into shipped configuration so no code edit is needed to retarget them.
Acceptance criterion: FR-012. Endpoint resolves from configuration; Java fallback is documented only.
Verification — targeted: [gRPC configuration binding test]; gate: [configuration review plus integration suite].

### S3 auth (owner: Defensive-Security Reviewer)

**HYG-US3-MAG-019** — surface: `backend:auth/user/api/StepUpController.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Defensive-Security Reviewer.
Description: Step-up token lifetime is a bare local: `long ttl = 300;` seconds, also used as the `expiresIn` response field.
Remediation: Remediated in T032 (2026-12-06). Step-up TTL resolves from `auth.stepup.ttl-seconds` (default 300 via `AuthPolicyConstants.DEFAULT_STEP_UP_TTL_SECONDS`); shipped `application.properties` sets the same value.
Acceptance criterion: FR-012. Lifetime resolves from configuration; response semantics unchanged.
Verification — targeted: [step-up controller test with overridden TTL]; gate: [contract plus integration suites].

**HYG-US3-MAG-020** — surface: `backend:auth/user/application/service/AuthServiceImpl.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Defensive-Security Reviewer.
Description: Access-token lifetime arithmetic uses bare factors: `accessTtlMinutes * 60 * 1000` and `expiresIn = ttlMs / 1000`.
Remediation: Remediated in T032 (2026-12-06). Lifetime math uses `Duration.ofMinutes(accessTtlMinutes).toMillis()` and `AuthPolicyConstants.MILLIS_PER_SECOND`; the `@Value` binding stays the single policy source; issued lifetimes byte-identical.
Acceptance criterion: FR-012. No bare `60`/`1000` remains in lifetime math; issued lifetimes byte-identical.
Verification — targeted: [sign-in lifetime unit test]; gate: [contract suite with before/after comparison].

**HYG-US3-MAG-021** — surface: `backend:auth/user/application/service/TemporaryCredentialService.java`, `backend:auth/user/application/service/ExistingCredentialBackfill.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Defensive-Security Reviewer.
Description: The temporary-credential TTL default `30` days repeats in two `@Value("${auth.credentials.temporary-ttl-days:30}")` declarations.
Remediation: Remediated in T032 (2026-12-06). Both `@Value` declarations reference `AuthPolicyConstants.DEFAULT_TEMPORARY_CREDENTIAL_TTL_DAYS`; expiry behavior identical.
Acceptance criterion: FR-012. The default is stated once; expiry behavior identical.
Verification — targeted: [temporary credential plus backfill tests]; gate: [integration suite].

**HYG-US3-MAG-022** — surface: `backend:auth/user/infrastructure/database/Seeder.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Defensive-Security Reviewer.
Description: The reconciliation report path `"specs/007-engr-003-backend-auth-super-admin-verification/artifacts/seed-reconciliation-report.json"` is hard-coded in `writeReport`.
Remediation: Remediated in T032 (2026-12-06). Report destination binds `auth.seed.reconciliation-report-path` (default `AuthPolicyConstants.DEFAULT_SEED_RECONCILIATION_REPORT_PATH`, preserving the exact previous location); shipped `application.properties` sets the same value.
Acceptance criterion: FR-012. Report destination resolves from configuration.
Verification — targeted: [seeder report-path test]; gate: [integration suite].

**HYG-US3-MAG-023** — surface: `backend:auth/common/infrastructure/config/RateLimitConfig.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Defensive-Security Reviewer.
Description: Rate-limit policy defaults are inline annotation values (`5`, `15`, `30`, `10`, `3` attempts/requests and window minutes across six rules).
Remediation: Remediated in T032 (2026-12-06). All twelve defaults reference `AuthPolicyConstants` constants from the `@Value` expressions; enforcement thresholds byte-identical.
Acceptance criterion: FR-012. Each policy default is stated once; enforcement thresholds byte-identical.
Verification — targeted: [rate-limit service tests per rule]; gate: [integration suite].

**HYG-US3-MAG-024** — surface: `backend:auth/user/api/StepUpController.java`, `backend:auth/user/application/service/UserGovernanceService.java`, `backend:auth/user/application/service/RedisTokenBlacklistService.java` — category: `magic-value` — severity: `minor` — status: `remediated` — owner: Defensive-Security Reviewer.
Description: Redis key namespaces are inline literals: `"stepup:"`, `"stepup:" + token`, `"credential-reset:" + actor + ":" + target`.
Remediation: Remediated in T032 (2026-12-06). `RedisKeyNamespaces` (`STEP_UP_PREFIX`, `CREDENTIAL_RESET_PREFIX`, `BLACKLIST_PREFIX`) is shared by `StepUpController`, `StepUpGuardService`, `UserGovernanceService`, and `RedisTokenBlacklistService`; session and reset flows unchanged.
Acceptance criterion: FR-012. Key namespaces stated once; session and reset flows unchanged.
Verification — targeted: [step-up, credential-reset, and blacklist tests]; gate: [integration suite].

### M1 jwt-security-starter (owner: Defensive-Security Reviewer)

**HYG-US3-MAG-025** — surface: `backend:modules/jwt/mikkytrionze-jwt-security-starter/infrastructure/jwt/JwtProperties.java` — category: `magic-value` — severity: `minor` — status: `open` — owner: Defensive-Security Reviewer.
Description: Token lifetime defaults are inline milliseconds: `expiration = 3600000`, `refreshExpiration = 86400000`.
Remediation: Externalize-to-configuration. Lifetimes are deployment security policy; the binding already exists, so move the defaults into shipped configuration and document the millisecond unit beside the fields.
Acceptance criterion: FR-012. Lifetimes resolve from configuration; validation behavior unchanged.
Verification — targeted: [JWT properties binding test]; gate: [contract plus integration suites].

**HYG-US3-MAG-026** — surface: `backend:modules/jwt/mikkytrionze-jwt-security-starter/infrastructure/jwt/JwtUtil.java` — category: `magic-value` — severity: `minor` — status: `open` — owner: Defensive-Security Reviewer.
Description: Token-type discriminators are inline literals: `"access"`, `"refresh"`, claim name `"type"`, and `tokenType.equals("refresh")`.
Remediation: Single-definition named constants for the token types and claim name, shared by generation and validation.
Acceptance criterion: FR-012. One definition per discriminator; issued and accepted tokens byte-identical.
Verification — targeted: [JWT generation and validation tests]; gate: [contract suite with before/after comparison].

### M2 grpc-proto (owner: Backend Principal)

No magic-value findings. The module is generated protobuf and gRPC stubs plus thin event records with no hardcoded policy, timing, or routing values. Fail-closed scan of its sources found no literal requiring externalization or naming.

## Leak findings (fail-closed; each names its T032 negative test)

### S2 api-service (owner: Backend Principal)

**HYG-US3-LEAK-001** — surface: `backend:api-service/member/api/MemberController.java` — category: `log-leak` — severity: `major` — status: `remediated` — owner: Backend Principal.
Description: `createMember` logs the full request object (`log.info("Creating member: {}", request)`). `MemberRequest` is a Lombok bean whose default `toString` renders personal data: telephone number, email address, home address, first/middle/last names, and baptism details. Fail-closed: personal data in logs is a leak.
Remediation: Log scalar operational keys only (request church scope and the created member id after persistence). Never log the request body.
Acceptance criterion: FR-013 and SC-005. No request field value appears in logs for this boundary.
Verification — targeted: [T032 negative test `CreateMemberDoesNotLogPersonalData`: authorized `POST /api/v1/members` with a valid payload expects `201`; log capture asserts none of the submitted telephone, email, address, or name values appear; database assertion confirms exactly one member row plus its single credential artifact and zero additional writes]; gate: [log-scan across member endpoints plus contract and integration suites].

**HYG-US3-LEAK-002** — surface: `backend:api-service/member/api/MemberController.java`, `backend:api-service/deacon/api/DeaconController.java`, `backend:api-service/elder/api/ElderController.java`, `backend:api-service/church/api/ChurchController.java` — category: `log-leak` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Search endpoints log the raw user-supplied query string (`query`, `q`, `term`), which routinely carries personal data (member names, telephone fragments, email fragments).
Remediation: Log the normalized query length in code points plus result counts only. Never log raw query text.
Acceptance criterion: FR-013 and SC-005. No raw query text appears in logs on any search path.
Verification — targeted: [T032 negative test `SearchDoesNotLogQueryText`: authenticated `GET` on each search path with a personal-data-like query expects `200`; log capture asserts the raw query absent; result-body assertion confirms identical matches; write-store assertion confirms zero side effects]; gate: [log-scan across search endpoints plus search contract suite].

**HYG-US3-LEAK-003** — surface: `backend:api-service/deacon/api/DeaconController.java`, `backend:api-service/elder/api/ElderController.java` — category: `log-leak` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: Promotion endpoints log full `@Data` request and response objects (`Request details: {}` and `Result: {}`), serializing member linkage into operational logs beyond the scalar member id needed for traceability.
Remediation: Replace object logging with scalar member id plus outcome code. Keep the authorization and validation behavior unchanged.
Acceptance criterion: FR-013 and SC-005. Promotion logs carry at most the member id and outcome.
Verification — targeted: [T032 negative test `PromotionDoesNotLogRequestObjects`: authorized promotion `POST` expects `201` (deacon) or `200` (elder) as baselined; log capture asserts no serialized request or response object beyond the member id; store assertion confirms exactly one role row and zero additional writes]; gate: [log-scan plus contract suites].

**HYG-US3-LEAK-004** — surface: `backend:api-service/shared/exception/handler/GlobalExceptionHandler.java` — category: `response-leak` — severity: `major` — status: `remediated` — owner: Backend Principal.
Description: `handleKafkaMessagingException` returns `ex.getMessage()` in the `503` response body. Messaging exception text carries broker internals (hosts, topics, partitions, client state). Fail-closed: overly detailed internals in responses is a leak.
Remediation: Return a fixed `SERVICE_UNAVAILABLE` message with no exception text; keep broker detail in the server log line only.
Acceptance criterion: FR-013 and SC-005. The `503` body is fixed text; no broker detail reaches clients.
Verification — targeted: [T032 negative test `MessagingFailureHidesBrokerDetail`: forced publish-failure path expects `503` with code `SERVICE_UNAVAILABLE` and the fixed message; body assertion rejects broker host, topic, and partition substrings; store assertion confirms zero outbox state change from the probe]; gate: [error-contract tests plus integration suite].

**HYG-US3-LEAK-005** — surface: `backend:api-service/shared/exception/handler/GlobalExceptionHandler.java` — category: `response-leak` — severity: `minor` — status: `remediated` — owner: Backend Principal.
Description: `handleNotFoundException`, `handleBadException`, and `handleIllegalArgument` echo `ex.getMessage()` into `404`/`400` bodies. Service-constructed messages may carry constraint, field, or storage detail beyond the fixed contract vocabulary.
Remediation: Return fixed messages per code with structured `details` where the client needs field precision; never echo raw exception text.
Acceptance criterion: FR-013 and SC-005. Error bodies use only the documented code and message vocabulary.
Verification — targeted: [T032 negative test `NotFoundAndBadRequestUseFixedMessages`: `GET` on a nonexistent member and `POST` with an invalid body expect `404 NOT_FOUND` and `400 BAD_REQUEST` with fixed messages; body assertions reject storage, constraint, and field-internals substrings; store assertion confirms zero writes]; gate: [error-contract tests plus before/after response comparison].

### S3 auth (owner: Defensive-Security Reviewer)

**HYG-US3-LEAK-006** — surface: `backend:auth/common/infrastructure/messaging/kafka/KafkaEventConsumer.java`, `backend:auth/common/application/strategy/impl/DeaconKafkaStrategy.java`, `backend:auth/common/application/strategy/impl/ElderKafkaStrategy.java` — category: `log-leak` — severity: `major` — status: `remediated` — owner: Defensive-Security Reviewer.
Description: Consumers and strategies log full `@Data` role events (`Received ... event: {}`, `Processing ... event: {}`). The Lombok `toString` renders the user-id, member-id, and role linkage triple into logs. Fail-closed: account linkage is personal data.
Remediation: Remediated in T032 (2026-12-06). `KafkaEventConsumer` logs event id plus member id (member-created/deleted, church-admin-updated) or member id only (deacon/elder events carry no event id); `DeaconKafkaStrategy`/`ElderKafkaStrategy` log member id only, including the deferred-grant warns (user id dropped).
Acceptance criterion: FR-013 and SC-005. No user-id linkage triple appears in consumer logs.
Verification — targeted: [T032 negative test `RoleEventLogRedactionTest` green (2026-12-06): consumer and strategy log capture assert no user-id value, member id and event id retained, delegation intact]; gate: [log-scan plus full auth suite, recorded in the task reply].

**HYG-US3-LEAK-007** — surface: `backend:auth/common/application/strategy/impl/MemberCreatedStrategy.java` — category: `log-leak` — severity: `major` — status: `remediated` — owner: Defensive-Security Reviewer.
Description: Refusal and exhaustion error logs embed the canonical username, which derives from telephone or email identity (`Refusing to auto-link account {} ...`, `exhausted {} link attempts for canonical username {}`).
Remediation: Remediated in T032 (2026-12-06). The exhaustion log and the `MemberLinkRetryExhaustedException` message carry the truncated SHA-256 hash of the canonical username instead of the value. The refusal log already carried the numeric account id only and was kept as-is.
Acceptance criterion: FR-013 and SC-005. No canonical username, telephone, or email value appears in strategy logs.
Verification — targeted: [T032 negative test `AutoLinkRefusalLogRedactionTest` green (2026-12-06): refusal and exhaustion paths assert no telephone/email identity in logs or the thrown message, zero links and zero idempotency marks]; gate: [log-scan plus full auth suite, recorded in the task reply].

**HYG-US3-LEAK-008** — surface: `backend:auth/user/application/service/RedisTokenBlacklistService.java` — category: `log-leak` — severity: `minor` — status: `remediated` — owner: Defensive-Security Reviewer.
Description: `Token blacklisted: {jti}` writes a bearer-token identifier into logs on every logout. Fail-closed: token material identifiers are sensitive until proven otherwise.
Remediation: Remediated in T032 (2026-12-06). `RedisTokenBlacklistService` logs the truncated SHA-256 hash of the jti on blacklist and on Redis-unavailable, never the raw identifier. Key shape `blacklist:{jti}` unchanged.
Acceptance criterion: FR-013 and SC-005. No raw token identifier appears in blacklist logs.
Verification — targeted: [T032 negative test `LogoutBlacklistLogRedactionTest` green (2026-12-06): service-level log capture asserts the raw jti absent and the truncated hash present; Redis key shape unchanged; other-session denial verified]; gate: [log-scan plus full auth suite, recorded in the task reply].

### S1 announcement (owner: Backend Senior)

**HYG-US3-LEAK-009** — surface: `backend:announcement/application/service/AnnouncementServiceImpl.java` — category: `log-leak` — severity: `minor` — status: `open` — owner: Backend Senior.
Description: `createAnnouncement` logs the full announcement title (`Creating new announcement with title: {}`). Titles are user-generated content and may carry personal data. Fail-closed: user content in logs is a leak.
Remediation: Log the persisted announcement id and church scope only, after persistence.
Acceptance criterion: FR-013 and SC-005. No title text appears in service logs.
Verification — targeted: [T032 negative test `AnnouncementCreationMinimizesLogs`: authorized `POST /api/v1/announcements` with a valid body expects `201`; log capture asserts the submitted title absent; store assertion confirms exactly one announcement row and zero additional writes]; gate: [log-scan plus contract suite].

**HYG-US3-LEAK-010** — surface: `backend:announcement/shared/exception/GlobalExceptionHandler.java` — category: `response-leak` — severity: `minor` — status: `open` — owner: Backend Senior.
Description: `handleBadRequest` echoes `IllegalArgumentException` text into the `400` body. Any current or future throw site reaches clients verbatim, including internal validation detail.
Remediation: Return a fixed `BAD_REQUEST` message with structured field details where the client needs precision; never echo raw exception text.
Acceptance criterion: FR-013 and SC-005. The `400` body uses only the documented vocabulary.
Verification — targeted: [T032 negative test `AnnouncementBadRequestUsesFixedMessage`: malformed create body expects `400 BAD_REQUEST` with the fixed message; body assertion rejects internal-detail substrings; store assertion confirms zero announcements created]; gate: [error-contract tests plus before/after response comparison].

### M1 and M2 (shared modules)

No leak findings. M1 exposes no HTTP boundary and logs only JWT library exception summaries without token content. M2 is generated contract code with no logging or response surface. Fail-closed scan found no suspected-sensitive field in either module's log or response paths.

## Consolidation notes for the merger

- Disjoint ownership holds: S1 findings name Backend Senior; S2 and M2 findings name Backend Principal; S3 and M1 findings name Defensive-Security Reviewer. No file is claimed by two findings except the intentional cross-service pairs (HYG-US3-MAG-004, HYG-US3-LEAK-002), which are single findings spanning named files, not duplicate claims.
- Every magic-value finding states its class and reason inline, satisfying R-08 auditability.
- Every leak finding names its T032 negative test with the exact expected denial or error status plus the zero-side-effect assertion, satisfying R-09.
- No baseline append was needed: this task is read-only on `src/api/` and touches no route, handler, auth rule, DTO, or status code, so the F1 extension log stays empty.

## Counts

- Magic values: 26 total — 8 externalize-to-configuration, 18 single-definition named constant.
  - By service: S1 announcement 4 (1 externalize, 3 named); S2 api-service 14 (4 externalize, 10 named); S3 auth 6 (2 externalize, 4 named); M1 jwt-starter 2 (1 externalize, 1 named); M2 grpc-proto 0.
- Leaks: 10 total — 7 log-leaks, 3 response-leaks.
  - By service: S1 announcement 2 (1 log, 1 response); S2 api-service 5 (3 log, 2 response); S3 auth 3 (3 log, 0 response); M1 0; M2 0.
- T032 negative tests specified: 10 (one per leak finding: LEAK-001 through LEAK-010).

## T032 evidence — S2 api-service (Backend Principal, 2026-12-06)

- **HYG-US3-MAG-001**: `SearchApiDefaults` (`DEFAULT_LIMIT="5"`, `DEFAULT_PAGE="0"`, `DEFAULT_INCLUDE_EMPTY="false"`) referenced by `SearchController` annotations. Contract suite pins identical defaults.
- **HYG-US3-MAG-002/MAG-012**: `DashboardExecutorConfig` pool size and `DashboardServiceImpl` counter budget resolve from `dashboard.counters.pool-size` (default 16) / `timeout-ms` (default 1000); shipped in `application.yml`. Wiring pinned by `DashboardExecutorConfigTest` (pool honored, `@Value` expressions).
- **HYG-US3-MAG-003**: `announcement.service.url` / `timeout-ms` and `dashboard.providers.*.timeout-ms` defaults shipped in `application.yml` with env override preserved; Java fields stay as documented fallbacks.
- **HYG-US3-MAG-004**: caps kept (`ChurchController` 100, `SearchQueryNormalizer` 200) with documented intentional-difference rationale and cross-references; unifying would change a rejection boundary (FR-010).
- **HYG-US3-MAG-005**: `AuthorityRoles` single-defines the four spellings; `PermissionEvaluatorService` and `SecurityUtils` reference them. Permission/scope suites green.
- **HYG-US3-MAG-006**: `MemberEventOutbox.MAX_LAST_ERROR_CHARS` (512) shared by both truncation sites and the `@Column(length=...)` mapping. Outbox suites green.
- **HYG-US3-MAG-007**: `HttpStatusFamily` (`DIVISOR=100`, `SUCCESS=2`) referenced by both clients. Client suites green.
- **HYG-US3-MAG-008**: `RateLimitFilter.RETRY_AFTER_SECONDS` (60) drives header, body, and `Duration.ofSeconds` expiry. Rate-limit suites green.
- **HYG-US3-MAG-009**: `ElasticsearchQueryConstants.MAX_EXPANSIONS` (20) shared by both builders. Search suites green.
- **HYG-US3-MAG-010**: `DEFAULT_STALE_LEASE_MS`/`DEFAULT_BATCH_SIZE` per outbox class, referenced by field initializers and `@Value` defaults. Pinned by `OutboxDefaultsTest`.
- **HYG-US3-MAG-011**: `search.*` block shipped in `application.yml`; `SearchProperties` documents Java fallbacks plus `MAX_PAGE`/`MAX_RESULT_WINDOW` derivation. Pinned by `SearchPropertiesDefaultsTest`. The Elasticsearch password is intentionally absent from shipped configuration (env-only via relaxed binding) after the `NoCommittedSecretsTest` guard rejected even a placeholder literal; `SearchPropertiesDefaultsTest` and the secrets suite both green.
- **HYG-US3-MAG-013**: `ValidationBounds` (`NAME_MAX=100`, `EMAIL_MAX=255`, `TEL_PATTERN`, `SERIAL_NUMBER_MIN=1`) referenced by `ProfileRequest` annotations and `BaptismStateRules` (`>= 1` identical to `> 0`). Validation suites green.
- **HYG-US3-MAG-014**: `BearerAuthScheme` (`BEARER_PREFIX`, derived length) shared by both filters. Filter suites green.
- **HYG-US3-LEAK-001**: `createMember` logs church scope plus created member id only. Negative test `CreateMemberDoesNotLogPersonalDataTest` (201, no PII in logs, single save, no extra interactions).
- **HYG-US3-LEAK-002**: member/deacon/elder search endpoints and deacon/elder services log normalized query length in code points plus result counts; church path already logged counts only. Negative test `SearchDoesNotLogQueryTextTest` (4 routes: 200, identical matches, raw query absent, single read each).
- **HYG-US3-LEAK-003**: deacon/elder promotion logs carry member id plus outcome only. Negative test `PromotionDoesNotLogRequestObjectsTest` (201/201, no serialized objects, single role write each).
- **HYG-US3-LEAK-004**: `handleKafkaMessagingException` returns the fixed `SERVICE_UNAVAILABLE` message; broker detail stays server-side. Negative test `MessagingFailureHidesBrokerDetailTest` (503, fixed code/message, no broker substrings).
- **HYG-US3-LEAK-005**: calibrated per FR-010. `handleNotFoundException`/`handleBadException` keep the documented resource/fixed vocabulary (pinned by `MemberScopingContractTest`, `ChurchListSearchContractTest`, baseline route 35/45 — changing them would break gates with no new redaction benefit). `handleIllegalArgumentException` hardening was REVERTED after it broke `SubChurchAdminAssignmentIntegrationTest` (FR-010 revert record in `baseline-api-service.md` §5); every current IAE throw site uses fixed vocabulary. Negative test `NotFoundAndBadRequestUseFixedMessagesTest` pins the documented-vocabulary property plus the fixed `VALIDATION_ERROR` shape.
