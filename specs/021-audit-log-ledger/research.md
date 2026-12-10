# Research: Append-Only Audit Log Ledger

**Feature**: specs/021-audit-log-ledger/spec.md
**Date**: 2026-12-09
**Language Rule**: This document uses ASD-STE100. It uses short clear sentences. It uses active voice.

## 1. DB-Level Append-Only

**Decision**: The Service enforces append-only in MySQL with three layers. It revokes UPDATE and DELETE from app roles. It adds BEFORE UPDATE and BEFORE DELETE triggers that reject each change. It exposes no update path and no delete path in code. It uses additive Flyway changes only.

**Rationale**: The service layer cannot block direct storage access. Grants remove normal write paths. Triggers block privileged bypass and emit a clear denial code. Versioned changes keep the rule reviewable.

**Alternatives considered**: Application-only checks fail because they miss direct SQL access. Read-only tables fail because they block inserts and indexes. Removal exceptions fail because version 1 forbids all removal.

## 2. Integrity Verification

**Decision**: The Service adds a hash-chain column to each Audit Event. It computes SHA-256 over prior hash plus canonical fields with Jackson. It runs a scheduled verifier that recomputes the chain and reports the first failed event identifier.

**Rationale**: The chain detects each missing record, each altered record, and each reordered record. The verifier checks sequence gaps and hash mismatches in one pass. The report shows pass or fail for each verified range.

**Alternatives considered**: Plain checksums fail because they miss deletion and reorder. External anchors add cost with no version 1 need. Manual audits fail because they cannot run at 200 events per second.

## 3. Timestamp Ordering

**Decision**: The server assigns ingest time in UTC. It keeps client occurred-at time as a separate field. Reads order by ledger sequence, then by event identifier. Server timestamp and occurred-at are data only. No timestamp sets order. Side effects publish after commit through the outbox with Jackson.

**Rationale**: The server clock stays monotonic and prevents client skew. The sequence plus event identifier gives stable pagination under burst load. The outbox preserves order, survives restarts, and loses zero acknowledged events.

**Alternatives considered**: Client timestamps fail because callers can skew order. Database NOW alone fails because clock steps can repeat values. Ingest-time tiebreak fails because equal values break stable order. Before-commit publish fails because rollbacks create gaps and duplicates.

## 4. Idempotency

**Decision**: The Service enforces one global unique idempotency key column. It returns the original identifier on duplicate. It changes zero stored fields on duplicate. Kafka consumers reuse the same key check before append.

**Rationale**: Producers retry after timeout. A global key stops duplicates across services. A unique constraint gives one atomic check. Reads order by ledger sequence, not event time.

**Alternatives considered**: Scoped keys per church fail because they permit cross-producer duplicates. Client IDs as identity fail because they mix identity with dedup. Kafka-only dedup fails without a durable constraint.

## 5. Mutual TLS Auth

**Decision**: The Service requires mutual TLS with verified service identity on all ingestion paths. HTTP uses X.509 client certificates. Kafka uses SSL with mutual auth. It maps the certificate to a service name. It denies calls with missing or invalid identity.

**Rationale**: Mutual TLS proves producer identity at transport level. One identity model covers sync API and async messaging. Scope for reads derives only from verified identity.

**Alternatives considered**: Bearer tokens alone fail for producer identity strength. One-way TLS with API keys fails on secret rotation risk. Network allowlist alone fails because it violates zero-trust rules.

## 6. Retry Plus Fallback

**Decision**: The Service retries 3 times with backoff plus jitter. It then writes to a durable fallback buffer. It replays the buffer in order with idempotency checks.

**Rationale**: Bounded retries stop overload. Backoff plus jitter stops retry storms at 200 per second and 2000 burst. The buffer survives restarts. Replay creates zero duplicates.

**Alternatives considered**: Unbounded retries fail because they block ingestion. Lossy memory queues fail because they lose data on restart. Unordered dead-letter queues fail because they break ledger order.

## 7. Redaction Engine

**Decision**: The Service uses one redaction service with one constant `[REDACTED]`. It redacts at ingress before persistence and at egress before response. It traverses objects and arrays recursively to depth 20. It matches by lower-cased field name and secret pattern. It uses Jackson tree model with no string concat.

**Rationale**: One constant gives one deterministic marker. Dual redaction guards storage and read paths. Recursive traversal finds nested secrets in before-context and after-context. Depth bound stops stack overflow on hostile payloads.

**Alternatives considered**: Regex on raw JSON fails because it misses structure and corrupts text. Annotation-only masking fails because it misses dynamic maps. Allow-list pass-through fails because new fields leak by default.

## 8. Secret-Safe Logging And Errors

**Decision**: The Service logs only field name, error code, and correlation ID. It scrubs exceptions through redaction before logging. It returns one deterministic error with fixed code, fixed message, and correlation ID.

**Rationale**: Field-name logs keep diagnostics useful with zero leak risk. Scrub-before-log blocks secrets in logs, metrics, traces, and replies. Deterministic errors give callers stable handling.

**Alternatives considered**: Full exception propagation fails because it leaks secrets. Unbounded retries fail because they break burst targets. Memory-only queues fail because they lose data.

## 9. PR #19 Review Remediation

**Decision**: Fix all review findings before merge. One canonical hash (`IntegrityVerifier.chainHash`) serves writer and verifier. The service reloads the chain head at startup and refuses to append when uninitialized; V4 adds UNIQUE(prior_hash). The mTLS filter denies without SUCCESS proxy attestation and validates trust plus 90-day age. `event_type` uses the action vocabulary allowlist; ingest fields carry size caps (key 128, text 1024, blobs 64 KB). Unexpected faults map to 500 INTERNAL_FAULT. The fallback buffer treats only unique violations as duplicates and births rows at attempt zero. The outbox requires an active transaction. Grants enforce issuer at write time with explicit revoke. Egress redacts JSON-string blobs. Pagination, clock zone, and snake-case rules each have one enforced policy.

**Rationale**: Each fix closes a concrete failure the review proved: unverifiable hashes, forkable chains, spoofable identity, lost events, leaked secrets, and dead-or-lying read paths.

**Alternatives considered**: Leaving the read path "fixed" by trusting client scope fails because it creates IDOR. Editing V1-V3 migrations fails because Flyway checksums brick boot; new behavior ships in V4-V5 only.
