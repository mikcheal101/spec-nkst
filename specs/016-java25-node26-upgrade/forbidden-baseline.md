# Forbidden-Reference Baseline — T007

**Date**: 2026-12-06
**Branch**: `016-java25-node26-upgrade`
**Feature**: `016-java25-node26-upgrade`
**Scope**: Pre-upgrade baseline. T039 and T046 repeat this search. They must return zero matches.

## Method

Run each command from the repository root. Do not change any file.

```bash
grep -rn --exclude-dir=node_modules --exclude-dir=target --exclude-dir=dist --exclude-dir=build --exclude-dir=.git "node:20" src/api src/web src/mobile .github/workflows deploy | grep -v "package-lock.json"
grep -rn --exclude-dir=node_modules "NODE_VERSION" src/api src/web src/mobile .github/workflows deploy
grep -rn --exclude-dir=node_modules --exclude-dir=target "JAVA_VERSION" src/api src/web src/mobile .github/workflows deploy
grep -rni --exclude-dir=node_modules --exclude-dir=target --exclude-dir=.git "temurin-21\|temurin-23\|temurin:21\|temurin:23\|eclipse-temurin:21\|eclipse-temurin:23" src/api src/web src/mobile .github/workflows deploy
grep -rn --exclude-dir=node_modules --exclude-dir=target "java.version\|maven.compiler.source\|maven.compiler.target\|<source>21\|<target>21" src/api
grep -rn "distributionUrl" src/api/api-service/.mvn/wrapper/maven-wrapper.properties src/api/auth/.mvn/wrapper/maven-wrapper.properties src/api/announcement/.mvn/wrapper/maven-wrapper.properties
ls src/web/.nvmrc src/mobile/.nvmrc; grep -rn '"engines"' src/web/package.json src/mobile/package.json
grep -rni --exclude-dir=node_modules "node:20\|node:22\|temurin" deploy/
grep -rn --exclude-dir=node_modules --exclude-dir=.git "temurin-23" .
```

## Scope and exclusions

Search only live pin surfaces: `src/api`, `src/web`, `src/mobile`, `.github/workflows`, `deploy/`, Dockerfiles, `package.json`, `.nvmrc`.
Exclude `node_modules`, `target/`, `dist/`, `build/`, `.git`, and generated lockfile internals.
Exclude historical specs of other features. They describe the same pins but they are not live references.
Exclude transitive `engines` ranges inside `package-lock.json`. They belong to third-party packages. They are not repo pins.
Exclude IDE files (`.idea/`, `.settings/`). They are not build inputs.

## Category 1 — Node.js 20 image reference (1 match)

| File | Line | Matched string |
|------|------|----------------|
| `src/web/Dockerfile` | 1 | `FROM node:20-alpine AS build` |

## Category 2 — CI workflow runtime pins (2 definitions plus 5 passthrough usages)

The two `env` definitions are the violations. The five `setup-java` and `setup-node` steps resolve to the same pins through `env`. Record all seven lines.

| File | Line | Matched string |
|------|------|----------------|
| `.github/workflows/security.yml` | 24 | `JAVA_VERSION: '21'` |
| `.github/workflows/security.yml` | 25 | `NODE_VERSION: '22'` |
| `.github/workflows/security.yml` | 104 | `node-version: ${{ env.NODE_VERSION }}` |
| `.github/workflows/security.yml` | 129 | `java-version: ${{ env.JAVA_VERSION }}` |
| `.github/workflows/security.yml` | 207 | `java-version: ${{ env.JAVA_VERSION }}` |
| `.github/workflows/security.yml` | 237 | `node-version: ${{ env.NODE_VERSION }}` |
| `.github/workflows/security.yml` | 282 | `node-version: ${{ env.NODE_VERSION }}` |

## Category 3 — Java 21 Temurin Docker images (6 matches)

| File | Line | Matched string |
|------|------|----------------|
| `src/api/api-service/Dockerfile` | 4 | `FROM maven:3.9-eclipse-temurin-21 AS build` |
| `src/api/api-service/Dockerfile` | 19 | `FROM eclipse-temurin:21-jre AS runtime` |
| `src/api/auth/Dockerfile` | 4 | `FROM maven:3.9-eclipse-temurin-21 AS build` |
| `src/api/auth/Dockerfile` | 17 | `FROM eclipse-temurin:21-jre AS runtime` |
| `src/api/announcement/Dockerfile` | 4 | `FROM maven:3.9-eclipse-temurin-21 AS build` |
| `src/api/announcement/Dockerfile` | 19 | `FROM eclipse-temurin:21-jre AS runtime` |

## Category 4 — Java 21 Maven compiler pins (9 matches)

| File | Line | Matched string |
|------|------|----------------|
| `src/api/api-service/pom.xml` | 30 | `<java.version>21</java.version>` |
| `src/api/auth/pom.xml` | 30 | `<java.version>21</java.version>` |
| `src/api/announcement/pom.xml` | 30 | `<java.version>21</java.version>` |
| `src/api/modules/jwt/mikkytrionze-jwt-security-starter/pom.xml` | 19 | `<maven.compiler.source>21</maven.compiler.source>` |
| `src/api/modules/jwt/mikkytrionze-jwt-security-starter/pom.xml` | 20 | `<maven.compiler.target>21</maven.compiler.target>` |
| `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml` | 15 | `<maven.compiler.source>21</maven.compiler.source>` |
| `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml` | 16 | `<maven.compiler.target>21</maven.compiler.target>` |
| `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml` | 78 | `<source>21</source>` |
| `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml` | 79 | `<target>21</target>` |

## Associated pre-upgrade pins (not forbidden strings, recorded for context)

These lines contain no forbidden Java 17/21 string. They are the pre-upgrade values that T010–T012 replace. Do not count them in the forbidden total.

| File | Line | Matched string |
|------|------|----------------|
| `src/api/api-service/.mvn/wrapper/maven-wrapper.properties` | 3 | `distributionUrl=https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.16/apache-maven-3.9.16-bin.zip` |
| `src/api/auth/.mvn/wrapper/maven-wrapper.properties` | 3 | `distributionUrl=https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.16/apache-maven-3.9.16-bin.zip` |
| `src/api/announcement/.mvn/wrapper/maven-wrapper.properties` | 3 | `distributionUrl=https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.16/apache-maven-3.9.16-bin.zip` |

Missing pins (zero forbidden engine strings, absence is itself a gap that T024–T025 and T031–T032 close):

- `src/web/.nvmrc` does not exist.
- `src/mobile/.nvmrc` does not exist.
- `src/web/package.json` has no `engines` field.
- `src/mobile/package.json` has no `engines` field.

## Clean surfaces (0 matches)

- `deploy/`: no `node:20`, `node:22`, `temurin`, or Java 17/21 image reference. Helm web and service tags are version `1.0.0` application tags. They are not runtime pins.
- `src/web/package.json` and `src/mobile/package.json` scripts use the word `node` only as a command runner (for example `node scripts/playwright-browsers.mjs`). They contain no `node:20` tag and no `engines` pin.
- No Java 17 string occurs in any pom, Dockerfile, wrapper property, or workflow.

## Informational only (not violations, not counted)

- `temurin-23` occurs only in `specs/011-member-onboarding-hardening/coverage-baseline.md:13,15` as a local developer `JAVA_HOME` example, and in `src/api/api-service/target/surefire-reports/` build output. The local Temurin 23 toolchain is a developer environment only. It is not a repo pin.
- Java 17 occurs only in IDE files: `src/api/auth/.idea/compiler.xml:23` (`target="17"`) and `src/api/modules/jwt/mikkytrionze-jwt-security-starter/.settings/org.eclipse.jdt.core.prefs:3,10` (`targetPlatform=17`, `source=17`). These files are not build inputs.
- Version-like `21` numbers in poms that are not Java pins (for example Checkstyle `10.21.4`, `datasource-micrometer` coordinates, `2.21.2` plugin versions) are not matches.
- `package-lock.json` transitive `engines` ranges (for example `"node": "^20.19.0 || ^22.12.0 || >=24.0.0"`) belong to third-party packages. They are excluded per the scope rule.
- Historical spec mentions of `node:20`, Node 20/22, and Java 21 (specs `014`, `015`, `016` planning docs, `010`, `007`, `013`) describe the same pins. They are not live references.

## Totals

| Count | Value |
|-------|-------|
| Forbidden-string matches in live surfaces | **18** |
| Workflow passthrough usages that resolve to the same old pins | 5 |
| Total lines that reference old runtimes (18 + 5) | **23** |
| Files with forbidden strings | **10** |
| Breakdown | Category 1: 1; Category 2 definitions: 2; Category 3: 6; Category 4: 9 |

Top 3 files by match count (inclusive of passthrough usages):

1. `.github/workflows/security.yml` — 7 lines (2 definitions plus 5 passthrough usages).
2. `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml` — 4 lines.
3. Four files tied at 2 lines each: `src/api/modules/jwt/mikkytrionze-jwt-security-starter/pom.xml`, `src/api/api-service/Dockerfile`, `src/api/auth/Dockerfile`, `src/api/announcement/Dockerfile`.

## Expected post-upgrade state

T039 and T046 must return zero matches for `node:20`, `NODE_VERSION` 20/22, Node.js 20/22 engines, Java 17/21 in poms/Dockerfiles/wrapper properties/workflows, `temurin-21`, and `java.version` 21. `temurin-23` remains informational only.
