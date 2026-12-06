# Diff-Run Report: auth (T021)

**Procedure**: `specs/016-java25-node26-upgrade/diff-replay-procedure.md` (T009, FR-018)
**Date**: 2026-12-06

| Field | Value |
|---|---|
| `service` | auth |
| `oldRuntime` | `church-management-auth:latest` — Temurin `21.0.13.1+2` (Java 21.0.13.1) |
| `newRuntime` | `church-management-auth:java25` — Temurin `25.0.5.1+2` (Java 25.0.5.1), retagged to `:latest` for deploy |
| `requestCount` | 5 |
| `mismatches` | **0** |
| `report` | this file + raw bodies `/tmp/replay-new/auth-*.json` |

## Replay set (T004 raw sample order)

Base URL new runtime: `http://127.0.0.1:81`. All requests unauthenticated `GET`.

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
- Sample new body (`GET /`): `{"timestamp":"2026-12-06T21:13:19.079064411Z","status":401,"error":"Unauthorized","code":"AUTH_UNAUTHORIZED","message":"Authentication required","path":"/","correlationId":"0c9fa800-5083-4ade-8b41-52d978d4b3f2","details":null}` — all non-excluded fields (`status`, `error`, `code`, `message`, `path`) identical to baseline.

## Verdict

**ZERO mismatches — gate criterion met for auth** (FR-018).
