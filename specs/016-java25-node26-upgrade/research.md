# Research: Java 25 and Node.js 26 LTS Runtime Upgrade

**Date**: 2026-12-06
**Feature**: `016-java25-node26-upgrade`
**Method**: Direct repository inspection plus vendor source checks. No open items remain.

## R-01 Exact Java pin: Temurin 25.0.5.1 (build 25.0.5+8)

- **Decision**: Pin Java to Eclipse Temurin `25.0.5.1+2` (upstream build `25.0.5+8`). Use image `eclipse-temurin:25.0.5.1_2-jre-noble` for service runtimes. Use image `maven:3.10.2-eclipse-temurin-25-noble` for service builds.
- **Rationale**: This is the latest Temurin 25 CSPU release (2026-11-18/20). It fixes CVE-2026-114938 ("java4shell"). Java 25 LTS has support to 2033. Both Docker Hub tags exist and are current.
- **Alternatives considered**: Alpine JRE tag (`25.0.5.1_2-jre-alpine`) — rejected because musl plus minimal libraries raise the chance of missing native libraries. Noble (Ubuntu 24.04) keeps glibc parity with the current jammy-based images. UBI minimal — rejected to avoid new base-OS review.
- **Evidence**: Adoptium release notes 2026-11-27; Docker Hub `eclipse-temurin` and `maven` tag APIs return both tags as active.

## R-02 Exact Node.js pin: 26.14.0 (npm 11.21.3)

- **Decision**: Pin Node.js to `26.14.0` everywhere. Pin npm engines to `11.21.3` (the npm bundled with Node 26.14.0). Use image `node:26.14.0-alpine` for the web build stage.
- **Rationale**: Node.js 26.14.0 "Lithium" LTS shipped 2026-11-30. Support runs to April 2029. Node.js 20 reached end of life in April 2026, so every Node.js 20 reference must go.
- **Alternatives considered**: Node.js 24 maintenance LTS — rejected because the constitution sets Node.js 26 as primary and Node.js 24 only where a verified dependency requires it. No such dependency is known yet.
- **Evidence**: nodejs.org release blog v26.14.0; release index lists 26.14.0 as latest LTS with npm 11.21.3.

## R-03 libatomic on Linux images

- **Decision**: Add an explicit smoke test (`node --version` plus a native-module load check) in every Node.js image build. For glibc slim images, install `libatomic1` when the smoke test fails. Keep Alpine for the web build stage.
- **Rationale**: Since Node.js 25, official Linux binaries link against libatomic. The vendor release notes state this directly. Alpine builds from source and is not affected the same way, but the check costs little.
- **Alternatives considered**: Pre-install libatomic1 unconditionally — rejected because Alpine does not need it and minimal images stay smaller.
- **Evidence**: Node.js v26.13.0 LTS release notes ("linked against libatomic").

## R-04 Backend build plugins stay at current versions first

- **Decision**: Keep JaCoCo, Checkstyle, SpotBugs, and Testcontainers versions unchanged for the first Java 25 build. Upgrade a plugin only when the build proves it is incompatible.
- **Rationale**: Plugin upgrades can change rule behavior and break the zero-behavior-change rule. Current versions are recent: JaCoCo 0.8.12/0.8.13, Checkstyle 10.21.4 with plugin 3.6.0, SpotBugs plugin 4.8.6.6, Testcontainers 1.21.4 via Spring Boot 4. JaCoCo 0.8.13 already supports recent class-file versions. Unify the two JaCoCo versions to 0.8.13 as a version-alignment change, not a behavior change.
- **Alternatives considered**: Proactive upgrade of all plugins to latest — rejected because each upgrade is a behavior risk with no evidence of need.
- **Evidence**: `src/api/*/pom.xml` plugin blocks; Spring Boot 4.0.6/4.1.0 parent versions.

## R-05 Spring Boot versions do not change

- **Decision**: Keep each service on its current Spring Boot 4 parent (api-service 4.1.0, auth 4.0.6, announcement 4.0.6). Change only `java.version` 21 to 25 and compiler source/target 21 to 25.
- **Rationale**: Spring Boot 4 supports Java 25. A Boot minor upgrade is a separate behavior risk and is out of scope.
- **Alternatives considered**: Align all services to one Boot version — recorded as a follow-up, not this feature.
- **Evidence**: Parent blocks in the three service poms.

## R-06 CI runtime references

- **Decision**: Set workflow env `JAVA_VERSION` to the exact Temurin build and `NODE_VERSION` to `26.14.0`. Keep `setup-java@v4` with distribution `temurin` and `setup-node@v4`. Verify exact-version resolution in the first CI run.
- **Rationale**: The workflow already centralizes both versions in env vars (`JAVA_VERSION: '21'`, `NODE_VERSION: '22'`). One edit per value updates all jobs. setup-java resolves exact Temurin builds through the Adoptium API.
- **Alternatives considered**: Per-job version strings — rejected because central env vars already exist.
- **Evidence**: `.github/workflows/security.yml` lines 23-25 and setup steps.

## R-07 Mobile dependency conflict strategy

- **Decision**: Fix by version alignment first. Align `expo`, `@expo/cli`, `react-native`, and `@types/react` to one mutually compatible set. Regenerate `package-lock.json`. Use an override only as a last resort with recorded approval.
- **Rationale**: The conflict is real and reproduced: `npm install --dry-run` fails. Root cause is version skew — installed `expo@57.0.34` pulls `@expo/cli@^57.0.35`, and `@types/react@19.3.3` conflicts with the root `~19.0.0` range. Alignment removes the skew instead of hiding it.
- **Alternatives considered**: `--legacy-peer-deps` — rejected because it accepts a broken tree and hides the risk. Overrides first — rejected per the spec assumption that upgrades come first.
- **Evidence**: `npm install --dry-run` output in `src/mobile/` on 2026-12-06.

## R-08 Mobile compile-error fix strategy

- **Decision**: Repair the two files with minimal edits. `useBaptism.ts` contains duplicated export blocks (probable bad merge) — remove the duplicate. `RegistrationScreen.tsx` references missing modules (`./featureFlags`, `./hooks/useBaptism`) and undefined state names — restore the missing pieces from sibling code or remove dead references. Add regression tests that lock current behavior.
- **Rationale**: `tsc --noEmit` lists the exact errors. The fixes are local to two files. No product behavior changes.
- **Alternatives considered**: Rewrite of the registration flow — rejected as out of scope and a behavior risk.
- **Evidence**: `tsc --noEmit` output in `src/mobile/` on 2026-12-06.

## R-09 Playwright and Expo on Node.js 26

- **Decision**: Run the existing Playwright 1.60 suite and Expo 57 toolchain on Node.js 26.14.0 unchanged first. Upgrade `@playwright/test` or Expo packages only when a run proves incompatibility.
- **Rationale**: Playwright 1.60 is recent and supports current Node.js releases. Expo 57 targets Node.js 20/22, so Metro and Expo CLI need a verification run, not an assumed upgrade.
- **Alternatives considered**: Pre-emptive upgrade of Playwright and Expo — rejected as unproven behavior risk.
- **Evidence**: `src/web/package.json` (`@playwright/test ^1.60.0`); `src/mobile/package.json` (`expo ~57.0.29`).

## R-10 Behavior-parity proof method

- **Decision**: Record traffic against old-runtime staging, replay against new-runtime staging, and diff responses. Keep existing contract and integration suites as the primary gate. Store the diff report as verification evidence.
- **Rationale**: The clarify session selected this method. Suites prove contract conformance. The diff run proves byte-identical behavior on real traffic.
- **Alternatives considered**: Suites only — rejected during clarification as weaker proof.

## R-11 Rollout order and rollback

- **Decision**: Three phases with a verify gate after each: Phase A backend, Phase B web plus mobile, Phase C CI workflows. A failed phase rolls back before the next phase starts. Rollback returns code, images, and manifests to the last verified state. No data migration exists, so rollback is code plus images only.
- **Rationale**: The clarify session selected phased rollout. Backend carries the highest risk and gets the longest soak time.
- **Alternatives considered**: Single rollout — rejected during clarification because failure isolation is worse.

## R-12 Maven wrapper alignment to 3.10.2

- **Decision**: Update all three Maven wrapper properties files to `apache-maven-3.10.2` so local `./mvnw` builds use the same Maven major as the `maven:3.10.2-eclipse-temurin-25-noble` build image. Verify the distribution URL resolves during implementation. Fall back to the latest verified 3.10.x with a recorded note when it does not.
- **Rationale**: The wrappers pin Maven 3.9.16 today. A split where containers build with Maven 3.10 and local builds use Maven 3.9 breaks the exact-pin rule and risks behavior drift between environments. Maven core is build tooling, not shipped code, so the alignment carries no product behavior risk. This extends R-04, which covers plugins only.
- **Alternatives considered**: Keep wrapper at 3.9.16 — rejected because local and container builds would diverge. Jump to Maven 4 — rejected as an unproven behavior risk outside this feature.
- **Evidence**: `distributionUrl` lines in the three `src/api/*/.mvn/wrapper/maven-wrapper.properties` files (all `3.9.16` on 2026-12-06); Docker Hub tag `3.10.2-eclipse-temurin-25-noble` is active.
