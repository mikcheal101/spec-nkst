# Quickstart: Validate the Runtime Upgrade

**Date**: 2026-12-06
**Feature**: `016-java25-node26-upgrade`

This guide proves the upgrade works end to end. Run the phases in order. Stop at the first failure and roll back that phase.

## Prerequisites

- Docker with build support.
- Java 25 Temurin toolchain for local backend checks (or use the pinned Maven image).
- Node.js 26.14.0 active (`nvm use 26.14.0` after the new `.nvmrc` lands).
- Access to CI logs and Wiz scan reports.

## Phase A: Backend

1. Update poms: set `java.version` to `25` in `src/api/api-service/pom.xml`, `src/api/auth/pom.xml`, `src/api/announcement/pom.xml`. Set compiler source/target to `25` in `src/api/modules/jwt/mikkytrionze-jwt-security-starter/pom.xml` and `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml`. Unify JaCoCo to `0.8.13`.
2. Update Dockerfiles: set build image to `maven:3.10.2-eclipse-temurin-25-noble` and runtime image to `eclipse-temurin:25.0.5.1_2-jre-noble` in all three service Dockerfiles.
3. Run for each service: build, unit tests, integration tests, contract tests, Checkstyle, SpotBugs. Fix removed-API usages with supported replacements only.
4. Record traffic on old-runtime staging. Replay against new-runtime staging. Confirm zero mismatches.
5. Benchmark key operations old versus new: backend service startup time, highest-traffic read request latency, full test-suite duration. Confirm no more than 5% regression on any operation.
6. Build images. Run Wiz container scan. Confirm zero deprecated runtime findings.
7. **Expected**: Gate G-A passes. Evidence stored per the data model.

## Phase B: Web plus Mobile

1. Add `.nvmrc` with `26.14.0` in `src/web/` and `src/mobile/`. Set engines to `{"node": "26.14.0", "npm": "11.21.3"}` in both `package.json` files.
2. Update `src/web/Dockerfile` build image to `node:26.14.0-alpine`. Add the smoke test for `node --version`.
3. Update Helm values and any IaC Node.js image references to the pinned tag.
4. Web: run clean install, production build, unit tests, 4-browser Playwright suite, axe-core checks against WCAG 2.1 AA.
5. Mobile: align `expo`, `@expo/cli`, `react-native`, `@types/react` to one compatible set. Regenerate `package-lock.json`. Run clean install until zero errors.
6. Mobile: fix `useBaptism.ts` duplicate exports and `RegistrationScreen.tsx` missing modules plus undefined names with minimal edits. Run type check, lint, unit, iOS plus Android checks.
7. **Expected**: Gate G-B passes. No journey or screen behaves differently.

## Phase C: CI Workflows

1. Set `JAVA_VERSION` to the exact Temurin build and `NODE_VERSION` to `26.14.0` in `.github/workflows/security.yml` env block.
2. Add local environment files (version-manager configs, dev containers) with the same exact pins.
3. Search the repository for forbidden references (`node:20`, Node.js 20/22, Java 17/21). Confirm zero matches.
4. Run the full pipeline. Confirm every job log shows the pinned runtime.
5. Run Wiz container plus IaC scans. Confirm zero deprecated runtime findings.
6. **Expected**: Gate G-C passes.

## Final Closure

1. Link all gate evidence to ledger items V-01 through V-08.
2. Mark each item closed with a closure date before 2026-12-20.
3. Record owner approval.
4. **Expected**: Gate G-F passes.
