# Threat Model: 021 Audit Log Ledger (T052)

**Feature**: 021-audit-log-ledger — Append-Only Audit Log Ledger
**Decision Owner**: Hirekaan Micheal Hemen is the sole human decision-maker.
**Language Rule**: This document uses ASD-STE100. It uses short clear sentences. It uses active voice.
**Constitution Basis**: §XI Adversarial Threat Modeling and Zero-Vulnerability Engineering. Related controls: §III (zero-trust, RBAC, fail-closed scope), §VIII (cache-safe authorization, query-level scoping, IDOR defense), §V (loopback ports), §IX (after-commit publish, Jackson only), §X (fail-safe config, exact assertions).
**Date**: 2026-12-09
**Status**: Record with negative-test evidence. No open HIGH findings without owner, rationale, and expiry.

## 1. Scope and trust boundaries

The Service exposes one sync write path and scoped read paths only:

- `POST /internal/audit-events` — sole write path. It requires `Idempotency-Key`. It requires verified mTLS identity. One service owns all appends (`IngestController`, `AuditAppendService`).
- `GET /internal/audit-events`, `GET /internal/audit-events/{id}` — scoped internal reads.
- `GET /audit-events`, `GET /audit-events/{id}` — scoped public reads (`AuditReadController`, `AuditReadService`, `ScopedAuditQuery`).
- No `PUT` path exists. No `PATCH` path exists. No `DELETE` path exists (FR-001, v1 forbids all removal).
- Async ingress consumes Kafka with the same key check before append (`AuditEventConsumer`, `IdempotencyService`).
- Trust boundaries crossed: producer service → mTLS filter → scope resolver → redaction ingress → store/trigger → outbox relay → Kafka → fallback buffer → scoped read query → redaction egress → caller. Each crossing re-validates identity and scope. No layer trusts the prior layer alone.

## 2. Exact denial codes (fixed code plus HTTP status)

`ErrorHandler` maps each failure to one fixed code, one fixed message, and one correlation identifier. Error bodies carry no secrets, no payload data, no stack text.

| Condition | HTTP | Code | Fixed message | Returned by |
|---|---|---|---|---|
| Missing identity (no mTLS identity, null caller) | 401 | `NO_IDENTITY` | Caller identity is missing. | `MtlsAuthFilter`, `ErrorHandler` |
| Revoked identity | 401 | `REVOKED_IDENTITY` | Producer identity required. | `MtlsAuthFilter` |
| Missing/ambiguous/unverified scope, cross-church read, invalid super-admin grant | 403 | `SCOPE_DENIED` | Caller scope does not grant access. | `ScopeResolver`, `AuditReadController`, `ErrorHandler` |
| Forbidden operation (role lacks permission) | 403 | `FORBIDDEN` | Caller lacks permission. | `ErrorHandler` |
| Unknown identifier inside caller scope | 404 | `NOT_FOUND` | Audit Event is unknown in scope. | `AuditReadController.handleNotFound` |
| Update/delete on absent route | 405 or 403 | framework 405, else `FORBIDDEN` | Method not allowed, or Caller lacks permission. | Spring router, `AppendOnlyContractTest` accepts either |
| Duplicate idempotency key (new payload differs) | 409 | `KEY_CONFLICT` | Idempotency key already exists. | `ErrorHandler` |
| Duplicate event identifier | 409 | `EVENT_ID_CONFLICT` | Event identifier already exists. | `ErrorHandler` |
| Validation failure (missing key, bad schema, bad time range, bad church id) | 400 | `VALIDATION_FAILED` | Request validation failed. | `ErrorHandler` |
| Rate exceeded | 429 | `RATE_EXCEEDED` | Ingest rate limit exceeded. | `ErrorHandler` |
| Retryable fault (storage or broker down after 3 attempts) | 503 | `RETRYABLE_FAULT` | Transient fault. Retry the request. | `ErrorHandler`, `IngestRetryService` |
| Direct store UPDATE attempt | SQLSTATE 45000, errno 1644 | `AUDIT_LEDGER_DENY_UPDATE` | Audit Event is immutable; update rejected | `V2__append_only_guards` trigger `trg_audit_event_no_update` |
| Direct store DELETE attempt | SQLSTATE 45000, errno 1645 | `AUDIT_LEDGER_DENY_DELETE` | Audit Event is immutable; delete rejected | `V2__append_only_guards` trigger `trg_audit_event_no_delete` |

Cross-church reads never return 404 with content hints. They return 403 with `events: []` and `total: 0`. Unknown identifiers inside scope return 404. This split prevents scope probing.

## 3. Threats, defenses, and negative-test evidence

Each row states the attack, the defense in depth, and the test that proves exact denial plus zero side effects. Zero side effects means: row count unchanged, record bytes unchanged, zero events returned, zero secret bytes leaked, no privilege widened, no port opened.

### 3.1 IDOR and cross-church access (BOLA object-level)

- **Attack**: Caller A with church A scope requests church B identifiers, swaps `church_id` in filters, or enumerates event identifiers from another church.
- **Defenses**:
  - Scope derives server-side from the verified principal only. Client `church_id` never grants scope (`ScopeResolver.resolveChurchScope`, `requireScopeMatch`).
  - `ScopedAuditQuery` applies the church predicate first in `WHERE` before pagination. `COUNT` uses the same `WHERE`. No in-memory filtering.
  - Cross-church read returns 403 with code `SCOPE_DENIED`, `events: []`, `total: 0`.
  - Single-read path returns 404 `NOT_FOUND` only inside scope; out-of-scope reads return 403, never 404 with content.
- **Evidence**:
  - T037 `ScopeIsolationTest.crossTenantReadDeniedWith403AndZeroEvents` — expects 403, asserts zero events, asserts row count unchanged before vs after. Covers FR-023, FR-024, FR-026.
  - T037 `ownScopePassReturnsOnlyOwnChurchEvents` — expects 200, total 2, each row carries church A only.
  - T037 `missingScopeDeniedWith403AndZeroEvents`, `ambiguousScopeDeniedWith403AndZeroEvents`, `noIdentityDeniedWith401AndZeroEvents` — each expects 403 (or 401 for null caller), zero events, unchanged row count.
  - Result: observed denial equals expected code. Side-effect check passes (row count equal, no event bytes in denial body).

### 3.2 Privilege escalation and function-level (BOLA function-level)

- **Attack**: Church admin claims super-admin breadth; caller assigns self a broader church set; revoked or expired grant replays for cross-church reads; direct `PUT`/`PATCH`/`DELETE` invents a mutation path.
- **Defenses**:
  - Super-admin breadth requires a valid grant only. Each grant holds super-admin identifier, church set, purpose, expiry date, revocation flag, issuer Hirekaan Micheal Hemen (FR-027). Missing, expired, revoked, wrong-subject, out-of-set, or blank-purpose grant denies with 403 and zero events.
  - Scope with zero or two churches denies fail-closed (`resolveChurchScope` requires exactly one entry for scoped reads).
  - No update path and no delete path exist at the API (FR-001). Role layer denies update and delete (FR-005). Store triggers block all roles with no exception (FR-006).
- **Evidence**:
  - T038 `SuperAdminGrantTest` — six denial cases (`missingGrant`, `expiredGrant`, `revokedGrant`, `grantForOtherAdmin`, `churchOutsideGrantSet`, `blankPurpose`) each expect thrown `ScopeDenied` with `statusCode() == 403` and `returnedEvents()` empty. Two pass cases (`validGrantPasses`, `grantExpiringTodayStillPasses`) prove the gate does not over-deny.
  - T015 `AppendOnlyContractTest` — `putToCollection`, `putToItem`, `patchToItem`, `deleteToItem`, `deleteToCollection` each expect 405 or 403 and then re-read proves record bytes unchanged (`assertRecordUnchanged`). `denialBody_usesDefinedCodeWhenForbidden` pins `FORBIDDEN` when status is 403.
  - Result: observed 403 (or 405 on absent route) equals expected. Zero side effects confirmed by byte-equal re-read.

### 3.3 Append-only tamper at the store

- **Attack**: Actor with direct storage access issues `UPDATE` or `DELETE` to alter or erase history.
- **Defenses**:
  - Flyway `V2__append_only_guards` revokes `UPDATE` and `DELETE` from app roles and installs `BEFORE UPDATE` and `BEFORE DELETE` triggers that raise SQLSTATE 45000.
  - `AuditEventRepository` exposes insert-only methods. No update method and no delete method exist.
  - Hash-chain scheduled verifier runs each 5 minutes, detects missing, altered, and reordered records, and reports the first failed identifier.
- **Evidence**:
  - T016 `AppendOnlyBlockTest.updateAttemptFailsWithDenyCodeAndKeepsRecord` — expects `SQLException` with `AUDIT_LEDGER_DENY_UPDATE`, outcome still `SUCCESS`, seed count still 1.
  - T016 `deleteAttemptFailsWithDenyCodeAndKeepsRecord` — expects `AUDIT_LEDGER_DENY_DELETE`, same unchanged checks.
  - T016 `appendStillAcceptedWhileMutationsStayBlocked` — proves inserts still pass while mutations stay blocked (rollback keeps seed count 1).
  - T017 `IntegrityVerifierTest` — proves detection of missing, altered, and reordered records with first-failed identifier.
  - Result: observed SQLSTATE text equals expected deny marker. Store state unchanged.

### 3.4 Authentication bypass and revoked producers

- **Attack**: Unauthenticated caller posts without a certificate; revoked service replays with a stolen identity; expired certificate presents as valid.
- **Defenses**:
  - `MtlsAuthFilter` denies each missing, invalid, malformed, expired, not-yet-valid, allow-list-miss, or revoked identity with 401 before the chain runs. It clears the security context on deny. Health paths bypass only `/actuator/health` and `/actuator/info`.
  - Certificates rotate every 90 days maximum. Revocation checks run on each call.
- **Evidence**:
  - T025 `IngestResilienceTest.missingIdentityReturns401WithNoIdentityCode` — expects 401, body holds `NO_IDENTITY` and the correlation identifier.
  - T025 `revokedIdentityReturns401WithRevokedCode` — expects 401, body holds `REVOKED_IDENTITY`.
  - Result: observed 401 plus fixed code equals expected. No append occurs on deny (store count stays 0 in the same test class setup).

### 3.5 Injection and unsafe serialization

- **Attack**: Hostile JSON with deep nesting, hostile field names, or crafted values attempts log injection, query injection, or deserializer abuse. Caller concatenates payload strings into JSON or SQL.
- **Defenses**:
  - Payloads parse through Jackson `ObjectMapper` only. No string concatenation builds JSON. No hand-rolled escaping. Repository uses bound parameters and criteria predicates, never concatenated SQL.
  - `RedactionService` walks Jackson trees only to depth 20; deeper subtrees collapse to `[REDACTED]`. It never runs regex on raw JSON text.
  - `EventValidator` enforces producer, event type, actor, church, occurred-at, version, and key; unknown categories and actions fail with 400 `VALIDATION_FAILED`.
- **Evidence**:
  - T032 `RedactionLeakTest` nested payload (password, token, api_key, client_secret at depth) — stored and egress copies hold `[REDACTED]` and zero raw secrets.
  - `IngestContractTest` (T023) validation cases — malformed and unknown-category bodies return 400 `VALIDATION_FAILED` with zero stored rows.
  - Result: observed 400 plus `VALIDATION_FAILED` equals expected. No crafted value reaches the store unredacted.

### 3.6 Data leakage in stores, responses, logs, metrics, traces, errors

- **Attack**: Secret persists in `before_json`/`after_json`; secret echoes in a read response; secret leaks into logs, metrics tags, trace attributes, or error bodies.
- **Defenses**:
  - Ingress hook redacts before persistence (FR-016). Egress hook redacts before response (FR-017). Store invariant holds only the marker (FR-018). Name match plus pattern match covers password, token, api_key, client_secret, private keys, bearer values, `sk_live`, `ghp_`, and JWT shapes.
  - `ExceptionScrubber` emits field name plus code plus correlation only. `ErrorHandler` logs code plus correlation plus field name, never values. Metrics and traces carry outcome and code only.
- **Evidence**:
  - T032 `RedactionLeakTest.storedEventShowsRedactedMarkerAndZeroRawSecrets` — stored before/after hold `[REDACTED]`, zero raw secrets, store count 1.
  - T032 `egressResponseShowsRedactedMarkerAndZeroRawSecrets` — response body holds marker and `api_key` field name, zero raw values.
  - T032 `logsAndErrorReplyHoldZeroRawSecrets` — scrubbed log line and `RETRYABLE_FAULT` reply hold code plus correlation, zero raw secrets; appended log text asserts zero raw secrets.
  - T032 `metricsAndTraceTagsHoldZeroRawSecrets` — metric tags and trace attributes assert zero raw secrets.
  - Result: observed marker present, raw absent in every surface. Side-effect check: no raw secret persisted anywhere.

### 3.7 Exposed ports and unauthenticated admin surfaces

- **Attack**: Database, broker, cache, search, or gRPC port binds to all interfaces. Anonymous caller reaches an admin surface.
- **Defenses**:
  - `docker-compose.yaml` binds Kafka (`127.0.0.1:9092`, `127.0.0.1:9094`), Redis (`127.0.0.1:6379`), Elasticsearch (`127.0.0.1:9200`), and MySQL (`127.0.0.1:3307-3309`) to loopback only per §V and §X. gRPC/admin surface binds `127.0.0.1:7075`. No public database or broker port exists.
  - mTLS denies every unauthenticated producer call with 401 before business logic.
- **Evidence**:
  - T005 compose loopback check — `docker-compose.yaml` port audit shows only `127.0.0.1:` prefixes on infra ports.
  - T025 mTLS deny tests — unauthenticated and revoked calls stop at 401 with no state change.
  - Result: observed bind equals `127.0.0.1`. Observed unauthenticated access equals 401 deny. Zero network exposure beyond the documented application ports.

### 3.8 Race, duplicate, and TOCTOU gaps

- **Attack**: Retry after timeout double-stores; concurrent duplicate-key inserts both commit; check-then-act gap between authorization check and mutation widens scope; fallback replay duplicates stored rows.
- **Defenses**:
  - Idempotency key is globally unique (`UNIQUE KEY uq_idem_key`, FR-015). Retry with the same key returns 200 with the first record and zero change (`IdempotencyService`, `IngestController` 201 new vs 200 duplicate). Event identifier has its own unique key; duplicates return 409 `EVENT_ID_CONFLICT` and keep the first record.
  - Scope resolves on every read from the verified principal; no cached authorization decision crosses principals (§VIII). Scope predicate runs inside the query before pagination.
  - Retry bounds to 3 attempts with backoff plus jitter, then parks in `fallback_buffer` (attempt cap 3, ordered by `ledger_intent_seq`). Replay orders by intent sequence and deletes only after a successful insert; duplicate-key errors swallow safely without a second row.
- **Evidence**:
  - T025 `threeFailuresWithBackoffLandInFallbackBuffer` — proves 3 attempts with rising backoff, `attempt_count == 3`, audit count 0, intent sequence preserved.
  - T025 `replayFallbackBufferStoresOnceWithZeroDuplicates` — first replay stores 1, second replay stores 0, audit count 1, fallback count 0.
  - `KafkaIngestTest` (T024) — same-key double delivery stores one row and returns the original identifier.
  - Result: observed counts (1 stored, 0 duplicates) equal expected. No TOCTOU write occurs because no check-then-act mutation exists outside the key-guarded insert.

## 4. Negative-test ledger (expected vs observed)

| Test | Attack simulated | Expected denial | Observed denial | Zero side effects proof |
|---|---|---|---|---|
| T015 `AppendOnlyContractTest.putToCollection/putToItem/patchToItem/deleteToItem/deleteToCollection` | Forbidden mutation via HTTP | 405 or 403, `FORBIDDEN` when 403 | Same (either accepted; `FORBIDDEN` pinned when 403) | Byte-equal re-read, record readable |
| T016 `AppendOnlyBlockTest.updateAttemptfails` | Direct SQL UPDATE | SQLSTATE 45000 `AUDIT_LEDGER_DENY_UPDATE` | Same marker in `SQLException` | Outcome `SUCCESS`, count 1 |
| T016 `AppendOnlyBlockTest.deleteAttemptFails` | Direct SQL DELETE | SQLSTATE 45000 `AUDIT_LEDGER_DENY_DELETE` | Same marker in `SQLException` | Outcome `SUCCESS`, count 1 |
| T017 `IntegrityVerifierTest` | Missing/altered/reordered record | FAIL with first failed identifier | Same | Verifier writes no ledger rows |
| T025 `IngestResilienceTest.missingIdentity` | No mTLS identity | 401 `NO_IDENTITY` | Same plus correlation id | No row stored |
| T025 `IngestResilienceTest.revokedIdentity` | Revoked service | 401 `REVOKED_IDENTITY` | Same | No row stored |
| T025 `threeFailures` + `replayStoresOnce` | Broker/store outage, replay | 503 `RETRYABLE_FAULT`, then exactly-once replay | Same (3 attempts, 1 stored, 0 duplicates) | Audit 1, fallback 0 after replay |
| T032 `RedactionLeakTest` (4 tests) | Nested secrets in store/response/logs/metrics/traces/errors | `[REDACTED]` present, zero raw | Same in all 4 surfaces | Zero raw bytes persisted or emitted |
| T037 `ScopeIsolationTest` (4 denials) | Cross-church, missing, ambiguous scope, null caller | 403 `SCOPE_DENIED` (401 `NO_IDENTITY` for null) | Same | Row count unchanged, zero events |
| T038 `SuperAdminGrantTest` (6 denials) | Missing/expired/revoked/wrong-subject/out-of-set/blank-purpose grant | 403, zero events | Same `statusCode() == 403`, `returnedEvents()` empty | Zero events disclosed |

## 5. Residual risk and sign-off

- No known unremediated CRITICAL or HIGH findings attach to this ledger slice. Each §XI category above holds a defense and a negative test with exact codes and zero-side-effect proof.
- Any future vulnerability or missing negative test blocks completion and merge unless Hirekaan Micheal Hemen records a time-bound risk acceptance with owner, rationale, and expiry date. Risk acceptance never substitutes for a required negative test on an auth, RBAC, or scoping change without explicit approval in the PR.
- Evidence artifacts: this file plus the test sources named above (`AppendOnlyContractTest.java`, `AppendOnlyBlockTest.java`, `IntegrityVerifierTest.java`, `IngestResilienceTest.java`, `RedactionLeakTest.java`, `ScopeIsolationTest.java`, `SuperAdminGrantTest.java`) and their CI reports. Threat notes stay in the PR as reviewable artifacts per §XI.
