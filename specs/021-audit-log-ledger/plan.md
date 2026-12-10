# Implementation Plan: Append-Only Audit Log Ledger

**Branch**: `021-audit-log-ledger` | **Date**: 2026-12-09 | **Spec**: specs/021-audit-log-ledger/spec.md

**Input**: Feature specification from `specs/021-audit-log-ledger/spec.md`

**Decision Owner**: Hirekaan Micheal Hemen is the sole human decision-maker.

**Language Rule**: This document uses ASD-STE100. It uses short clear sentences. It uses active voice. It uses one term for one thing.

## Summary

The Service builds a standalone append-only ledger. It records security events, auth events, credential events, profile changes, role changes, and domain mutations. It stores each event once. It uses one shared ingest path with ENUM validation. It redacts secrets. It enforces church scope on reads. Producers use mutual TLS. Reads use server-derived scope. Version 1 forbids all removal.

## Technical Context

**Language/Version**: Java 25 LTS with Spring Boot 4 microservice.

**Primary Dependencies**: Spring Web, Spring Security, Spring Data JPA, Flyway, Kafka clients, Jackson ObjectMapper, Micrometer tracing, Testcontainers.

**Storage**: MySQL acts as system of record for Audit Events. The MySQL `fallback_buffer` table stores the fallback buffer through the FallbackRecord entity. Kafka carries the replay signal only. Replay reads MySQL in order with idempotency checks. No Redis truth holds ledger data. The fallback buffer survives restarts.

**Testing**: JUnit with Mockito and JaCoCo for unit tests. Spring Boot test slices with Testcontainers MySQL and Kafka for integration tests. Contract tests for API and event schemas. Integrated journey tests with traceable matrix for end-to-end scope. Target is 95% or more branch coverage per layer.

**Target Platform**: Linux containers on private subnets with TLS and auth. Loopback binding holds for local compose ports. No public exposure holds for databases, brokers, and admin ports.

**Project Type**: Backend web-service microservice with sync internal API and async event consumer. No web UI ships in version 1. No mobile UI ships in version 1.

**Performance Goals**: The Service sustains 200 events per second. It absorbs a 2000 event burst with no loss. It exposes `audit_ledger_ingest_delay_seconds` and `audit_ledger_ingest_loss_total` via Micrometer and Prometheus. It appends one event in under 2 seconds under normal load. It returns pages of 100 records maximum in ledger sequence then event identifier order.

**Constraints**: The Service exposes create and read only. It exposes list, search, and read only. It exposes no update path. It exposes no delete path in version 1. It provides no export in version 1. It enforces mutual TLS with service identity on ingestion. It rotates certificates every 90 days maximum. It checks revocation on each call. It denies each revoked identity. It redacts secrets at ingress and egress. It leaks zero secrets to logs, metrics, traces, and error replies. It applies church scope in the query before pagination. It bounds retries to 3 attempts with fallback buffering. It runs verification every 5 minutes. It allows 5 minutes maximum lag. It meets file size ceilings. It records Checkstyle and SpotBugs gate output in `scans/sast-sca-notes.md` with zero blocking findings.

**Scale/Scope**: One ledger service owns its bounded context. It serves church-scoped reads and super-admin scoped reads. Each super-admin grant holds super-admin ID, church set, purpose, expiry date, revocation flag, and issuer Hirekaan Micheal Hemen. It denies access without a valid unexpired grant. It stores all events in version 1 with no purge path.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

- **I Architecture and stack**: Pass. Java 25 LTS and Spring Boot 4 hold. MySQL holds as system of record. Kafka holds for async events. Private network with TLS and auth holds.
- **II Contracts and compatibility**: Pass. API and event schemas act as versioned contracts. Migrations stay additive. Idempotency key stays globally unique. No breaking change ships without migration and rollback notes.
- **III Zero-trust and RBAC**: Pass. Mutual TLS guards producers. Server derives church scope from verified identity. Fail-closed denies hold on missing scope. No self-elevation path exists.
- **IV Tests and 95% coverage**: Pass. Unit, integration, contract, and journey tests run with evidence. Gates block merge below 95% per layer.
- **V Observability and data platform**: Pass. Structured privacy-aware logs hold correlation IDs and zero secrets. MySQL holds truth. Kafka holds events. Least-privilege access holds.
- **VI Supply chain and linting**: Pass. Wiz, Semgrep, SCA, secret scans, Checkstyle, SpotBugs run in CI. Findings block merge unless a time-bound approval exists.
- **VII Scoped UX and QA**: Pass with no UI scope. No web journey ships in version 1. API journey matrix covers critical paths and negative security paths.
- **VIII Cache-safe auth and IDOR defense**: Pass. No auth check sits inside cached paths. Scope applies in the query before pagination. Object checks deny cross-church access with exact codes.
- **IX Transactions and validation**: Pass. Validation runs before mutation. Side effects publish after commit via outbox. Jackson serializes payloads. Each transition writes one exact outcome.
- **X Safe config and exact tests**: Pass. Config fails closed. Migrations precheck data. Ports bind to loopback locally. Tests assert exact codes, counts, and totals.
- **XI Threat modeling**: Pass. Threat notes cover IDOR, privilege escalation, injection, leakage, exposed ports, and races. Negative tests assert exact denial and zero side effects.
- **XII Modularity and file hygiene**: Pass. Controllers stay thin. Services own orchestration. Validators stay pure. Repositories own persistence. Files respect 200, 35, and 300 line ceilings.

## Project Structure

### Documentation (this feature)

```text
specs/021-audit-log-ledger/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
└── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
```

### Source Code (repository root)

```text
src/api/audit-ledger-service/
├── src/main/java/
│   ├── controller/      # Thin HTTP mapping and scope binding only
│   ├── service/         # Orchestration, idempotency, outbox use
│   ├── domain/          # Validators, policies, redaction rules
│   ├── repository/      # Persistence adapters and scoped queries
│   ├── messaging/       # Kafka ingress consumer and fallback replay
│   └── security/        # mTLS, auth, scope resolution clients
├── src/main/resources/
│   ├── application.yaml # Externalized config, no secrets
│   └── db/migration/    # Versioned Flyway scripts, additive only
└── src/test/java/
    ├── unit/
    ├── integration/
    └── contract/
```

**Structure Decision**: The plan uses one backend microservice under `src/api/`. It keeps transport, domain, storage, and security in separate packages. It adds no web UI and no mobile UI in version 1. IngestController acts as the sole external write path for `POST /internal/audit-events`. AuditAppendController acts as an internal thin facade. The facade delegates to the same AuditAppendService. One service owns all appends.

## Complexity Tracking

> **Fill ONLY if Constitution Check has violations that must be justified**

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| None | No violation exists | No simpler path removes required controls |

## Post-Design Re-Check

Design holds all gates. Research, data model, contracts, and quickstart keep append-only, global idempotency, mutual TLS, redaction, scoped queries, and 95% gates. No violation exists.
