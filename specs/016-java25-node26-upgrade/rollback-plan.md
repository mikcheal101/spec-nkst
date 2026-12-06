# Rollback Plan: Java 25 and Node.js 26 LTS Runtime Upgrade

**Date**: 2026-12-06
**Feature**: `016-java25-node26-upgrade`
**Sources**: `plan.md`, `research.md` R-11, `tasks.md`, `contracts/verification-gates.contract.md`

## General Rules

1. Do each phase in order.
2. Start US1 first.
3. Start US2 and US3 only after Gate G-A passes.
4. Start US4 only after Gate G-B passes.
5. Start US5 only after Gate G-C passes.
6. If a gate fails, stop work.
7. Roll back the failed phase first.
8. Do not start the next phase until restore proof passes.
9. This rule follows FR-014 and R-11.
10. No data migration exists.
11. Rollback restores code and images only.
12. No database action is necessary.
13. No message-queue action is necessary.
14. Record each rollback in the validation index.

## Phase A: Backend Services on Java 25 (US1)

**Scope**: `src/api/api-service/pom.xml`, `src/api/auth/pom.xml`, `src/api/announcement/pom.xml`, `src/api/api-service/.mvn/wrapper/maven-wrapper.properties`, `src/api/auth/.mvn/wrapper/maven-wrapper.properties`, `src/api/announcement/.mvn/wrapper/maven-wrapper.properties`, `src/api/modules/jwt/mikkytrionze-jwt-security-starter/pom.xml`, `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml`, `src/api/api-service/Dockerfile`, `src/api/auth/Dockerfile`, `src/api/announcement/Dockerfile`.

### Trigger

1. Gate G-A fails.
2. A failure is one or more of these events.
3. Backend build fails on Java 25.
4. A unit, integration, or contract test fails.
5. Coverage in a required layer is below 95 percent.
6. Checkstyle, SpotBugs, Semgrep, SCA, or a secret scan fails.
7. The diff-run report shows one or more mismatches.
8. Perf comparison shows more than 5 percent regression without owner approval.
9. Wiz container scan shows a deprecated runtime finding.

### Ordered Restore Steps

1. Revert all Phase A code edits to the last verified state.
2. Set `java.version` back to `21` in the three service poms.
3. Set compiler source and target back to `21` in the two module poms.
4. Set the Maven wrapper `distributionUrl` back to `apache-maven-3.9.16`.
5. Restore JaCoCo entries to the pre-upgrade values.
6. Restore any Java API fix in `src/api/` to the pre-upgrade code.
7. Restore each Dockerfile build image to the pre-upgrade Maven Java 21 image.
8. Restore each Dockerfile runtime image to the pre-upgrade Temurin 21 image.
9. Remove Phase A backend images with tag Java 25 from the registry staging area.
10. Restore backend image references to the last verified Java 21 image digests.
11. Restore deployment manifests that reference backend images to the last verified state.
12. Confirm that no data migration ran.
13. Confirm that MySQL, MongoDB, Redis, and Kafka need no restore.

### Restore Proof

1. Re-run full Gate G-A on the restored tree.
2. Build each service on Java 21.
3. Run unit, integration, and contract suites.
4. Confirm zero test failures.
5. Confirm coverage is at or above 95 percent per required layer.
6. Re-run Checkstyle, SpotBugs, Semgrep, SCA, and secret scans.
7. Confirm all scans pass.
8. Re-run the diff replay per `diff-replay-procedure.md`.
9. Confirm behavior matches the T004 baseline.
10. Re-run the Wiz container scan.
11. Confirm zero deprecated runtime findings.
12. Do not start Phase B until all steps pass.

## Phase B: Web and Mobile on Node.js 26 (US2 plus US3)

**Scope**: `src/web/.nvmrc`, `src/web/package.json`, `src/web/Dockerfile`, `src/mobile/.nvmrc`, `src/mobile/package.json`, `src/mobile/package-lock.json`, `src/mobile/src/hooks/useBaptism.ts`, `src/mobile/src/screens/RegistrationScreen.tsx`, `src/mobile` TypeScript and ESLint configs (pin edits only).

### Trigger

1. Gate G-B fails.
2. A failure is one or more of these events.
3. Web clean install or production build fails on Node.js 26.14.0.
4. A web unit test fails.
5. A 4-browser Playwright test fails.
6. An axe-core check against WCAG 2.1 AA fails.
7. Mobile clean install shows a dependency error.
8. Mobile type check, lint, unit, or iOS plus Android check fails.
9. ESLint, Semgrep, SCA, or a secret scan fails for web or mobile.
10. Wiz scan on the web image or IaC shows a deprecated runtime finding.
11. A critical journey or screen differs from baseline.

### Ordered Restore Steps

1. Revert all Phase B code edits to the last verified state.
2. Delete `src/web/.nvmrc` if it did not exist before the upgrade.
3. If it existed, restore its pre-upgrade content.
4. Restore `src/web/package.json` engines to the pre-upgrade Node.js values.
5. Restore `src/web/Dockerfile` build image to `node:20`.
6. Remove the Node.js 26 smoke test from the web Dockerfile.
7. Delete `src/mobile/.nvmrc` if it did not exist before the upgrade.
8. If it existed, restore its pre-upgrade content.
9. Restore `src/mobile/package.json` engines and dependency pins to the pre-upgrade set.
10. Restore `src/mobile/package-lock.json` to the pre-upgrade file.
11. Restore `src/mobile/src/hooks/useBaptism.ts` to the pre-upgrade file.
12. Restore `src/mobile/src/screens/RegistrationScreen.tsx` to the pre-upgrade file.
13. Restore mobile TypeScript and ESLint configs to the pre-upgrade pins.
14. Remove Phase B web images built on `node:26.14.0-alpine` from the registry staging area.
15. Restore web image references to the last verified `node:20` image digests.
16. Restore Helm web image tags to the last verified state.
17. Keep Phase A backend code unchanged.
18. Confirm that no data migration ran.

### Restore Proof

1. Re-run full Gate G-B on the restored tree.
2. Run web clean install and production build on the restored runtime.
3. Run web unit tests.
4. Run the 4-browser Playwright suite.
5. Run axe-core checks against WCAG 2.1 AA.
6. Confirm contrast meets AA.
7. Confirm focus indicators are visible.
8. Run mobile clean install.
9. Confirm zero dependency errors.
10. Run mobile strict type check, ESLint, unit tests, and iOS plus Android checks.
11. Re-run Semgrep, SCA, and secret scans for web and mobile.
12. Confirm all scans pass.
13. Compare critical journeys and screens against `web-baseline.md`.
14. Confirm zero visual or behavioral difference.
15. Do not start Phase C until all steps pass.

## Phase C: Delivery Pipelines on Supported Runtimes (US4)

**Scope**: `.github/workflows/security.yml`, `deploy/helm/church-platform/values.yaml`, `deploy/helm/church-platform/values-production.yaml`, local developer environment files recorded in `pin-registry.md` (version-manager configs, dev containers).

### Trigger

1. Gate G-C fails.
2. A failure is one or more of these events.
3. The full pipeline is not green on the feature branch.
4. A job log does not show the exact pinned runtime.
5. Repository search for forbidden references returns one or more matches.
6. Forbidden references are `node:20`, Node.js 20 or 22, and Java 17 or 21.
7. Wiz container or IaC scan reports a deprecated runtime finding.

### Ordered Restore Steps

1. Revert all Phase C code edits to the last verified state.
2. Set `JAVA_VERSION` back to the pre-upgrade value in `.github/workflows/security.yml`.
3. Set `NODE_VERSION` back to the pre-upgrade value in `.github/workflows/security.yml`.
4. Restore Helm web image tags in `values.yaml` to the last verified state.
5. Restore Helm web image tags in `values-production.yaml` to the last verified state.
6. Restore each local environment file to the last verified pins.
7. Keep Phase A backend pins unchanged.
8. Keep Phase B web and mobile pins unchanged.
9. Confirm that no data migration ran.

### Restore Proof

1. Re-run full Gate G-C on the restored tree.
2. Run the full pipeline on the feature branch.
3. Confirm the pipeline is green.
4. Check each job log.
5. Confirm each log shows the last verified runtime.
6. Run the repository-wide forbidden-reference search.
7. Confirm zero matches for `node:20`, Node.js 20 or 22, and Java 17 or 21.
8. Re-run Wiz container and IaC scans.
9. Confirm zero deprecated runtime findings.
10. Do not start US5 ledger closure until all steps pass.
