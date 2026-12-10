# Data Model: Append-Only Audit Log Ledger

**Feature**: specs/021-audit-log-ledger/spec.md
**Date**: 2026-12-09
**Language Rule**: This document uses ASD-STE100. It uses short clear sentences. It uses active voice.

## Entity: Audit Event

The Audit Event is one immutable ledger record. It permits create and read only. It permits no update and no delete in version 1.

**Fields**:

- Ledger sequence holds BIGINT. It is the primary key. It defines the only read order.
- Event identifier holds UUID. It is globally unique. The producer MAY send it. The server assigns a UUID when the producer omits it.
- Server timestamp holds UTC time. The server assigns it. It is data only. It defines no order.
- Occurred-at time holds UTC time. The producer sends it. It is data only. It defines no order.
- Church identifier holds BIGINT. It scopes all writes and reads.
- Actor identifier holds STRING. Actor role holds ENUM. Actor scope holds STRING.
- Target type holds ENUM with values CHURCH, MEMBER, CREDENTIAL, ROLE, PROFILE. Target identifier holds STRING.
- Category holds ENUM with values SECURITY, AUTH, CREDENTIAL, PROFILE, ROLE, DOMAIN. Action holds STRING.
- Source service holds STRING. Correlation identifier holds UUID. Outcome holds ENUM with values SUCCESS, DENIED, FAILED.
- Event schema version holds INTEGER. Readers ignore unknown fields.
- Idempotency key holds STRING. It is globally unique across the full ledger.
- Before-context holds JSON. After-context holds JSON. Both hold redacted data only.
- Prior hash holds STRING. Event hash holds STRING. They chain SHA-256 for integrity.

**Validation rules**:

- The Service requires producer name, event type, actor identifier, church identifier, occurred-at time, schema version, and idempotency key.
- The Service rejects a missing idempotency key with a validation error.
- The Service rejects a duplicate idempotency key with no new record and no change.
- The Service assigns a UUID as event identifier when the producer omits it.
- The Service rejects a duplicate event identifier with no new record and keeps the first record.
- The Service never persists a raw secret. It stores `[REDACTED]` for each secret field.
- The Service assigns server timestamp after validation. No timestamp sets order.

## Entity: Fallback Buffer Record

The fallback record holds an undelivered Audit Event in MySQL table `fallback_buffer`. It keeps ledger-intent order and survives restarts. Kafka carries the replay signal only. It carries no event data.

**Fields**:

- Buffer identifier holds UUID. Idempotency key holds STRING. Ledger intent holds JSON redacted.
- Attempt count holds INTEGER with maximum 3. Next retry time holds UTC time.
- Ledger-intent sequence holds order. Correlation identifier holds UUID.

**Rules**:

- The Service moves the event to MySQL table `fallback_buffer` after the third failure.
- The Service reads MySQL in ledger-intent order on the replay signal.
- The Service applies idempotency checks on replay. Replay creates zero duplicates.

## Indexes

- Primary key uses ledger sequence. Unique key uses event identifier. Unique key uses idempotency key.
- Index A uses church identifier plus ledger sequence plus event identifier.
- Index B uses church identifier plus actor identifier plus server timestamp.
- Index C uses church identifier plus target type plus target identifier.
- Index D uses church identifier plus category plus action plus outcome.
- Index E uses church identifier plus correlation identifier.
- Index F uses church identifier plus source service.

## Query Patterns

- The server derives church identifier from verified identity. It denies reads on missing scope.
- WHERE applies church identifier first. WHERE adds filters next. ORDER BY uses ledger sequence, then event identifier. No query uses another order.
- The server runs COUNT with the same WHERE for exact totals.
- The server clamps LIMIT to 100 maximum. It supports OFFSET and keyset on ledger sequence.
- Church admins read own church only. Super-admins read across churches only with an approved grant.

## State Transitions

- No state transition exists for a stored Audit Event. No update path exists. No delete path exists in version 1.
- Integrity verifier marks a range as PASS or FAIL. On FAIL it reports the first failed event identifier.
