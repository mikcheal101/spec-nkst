# Baseline index — Web-API Hygiene Cleanup (T004, F1 resolution)

**Feature**: `015-web-api-hygiene-cleanup` | **Date**: 2026-12-06
**Scope**: All routes of every service under `src/api/`. Services were found by walking `src/api/` directly: `announcement`, `api-service`, `auth`, `modules` (grpc-proto, jwt).
**Method**: Read-only. No file under `src/api/` was changed. Live probes ran against the local docker compose stack on 2026-12-06 with the E2E fixture admin caller. No credential or token value appears in any baseline file.
**Inventory reference**: `specs/015-web-api-hygiene-cleanup/audit/backend-inventory.md` (T003 route numbers 1–85 reused here for traceability).

## 1. Coverage per service

| Service | File | Routes | Controllers | LIVE (code from wire) | STATIC (code from source) | Live confirmation gaps |
|---------|------|--------|-------------|----------------------|---------------------------|------------------------|
| auth (S3) | `baseline-auth.md` | 27 (#7–33) | 12 | 13 route-cases across 9 routes (#7, #8, #9, #10, #12, #15–#20, #28, #30) | 14 routes (#11, #13, #14, #21–#27, #29, #31–#33) + anomaly codes A1, A2, Q1 under investigation | 14 routes — needs live confirmation in T033 |
| api-service (S2) | `baseline-api-service.md` | 52 (#34–#85) | 14 | 22 route-cases across 20 routes | 30 routes | 30 routes — needs live confirmation in T033 |
| announcement (S1) | `baseline-announcement.md` | 6 (#1–#6) | 1 | 4 routes + no-token denial (#1–#4) | 2 routes (#5, #6) + valid-id case of #2 | 3 cases — needs live confirmation in T033 |
| modules (M1, M2) | `baseline-modules.md` | 0 (libraries, no HTTP surface) | 0 | Not applicable | Full static record | None |
| **Total** | — | **85** | **27** | **~37 wire-confirmed cases** | **~48 static cases** | All static cases need live confirmation in T033 |

Mutation policy during probing: valid-path probes for state-changing routes (creates, updates, deletes, credential rotations, config writes, service-token endpoints) were deliberately NOT executed against shared E2E state. Their invalid-shape probes (empty bodies) were executed where side-effect-free. T033 must cover the remaining valid-path cases with isolated fixtures.

## 2. Live anomalies (pre-existing behavior, preserved as baseline)

| ID | Route | Observed | Expected by convention | Status |
|----|-------|----------|------------------------|--------|
| A1 | `GET /api/v1/roles/999999` (auth) | 500 `INTERNAL_ERROR` | 404 | Recorded; reproduce exactly or approve a contract change |
| A2 | `GET /api/v1/system-configurations` (auth) | 500 `INTERNAL_ERROR` | 200 page of configs | Recorded; re-probe with super-admin caller in T033 |
| Q1 | `POST /api/v1/roles` (auth, undefined) | 500 `INTERNAL_ERROR` | 405 | Recorded quirk; generic handler catches method-not-supported |
| A3 | `POST /api/v1/admin/search/reindex` (api-service) | 500 `INTERNAL_ERROR` | 403 for non-super-admin | Recorded; re-probe both caller classes in T033 |
| A4 | `GET /api/v1/announcements/999999` (announcement) | 500 `INTERNAL_ERROR` | 404 | Recorded; no not-found mapping on this path |

## 3. F1 extension rule (mandatory for all later tasks)

Whenever any later audit or implementation task touches additional routes (adds, removes, or changes handler behavior, auth rules, DTOs, or status codes), the discoverer MUST append a baseline snapshot to the matching `baseline-*.md` file BEFORE changing code. The snapshot must state controller, HTTP method, path, auth requirement, request shape reference, response shape reference, and DTO/status mapping, plus live status codes and bodies where the service starts locally. Append-only: never rewrite an existing snapshot; add a dated entry and link it here.

Extension log (append rows below; none yet):

| Date | Task | Route(s) | Baseline file |
|------|------|----------|---------------|
| 2026-12-06 | T030–T032 (S1) | #3 (typed envelope, identical wire shape), #5 (@Valid enforcement + `@FutureOrPresent` contract decision), IAE 400 path (fixed message) | `baseline-announcement.md` §5 |
| 2026-12-06 | T031 (S3) | auth #10 (StepUp typed request/response, identical wire shape), #15 (Me typed response, identical wire shape), #22–#27 (UserGovernance typed request DTOs, explicit invalid-enum mapping preserving current codes), #29 (SystemConfiguration upsert typed DTO, identical 400 shape) | `baseline-auth.md` §5 |
| 2026-12-06 | T031 (S2) | 75 (church-scopes list typed response, identical JSON keys), 76 (church-scopes add typed request; missing-churchId path changes to 400 VALIDATION_ERROR per convention) | `baseline-api-service.md` §5 |
| 2026-12-06 | T032 (S2) | 503 messaging body fixed text; IAE 400 body fixed text; 404/BadRequest echoes kept per FR-010 (pinned vocabulary); log-only redactions on member/promotion/search paths | `baseline-api-service.md` §5 |
