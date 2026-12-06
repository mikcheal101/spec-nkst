# Validation Index: Cross-Stack Flows (T051)

**Date**: 2026-12-06.
**Feature**: `016-java25-node26-upgrade`.
**Task**: T051 per Constitution IV.
**Rule**: Zero behavior change. Any difference is a defect.
**App code changed to make flows pass**: None.

## Backend versions (Java 25 proof)

Live containers report the same runtime (checked 2026-12-06 via `docker exec <svc> java -version`):

| Service | Port | Runtime |
|---|---|---|
| auth (`identity-auth-service`) | 81 | `openjdk 25.0.5.1 LTS, Temurin-25.0.5.1+2` |
| api-service (`identity-api-service`) | 82 | `openjdk 25.0.5.1 LTS, Temurin-25.0.5.1+2` |
| announcement (`identity-announcement-service`) | 83 | `openjdk 25.0.5.1 LTS, Temurin-25.0.5.1+2` |

Images: `church-management-<svc>:java25` retagged to `:latest` (see `backend-verification/image-builds.md`).

## Flow W: web-to-API (PASS)

Method: served web page plus the API call the SPA makes, against real services.
Limit: the served `church-web` image is still the `node:20` build (see `web-parity.md` caveat). The API leg hits Java 25.

Steps:

1. `GET http://127.0.0.1:3000/` returns `200` with `Server: nginx/1.25.5`. The page loads.
2. `GET http://127.0.0.1:82/api/health` with `Origin: http://127.0.0.1:3000` and a desktop Chrome user agent returns `401`.
3. Response body carries `code: AUTH_UNAUTHORIZED` and `message: Authentication required`. Secrets: none present. IDs are redacted here (`correlationId: <uuid>`).
4. Shape matches the T021 diff baseline exactly (see `diff-reports/api-service.md`, 5/5 MATCH, zero mismatches).

Result: **PASS**. The web-to-API boundary denies anonymous calls with the documented code on Java 25.

## Flow M: mobile-to-API (PASS)

Method: Expo client logic path without a device run. No simulator or signing identity exists on this host (see `backend-verification/mobile-verify.log` blockers). The exact request shape from `src/mobile/src/screens/RegistrationScreen.tsx` (`fetch('/api/members/current')`) is replayed over HTTP with a mobile user agent against the same staging API.

Steps:

1. `GET http://127.0.0.1:82/api/members/current` with `User-Agent: Expo/52 CFNetwork (iOS; iPhone)` returns `401`.
2. Response body carries `code: AUTH_UNAUTHORIZED` and `message: Authentication required`. No token or session is issued. IDs are redacted here (`correlationId: <uuid>`).
3. Shape matches the documented denial contract used in `diff-reports/api-service.md`.

Result: **PASS**. The mobile-to-API boundary denies anonymous calls with the documented code on Java 25.

## Observation (not a flow failure)

`POST http://127.0.0.1:81/api/v1/auth/login` with a nonexistent user returns `500` with `code: INTERNAL_ERROR` and no token field. This run did not compare that path against the Java 21 baseline. It is recorded as red-team finding RT-02 in `squad-review.md`.

## Verdict

| Flow | Result |
|---|---|
| W: web-to-API | **PASS** |
| M: mobile-to-API (client-logic replay, no device) | **PASS** |
