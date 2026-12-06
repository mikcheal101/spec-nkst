# Perf Baseline: Old Runtimes (T005)

**Date**: 2026-12-06
**Feature**: `016-java25-node26-upgrade`
**Purpose**: Baseline for FR-020 (no more than 5% regression on any key operation).

## Backend (old runtime: Temurin 21 images `church-management-*:latest`)

- Auth restart-to-healthy: **20s** (measured `docker compose restart auth`, poll 5s until `healthy`).
- API-service and announcement restart-to-healthy: not measured (stack left running; same measurement method applies at T021 comparison time).
- Container start times (UTC): auth 09:49:44, api-service 09:49:44, announcement 09:50:15.
- Unauthenticated read latency (old runtime, `401` responses, single sample each):
  - auth: `/actuator/health` 0.033s, `/actuator/info` 0.025s, `/health` 0.013s, `/api/health` 0.017s, `/` 0.011s.
  - api-service: `/actuator/health` 0.016s, `/actuator/info` 0.011s, `/health` 0.011s, `/api/health` 0.011s, `/` 0.008s.
  - announcement: `/actuator/health` 0.010s, `/actuator/info` 0.008s, `/health` 0.007s, `/api/health` 0.008s, `/` 0.008s.
- Raw response bodies: `specs/016-java25-node26-upgrade/traffic-baseline/<service>-<endpoint>.json`.
- Authenticated traffic capture follows the T009 procedure at T021 time (all endpoints require auth; login is `POST /api/v1/auth/sign-in`).
- Old-code full suites (clean HEAD worktree `/tmp/nkst-old/src/api`, `mvn -B clean verify -Djacoco.skip=true -Dcheckstyle.skip=true -Dspotbugs.skip=true`, gates skipped so pure test time):
  - auth: **197s**, 572 run, 0 failures/errors/skipped (log `/tmp/oldsuite-auth.log`).
  - api-service: **584s**, 957 run, 0 failures/errors/skipped (log `/tmp/oldsuite-api-service.log`).
  - announcement: **32s**, 36 run, 0 failures/errors/skipped (log `/tmp/oldsuite-announcement.log`).

## Web (old runtime: Node.js 20.19.5)

- Production build duration: **24s** (`npm run build` in clean HEAD worktree after `npm ci`, exit 0).
- 4-browser Playwright suite duration: measured at T023 time.

## Mobile (old runtime: Node.js 20.19.5)

- Clean install: **FAILS in ~5s** (`npm ci` exits 1: lockfile out of sync — missing expo-font, ws version mismatch). Post-fix comparison criterion is a successful install.
- Type-check: **4s, exit 2, 21 errors** (`tsc --noEmit`): `useBaptism.ts` duplicate-export redeclarations (TS2323/TS2451/TS2484), `RegistrationScreen.tsx` missing modules `./featureFlags` and `./hooks/useBaptism` (TS2307), bad `navigation.replace` type (TS2339), undeclared `username`/`password`/`selectedChurchId` (TS2304/TS18004). Full list in `/tmp/mobile-tsc-old.log`.
