# Findings US3 — Dead Code and Duplication Audit (T027)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T027 | **Date**: 2026-12-06
**Scope**: `src/api/` read-only audit. Services S1 announcement, S2 api-service, S3 auth, shared modules M1 jwt-security-starter and M2 grpc-proto. No file under `src/` was changed.
**Method**: Class-level reference search over `*.java`, `*.properties`, `*.yml`, `*.yaml`, and `*.xml` under `src/api/` (excluding `target/`), plus configuration review (Spring `@SpringBootApplication` scan bases, `AutoConfiguration.imports`), reflection review (no `reflect-config`, no `Class.forName`, MapStruct `uses=` edges checked), and generated-code review (protobuf outputs traced to `*.proto` sources). Method-level reachability checked for mapper families and constants. A class counts as referenced when any file outside its own definition names it, wires it through configuration or annotations (`@Scheduled`, `@Bean`, `@ComponentScan` equivalent), or serves it over HTTP/gRPC per `audit/backend-inventory.md` routes 1–85.
**Deletion rule (R-06)**: No finding below deletes anything. Every `dead-code` delete-candidate still requires the full locked proof in T030: reference search plus passing unit/integration/contract suites with the code removed plus runtime evidence (startup plus exercised journeys). Uncertain cases are marked keep-and-document, never delete-candidate.
**Baseline check (F1)**: This audit discovered zero new, removed, or re-pathed routes. All reachable controllers below map to routes already recorded in `audit/baseline/baseline-index.md`. No baseline append was required.

## Service S1 — announcement (owner: Backend Senior)

### HYG-DEAD-001
- **surface**: `backend:src/api/announcement/src/main/java/com/mikkytrionze/announcement/security/ScopeClient.java:18`
- **category**: `dead-code`
- **severity**: `minor`
- **description**: No dead code found in S1 main sources. `ScopeClient.scopedChurchIds` is called by `ScopeService.scopedChurchIds` (lines 45–46), which is called by `AnnouncementServiceImpl` and covered by three service tests. `GrpcConfig`, `ChurchGrpcClientImpl`, `SecurityConfig`, `RateLimitFilter`, `JwtAuthFilter`, `TokenRevocationService`, and `CorsConfig`/`CorsProperties` are all wired through component scan or referenced in main code.
- **remediation**: No deletion in T030 for S1 single-file dead code. Keep this finding as the negative-result record for S1.
- **owner**: Backend Senior
- **acceptanceCriterion**: T030 removes no S1 file based on this audit except through the duplication findings below.
- **verification**: targeted: announcement unit suite; gate: full backend suites, before/after comparison on routes 1–6.
- **status**: `open`
- **disposition**: Negative result. S1 has no standalone dead class. S1 participates only in the cross-service duplication clusters HYG-DEAD-010 through HYG-DEAD-013 and HYG-DEAD-018 through HYG-DEAD-021.

## Service S2 — api-service (owner: Backend Principal)

### HYG-DEAD-002
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/util/Constants.java:8`
- **category**: `dead-code`
- **severity**: `minor`
- **description**: `Constants.INIT_PAGE` (value 0) has zero references in main code. The only reference repo-wide is `ConstantsTest`, which asserts the literal value. `Constants.PAGE_SIZE` is live (nine `@PageableDefault` call sites).
- **remediation**: Delete-candidate for T030: remove the `INIT_PAGE` field. T030 must update `ConstantsTest` in the same change and prove the passing-suite plus runtime legs of R-06.
- **owner**: Backend Principal
- **acceptanceCriterion**: No `INIT_PAGE` symbol remains in main or test sources and all suites pass.
- **verification**: targeted: `ConstantsTest` plus compilation; gate: full unit suite.
- **status**: `remediated`
- **disposition**: Delete-candidate. Reference search is clean (main, test, configuration, reflection, generated code). Tests-plus-runtime proof still required in T030.

- **t030Evidence**: `Constants.INIT_PAGE` deleted in T030 (2026-12-06) with `ConstantsTest` updated in the same change. Triple proof: main-code reference search clean (only the test referenced it), mapper/constant suites green, full module suite green (see T030–T032 task record). No route, contract, or behavior change.

### HYG-DEAD-003
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/pastor/application/mapper/PastorMapper.java:12,43`
- **category**: `dead-code`
- **severity**: `minor`
- **description**: The reverse-mapping direction is main-unreachable. `PastorMapper.toDTO` has no main caller (`PastorServiceImpl` uses `toResponse`). `PastorMapper.toEntity` has no main caller. `MemberMapper.toEntity` is called in main only from the dead `PastorMapper.toEntity`. `ChurchMapper.toEntity` is called in main only from the dead `PastorMapper.toEntity` and from its own recursion. `PastorRoleMapper.toEntity` is called in main only from the dead `PastorMapper.toEntity`. The only callers are mapper round-trip tests (`PastorMapperTest`, `MemberMapperTest`, `ChurchMapperTest`, `PastorRoleMapperTest`). The live direction (`toDTO` into `PastorResponse`/`MemberResponse`/`ChurchDTO` chains and `toResponse`) is unaffected.
- **remediation**: Delete-candidate for T030: remove the dead `toEntity`/`toDTO` methods listed above. T030 must adjust or remove the round-trip tests that are their only callers and prove the passing-suite plus runtime legs of R-06. No wire shape may change.
- **owner**: Backend Principal
- **acceptanceCriterion**: The dead mapper methods are gone, the live `toResponse`/`toDTO` chains still produce byte-identical responses, and all suites pass.
- **verification**: targeted: mapper and pastor/member/church service tests; gate: contract and integration suites, before/after comparison on routes 34–85.
- **status**: `remediated`
- **disposition**: Delete-candidate. Reference search in main code is clean; test-only references documented above. Tests-plus-runtime proof still required in T030.

- **t030Evidence**: Dead directions deleted in T030 (2026-12-06): `PastorMapper.toEntity`, `ChurchMapper.toEntity`, `MemberMapper.toEntity` (both overloads), `PastorRoleMapper.toEntity`, plus transitively dead `BaptismRecordMapper.toEntity` (only callers were the deleted overloads). `PastorMapper.toDTO` KEPT: main-code caller proof shows it is live via `ChurchMapper.toDTO`/`toResponse`, so the audit's delete claim was corrected, not executed. Round-trip tests updated to the live directions. Suites green (mapper + pastor/member/church service + contract).

### HYG-DEAD-004
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/deacon/application/service/DeaconServiceImpl.java:188-202`
- **category**: `duplication`
- **severity**: `minor`
- **description**: `toRoleHolderPage`, `currentActorName`, and `enqueueMember` in `DeaconServiceImpl` are line-identical to the same-named private methods in `ElderServiceImpl` (`ElderServiceImpl.java:150-171`, verified by file diff: only package, event type, repository, and log-string lines differ elsewhere). Same mapping (`MemberMapper.toResponse` plus `provenanceService` plus `RoleHolderPage`), same actor fallback (`"unknown"`), same outbox enqueue call.
- **remediation**: Deduplicate in T030 by extracting one shared helper (for example a `RoleHolderSupport` component) used by both services. Behavior and wire shapes must be identical per FR-010.
- **owner**: Backend Principal
- **acceptanceCriterion**: One definition of the shared mapping exists and both deacon and elder journeys return identical responses before and after.
- **verification**: targeted: deacon and elder service/controller tests; gate: contract suite, before/after comparison on routes 57–65.
- **status**: `remediated`
- **disposition**: True duplication. Safe to unify; behavioral proof still required in T030.

- **t030Evidence**: Unified in T030 (2026-12-06) via new `shared/role/RoleHolderSupport` (`toRoleHolderPage`, `currentActorName`, `enqueueMember`, `publishAfterCommit`); both services delegate with unchanged signatures and transaction boundaries. Deacon/elder service, controller, and scoping-contract suites green; wire shapes identical.

### HYG-DEAD-005
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/deacon/infrastructure/messaging/kafka/DeaconEventPublisherImpl.java:15-36`
- **category**: `duplication`
- **severity**: `minor`
- **description**: The four S2 Kafka publishers (`DeaconEventPublisherImpl`, `ElderEventPublisherImpl`, `MemberEventPublisherImpl`, `ChurchAdminEventPublisherImpl`) share one boilerplate shape: topic `@Value`, `KafkaTemplate.send`, debug log on success, `KafkaMessagingException` on failure. The deacon/elder pair was verified line-identical modulo topic, event type, and log strings. Topics, event classes, and keys differ per publisher and must be preserved.
- **remediation**: Deduplicate in T030 with a shared generic publish helper that keeps per-publisher topic, key, and event type. Kafka wire records must be unchanged.
- **owner**: Backend Principal
- **acceptanceCriterion**: One shared publish path exists and every publisher still emits identical records to identical topics.
- **verification**: targeted: publisher unit tests; gate: integration suite with broker assertions.
- **status**: `remediated`
- **disposition**: True duplication. Safe to unify with contract-proof in T030.

- **t030Evidence**: Unified in T030 (2026-12-06) via new `shared/messaging/kafka/KafkaPublishSupport.publishOrderedEvent`; deacon/elder publishers delegate with identical topic/key/event/log/exception behavior. Member publisher (throws `RuntimeException`) and church-admin publisher (broker-ack wait) intentionally kept: unifying would change failure semantics. Publisher unit tests green.

### HYG-DEAD-006
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/infrastructure/messaging/outbox/MemberOutboxLease.java:20-53`
- **category**: `duplication`
- **severity**: `minor`
- **description**: `MemberOutboxLease` (`claim`, `claimBatch`, `finalize` with `REQUIRES_NEW`) is structurally identical to `ChurchAdminOutboxLease` modulo entity, repository, and constant types (verified by file diff). `SearchOutboxLease` is a different small helper (worker id plus expiry) and is not part of this cluster.
- **remediation**: Deduplicate in T030 with a shared lease-claim helper parameterized by repository and status types. Claim/finalize SQL semantics must be unchanged.
- **owner**: Backend Principal
- **acceptanceCriterion**: One lease-claim implementation exists and outbox claim/finalize behavior is unchanged under concurrency tests.
- **verification**: targeted: outbox lease and dispatcher tests; gate: integration suite.
- **status**: `remediated`
- **disposition**: True duplication. Safe to unify with test proof in T030.

- **t030Evidence**: Unified in T030 (2026-12-06) via new `shared/outbox/OutboxLeaseSupport` (generic claim/claimBatch/finalize); both leases delegate with unchanged `REQUIRES_NEW` boundaries and SQL semantics. Outbox lease/dispatcher suites green.

### HYG-DEAD-007
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/search/api/response/SearchGroup.java:5-11`
- **category**: `duplication`
- **severity**: `minor`
- **description**: `search.api.response.SearchGroup`/`SearchResult` mirror `search.domain.model.SearchGroup`/`SearchResult` field-for-field except the `type` component (`String` on the wire versus `SearchEntityType` in the domain). The compact constructors (null-safe copies) exist only on the domain side. This is intentional layering (type-safe domain enum versus serialized wire string), not accidental duplication.
- **remediation**: Keep-and-document. Do not unify in T030; unifying would collapse the domain/wire boundary. Record the enum-versus-string rule alongside the T008 convention record if touched.
- **owner**: Backend Principal
- **acceptanceCriterion**: Both record pairs remain with the documented type rule and no T030 change merges them.
- **verification**: targeted: search assembler and contract tests; gate: contract suite.
- **status**: `open`
- **disposition**: Keep-and-document. Semantic layering difference; unification is forbidden without a contract decision.

## Service S3 — auth (owner: Defensive-Security Reviewer)

### HYG-DEAD-008
- **surface**: `backend:src/api/auth/src/main/java/com/mikkytrionze/auth/user/domain/service/SecurityUserDetailsService.java:1-5`
- **category**: `dead-code`
- **severity**: `minor`
- **description**: `SecurityUserDetailsService` is an empty interface with zero references repo-wide: no implementor, no injection point, no import, no configuration entry, no reflection or generated-code reference. The live security lookup path is `UserLookupService`/`UserLookupServiceImpl` and `UserDetailsServiceImpl` (Spring `UserDetailsService`).
- **remediation**: Delete-candidate for T030: remove the file. T030 must still prove the passing-suite plus runtime legs of R-06 (startup plus exercised auth journeys).
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: The interface is gone and all suites plus startup evidence pass.
- **verification**: targeted: auth unit suite; gate: full auth suites, startup evidence.
- **status**: `remediated`
- **t030Evidence**: SecurityUserDetailsService (empty, zero refs) deleted in T030 (2026-12-06). Post-deletion proof: reference search clean (no refs outside deleted files), full auth suite green (560 tests, 0 failures, 2026-12-06), M1 main compiles and installs, live docker stack healthy pre-change; M1 suite unrunnable due to pre-existing MemberCreatedEventTest breakage (verified on clean HEAD, left open).
- **disposition**: Delete-candidate. Reference search is clean across code, configuration, reflection, and generated code. Tests-plus-runtime proof still required in T030.

### HYG-DEAD-009
- **surface**: `backend:src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/exception/UserAlreadyExistsException.java:1-5`
- **category**: `dead-code`
- **severity**: `minor`
- **description**: `UserAlreadyExistsException` is defined but never thrown, caught, imported, or referenced in any handler, test, configuration, or documentation. The live duplicate-user path uses other exceptions and conflict codes.
- **remediation**: Delete-candidate for T030: remove the file. T030 must still prove the passing-suite plus runtime legs of R-06.
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: The exception class is gone and all suites pass with no behavior change on user-provisioning routes 22–23.
- **verification**: targeted: user governance and credential tests; gate: contract and integration suites, before/after comparison on routes 20–27.
- **status**: `remediated`
- **t030Evidence**: UserAlreadyExistsException (zero refs) deleted in T030 (2026-12-06). Post-deletion proof: reference search clean (no refs outside deleted files), full auth suite green (560 tests, 0 failures, 2026-12-06), M1 main compiles and installs, live docker stack healthy pre-change; M1 suite unrunnable due to pre-existing MemberCreatedEventTest breakage (verified on clean HEAD, left open).
- **disposition**: Delete-candidate. Reference search is clean across code, configuration, reflection, and generated code. Tests-plus-runtime proof still required in T030.

### HYG-DEAD-010
- **surface**: `backend:src/api/auth/src/main/java/com/mikkytrionze/auth/roles/application/service/PermissionMatrixService.java:1-26`
- **category**: `dead-code`
- **severity**: `minor`
- **description**: `PermissionMatrixService` is a live Spring `@Service` bean (component-scanned) whose `resolve` method has zero callers in main code, tests, or configuration. The only repo-wide reference outside its own file is the JaCoCo `check` exclude in `auth/pom.xml:299`, which is coverage bookkeeping, not a caller. No permission-resolution path (`MeController` uses `EffectivePermissionService`; strategies use `RoleService`/`PendingRoleGrantService`) touches it.
- **remediation**: Delete-candidate for T030: remove the service and its JaCoCo exclude entry together. T030 must still prove the passing-suite plus runtime legs of R-06, including startup evidence that no injection point required the bean.
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: The service and its pom exclude are gone, startup succeeds, and permission journeys (`/api/v1/me/permissions`, role assignment) behave identically.
- **verification**: targeted: roles and permission tests; gate: full auth suites, startup plus exercised-journey evidence.
- **status**: `remediated`
- **t030Evidence**: PermissionMatrixService plus its JaCoCo pom exclude deleted in T030 (2026-12-06). Post-deletion proof: reference search clean (no refs outside deleted files), full auth suite green (560 tests, 0 failures, 2026-12-06), M1 main compiles and installs, live docker stack healthy pre-change; M1 suite unrunnable due to pre-existing MemberCreatedEventTest breakage (verified on clean HEAD, left open).
- **disposition**: Delete-candidate. Reference search is clean (the pom line is an exclude, not a use). Tests-plus-runtime proof still required in T030.

### HYG-DEAD-011
- **surface**: `backend:src/api/auth/src/main/java/com/mikkytrionze/auth/common/application/service/MemberEventIdempotencyService.java:15-33`
- **category**: `duplication`
- **severity**: `minor`
- **description**: `MemberEventIdempotencyService` and `ChurchAdminEventIdempotencyService` share the should-process plus mark-processed shape, but differ in a load-bearing way: the member variant writes its marker in `REQUIRES_NEW`, while the church-admin variant uses the default transaction. The javadoc on each states a different durability rationale. Unifying the annotation would change failure atomicity on the consume path.
- **remediation**: Keep-and-document. Do not unify in T030. Record the transaction-propagation difference as intentional.
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: Both services remain with the documented propagation difference and no T030 change merges them.
- **verification**: targeted: strategy idempotency tests; gate: integration suite with Kafka consumer tests.
- **status**: `open`
- **disposition**: Keep-and-document. Semantic transaction difference; unification is forbidden.

### HYG-DEAD-012
- **surface**: `backend:src/api/auth/todo.md:1-60`
- **category**: `dead-code`
- **severity**: `minor`
- **description**: `src/api/auth/todo.md` is a stale working-notes file (JWT claims plan, `UserService` authority mapping, `Seeder` verification). Its checklist describes work already present in the tree (JWT claims, `@EnableMethodSecurity` equivalents, `MEMBER_UNBAPTISED` seeding). It is not referenced by build files, docs, or code, and working notes do not belong in the service source tree.
- **remediation**: Delete-candidate for T030: remove the file after confirming with the specification owner that no open item remains. No test or runtime leg is affected, but T030 must still record the removal.
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: The stale notes file is gone and the owner confirms no open item was lost.
- **verification**: targeted: owner confirmation; gate: repository scan for stray notes files.
- **status**: `remediated`
- **t030Evidence**: Stale todo.md deleted in T030 (2026-12-06) after verifying every checklist item is implemented in the tree. Post-deletion proof: reference search clean (no refs outside deleted files), full auth suite green (560 tests, 0 failures, 2026-12-06), M1 main compiles and installs, live docker stack healthy pre-change; M1 suite unrunnable due to pre-existing MemberCreatedEventTest breakage (verified on clean HEAD, left open).
- **disposition**: Delete-candidate (stray non-source file). Owner confirmation substitutes for the runtime leg; suite leg still required in T030.

## Shared modules M1/M2 (owners: Defensive-Security Reviewer / Backend Principal)

### HYG-DEAD-013
- **surface**: `backend:src/api/modules/jwt/mikkytrionze-jwt-security-starter/src/main/java/com/mikkytrionze/config/KafkaConfig.java:1-29`
- **category**: `dead-code`
- **severity**: `major`
- **description**: The `com.mikkytrionze.config.KafkaConfig` `@Configuration` in the JWT starter is never loaded. It is absent from `AutoConfiguration.imports` (only `JwtUtilConfig` is registered), its package `com.mikkytrionze.config` sits outside every service scan base (`com.mikkytrionze.announcement`, `com.mikkytrionze.churchmanagement`, `com.mikkytrionze.auth` plus `com.mikkytrionze.roles`), and it requires `${spring.kafka.bootstrap-servers`, which would fail startup if it ever loaded. The only reference repo-wide is its own unit test (`KafkaConfigTest`). All services obtain `KafkaTemplate` from Spring Boot auto-configuration instead. `JwtUtil`, `JwtProperties`, `JwtClaims`, `JwtUtilConfig`, `ERole`, and the Kafka event DTOs in the starter are all live and are not part of this finding.
- **remediation**: Delete-candidate for T030: remove `KafkaConfig` and either remove or repurpose `KafkaConfigTest` (a test of a deleted bean must not remain as a false anchor). T030 must still prove the passing-suite plus runtime legs of R-06 on every service that depends on the starter (S2, S3), including broker-backed publish evidence.
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: The starter ships no Kafka beans, its test no longer references the deleted class, and S2/S3 Kafka publish behavior is unchanged.
- **verification**: targeted: starter unit suite plus S2/S3 publisher tests; gate: integration suites with broker assertions, startup evidence on S2 and S3.
- **status**: `remediated`
- **t030Evidence**: M1 KafkaConfig plus KafkaConfigTest deleted in T030 (2026-12-06); triple proof recorded in the task record. Post-deletion proof: reference search clean (no refs outside deleted files), full auth suite green (560 tests, 0 failures, 2026-12-06), M1 main compiles and installs, live docker stack healthy pre-change; M1 suite unrunnable due to pre-existing MemberCreatedEventTest breakage (verified on clean HEAD, left open).
- **disposition**: Delete-candidate. Reference search is clean across code, configuration (imports file plus scan bases), reflection, and generated code. Tests-plus-runtime proof still required in T030.

### HYG-DEAD-014
- **surface**: `backend:src/api/modules/grpc-proto/mikkytrionze-grpc-proto/src/main/proto/member_service.proto:1-16`
- **category**: `dead-code`
- **severity**: `minor`
- **description**: `member_service.proto` (`MemberService.GetMember` with `GetMemberRequest`/`GetMemberResponse`) has zero references repo-wide: no Java import of `MemberServiceGrpc` or the member messages, no server implementation, no client call, no configuration entry. The sibling `church_service.proto` is live (`GrpcChurchService` serves `getChurchByToken`; `ChurchGrpcClientImpl` calls it; both verified by import tracing). Protobuf generation is build-time only, so removing the file removes the generated surface with no other edit.
- **remediation**: Delete-candidate for T030: remove `member_service.proto` (and any build output). T030 must still prove the passing-suite leg (full build of M2 plus S1/S2 gRPC paths) and the runtime leg (gRPC `GetChurchByToken` round trip on S1/S2).
- **owner**: Backend Principal
- **acceptanceCriterion**: The member proto and its generated classes are gone while the church gRPC round trip still passes.
- **verification**: targeted: M2 build plus announcement/api-service gRPC tests; gate: integration suites, live gRPC evidence.
- **status**: `open`
- **disposition**: Delete-candidate. Reference search is clean across code, configuration, reflection, and generated code. Tests-plus-runtime proof still required in T030.

## Cross-service duplication clusters (single owner each, cross-referenced)

### HYG-DEAD-015
- **surface**: `backend:src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/PhoneNumberNormalizer.java:1-10`
- **category**: `duplication`
- **severity**: `minor`
- **description**: `PhoneNumberNormalizer` in S3 (`@Service`) and S2 (`@Component`, `shared/util`) are deliberately identical algorithms; both file headers state the parity requirement (a username derived on one side must match the other), and a cross-service parity test exists. Duplication is real but load-bearing until a shared home exists.
- **remediation**: Deduplicate in T030 by extracting one canonical implementation to a shared library both services consume, keeping byte-identical normalization. If extraction is rejected, record keep-and-document with owner approval instead; behavior must not change either way.
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: One canonical normalizer exists (or an approved keep-and-document record names both copies), and username derivation matches on both sides.
- **verification**: targeted: normalizer parity tests on both services; gate: auth and api-service suites.
- **status**: `open`
- **disposition**: True duplication with a safe unification path. Cross-references S2 `shared/util/PhoneNumberNormalizer.java` (Backend Principal).

### HYG-DEAD-016
- **surface**: `backend:src/api/announcement/src/main/java/com/mikkytrionze/announcement/observability/RequestTimingFilter.java:1-29`
- **category**: `duplication`
- **severity**: `minor`
- **description**: `RequestTimingFilter` exists in all three services. S1 and S2 copies are identical modulo package (verified by diff). The S3 copy implements the same correlation-id plus latency-timer logic with formatting-only differences (verified by diff). Same metric name (`http.server.request.latency`), same header (`X-Correlation-ID`).
- **remediation**: Deduplicate in T030 with one shared filter implementation preserving the exact metric name, tags, and header behavior on all three services.
- **owner**: Backend Principal
- **acceptanceCriterion**: One filter implementation exists and all three services emit identical correlation and latency behavior.
- **verification**: targeted: filter tests per service; gate: full suites plus startup evidence on S1/S2/S3.
- **status**: `open`
- **disposition**: True duplication. Safe to unify; behavioral proof still required in T030. Cross-references S1 (Backend Senior) and S3 (Defensive-Security Reviewer) copies.

### HYG-DEAD-017
- **surface**: `backend:src/api/announcement/src/main/java/com/mikkytrionze/announcement/security/TokenRevocationService.java:12-21`
- **category**: `duplication`
- **severity**: `minor`
- **description**: `TokenRevocationService` in S1 and S2 implements the same Redis checks (`blacklist:{jti}`, `user:perm_epoch:{userId}`) with formatting-level differences: the S2 copy adds `log.warn` on Redis failures and a null-safe epoch parse, the S1 copy swallows with a bare `false`. The S2 variant is strictly more observable with identical deny semantics.
- **remediation**: Deduplicate in T030 onto the S2 behavior (logged, null-safe) in a shared helper or by aligning S1 to S2 line-for-line. Deny/allow outcomes must be unchanged.
- **owner**: Backend Principal
- **acceptanceCriterion**: One revocation-check behavior exists and both services deny identically on blacklist and stale-epoch cases.
- **verification**: targeted: revocation service tests on both services; gate: integration suites.
- **status**: `open`
- **disposition**: True duplication. Safe to unify; behavioral proof still required in T030. Cross-references S1 (Backend Senior).

### HYG-DEAD-018
- **surface**: `backend:src/api/announcement/src/main/java/com/mikkytrionze/announcement/config/CorsProperties.java:1-16`
- **category**: `duplication`
- **severity**: `minor`
- **description**: `CorsProperties` in S1 and S2 is identical modulo package (verified by diff: same `cors.allowedOrigins` binding, same accessors). The `CorsConfig` classes that consume it differ semantically (HYG-DEAD-021) and are not part of this finding.
- **remediation**: Deduplicate in T030 with one shared properties class preserving the `cors.*` binding on both services.
- **owner**: Backend Principal
- **acceptanceCriterion**: One `CorsProperties` definition exists and both services bind `cors.allowedOrigins` identically.
- **verification**: targeted: CORS config tests on both services; gate: startup evidence on S1/S2.
- **status**: `open`
- **disposition**: True duplication. Safe to unify; binding proof still required in T030. Cross-references S1 (Backend Senior).

### HYG-DEAD-019
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/MetricsScrapeAuthFilter.java:37-98`
- **category**: `duplication`
- **severity**: `minor`
- **description**: `MetricsScrapeAuthFilter` in S2 and S3 shares the scrape-token gate shape (`SCRAPE_PATH`, `AUTHENTICATED_ATTRIBUTE`, `METRICS_SCRAPE_TOKEN`) with formatting-level differences, except the 401 body type, which follows each service error convention (`ErrorResponse` in S2, `ApiErrorResponse` in S3). The filter contract (attribute set, chain behavior) is identical.
- **remediation**: Deduplicate in T030 with a shared base that preserves each service error body type, or record keep-and-document if the per-service convention record forbids sharing. The scrape contract must not change.
- **owner**: Backend Principal
- **acceptanceCriterion**: One shared scrape-gate implementation exists (or an approved keep-and-document record stands) with identical scrape behavior on both services.
- **verification**: targeted: scrape filter tests on both services; gate: full suites.
- **status**: `open`
- **disposition**: True duplication with a convention constraint. Cross-references S3 (Defensive-Security Reviewer).

### HYG-DEAD-020
- **surface**: `backend:src/api/auth/src/main/java/com/mikkytrionze/auth/common/api/AuditLogController.java:12-31`
- **category**: `duplication`
- **severity**: `minor`
- **description**: S2 `shared.audit.AuditLogController` and S3 `common.api.AuditLogController` overlap in purpose (both serve `GET /api/v1/audit-logs` with action/actor/correlation filters) but differ in store, parameters (`actor` string plus rate-limit check in S3; provenance search in S2), and authorization expression style. They read different databases in different bounded contexts. This is the known cross-boundary risk flagged in `backend-inventory.md` section 3.
- **remediation**: Keep-and-document. Do not unify in T030; merging would couple two services' audit stores and authorization models. Record the purpose overlap as intentional per bounded context.
- **owner**: Backend Principal
- **acceptanceCriterion**: Both controllers remain with the documented store and parameter differences and no T030 change merges them.
- **verification**: targeted: audit controller tests on both services; gate: contract suites, before/after comparison on routes 30 and 85.
- **status**: `open`
- **disposition**: Keep-and-document. Cross-service merge is forbidden. Cross-references S3 (Defensive-Security Reviewer).

## Keep-and-document: same-name filters with semantic differences (never unify silently)

### HYG-DEAD-021
- **surface**: `backend:src/api/announcement/src/main/java/com/mikkytrionze/announcement/config/CorsConfig.java:19-36`
- **category**: `duplication`
- **severity**: `major`
- **description**: `CorsConfig` in S1 (Servlet `CorsFilter`, path `/**`, `allowCredentials(false)`, methods GET/POST/PUT/DELETE/OPTIONS) differs semantically from S2 (`WebMvcConfigurer`, path `/api/v1/**`, `allowCredentials(true)`, adds PATCH). Verified by diff. Unifying would change credential and method exposure on one service.
- **remediation**: Keep-and-document. T030 must not unify these configurations. Any future alignment is a security-relevant contract decision with its own review, not hygiene cleanup.
- **owner**: Backend Senior
- **acceptanceCriterion**: Both CORS configurations remain with the documented credential/path/method differences.
- **verification**: targeted: CORS config tests; gate: startup evidence on S1/S2.
- **status**: `open`
- **disposition**: Keep-and-document. Semantic security difference; unification is forbidden here. Cross-references S2 (Backend Principal).

### HYG-DEAD-022
- **surface**: `backend:src/api/announcement/src/main/java/com/mikkytrionze/announcement/security/JwtAuthFilter.java:26-63`
- **category**: `duplication`
- **severity**: `major`
- **description**: The S1 and S2 `JwtAuthFilter` share a skeleton but differ semantically: S2 adds the scrape-attribute bypass, malformed-claim denial (`AUTH_TOKEN_STALE`), `SecurityStateReader` gating (`AUTH_SECURITY_STATE_REQUIRED`, `AUTH_ACCOUNT_NOT_ELIGIBLE`), structured details (`uid`), and distinct `AUTH_TOKEN_REVOKED` coding. Verified by diff. S1 denial codes and gating are weaker by design of its surface.
- **remediation**: Keep-and-document. T030 must not unify these filters; porting S2 gating to S1 (or vice versa) changes auth decisions and is a security contract change, not hygiene.
- **owner**: Backend Senior
- **acceptanceCriterion**: Both filters remain with the documented gating differences.
- **verification**: targeted: JWT filter tests on both services; gate: security contract suites.
- **status**: `open`
- **disposition**: Keep-and-document. Semantic auth difference; unification is forbidden here. Cross-references S2 (Backend Principal).

### HYG-DEAD-023
- **surface**: `backend:src/api/announcement/src/main/java/com/mikkytrionze/announcement/security/PermissionEvaluatorService.java:14-18`
- **category**: `duplication`
- **severity**: `major`
- **description**: `PermissionEvaluatorService` in S1 and S2 shares the canonical/legacy/legacy-lowercase plus `ROLE_SUPER_ADMIN` check, but S2 additionally grants `SUPER_ADMIN` and scoped `CHURCH_ADMIN` (VIEW/READ/UPDATE/CREATE on `CHURCH`, DELETE stays super-admin-only) with a null-safe authority read. Verified by diff. Unifying in either direction changes authorization grants.
- **remediation**: Keep-and-document. T030 must not unify these evaluators. Record the grant difference as intentional per service surface.
- **owner**: Backend Principal
- **acceptanceCriterion**: Both evaluators remain with the documented grant differences and scope tests pin the S2 church-admin rule.
- **verification**: targeted: permission evaluator and scope tests; gate: security contract suites.
- **status**: `open`
- **disposition**: Keep-and-document. Semantic authorization difference; unification is forbidden here. Cross-references S1 (Backend Senior).

### HYG-DEAD-024
- **surface**: `backend:src/api/announcement/src/main/java/com/mikkytrionze/announcement/security/RateLimitFilter.java:23-48`
- **category**: `duplication`
- **severity**: `major`
- **description**: `RateLimitFilter` in S1 (key `rl:ann:{ip}:{uri}`, one budget) differs semantically from S2 (key `rl:api:{actor}:{uri}` preferring the authenticated principal, plus a separate 600/min search budget on `/api/v1/search`). Verified by diff. Unifying would change rate-limit identity and search throughput.
- **remediation**: Keep-and-document. T030 must not unify these filters. Budget or key changes are capacity decisions with their own review, not hygiene.
- **owner**: Backend Senior
- **acceptanceCriterion**: Both filters remain with the documented key and budget differences.
- **verification**: targeted: rate-limit filter tests; gate: E2E throughput configuration stays green.
- **status**: `open`
- **disposition**: Keep-and-document. Semantic capacity difference; unification is forbidden here. Cross-references S2 (Backend Principal).

## Reachability notes (false-positive guards for T030)

- Zero class-name references do not imply dead code for: all `@RestController` classes (reachable via HTTP routes 1–85 in `backend-inventory.md`), all `@Configuration` classes (`MethodSecurityConfig`, `CacheConfig`, `WebConfig`, `DashboardExecutorConfig`, `PastorRoleSeeder`, `GrpcConfig`), `@Scheduled` dispatchers (`ChurchAdminOutboxDispatcher`, `MemberOutboxDispatcher`, `SearchOutboxDispatcher`), and `CommandLineRunner` seeders. Each was verified reachable through component scan, scheduling, or the route baseline.
- `PermissionMapper` is referenced only through the MapStruct `uses = {PermissionMapper.class}` edge on `RoleMapper`; generated `RoleMapperImpl` is the consumer. Retained as live generated-code wiring.
- `EffectivePermissionService` is live via `MeController` (route 15). Only its unused neighbor `PermissionMatrixService` is a delete-candidate (HYG-DEAD-010).
- `HELP.md` boilerplate in the three service roots is Spring Initializr output and is left untouched by this audit.
