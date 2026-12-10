# Quickstart: Append-Only Audit Log Ledger

**Feature**: specs/021-audit-log-ledger/spec.md
**Date**: 2026-12-09
**Language Rule**: This document uses ASD-STE100. It uses short clear sentences. It uses active voice.

## Prerequisites

- Java 25 holds. MySQL holds. Kafka holds. Mutual TLS certificates hold.
- The Service runs locally. The database holds migrated tables. The broker holds required topics.

## Validate End To End

1. Seed church A, church B, producer identity, and auditor identity. Expect verified identities.
2. Send one auth event with an idempotency key to `POST /internal/audit-events`. Expect `201` with one durable identifier in under 2 seconds.
3. Retry the same event with the same key. Expect `200` with the original identifier and one stored record.
4. Send a role update through Kafka with a new key. Expect one stored Audit Event with producer name and occurred-at time.
5. Query as church A auditor with `GET /audit-events`. Expect only church A events in stable order with maximum 100 per page.
6. Query church B data as church A auditor. Expect `403` with no events.
7. Read one event with nested secrets. Expect `[REDACTED]` in each secret field and zero raw secrets.
8. Try an update against a stored event. Expect a defined denial code and zero side effects.
9. Try a delete against a stored event. Expect a defined denial code and zero side effects.
10. Send a burst of audit events. Run integrity verification. Read `audit_ledger_ingest_delay_seconds` (histogram) and `audit_ledger_ingest_loss_total` (counter) from the Micrometer/Prometheus endpoint. Expect PASS, or FAIL with the first failed identifier. Expect both metrics to show values for the burst.

## Contracts And Model Links

- API paths live in `contracts/audit-api.openapi.yaml`.
- Event shape lives in `contracts/audit-event.schema.json`.
- Field rules and indexes live in `data-model.md`.
- Decisions and rejected options live in `research.md`.
