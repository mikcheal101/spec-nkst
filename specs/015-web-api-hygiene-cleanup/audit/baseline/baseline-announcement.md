# Baseline — announcement service (S1)

**Feature**: `015-web-api-hygiene-cleanup` (task T004) | **Date**: 2026-12-06
**Service path**: `src/api/announcement/` | **Owner**: Backend Senior
**Method**: Read-only scan of `AnnouncementController`, request/response DTOs, `SecurityConfig`, `GlobalExceptionHandler`. No source file changed.
**Inventory reference**: `specs/015-web-api-hygiene-cleanup/audit/backend-inventory.md` §4.1, routes 1–6.
**Live probe target**: `http://127.0.0.1:83` (docker compose stack, 2026-12-06). Caller: E2E fixture admin `090000000001`. No credential or token value appears in this file.

## 1. Convention record (single documented convention for this service)

- **Request validation**: Jakarta `@Valid` on `CreateAnnouncementRequest`. `UpdateAnnouncementRequest` carries no `@Valid` marker (drift note for the audit, not a behavior claim). Validation failure returns `400 VALIDATION_ERROR` with `details.fieldErrors[]` (`field`, `message`).
- **Error body**: `ErrorResponse` record with keys `timestamp, status, error, code, message, path, correlationId, details?`. Every error carries `X-Correlation-ID`.
- **Auth model**: Filter chain requires authentication for every request (`anyRequest().authenticated()`). Method security uses `@perm.has(authentication, 'ANNOUNCEMENTS', 'ACTION')` with actions `VIEW, READ, CREATE, UPDATE, DELETE`.
- **Unauthenticated denial**: `401 AUTH_UNAUTHORIZED`. **Forbidden denial**: `403 AUTHZ_FORBIDDEN`.

## 2. Route baseline

`LIVE` means the status code came from a real HTTP call on 2026-12-06. `STATIC` means the code or shape comes from source only. Base path for all routes: `/api/v1/announcements`.

| # | Controller method | HTTP | Path | Auth | Request shape | Response shape | Success | Errors | Evidence |
|---|-------------------|------|------|------|---------------|----------------|---------|--------|----------|
| 1 | `announcements` | GET | `/api/v1/announcements` | `ANNOUNCEMENTS VIEW` | Pageable (`page, size, sort`) | Spring `Page<AnnouncementResponse>`: `content[{id, title, content, priority, expiresAt}], totalElements, totalPages, ...` (full Spring-Data serialization incl. `pageable`/`sort` nodes) | 200 | 401; 403 | LIVE 200 (empty `content[]`) |
| 2 | `announcement` | GET | `/api/v1/announcements/{id}` | `ANNOUNCEMENTS READ` | None | `AnnouncementResponse`: `id, title, content, priority, expiresAt` | 200 | 401; 403; missing id currently returns 500 (see anomaly A4) | LIVE id 999999 → 500 `INTERNAL_ERROR` |
| 3 | `count` | GET | `/api/v1/announcements/count` | `ANNOUNCEMENTS VIEW` | None | Map `count (int)` | 200 | 401; 403 | LIVE 200 |
| 4 | `createAnnouncement` | POST | `/api/v1/announcements` | `ANNOUNCEMENTS CREATE` | `CreateAnnouncementRequest` (`@Valid`): `title, content, priority, rolesAllowed[], expiresAt` | 201 `AnnouncementResponse` | 400 `VALIDATION_ERROR`; 401; 403 | LIVE `{}` 400 `VALIDATION_ERROR` with `fieldErrors` |
| 5 | `updateAnnouncement` | PUT | `/api/v1/announcements/{id}` | `ANNOUNCEMENTS UPDATE` | `UpdateAnnouncementRequest` (no `@Valid`): `title, content, priority, rolesAllowed[], expiresAt` | 200 `AnnouncementResponse` | 400-class; 401; 403 | STATIC — needs live confirmation in T033 (mutates announcement) |
| 6 | `deleteAnnouncement` | DELETE | `/api/v1/announcements/{id}` | `ANNOUNCEMENTS DELETE` | None | 202 Accepted with body `true` | 401; 403 | STATIC — needs live confirmation in T033 (deletes announcement) |

Cross-cutting live results: no-token `GET /api/v1/announcements` returns 401 `AUTH_UNAUTHORIZED` (LIVE).

## 3. Live anomalies (recorded, not judged)

- **A4**: `GET /api/v1/announcements/999999` returns 500 `INTERNAL_ERROR` ("An unexpected error occurred"), not 404. The service has no `ResourceNotFound`-to-404 mapping on this path (only `ResponseStatusException`, `IllegalArgumentException`, validation, auth, and generic handlers). Future work must reproduce this exact code or record an approved contract change.

## 4. Gaps needing live confirmation in T033

Routes 2 (valid-id case), 5, 6. T033 must create a fixture announcement, probe valid read/update/delete, then remove the fixture, and append results here before any code change, per the F1 extension rule.

## 5. T030–T032 (S1) extension snapshot — 2026-12-06 (appended BEFORE code changes, per F1)

**Controller**: `AnnouncementController` (`/api/v1/announcements`). Auth model unchanged: every request authenticated, `@perm.has(authentication, 'ANNOUNCEMENTS', 'ACTION')` with actions `VIEW, READ, CREATE, UPDATE, DELETE`. No route added, removed, or re-pathed. No auth rule changed.

- **Route 3 `GET /count`**: response Java type changes from `Map<String, Long>` to typed `AnnouncementCountResponse` (`count: Long`). Wire shape unchanged: `{"count": N}` with HTTP 200. Contract decision: proves HYG-CONV-003 without altering observable behavior (FR-010).
- **Route 5 `PUT /{id}`**: request body gains `@Valid` (HYG-CONV-001) and `UpdateAnnouncementRequest.expiresAt` changes `@Future` to `@FutureOrPresent` (HYG-CONV-002). Valid-payload behavior unchanged (200 `AnnouncementResponse`). Invalid-payload behavior changes by contract decision: boundary rejection with `400 VALIDATION_ERROR` plus `details.fieldErrors[]`, matching route 4 and `convention-announcement.json`. `expiresAt` equal to the present instant is now accepted on update, matching create.
- **Route 6 `DELETE /{id}`**: unchanged. `202` with bare body `true` stays. Wrapping it in an object would change the wire shape, so HYG-CONV-003 is recorded as an intentional difference for this route (FR-010).
- **IAE 400 path**: `GlobalExceptionHandler.handleBadRequest` returns a fixed `BAD_REQUEST` message instead of echoing `ex.getMessage()` (HYG-US3-LEAK-010). No `IllegalArgumentException` throw site exists in S1 main sources, so no current valid-path traffic changes shape. Code `BAD_REQUEST` and status 400 unchanged.
- **Anomaly A4**: untouched. `GET /api/v1/announcements/999999` still returns 500 `INTERNAL_ERROR`. T033 must reproduce this exact code.
