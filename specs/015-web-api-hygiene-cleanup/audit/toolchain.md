# Toolchain Pins and Version Record (T005)

**Feature**: 015-web-api-hygiene-cleanup | **Date**: 2026-12-06 | **Scope**: Node.js pins, Java pins, install state, backend compile
**Method**: Read commands and offline checks only. No source, config, or lock file changed.
**Style**: ASD-STE100. Active voice. One term for one thing.
**Required values**: Node.js 26 LTS primary (24 LTS only where a verified dependency requires it; Node 20 and EOL/non-LTS forbidden). Java 25 LTS.
**Downstream use**: This record feeds the T033/T039 gate verification (lint/typecheck, Semgrep, SCA, secret scans).

## Active runtimes

| Runtime | Observed value | Required value | Status |
|---|---|---|---|
| `node --version` (nvm default, also `/usr/local/bin/node`) | v20.19.5 | 26 LTS (24 LTS only with verified cause) | VIOLATION (V-01) |
| Other Node.js installs present (nvm) | v25.5.0 only (odd release, not LTS) | 26 LTS | VIOLATION (no permitted runtime installed) |
| `npm --version` | 11.19.1 | compatible with Node 26 | NOTE (runs under Node 20) |
| `java --version` (default PATH) | Temurin 23+37 | 25 LTS | VIOLATION (V-08) |
| Maven JVM (`mvn --version`) | Homebrew openjdk 25.0.2, Maven 3.9.11 | 25 LTS | PASS (with note: `JAVA_HOME` is empty; Maven finds JDK 25 by its own path, not by environment pin) |

## Pin status per surface

| Surface | File | Current value | Required value | Status |
|---|---|---|---|---|
| Web Node pin | `src/web/.nvmrc` | absent (no file) | `26` (or `24` with recorded cause) | VIOLATION (V-02) |
| Mobile Node pin | `src/mobile/.nvmrc` | absent (no file) | `26` (or `24` with recorded cause) | VIOLATION (V-02) |
| Root Node pin | `.nvmrc` (repo root) | absent (no file) | `26` | VIOLATION (V-02) |
| Web engines | `src/web/package.json` (`engines` field) | absent (no `engines` field) | pinned Node `>=26` range | VIOLATION (V-03) |
| Mobile engines | `src/mobile/package.json` (`engines` field) | absent (no `engines` field) | pinned Node `>=26` range | VIOLATION (V-03) |
| Web image | `src/web/Dockerfile:1` (`FROM node:20-alpine`) | Node 20 | Node 26 LTS image | VIOLATION (V-04, Node 20 forbidden) |
| Backend build image | `src/api/auth/Dockerfile:4`, `src/api/api-service/Dockerfile:4`, `src/api/announcement/Dockerfile:4` (`maven:3.9-eclipse-temurin-21`) | Java 21 | Java 25 LTS Maven image | VIOLATION (V-05) |
| Backend runtime image | `src/api/auth/Dockerfile:17`, `src/api/api-service/Dockerfile:19` (`eclipse-temurin:21-jre`); `src/api/announcement/Dockerfile:20` (`eclipse-temurin:21-jre`) | Java 21 | Java 25 LTS JRE image | VIOLATION (V-05) |
| Backend compiler target | `src/api/auth/pom.xml:30`, `src/api/api-service/pom.xml:30`, `src/api/announcement/pom.xml:30` (`<java.version>21</java.version>`) | Java 21 | Java 25 | VIOLATION (V-07) |
| Backend framework | `pom.xml` parent (`auth`/`api-service`: 4.0.6; `announcement`: 4.1.0) | Spring Boot 4 | Spring Boot 4 | PASS |
| CI Node pin | `.github/workflows/security.yml:25` (`NODE_VERSION: '22'`) | Node 22 | 26 (24 only with cause) | VIOLATION (V-06) |
| CI Java pin | `.github/workflows/security.yml:24` (`JAVA_VERSION: '21'`) | Java 21 | 25 | VIOLATION (V-06) |

## Violation list (complete)

- **V-01**: Active Node.js is v20.19.5. Required value is 26 LTS. Node 20 is forbidden by the plan constraints. No Node 26 runtime is installed. The only other install (nvm v25.5.0) is a non-LTS odd release and is not permitted.
- **V-02**: `.nvmrc` is absent at repo root, `src/web/`, and `src/mobile/`. Required value is a pinned `26` (or `24` with a recorded verified cause). All three surfaces are unpinned.
- **V-03**: The `engines` field is absent in `src/web/package.json` and `src/mobile/package.json`. Required value is a pinned Node range. Both clients are unpinned.
- **V-04**: `src/web/Dockerfile:1` uses `node:20-alpine`. Required value is a Node 26 LTS image. Node 20 is forbidden.
- **V-05**: All three backend Dockerfiles build on `maven:3.9-eclipse-temurin-21` and run on `eclipse-temurin:21-jre`. Required value is Java 25 LTS for build and runtime images.
- **V-06**: `.github/workflows/security.yml` pins `NODE_VERSION: '22'` and `JAVA_VERSION: '21'`. Required values are Node 26 and Java 25. This is the sole CI workflow file; no other workflow overrides these pins.
- **V-07**: `<java.version>21</java.version>` in `auth`, `api-service`, and `announcement` service POMs. Required value is 25. (Spring Boot 4 parent versions are correct and need no change.)
- **V-08**: Default-PATH `java` is Temurin 23. Required value is 25 LTS. Maven currently compiles on Homebrew openjdk 25.0.2 by its own path while `JAVA_HOME` is empty. The shell default and the build JVM differ; the shell default must move to 25.

## Node 24 exception check

- No verified frontend or Expo build dependency requires Node 24. Expo SDK 57 (`src/mobile`, `expo ~57.0.29`) accepts Node 20.19+; it does not require Node 24. Result: no surface qualifies for the Node 24 exception. Primary pin is 26 everywhere.

## Install state (`npm ci` satisfied, no upgrades)

- **Web** (`src/web/`): `npm install --dry-run --prefer-offline --no-audit --no-fund` reports `up to date`. `node_modules` matches `package-lock.json` (lockfileVersion 3). `npm ci` input is satisfied. No dependency changed.
- **Web warning**: `@axe-core/playwright@4.14.1` requires Node `>=22.12.0`; current Node v20.19.5 triggers `EBADENGINE`. This confirms that Node 20 cannot run the pinned E2E toolchain. It is further cause for V-01.
- **Mobile** (`src/mobile/`): `npm ls` exits 0; the installed tree satisfies `package.json`. `npm ci` (lockfile-exact install) remains the safe command. A fresh re-resolution (`npm install --dry-run`) fails with an `ERESOLVE` peer conflict (`react-native@0.86.3` versus `@expo/cli` peerOptional range). Cause: re-resolution, not the locked graph. Do not run `npm install` or `npm update` on mobile; use `npm ci` only.
- No lock file changed. No dependency upgraded.

## Backend compile (offline, module-scoped, no test suite)

- Command: `mvn -o compile -DskipTests` in `src/api/auth/`. Result: `BUILD SUCCESS`.
- Mode was offline (`-o`) and module-scoped (single service, tests skipped). The full test suite did not run; it belongs to T033/T039.
- Note: compilation ran on JDK 25.0.2 while the POM targets release 21. The build succeeds, but the target remains V-07 until the POM moves to 25.

## Surfaces with no runtime pins (no action)

- `docker-compose.yaml` and `docker-compose.e2e.yaml` pin infrastructure images only (`kafka`, `redis:7-alpine`, `elasticsearch:9.2.8`, `mysql:8.0`). They contain no Node.js or Java runtime pin.
- `deploy/` contains no Node.js or Java image reference.
- Anomaly (not a toolchain violation): repo root holds `package-lock.json` but no `package.json`. No action taken; recorded for the consolidation step.

## Gate impact (D1 context for T033/T039)

- Lint, typecheck, Semgrep, SCA, and secret scans must run under Node 26 and Java 25. Current pins (Node 20/22, Java 21/23) do not meet the gate. T033/T039 must first apply V-01 through V-08 (Dockerfiles, POMs, CI env, `.nvmrc`, `engines`, shell default) and then re-run this record.
- `npm ci` stays valid per client (web: up to date; mobile: lockfile-exact only). No dependency change is part of this task.
