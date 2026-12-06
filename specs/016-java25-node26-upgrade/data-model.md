# Data Model: Java 25 and Node.js 26 LTS Runtime Upgrade

**Date**: 2026-12-06
**Feature**: `016-java25-node26-upgrade`

This feature changes no product data. The entities below are governance and verification records. They track the upgrade, not user data.

## Entity 1: Runtime Pin

One declared runtime version in one surface.

- **Fields**:
  - `surface`: File path plus location in file (for example `src/web/Dockerfile`, build stage).
  - `kind`: `java` or `node`.
  - `current`: Current version string (for example `21`, `20-alpine`, `22`).
  - `target`: Exact target string (for example `25.0.5.1_2-jre-noble`, `26.14.0`).
  - `form`: Always `exact`. Ranges are forbidden.
- **Validation rules**:
  - `target` MUST be a fixed version. No `^`, `~`, `>=`, or floating tags.
  - One `target` per runtime kind across all surfaces. Java uses one Temurin build. Node.js uses one Node.js version.
- **State transitions**: `recorded` → `applied` → `verified` (scan plus build proof) → `closed`.
- **Relationships**: Each Exception-Ledger Item links to one or more Runtime Pins as its fix.

## Entity 2: Pin Surface Registry

The complete list of files that declare a runtime.

- **Fields**:
  - `surface`: File path.
  - `surfaceType`: `pom`, `dockerfile`, `nvmrc`, `engines`, `workflow`, `iac`, `local-env`.
  - `status`: `pending`, `updated`, `verified`.
- **Validation rules**: The registry MUST cover every surface in FR-005, FR-006, FR-010, FR-011, and FR-019. A zero-match search for forbidden references MUST confirm completeness.
- **State transitions**: `pending` → `updated` (edit applied) → `verified` (gate proof recorded).

## Entity 3: Exception-Ledger Item

A deferred governance finding with closure evidence.

- **Fields**:
  - `id`: `V-01` through `V-08`.
  - `owner`: Hirekaan Micheal Hemen.
  - `expiry`: 2026-12-20.
  - `state`: `open` or `closed`.
  - `evidence`: Links to Verification Evidence records.
- **Validation rules**: `state` changes to `closed` only when linked evidence proves the fix and the closure date precedes expiry.
- **State transitions**: `open` → `closed`. No reopen path in this feature.

## Entity 4: Verification Evidence

One retained artifact that proves one gate passed.

- **Fields**:
  - `gate`: Unit, integration, contract, E2E, lint, typecheck, SAST, SCA, secret scan, Wiz container, Wiz IaC, diff run, perf parity, install check.
  - `phase`: `A-backend`, `B-clients`, `C-pipelines`, or `final`.
  - `artifact`: Link to the report, log, or scan output.
  - `result`: `pass` or `fail`.
  - `date`: Collection date.
- **Validation rules**: Every required gate in FR-012 and FR-013 MUST have one `pass` record per phase it covers. Coverage records MUST show >= 95% per required layer.
- **Relationships**: Evidence records link to Runtime Pins (what was verified) and to Exception-Ledger Items (why closure is valid).

## Entity 5: Diff-Run Report

The behavior-parity proof for backend services.

- **Fields**:
  - `service`: Service name.
  - `oldRuntime`: Old runtime tag.
  - `newRuntime`: New runtime tag.
  - `requestCount`: Number of replayed requests.
  - `mismatches`: Number of response differences. MUST be zero.
  - `report`: Link to the stored diff output.
- **Validation rules**: `mismatches` MUST equal zero. Any mismatch is a defect per FR-018 and blocks the phase gate.

## Entity 6: Perf Baseline Comparison

The lightweight performance parity proof.

- **Fields**:
  - `operation`: Key operation name.
  - `oldMetric`: Measured value on the old runtime.
  - `newMetric`: Measured value on the new runtime.
  - `verdict`: `within-threshold` (at most 5% delta on the operation) or `regression`.
- **Validation rules**: `regression` blocks the phase gate until resolved or recorded as an approved exception.

## Entity 7: Rollback Plan

The ordered restore procedure per phase.

- **Fields**:
  - `phase`: The phase it covers.
  - `trigger`: The failure condition that starts rollback.
  - `steps`: Ordered restore steps (code revert, image restore, manifest restore).
  - `restoreProof`: Evidence that the restored state passes its gate.
- **Validation rules**: Restore MUST return every touched surface to the last verified state. `restoreProof` MUST exist before the next phase starts.
