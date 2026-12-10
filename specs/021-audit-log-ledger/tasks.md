# Tasks: Append-Only Audit Log Ledger

**Input**: Design documents from `specs/021-audit-log-ledger/`
**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/, quickstart.md
**Tests**: Tests are required. Spec verification gates demand 95% branch cover per layer plus negative security tests. Constitution demands test-first. Write each test first. Verify it fails before implementation.
**Organization**: Tasks group by user story. Each story stays independently testable.
**Decision Owner**: Hirekaan Micheal Hemen is the sole human decision-maker.
**Language Rule**: This document uses ASD-STE100. It uses short clear sentences. It uses active voice.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Runs in parallel (different files, no open dependencies).
- **[Story]**: Maps task to one user story (US1, US2, US3, US4, US5).
- Each description holds an exact file path.

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Service skeleton and guardrails.

- [X] T001 Create module skeleton in `src/api/audit-ledger-service/` per `specs/021-audit-log-ledger/plan.md` structure
- [X] T002 Init Maven build in `src/api/audit-ledger-service/pom.xml` with Java 25 LTS and Spring Boot 4 deps
- [X] T003 [P] Configure Checkstyle and SpotBugs with size gates in `src/api/audit-ledger-service/checkstyle.xml`
- [X] T004 [P] Configure externalized runtime config in `src/api/audit-ledger-service/src/main/resources/application.yaml` with no secrets
- [X] T005 [P] Configure local compose bindings to loopback in `docker-compose.yaml` for MySQL and Kafka ports

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared base. No story work starts until this phase ends.

**CRITICAL**: All stories wait for this phase.

- [X] T006 Create Flyway baseline migration in `src/api/audit-ledger-service/src/main/resources/db/migration/V1__audit_event.sql` with tables, unique keys on event identifier and global idempotency key, and indexes A-F from data-model.md
- [X] T007 Create append-only hardening migration in `src/api/audit-ledger-service/src/main/resources/db/migration/V2__append_only_guards.sql` with revoked UPDATE and DELETE from app roles plus BEFORE UPDATE and BEFORE DELETE triggers
- [X] T008 [P] Create AuditEvent entity in `src/api/audit-ledger-service/src/main/java/ledger/domain/AuditEvent.java` with fields from data-model.md and no update methods
- [X] T009 [P] Create FallbackRecord entity in `src/api/audit-ledger-service/src/main/java/ledger/domain/FallbackRecord.java` with attempt count maximum 3 and ordering metadata
- [X] T010 [P] Create Jackson config in `src/api/audit-ledger-service/src/main/java/ledger/config/JacksonConfig.java` with ObjectMapper only and no string concat
- [X] T011 Create mTLS identity framework in `src/api/audit-ledger-service/src/main/java/ledger/security/MtlsAuthFilter.java` with verified service identity mapping and deny on missing identity
- [X] T012 Create scope resolution base in `src/api/audit-ledger-service/src/main/java/ledger/security/ScopeResolver.java` with server-side derivation and fail-closed deny
- [X] T013 Create deterministic error and redaction-safe log base in `src/api/audit-ledger-service/src/main/java/ledger/config/ErrorHandler.java` with fixed code plus message plus correlation identifier and zero secrets
- [X] T014 Create outbox and Kafka wiring base in `src/api/audit-ledger-service/src/main/java/ledger/messaging/OutboxRelay.java` with after-commit publish and ordered replay hooks

**Checkpoint**: Foundation ready. Story work can start.

---

## Phase 3: User Story 1 - Append Immutable Security Events (Priority: P1) 🎯 MVP

**Goal**: Store each event once. Reject each change. Reject each delete. Prove integrity.

**Independent Test**: Send one auth event. Read it back. Try update and delete. Verify denial codes and unchanged record. Run verifier and verify PASS.

### Tests for User Story 1

> NOTE: Write these tests FIRST. Verify each fails before implementation.

- [X] T015 [P] [US1] Contract test for no-update and no-delete paths in `src/api/audit-ledger-service/src/test/java/ledger/contract/AppendOnlyContractTest.java`
- [X] T016 [P] [US1] Integration test for storage trigger blocks in `src/api/audit-ledger-service/src/test/java/ledger/integration/AppendOnlyBlockTest.java`
- [X] T017 [P] [US1] Unit test for hash-chain verifier in `src/api/audit-ledger-service/src/test/java/ledger/unit/IntegrityVerifierTest.java`

### Implementation for User Story 1

- [X] T018 [P] [US1] Create append controller with create and read only in `src/api/audit-ledger-service/src/main/java/ledger/controller/AuditAppendController.java`
- [X] T019 [US1] Implement append service in `src/api/audit-ledger-service/src/main/java/ledger/service/AuditAppendService.java` with server UTC monotonic timestamp and one outcome per write (depends on T008)
- [X] T020 [P] [US1] Implement append repository in `src/api/audit-ledger-service/src/main/java/ledger/repository/AuditEventRepository.java` with insert-only methods and no update or delete methods
- [X] T021 [US1] Implement hash-chain writer and scheduled verifier in `src/api/audit-ledger-service/src/main/java/ledger/service/IntegrityVerifier.java` with first-failed identifier report (depends on T019)
- [X] T022 [US1] Add monotonic clock guard in `src/api/audit-ledger-service/src/main/java/ledger/domain/LedgerClock.java` with never-earlier-than-last rule for clock steps

**Checkpoint**: US1 works alone. Append, read, deny, and verify all pass.

---

## Phase 4: User Story 2 - Ingest Events Reliably With Idempotency (Priority: P1)

**Goal**: Accept sync and async events once per global key. Retry safely. Buffer on outage.

**Independent Test**: Send one role update with a new key. Retry with same key. Verify one record and original identifier. Kill broker and verify fallback with zero loss.

### Tests for User Story 2

> NOTE: Write these tests FIRST. Verify each fails before implementation.

- [X] T023 [P] [US2] Contract test for POST ingest per `contracts/audit-api.openapi.yaml` in `src/api/audit-ledger-service/src/test/java/ledger/contract/IngestContractTest.java`
- [X] T024 [P] [US2] Integration test for Kafka consumer idempotency in `src/api/audit-ledger-service/src/test/java/ledger/integration/KafkaIngestTest.java`
- [X] T025 [P] [US2] Integration test for mTLS deny and retry plus fallback in `src/api/audit-ledger-service/src/test/java/ledger/integration/IngestResilienceTest.java`

### Implementation for User Story 2

- [X] T026 [US2] Implement ingest endpoint in `src/api/audit-ledger-service/src/main/java/ledger/controller/IngestController.java` with Idempotency-Key header, 201 plus 200 duplicate, 400 plus 401 plus 403 plus 409 plus 429 plus 503 codes (depends on T011)
- [X] T027 [P] [US2] Implement idempotency service in `src/api/audit-ledger-service/src/main/java/ledger/service/IdempotencyService.java` with global unique key check and zero-change duplicate return
- [X] T028 [US2] Implement Kafka ingress consumer in `src/api/audit-ledger-service/src/main/java/ledger/messaging/AuditEventConsumer.java` with same key check before append (depends on T027)
- [X] T029 [US2] Implement bounded retry with fallback buffer in `src/api/audit-ledger-service/src/main/java/ledger/service/IngestRetryService.java` with 3 attempts, backoff plus jitter, ordered replay, no duplicates (depends on T009)
- [X] T030 [US2] Enforce event schema version and tolerant reader per `contracts/audit-event.schema.json` in `src/api/audit-ledger-service/src/main/java/ledger/domain/EventValidator.java` with required producer, event type, actor, church, occurred-at, version, key

**Checkpoint**: US1 plus US2 work. Sync and async paths store once.

---

## Phase 5: User Story 3 - Redact Secrets Before Storage And Before Response (Priority: P1)

**Goal**: Strip secrets at ingress and egress. Leak zero secrets to stores, logs, metrics, traces, replies.

**Independent Test**: Send nested secrets. Read stored event. Inspect logs and errors. Verify `[REDACTED]` markers and zero raw secrets.

### Tests for User Story 3

> NOTE: Write these tests FIRST. Verify each fails before implementation.

- [X] T031 [P] [US3] Unit test for recursive redaction to depth 20 in `src/api/audit-ledger-service/src/test/java/ledger/unit/RedactionServiceTest.java`
- [X] T032 [P] [US3] Integration test for egress redaction and log scrub in `src/api/audit-ledger-service/src/test/java/ledger/integration/RedactionLeakTest.java`

### Implementation for User Story 3

- [X] T033 [US3] Implement redaction service in `src/api/audit-ledger-service/src/main/java/ledger/domain/RedactionService.java` with `[REDACTED]` constant, Jackson tree traversal, name plus pattern match (depends on T010)
- [X] T034 [US3] Wire ingress redaction before persistence in `src/api/audit-ledger-service/src/main/java/ledger/service/RedactionIngressHook.java` with unreadable value replacement (depends on T033)
- [X] T035 [US3] Wire egress redaction before response in `src/api/audit-ledger-service/src/main/java/ledger/service/RedactionEgressHook.java` with serializer only (depends on T033)
- [X] T036 [US3] Implement exception scrubber in `src/api/audit-ledger-service/src/main/java/ledger/config/ExceptionScrubber.java` with field name plus code plus correlation only (depends on T013)

**Checkpoint**: US1 through US3 work. Ledger holds zero raw secrets.

---

## Phase 6: User Story 4 - Enforce Church Scope On Every Read (Priority: P2)

**Goal**: Return own-church events only. Deny cross-church reads. Gate super-admin breadth.

**Independent Test**: Query as church A. Query church B as church A. Verify first returns A only and second returns 403 with no events.

### Tests for User Story 4

> NOTE: Write these tests FIRST. Verify each fails before implementation.

- [X] T037 [P] [US4] Integration test for own-scope pass and cross-tenant deny in `src/api/audit-ledger-service/src/test/java/ledger/integration/ScopeIsolationTest.java`
- [X] T038 [P] [US4] Integration test for super-admin grant gate in `src/api/audit-ledger-service/src/test/java/ledger/integration/SuperAdminGrantTest.java`

### Implementation for User Story 4

- [X] T039 [US4] Enforce scope predicate before pagination in `src/api/audit-ledger-service/src/main/java/ledger/repository/ScopedAuditQuery.java` with church identifier first in WHERE (depends on T012)
- [X] T040 [US4] Enforce read controller scope checks in `src/api/audit-ledger-service/src/main/java/ledger/controller/AuditReadController.java` with 401 plus 403 exact codes and zero side effects on deny (depends on T039)

**Checkpoint**: US1 through US4 work. Isolation holds with exact denials.

---

## Phase 7: User Story 5 - Query And Page Audit Events Deterministically (Priority: P2)

**Goal**: Filter by actor, target, category, outcome, correlation, time. Page stably at 100 maximum.

**Independent Test**: Store 250 events. Request page 1 and page 2. Verify disjoint stable order, correct totals, clamp above 100.

### Tests for User Story 5

> NOTE: Write these tests FIRST. Verify each fails before implementation.

- [X] T041 [P] [US5] Integration test for filters plus deterministic pages in `src/api/audit-ledger-service/src/test/java/ledger/integration/AuditQueryTest.java`
- [X] T042 [P] [US5] Contract test for GET list and GET by identifier per `contracts/audit-api.openapi.yaml` in `src/api/audit-ledger-service/src/test/java/ledger/contract/ReadContractTest.java`

### Implementation for User Story 5

- [X] T043 [US5] Implement indexed list query in `src/api/audit-ledger-service/src/main/java/ledger/repository/AuditListQuery.java` with ORDER BY sequence plus identifier and COUNT with same WHERE (depends on T039)
- [X] T044 [US5] Implement single-read path in `src/api/audit-ledger-service/src/main/java/ledger/service/AuditReadService.java` with scope match, 404 in scope, redacted output (depends on T035)
- [X] T045 [US5] Enforce page clamp to 100 in `src/api/audit-ledger-service/src/main/java/ledger/controller/AuditPagePolicy.java` with stable sort `sequence,asc`

**Checkpoint**: All stories work. Queries stay exact and bounded.

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Gates, burst proof, docs. No new scope.

- [X] T046 [P] Run burst proof at 200 per second with 2000 burst in `src/api/audit-ledger-service/src/test/java/ledger/integration/BurstLoadTest.java` and record delay plus loss count
- [X] T047 [P] Run clock-skew proof in `src/api/audit-ledger-service/src/test/java/ledger/integration/ClockSkewTest.java` for monotonic order with skewed inputs
- [X] T048 [P] Run secret scans across properties, YAML, compose, scripts in `specs/021-audit-log-ledger/scans/secret-scan.txt` with zero findings
- [X] T049 [P] Run Semgrep plus SCA plus Checkstyle plus SpotBugs gates in `specs/021-audit-log-ledger/scans/sast-sca-notes.md` with zero blocking findings
- [X] T050 Run `specs/021-audit-log-ledger/quickstart.md` validation end to end and record evidence in `specs/021-audit-log-ledger/quickstart-evidence.md`
- [X] T051 Collect per-layer 95% coverage evidence in `specs/021-audit-log-ledger/coverage-summary.md` with JaCoCo reports linked
- [X] T052 Record threat model plus negative-test evidence in `specs/021-audit-log-ledger/threat-model.md` with exact denial codes and zero side effects

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies. Starts now.
- **Foundational (Phase 2)**: Waits for Setup. Blocks all stories.
- **User Stories (Phases 3-7)**: All wait for Foundational. Stories run in parallel if staffed, else in order P1 to P2 (US1, US2, US3, US4, US5).
- **Polish (Phase 8)**: Waits for all wanted stories.

### User Story Dependencies

- **US1 (P1)**: Starts after Foundational. No story dependencies.
- **US2 (P1)**: Starts after Foundational. Reuses US1 append path but tests alone.
- **US3 (P1)**: Starts after Foundational. Hooks into US1 and US2 paths but tests alone.
- **US4 (P2)**: Starts after Foundational. Builds on scope base. Tests alone.
- **US5 (P2)**: Starts after Foundational. Builds on US4 scope predicate. Tests alone.

### Within Each User Story

- Tests first. Verify fail. Then implement.
- Domain and validators before services.
- Services before controllers and consumers.
- Core path before integration and replay.
- Story ends only with independent test green.

### Parallel Opportunities

- T003, T004, T005 run in parallel (separate files).
- T008, T009, T010 run in parallel (separate domain files).
- T015, T016, T017 run in parallel (separate test files).
- T018 and T020 run in parallel (controller vs repository).
- T023, T024, T025 run in parallel (separate test files).
- T031 and T032 run in parallel (separate test files).
- T037 and T038 run in parallel (separate test files).
- T041 and T042 run in parallel (separate test files).
- T046, T047, T048, T049 run in parallel (separate proof files).
- Stories US1 through US5 can run in parallel after Foundational with one owner per story and disjoint files. Maximum 10 workers at once.

---

## Parallel Example: User Story 1

```bash
# Launch US1 tests together (separate files):
Task: "Contract test for no-update and no-delete in src/api/audit-ledger-service/src/test/java/ledger/contract/AppendOnlyContractTest.java"
Task: "Integration test for storage trigger blocks in src/api/audit-ledger-service/src/test/java/ledger/integration/AppendOnlyBlockTest.java"
Task: "Unit test for hash-chain verifier in src/api/audit-ledger-service/src/test/java/ledger/unit/IntegrityVerifierTest.java"

# Launch US1 implementation starters together (separate files):
Task: "Create append controller in src/api/audit-ledger-service/src/main/java/ledger/controller/AuditAppendController.java"
Task: "Implement append repository in src/api/audit-ledger-service/src/main/java/ledger/repository/AuditEventRepository.java"
```

## Parallel Example: User Story 2

```bash
# Launch US2 tests together (separate files):
Task: "Contract test for POST ingest in src/api/audit-ledger-service/src/test/java/ledger/contract/IngestContractTest.java"
Task: "Integration test for Kafka consumer in src/api/audit-ledger-service/src/test/java/ledger/integration/KafkaIngestTest.java"
Task: "Integration test for mTLS deny and fallback in src/api/audit-ledger-service/src/test/java/ledger/integration/IngestResilienceTest.java"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. End Phase 1: Setup.
2. End Phase 2: Foundational.
3. End Phase 3: US1.
4. STOP and VALIDATE: Run US1 independent test. Verify append, deny, verify.
5. Demo only with redacted fixtures and scoped reads.

### Incremental Delivery

1. End Setup plus Foundational. Base stands.
2. Add US1. Test alone. Demo MVP.
3. Add US2. Test alone. Prove once-only ingest.
4. Add US3. Test alone. Prove zero secret leak.
5. Add US4. Test alone. Prove isolation.
6. Add US5. Test alone. Prove bounded paging.
7. Each step keeps prior stories green.

### Parallel Team Strategy

With squad capacity:

1. Squad ends Setup plus Foundational together.
2. After Foundational:
   - Backend pair A: US1.
   - Backend pair B: US2.
   - Security pair: US3.
   - DBA plus backend: US4 and US5 queries.
   - QA trio: tests first per story.
3. Each group owns disjoint files. Merge holds one conflict-free result. Hirekaan Micheal Hemen resolves conflicts.

---

## Notes

- [P] means separate files with no open dependencies.
- [USn] maps each story task for traceability.
- Each story stays independently completable and testable.
- Verify each test fails before code.
- Keep files within ceilings: 200 lines per class, 35 lines per method, 300 lines per test.
- Use Jackson ObjectMapper only for payloads. Use no string concat.
- Stop at each checkpoint and validate the story alone.
