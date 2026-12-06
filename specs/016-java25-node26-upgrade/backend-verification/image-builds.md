# Image Builds: Backend Java 25 (T022)

**Date**: 2026-12-06
**Feature**: `016-java25-node26-upgrade`

## Build commands

```sh
/usr/local/bin/docker build -f src/api/auth/Dockerfile -t church-management-auth:java25 src/api
/usr/local/bin/docker build -f src/api/api-service/Dockerfile -t church-management-api-service:java25 src/api
/usr/local/bin/docker build -f src/api/announcement/Dockerfile -t church-management-announcement:java25 src/api
```

Dockerfiles already pinned (T016–T018): build `maven:3.10.2-eclipse-temurin-25-noble`, runtime `eclipse-temurin:25.0.5.1_2-jre-noble`.

## Results (all exit 0)

| Service | Tag | Build time | Image size | Image ID |
|---|---|---|---|---|
| auth | `church-management-auth:java25` | 62s | 849MB | d8b45ef456fd |
| api-service | `church-management-api-service:java25` | 59s | 993MB | 3dbd0e58e74d |
| announcement | `church-management-announcement:java25` | 26s | 916MB | 7426bf5eaac1 |

Old runtime reference (`:latest` before retag): Temurin `21.0.13.1+2` on all three services.

## Java version inside new images (`docker run --rm --entrypoint java <img> -version`)

All three report:

```text
openjdk version "25.0.5.1" 2026-11-17 LTS
OpenJDK Runtime Environment Temurin-25.0.5.1+2 (build 25.0.5.1+2-LTS)
OpenJDK 64-Bit Server VM Temurin-25.0.5.1+2 (build 25.0.5.1+2-LTS, mixed mode, sharing)
```

## Wiz scan status

- `WIZ_CLIENT_ID` / `WIZ_CLIENT_SECRET` count in env: **0** (presence counted only, values never echoed).
- Credentials absent → scan **NOT_RUN** per `.github/workflows/security.yml` wiz-job precedent (warn + time-bound exception, no fail):

```json
{"status":"NOT_RUN","reason":"WIZ_CLIENT_ID/WIZ_CLIENT_SECRET not configured","owner":"DevSecOps","expiry":"2027-01-31"}
```

- Exception record: `specs/016-java25-node26-upgrade/backend-verification/wiz-exception.json` (written at T021 time alongside this file).
- No deprecated-runtime findings can be asserted until credentials are available; re-run `wizcli docker scan` + `iac scan` when configured.
