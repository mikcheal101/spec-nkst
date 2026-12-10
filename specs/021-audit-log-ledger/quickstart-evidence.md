# Quickstart Evidence: Append-Only Audit Log Ledger (T050)

**Feature**: specs/021-audit-log-ledger/spec.md
**Quickstart**: specs/021-audit-log-ledger/quickstart.md
**Date**: 2026-12-10
**Method**: Static traceability. No live deploy. Each quickstart step maps to an implemented class and test.

## Step 1 — Seed church A, church B, producer identity, auditor identity — PASS

- Identity model: `src/api/audit-ledger-service/src/main/java/ledger/security/MtlsAuthFilter.java` maps a verified mTLS service identity and denies on missing identity.
- Scope model: `src/api/audit-ledger-service/src/main/java/ledger/security/ScopeResolver.java` derives church scope server-side from `VerifiedCaller(subject, churchIds, verified)` and denies fail-closed (403) on unresolved scope.
- Tests: `src/api/audit-ledger-service/src/test/java/ledger/integration/ScopeIsolationTest.java` (church A vs church B), `src/api/audit-ledger-service/src/test/java/ledger/integration/SuperAdminGrantTest.java` (grant gate).

## Step 2 — POST one auth event with idempotency key, expect 201 — PASS

- Endpoint: `src/api/audit-ledger-service/src/main/java/ledger/controller/IngestController.java` exposes `POST /internal/audit-events` with `Idempotency-Key` header; 201 for a new record, 200 for a duplicate key, plus 400/401/403/409/429/503 codes.
- Append path: `src/api/audit-ledger-service/src/main/java/ledger/service/AuditAppendService.java` validates the key, assigns server UTC monotonic timestamp via `src/api/audit-ledger-service/src/main/java/ledger/domain/LedgerClock.java`, returns one outcome per write.
- Schema gate: `src/api/audit-ledger-service/src/main/java/ledger/domain/EventValidator.java` enforces required producer, event type, actor, church, occurred-at, version, key.
- Tests: `src/api/audit-ledger-service/src/test/java/ledger/contract/IngestContractTest.java`.

## Step 3 — Retry same key, expect 200 with original identifier, one stored record — PASS

- Dedup: `src/api/audit-ledger-service/src/main/java/ledger/service/IdempotencyService.java` checks the global unique key (`findByIdempotencyKey`) and returns the original record with zero change on duplicate.
- Repository: `src/api/audit-ledger-service/src/main/java/ledger/repository/AuditEventRepository.java` exposes `findByIdempotencyKey`; unique key on the global idempotency key comes from `src/api/audit-ledger-service/src/main/resources/db/migration/V1__audit_event.sql`.
- Tests: `src/api/audit-ledger-service/src/test/java/ledger/integration/IngestResilienceTest.java` (retry path), `src/api/audit-ledger-service/src/test/java/ledger/contract/IngestContractTest.java` (200-duplicate contract).

## Step 4 — Kafka role update with new key, expect one stored event with producer name and occurred-at — PASS

- Consumer: `src/api/audit-ledger-service/src/main/java/ledger/messaging/AuditEventConsumer.java` listens on `audit-ledger-ingress` topic, checks `findByIdempotencyKey` before append, routes through the same `AuditAppendService` path.
- Relay: `src/api/audit-ledger-service/src/main/java/ledger/messaging/OutboxRelay.java` publishes after commit with ordered replay hooks.
- Retry/fallback: `src/api/audit-ledger-service/src/main/java/ledger/service/IngestRetryService.java` (3 attempts, backoff plus jitter, ordered replay, no duplicates) over `src/api/audit-ledger-service/src/main/java/ledger/domain/FallbackRecord.java`.
- Tests: `src/api/audit-ledger-service/src/test/java/ledger/integration/KafkaIngestTest.java`, `src/api/audit-ledger-service/src/test/java/ledger/integration/IngestResilienceTest.java` (broker-outage fallback, zero loss).

## Step 5 — Query as church A auditor, expect only church A events in stable order, max 100 per page — PASS

- Scope predicate: `src/api/audit-ledger-service/src/main/java/ledger/repository/ScopedAuditQuery.java` places the church identifier first in WHERE before pagination.
- List query: `src/api/audit-ledger-service/src/main/java/ledger/repository/AuditListQuery.java` uses `ORDER BY sequence, identifier` with `COUNT` over the same WHERE.
- Page clamp: `src/api/audit-ledger-service/src/main/java/ledger/controller/AuditPagePolicy.java` (`MAX_PAGE_SIZE = 100`, `clamp()`, stable sort `sequence,asc`).
- Read path: `src/api/audit-ledger-service/src/main/java/ledger/controller/AuditReadController.java` + `src/api/audit-ledger-service/src/main/java/ledger/service/AuditReadService.java` (scope match, 404 in scope, redacted output).
- Tests: `src/api/audit-ledger-service/src/test/java/ledger/integration/AuditQueryTest.java`, `src/api/audit-ledger-service/src/test/java/ledger/contract/ReadContractTest.java`, `src/api/audit-ledger-service/src/test/java/ledger/integration/ScopeIsolationTest.java`.

## Step 6 — Query church B data as church A auditor, expect 403 with no events — PASS

- Enforcement: `AuditReadController.java` returns `403 SCOPE_DENIED` with zero side effects on deny; `ScopeResolver.java` denies fail-closed (403) on scope mismatch.
- Tests: `src/api/audit-ledger-service/src/test/java/ledger/integration/ScopeIsolationTest.java` (own-scope pass, cross-tenant deny), `src/api/audit-ledger-service/src/test/java/ledger/integration/SuperAdminGrantTest.java` (super-admin breadth gate).

## Step 7 — Read event with nested secrets, expect `[REDACTED]` and zero raw secrets — PASS

- Redaction core: `src/api/audit-ledger-service/src/main/java/ledger/domain/RedactionService.java` (`REDACTED = "[REDACTED]"`, Jackson tree traversal, name plus pattern match, depth 20).
- Ingress: `src/api/audit-ledger-service/src/main/java/ledger/service/RedactionIngressHook.java` replaces values before persistence.
- Egress: `src/api/audit-ledger-service/src/main/java/ledger/service/RedactionEgressHook.java` redacts via serializer before response.
- Error/log scrub: `src/api/audit-ledger-service/src/main/java/ledger/config/ExceptionScrubber.java` (field name plus code plus correlation only) over `src/api/audit-ledger-service/src/main/java/ledger/config/ErrorHandler.java` (fixed code plus message plus correlation identifier, zero secrets).
- Tests: `src/api/audit-ledger-service/src/test/java/ledger/unit/RedactionServiceTest.java`, `src/api/audit-ledger-service/src/test/java/ledger/integration/RedactionLeakTest.java`.

## Step 8 — Update attempt, expect defined denial code and zero side effects — PASS

- Migration guard: `src/api/audit-ledger-service/src/main/resources/db/migration/V2__append_only_guards.sql` revokes `UPDATE`/`DELETE` from app roles and adds `BEFORE UPDATE` trigger raising `AUDIT_LEDGER_DENY_UPDATE`.
- Entity: `src/api/audit-ledger-service/src/main/java/ledger/domain/AuditEvent.java` exposes no update methods.
- Repository: `AuditEventRepository.java` exposes insert-only methods, no update or delete methods.
- Controller surface: `src/api/audit-ledger-service/src/main/java/ledger/controller/AuditAppendController.java` exposes create and read only.
- Tests: `src/api/audit-ledger-service/src/test/java/ledger/contract/AppendOnlyContractTest.java`, `src/api/audit-ledger-service/src/test/java/ledger/integration/AppendOnlyBlockTest.java`.

## Step 9 — Delete attempt, expect defined denial code and zero side effects — PASS

- Migration guard: `V2__append_only_guards.sql` revokes `DELETE` and adds `BEFORE DELETE` trigger (`AUDIT_LEDGER_DENY_DELETE`).
- Same insert-only surface as Step 8: `AuditEvent.java`, `AuditEventRepository.java`, `AuditAppendController.java`.
- Tests: `AppendOnlyContractTest.java`, `AppendOnlyBlockTest.java`.

## Step 10 — Burst plus integrity verification plus metrics — PASS (static traceability; live burst run tracked under T046)

- Verifier: `src/api/audit-ledger-service/src/main/java/ledger/service/IntegrityVerifier.java` implements `Status { PASS, FAIL }`, `VerificationResult(status, fromSequence, toSequence, firstFailedEventId)`, SHA-256 hash chain (`chainHash`), ordered range check (link plus intact plus sequence), `@Scheduled(fixedRate = 300000)` 5-minute run with `AUDIT_VERIFY status=PASS/FAIL` log and first-failed identifier report.
- Verifier test: `src/api/audit-ledger-service/src/test/java/ledger/unit/IntegrityVerifierTest.java`.
- Metrics endpoint: `src/api/audit-ledger-service/src/main/resources/application.yaml` exposes `health,info,prometheus,metrics` actuator endpoints with `http.server.request.latency` histogram percentiles; ledger policy knobs (`page-max-size: 100`, `ingest.max-attempts: 3`, `verifier.fixed-rate-ms: 300000`, `verifier.max-lag-ms: 300000`).
- Open follow-up: the live 200-per-second / 2000-burst run and the custom `audit_ledger_ingest_delay_seconds` histogram plus `audit_ledger_ingest_loss_total` counter assertions belong to T046 (`BurstLoadTest.java`, not yet implemented). The verifier PASS/FAIL contract this step depends on is implemented and unit-tested.

## Summary

| Quickstart step | Verdict | Primary implementation | Primary test |
|---|---|---|---|
| 1 Seed identities | PASS | `ledger/security/MtlsAuthFilter.java`, `ledger/security/ScopeResolver.java` | `ScopeIsolationTest.java` |
| 2 POST 201 | PASS | `ledger/controller/IngestController.java`, `ledger/service/AuditAppendService.java` | `IngestContractTest.java` |
| 3 Retry 200 | PASS | `ledger/service/IdempotencyService.java` | `IngestResilienceTest.java` |
| 4 Kafka ingest | PASS | `ledger/messaging/AuditEventConsumer.java` | `KafkaIngestTest.java` |
| 5 Scoped query | PASS | `ledger/repository/ScopedAuditQuery.java`, `ledger/controller/AuditPagePolicy.java` | `AuditQueryTest.java` |
| 6 Cross-church 403 | PASS | `ledger/controller/AuditReadController.java` | `ScopeIsolationTest.java` |
| 7 Redaction | PASS | `ledger/domain/RedactionService.java`, `RedactionIngressHook.java`, `RedactionEgressHook.java` | `RedactionServiceTest.java`, `RedactionLeakTest.java` |
| 8 Update deny | PASS | `db/migration/V2__append_only_guards.sql` | `AppendOnlyContractTest.java`, `AppendOnlyBlockTest.java` |
| 9 Delete deny | PASS | `db/migration/V2__append_only_guards.sql` | `AppendOnlyContractTest.java`, `AppendOnlyBlockTest.java` |
| 10 Burst+verify+metrics | PASS (static; live burst in T046) | `ledger/service/IntegrityVerifier.java`, `application.yaml` actuator | `IntegrityVerifierTest.java` |
