# Pin Surface Registry — Java 25 and Node.js 26 Upgrade

**Date**: 2026-12-06
**Feature**: `016-java25-node26-upgrade`
**Source of truth**: `contracts/runtime-pins.contract.md`
**Status convention**: Every row starts at `pending`. Workers set rows to `done` only with linked evidence.

This registry lists every file that carries a runtime pin. Implementation MUST update every row to its target value. Any deviation is a defect.

## Legend

- `surface`: repository-relative file path.
- `surfaceType`: `pom` (Maven build files and wrapper properties), `dockerfile`, `nvmrc`, `engines` (the `engines` field inside a `package.json` file), `workflow`, `iac`, `local-env`.
- Wrapper properties use type `pom` because they govern the Maven build.
- `current`: value observed in the repository on 2026-12-06.
- `target`: exact value required by the pin contract.
- `status`: `pending` for all rows at creation.

## Backend — Java 25 LTS (Temurin 25.0.5.1+2)

| surface | surfaceType | current | target | status |
|---|---|---|---|---|
| `src/api/api-service/pom.xml` | pom | `java.version` = `21` | `java.version` = `25` | pending |
| `src/api/auth/pom.xml` | pom | `java.version` = `21` | `java.version` = `25` | pending |
| `src/api/announcement/pom.xml` | pom | `java.version` = `21` | `java.version` = `25` | pending |
| `src/api/modules/jwt/mikkytrionze-jwt-security-starter/pom.xml` | pom | `maven.compiler.source/target` = `21` | `maven.compiler.source/target` = `25` | pending |
| `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml` | pom | `maven.compiler.source/target` = `21` | `maven.compiler.source/target` = `25` | pending |
| `src/api/api-service/.mvn/wrapper/maven-wrapper.properties` | pom | `distributionUrl` = `apache-maven-3.9.16` | `distributionUrl` = `apache-maven-3.10.2` | pending |
| `src/api/auth/.mvn/wrapper/maven-wrapper.properties` | pom | `distributionUrl` = `apache-maven-3.9.16` | `distributionUrl` = `apache-maven-3.10.2` | pending |
| `src/api/announcement/.mvn/wrapper/maven-wrapper.properties` | pom | `distributionUrl` = `apache-maven-3.9.16` | `distributionUrl` = `apache-maven-3.10.2` | pending |
| `src/api/api-service/Dockerfile` | dockerfile | build `maven:3.9-eclipse-temurin-21`, runtime `eclipse-temurin:21-jre` | build `maven:3.10.2-eclipse-temurin-25-noble`, runtime `eclipse-temurin:25.0.5.1_2-jre-noble` | pending |
| `src/api/auth/Dockerfile` | dockerfile | build `maven:3.9-eclipse-temurin-21`, runtime `eclipse-temurin:21-jre` | build `maven:3.10.2-eclipse-temurin-25-noble`, runtime `eclipse-temurin:25.0.5.1_2-jre-noble` | pending |
| `src/api/announcement/Dockerfile` | dockerfile | build `maven:3.9-eclipse-temurin-21`, runtime `eclipse-temurin:21-jre` | build `maven:3.10.2-eclipse-temurin-25-noble`, runtime `eclipse-temurin:25.0.5.1_2-jre-noble` | pending |

## Clients — Node.js 26.14.0 and npm 11.21.3

| surface | surfaceType | current | target | status |
|---|---|---|---|---|
| `src/web/Dockerfile` | dockerfile | build `node:20-alpine` | build `node:26.14.0-alpine` | pending |
| `src/web/.nvmrc` | nvmrc | file does not exist | content `26.14.0` | pending |
| `src/web/package.json` | engines | no `engines` field | `engines` = `{"node": "26.14.0", "npm": "11.21.3"}` | pending |
| `src/mobile/.nvmrc` | nvmrc | file does not exist | content `26.14.0` | pending |
| `src/mobile/package.json` | engines | no `engines` field | `engines` = `{"node": "26.14.0", "npm": "11.21.3"}` | pending |

## Pipeline — CI workflow pins

| surface | surfaceType | current | target | status |
|---|---|---|---|---|
| `.github/workflows/security.yml` | workflow | `JAVA_VERSION` = `21`, `NODE_VERSION` = `22` | `JAVA_VERSION` = exact Temurin 25.0.5.1 build, `NODE_VERSION` = `26.14.0` | pending |

## IaC — Helm chart values

| surface | surfaceType | current | target | status |
|---|---|---|---|---|
| `deploy/helm/church-platform/values.yaml` | iac | app image tags `1.0.0`, digest empty | app image tags built from Java 25 and Node.js 26.14.0 sources | pending |
| `deploy/helm/church-platform/values-dev.yaml` | iac | inherits `1.0.0` app tags from `values.yaml` | app image tags built from Java 25 and Node.js 26.14.0 sources | pending |
| `deploy/helm/church-platform/values-staging.yaml` | iac | inherits `1.0.0` app tags from `values.yaml` | app image tags built from Java 25 and Node.js 26.14.0 sources | pending |
| `deploy/helm/church-platform/values-production.yaml` | iac | app image tags `1.0.0` with placeholder digest | app image tags built from Java 25 and Node.js 26.14.0 sources plus release digest | pending |
| `deploy/helm/church-platform/values-local.yaml` | iac | app image tags `latest` (floating) | app image tags built from Java 25 and Node.js 26.14.0 sources | pending |

## Local environment files

| surface | surfaceType | current | target | status |
|---|---|---|---|---|
| `.env.example` | local-env | present; records no runtime pin | add exact-pin entries for Java 25.0.5.1 and Node.js 26.14.0 | pending |
| `.env` | local-env | present; content not recorded (holds secrets) | use exact pins where this file selects a toolchain | pending |
| `src/web/.env.development` | local-env | present; records no runtime pin | add exact-pin entries for Node.js 26.14.0 | pending |
| `src/web/.env.test` | local-env | present; records no runtime pin | add exact-pin entries for Node.js 26.14.0 | pending |
| `src/web/.env.e2e` | local-env | present; content not recorded (holds generated credentials) | use exact pins where this file selects a toolchain | pending |
| `src/web/.env.e2e.example` | local-env | present; records no runtime pin | add exact-pin entries for Node.js 26.14.0 | pending |

## Surfaces verified missing

The following scoped surfaces do not exist in the repository. Workers MUST create them with the target values above.

- `src/web/.nvmrc` (no `.nvmrc` file exists anywhere in the repository).
- `src/mobile/.nvmrc` (no `.nvmrc` file exists anywhere in the repository).
- No `engines` field exists in `src/web/package.json` or `src/mobile/package.json`.
- No version-manager configs (`.sdkmanrc`, `.tool-versions`) and no dev containers (`.devcontainer/`) exist. T038 MUST add them and record them here.

## Out of scope notes

- `src/web/package-lock.json` and `src/mobile/package-lock.json` pin dependency versions, not runtimes. They stay in scope for the mobile conflict fix only.
- `src/mobile` has no `Dockerfile`. No container surface exists for mobile.
- `deploy/helm/church-platform/values-dev.yaml` and `values-staging.yaml` override only registry, pull policy, ingress, and secrets. They inherit app image tags from `values.yaml`.

## Verification method

- Glob confirmed all 5 `pom.xml` files, all 3 wrapper properties files, all 4 `Dockerfile` files, `security.yml`, all 5 Helm values files, and all 6 local env files.
- Grep confirmed current Java values (`21`), current images (`maven:3.9-eclipse-temurin-21`, `eclipse-temurin:21-jre`, `node:20-alpine`, `JAVA_VERSION 21`, `NODE_VERSION 22`), absent `engines` fields, and absent `.nvmrc` files.
- No file was modified during verification. This registry is the only file this task creates.
