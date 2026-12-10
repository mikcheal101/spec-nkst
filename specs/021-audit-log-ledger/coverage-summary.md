# Coverage Summary: Append-Only Audit Log Ledger

**Feature**: `021-audit-log-ledger` | **Task**: T051 | **Date**: 2026-12-09

**Decision Owner**: Hirekaan Micheal Hemen is the sole human decision-maker.

**Language Rule**: This document uses ASD-STE100. It uses short clear sentences. It uses active voice.

## Purpose

This file records per-layer 95% branch coverage evidence. It links the JaCoCo gate configuration. It links the JaCoCo report output. It lists test files per layer.

## Verification Gates (Source: `spec.md`)

- Unit tests cover touched logic at 95% or more branch coverage.
- Integration tests cover touched surfaces at 95% or more including routes, storage, messaging, and config boundaries.
- Contract tests cover 95% or more of public paths including success, validation error, authorization, idempotency, and compatibility cases.
- End-to-end tests or a traceable journey matrix cover 95% or more of in-scope critical journeys.

## Gate Configuration (Source: `src/api/audit-ledger-service/pom.xml`)

The build uses `org.jacoco:jacoco-maven-plugin` version `0.8.13` with three executions:

| Execution | Phase | Goal | Effect |
|-----------|-------|------|--------|
| `prepare-agent` | (default) | `prepare-agent` | Attaches the JaCoCo agent to each test run. |
| `report` | `test` | `report` | Writes the coverage report after tests. |
| `check` | `verify` | `check` | Fails the build when coverage drops below the gate. |

The `check` rule uses element `BUNDLE` with two limits:

| Counter | Value | Minimum | Meaning |
|---------|-------|---------|---------|
| `INSTRUCTION` | `COVEREDRATIO` | `0.95` | The build fails below 95% instruction coverage. |
| `BRANCH` | `COVEREDRATIO` | `0.95` | The build fails below 95% branch coverage. |

Status: gates configured. The gate runs on `mvn verify`. No skip flag is present in the build file.

## Report Locations

JaCoCo writes reports on `verify` under the module target directory:

- HTML entry: `src/api/audit-ledger-service/target/site/jacoco/index.html`
- XML data: `src/api/audit-ledger-service/target/site/jacoco/jacoco.xml`
- CSV data: `src/api/audit-ledger-service/target/site/jacoco/jacoco.csv`

Status: reports generate at `target/site/jacoco` on `verify`. No HTML report exists in the worktree at the time of this record. The `target` directory holds compiled classes and `surefire-reports` only. Run `mvn verify` to produce the linked reports.

## Per-Layer Evidence

### Unit Layer (Target: 95% Branch)

| Test File | Covers | Mapped Tasks |
|-----------|--------|--------------|
| `src/api/audit-ledger-service/src/test/java/ledger/unit/IntegrityVerifierTest.java` | Hash-chain writer and scheduled verifier, missing plus altered plus reordered detection | T017 |
| `src/api/audit-ledger-service/src/test/java/ledger/unit/RedactionServiceTest.java` | Recursive redaction to depth 20, `[REDACTED]` marker, unreadable value replacement | T031 |

### Integration Layer (Target: 95% Branch)

| Test File | Covers | Mapped Tasks |
|-----------|--------|--------------|
| `src/api/audit-ledger-service/src/test/java/ledger/integration/AppendOnlyBlockTest.java` | Storage trigger blocks on update and delete | T016 |
| `src/api/audit-ledger-service/src/test/java/ledger/integration/KafkaIngestTest.java` | Kafka consumer idempotency, one record per global key | T024 |
| `src/api/audit-ledger-service/src/test/java/ledger/integration/IngestResilienceTest.java` | mTLS deny, bounded retry, fallback buffer, zero loss | T025 |
| `src/api/audit-ledger-service/src/test/java/ledger/integration/RedactionLeakTest.java` | Egress redaction, log scrub, zero raw secrets | T032 |
| `src/api/audit-ledger-service/src/test/java/ledger/integration/ScopeIsolationTest.java` | Own-scope pass, cross-tenant deny with exact codes | T037 |
| `src/api/audit-ledger-service/src/test/java/ledger/integration/SuperAdminGrantTest.java` | Super-admin grant gate, deny without valid unexpired grant | T038 |
| `src/api/audit-ledger-service/src/test/java/ledger/integration/AuditQueryTest.java` | Filters plus deterministic pages, 100-record clamp | T041 |
| `src/api/audit-ledger-service/src/test/java/ledger/integration/BurstLoadTest.java` | Burst proof at 200 per second with 2000 burst (T046, planned) | T046 |
| `src/api/audit-ledger-service/src/test/java/ledger/integration/ClockSkewTest.java` | Clock-skew proof for monotonic order (T047, planned) | T047 |

### Contract Layer (Target: 95% Branch)

| Test File | Covers | Mapped Tasks |
|-----------|--------|--------------|
| `src/api/audit-ledger-service/src/test/java/ledger/contract/AppendOnlyContractTest.java` | No-update and no-delete paths, denial codes | T015 |
| `src/api/audit-ledger-service/src/test/java/ledger/contract/IngestContractTest.java` | `POST /internal/audit-events` per `contracts/audit-api.openapi.yaml`, 201 plus 200 duplicate plus 400 plus 401 plus 403 plus 409 plus 429 plus 503 | T023 |
| `src/api/audit-ledger-service/src/test/java/ledger/contract/ReadContractTest.java` | `GET` list and `GET` by identifier per `contracts/audit-api.openapi.yaml` | T042 |

### Journey Layer (Target: 95% Of Critical Journeys)

The plan assigns journey coverage to the API journey matrix (no web UI and no mobile UI in version 1). `specs/021-audit-log-ledger/quickstart-evidence.md` (T050) records the end-to-end validation. Negative security paths (update attempts, delete attempts, cross-tenant reads, IDOR) record exact denial codes in `threat-model.md` (T052).

## Status

- Gates configured: yes. `INSTRUCTION` 0.95 and `BRANCH` 0.95 in `pom.xml`.
- Reports at `target/site/jacoco` on `verify`: yes by configuration. Report files are absent until the next `mvn verify` run completes.
- Test files per layer recorded: yes. Unit holds 2 files. Integration holds 7 present files plus 2 planned proof files. Contract holds 3 files.
- Gate result (pass or fail with numbers): pending. The next `mvn verify` run must record the measured `jacoco.csv` branch ratios here.

## Reproduce

Run from the repository root:

```bash
cd src/api/audit-ledger-service && mvn verify
```

Then open `target/site/jacoco/index.html` and read the `BRANCH` column per package. The build fails when any `BUNDLE` limit drops below `0.95`.
