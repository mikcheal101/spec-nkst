# Implementation Plan: Java 25 and Node.js 26 LTS Runtime Upgrade

**Branch**: `016-java25-node26-upgrade` | **Date**: 2026-12-06 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/016-java25-node26-upgrade/spec.md`

## Summary

Upgrade all backend services from Java 21 to exact-pinned Eclipse Temurin 25.0.5.1 and all web, mobile, container, IaC, and CI surfaces from Node.js 20/22 to exact-pinned Node.js 26.14.0. Fix the mobile dependency conflict and the two uncompilable mobile files with minimal behavior-preserving edits. Prove zero behavior change with contract suites plus a recorded request/response diff run. Deliver in three gated phases (backend, clients, pipelines) with per-phase rollback. Close exception-ledger items V-01 through V-08 with linked evidence before 2026-12-20. See [research.md](./research.md) for pinned versions and rationale.

## Technical Context

**Language/Version**: Java 25 LTS (Temurin 25.0.5.1+2) for `src/api/`; Node.js 26.14.0 (npm 11.21.3) for `src/web/` and `src/mobile/`. Exact pins everywhere, no ranges.

**Primary Dependencies**: Spring Boot 4 (4.1.0 api-service, 4.0.6 auth/announcement — unchanged); Maven plugins (JaCoCo 0.8.13 unified, Checkstyle 10.21.4, SpotBugs 4.8.6.6, Testcontainers 1.21.4 — unchanged unless a build proves incompatibility); React/Vite/Vitest/Playwright 1.60 web; Expo 57/React Native 0.86.3 mobile.

**Storage**: N/A (no data or schema changes; MySQL/MongoDB/Redis/Kafka untouched).

**Testing**: JaCoCo/JUnit/Testcontainers backend; Vitest plus 4-browser Playwright and axe-core web; Jest/Vitest plus iOS/Android checks mobile; contract suites plus recorded diff run for parity; key-operation benchmarks for perf parity; ESLint, strict tsc, Checkstyle, SpotBugs, Semgrep, SCA, secret scans, Wiz container/IaC scans.

**Target Platform**: Linux containers (Ubuntu Noble runtime base, Alpine web build stage); iOS and Android via Expo; GitHub Actions runners.

**Project Type**: Full-stack runtime upgrade (backend microservices plus web plus mobile plus CI/CD).

**Performance Goals**: No more than 5% regression on any key operation old runtime versus new runtime (lightweight parity check per clarification Q5 and FR-020).

**Constraints**: Zero behavior change (any difference is a defect); up to 10 parallel workers on disjoint files only; all reports in ASD-STE100; closure before 2026-12-20; TLS 1.2/1.3 enforcement unchanged.

**Scale/Scope**: 3 backend services plus 2 shared modules; web app; mobile app; 1 workflow file (`security.yml`); 3+ Dockerfiles; Helm chart values; local env files. 8 ledger items (V-01 through V-08).

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Status | Notes |
|-----------|--------|-------|
| I. Stack Integrity (Java 25 LTS, active Node.js LTS, exact pins, zero deprecated findings) | PASS | Pins match constitution mandates; research R-01/R-02 select current LTS patches. |
| II. Contract-First and Backward Compatibility | PASS | No contract, schema, or event changes. Diff run proves compatibility. |
| III. Zero-Trust, Credentials, RBAC | PASS | No auth or scope changes. TLS 1.2/1.3 unchanged. |
| IV. 95% Coverage Mandate | PASS | Gate contract enforces per-layer 95% plus diff and perf proof. |
| V. Observability and Data Platform | PASS | No storage or messaging changes. |
| VI. Supply Chain and Linting | PASS | Exact pins in all surfaces; all scans enforced at gates; mobile conflict fixed by alignment, not flags. |
| VII. Scoped Web UX/QA | PASS | 4-browser Playwright plus axe-core at Gate G-B. |
| VIII. Cache-Safe Auth and IDOR | PASS | No auth or caching changes. |
| IX. Transactional Consistency | PASS | No state-transition changes. |
| X. Fail-Safe Config and Test Integrity | PASS | Exact pins; deterministic rollback per phase. |
| XI. Threat Modeling and Zero-Vulnerability | PASS | Fix removes EOL runtimes (attack surface shrink); scans block merge on HIGH/CRITICAL. |
| Workflow: STE100, sole owner, squad personas, disjoint parallel work | PASS | Spec and plan use STE100; owner-only approval; squad reviews at task time. |
| Pre-Plan Clarification Gate | PASS | `/speckit.clarify` completed 2026-12-06; 5 answers integrated into spec. |

**Post-design re-check**: No design change alters the table above. Phase 1 artifacts (data-model, contracts, quickstart) add governance records only. No product behavior, contract, or storage change. All gates hold.

## Project Structure

### Documentation (this feature)

```text
specs/016-java25-node26-upgrade/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
│   ├── runtime-pins.contract.md
│   └── verification-gates.contract.md
├── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
├── pin-registry.md      # T003 records runtime pins
├── rollback-plan.md     # T006 defines rollback steps
├── forbidden-baseline.md # T007 records forbidden patterns
├── perf-baseline.md     # T005 records baseline timings
├── diff-replay-procedure.md # T009 defines replay procedure
├── diff-reports/        # T021 stores replay reports
├── perf-comparison.md   # T021/T028/T035 compares timings
├── web-baseline.md      # T023 records web baseline
├── web-parity.md        # T028 records web parity
├── validation-index.md  # T043 indexes validation evidence
├── squad-review.md      # T044 records squad review
└── tls-evidence.md      # T045 records TLS evidence
```

### Source Code (repository root)

```text
src/
├── api/
│   ├── api-service/        # pom.xml (java.version 21 -> 25), .mvn/wrapper (Maven 3.9.16 -> 3.10.2), Dockerfile (temurin-21 -> 25.0.5.1_2-jre-noble)
│   ├── auth/               # pom.xml, .mvn/wrapper, Dockerfile (same changes)
│   ├── announcement/       # pom.xml, .mvn/wrapper, Dockerfile (same changes)
│   └── modules/
│       ├── jwt/mikkytrionze-jwt-security-starter/   # compiler source/target 21 -> 25
│       └── grpc-proto/mikkytrionze-grpc-proto/      # compiler source/target 21 -> 25
├── web/
│   ├── .nvmrc (new: 26.14.0), package.json (engines), Dockerfile (node:26.14.0-alpine)
│   └── e2e/ (unchanged; runs on new runtime)
└── mobile/
    ├── .nvmrc (new), package.json + package-lock.json (conflict fix), src/screens/RegistrationScreen.tsx, src/hooks/useBaptism.ts
    └── tsconfig/eslint configs (pins only, no rule changes)

.github/workflows/security.yml   # JAVA_VERSION + NODE_VERSION env pins
deploy/helm/church-platform/     # web image tag pins in values files
<local env files>                # version-manager configs, dev containers (same exact pins)
```

**Structure Decision**: Multi-project layout follows the existing repository. Each phase touches disjoint file sets so parallel workers never share a file. Backend poms and Dockerfiles (Phase A), web plus mobile files (Phase B), workflows plus IaC plus local env files (Phase C).

## Complexity Tracking

> No constitution violations. No entries required.
