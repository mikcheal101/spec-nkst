# Diff-Run Report: api-service (T021)

**Procedure**: `specs/016-java25-node26-upgrade/diff-replay-procedure.md` (T009, FR-018)
**Date**: 2026-12-06

| Field | Value |
|---|---|
| `service` | api-service |
| `oldRuntime` | `church-management-api-service:latest` — Temurin `21.0.13.1+2` (Java 21.0.13.1) |
| `newRuntime` | `church-management-api-service:java25` — Temurin `25.0.5.1+2` (Java 25.0.5.1), retagged to `:latest` for deploy |
| `requestCount` | 5 |
| `mismatches` | **0** |
| `report` | this file + raw bodies `/tmp/replay-new/api-service-*.json` |

## Replay set (T004 raw sample order)

Base URL new runtime: `http://127.0.0.1:82`. All requests unauthenticated `GET`.

| # | Request | Old status | New status | Body comparison |
|---|---|---|---|---|
| 1 | `GET /actuator/health` | 401 | 401 | MATCH (excl `timestamp`, `correlationId`) |
| 2 | `GET /actuator/info` | 401 | 401 | MATCH (excl `timestamp`, `correlationId`) |
| 3 | `GET /health` | 401 | 401 | MATCH (excl `timestamp`, `correlationId`) |
| 4 | `GET /api/health` | 401 | 401 | MATCH (excl `timestamp`, `correlationId`) |
| 5 | `GET /` | 401 | 401 | MATCH (excl `timestamp`, `correlationId`) |

## Exclusions applied (per procedure §5)

- `timestamp`: wall-clock, changes every run — excluded with justification.
- `correlationId`: generated UUID per request — excluded with justification.
- All non-excluded fields (`status`, `error`, `code`, `message`, `path`) identical to baseline; key order differs on some bodies (api-service serializes `code` first) — key order is not a mismatch per procedure §5.2.

## Verdict

**ZERO mismatches — gate criterion met for api-service** (FR-018).
