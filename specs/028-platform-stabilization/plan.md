# Implementation Plan: Platform Stabilization, Member-Only Mobile Scope, Contributions, and Immutable Audit Ledger

**Branch**: `028-platform-stabilization` | **Date**: 2026-12-15 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/028-platform-stabilization/spec.md`

## Summary

Stabilize the platform in four parts. Standardize the web and mobile frontend into feature modules with strict layer separation. Reduce the mobile app to a member-only 3-tab experience with password change, profile update, live announcements, and a complete contributions and receipts flow. Harden the audit-ledger service into a strictly append-only, hash-chained ledger. Wire the ledger to the local stack, Nginx, and Helm.

All work follows the 27-persona review model with up to 10 parallel workers on disjoint files. Hirekaan Micheal Hemen is the sole human decision-maker. No commit and no push occurs before approval.

## Technical Context

**Language/Version**: Java 25 LTS with Spring Boot 4 for backend services. TypeScript strict mode for web and mobile. Node.js 26 LTS.

**Primary Dependencies**: Spring Boot 4, Spring Data JPA, Flyway and Liquibase, Apache Kafka, Paystack API, React, Tailwind CSS, React Native with Expo, Helm 3, Playwright, Vitest, JUnit 5, JaCoCo.

**Storage**: MySQL 8.0 (`church_api_db`, `church_auth_db`, `church_audit_ledger_db`). Apache Kafka for events. Redis for cache. Elasticsearch for derived search.

**Testing**: JUnit 5, Mockito, JaCoCo, Testcontainers, and Spring Boot test slices for backend. Vitest, React Testing Library, and Playwright for web. Jest or Vitest and React Native Testing Library for mobile. `helm lint` and `helm template` for infrastructure.

**Target Platform**: Linux containers on Kubernetes. Web browsers on desktop and mobile widths. iOS and Android mobile devices.

**Project Type**: Multi-component platform. One web portal, one mobile app, and five backend services plus shared modules.

**Performance Goals**: A member completes one contribution in under 2 minutes. Audit forwarding never blocks a producer transaction. A ledger page query with page size 50 returns in under 1 second at p95.

**Constraints**: Article VIII ceilings (180 lines per view file, 200 per logic file, 35 per function, 300 per test file). At least 95% coverage per layer. Zero secrets in mobile code and storage. WCAG 2.1 AA contrast. 375px mobile width support. Append-only ledger with no update and no delete. Audit database host port 3311. Ledger service port 86 on the compose network and 8086 on host loopback.

**Scale/Scope**: Member-facing mobile flows for a multi-church tenant model. Audit events from auth, announcement, and future producers. One Helm chart. Local compose stack for development and E2E.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Check | Result |
|---|---|---|
| I. Architecture Boundaries & Stack Integrity | All work uses the existing React, React Native/Expo, Spring Boot 4, Java 25, and Node.js 26 LTS stacks. Web and mobile duties stay separate. | PASS |
| II. Contract-First Evolution | New endpoints are additive. Contract files are written in Phase 1. Old behavior is covered in contract tests. | PASS |
| III. Zero-Trust Security & RBAC | Guest denial is fail-closed with 403. Ledger reads use a scoped audit permission. Mobile holds no payment secrets. | PASS |
| IV. 95% Coverage Mandate | Each touched layer plans unit, integration, contract, and E2E coverage with JaCoCo, Vitest, and mobile gates. | PASS |
| V. Observability & Data Platform | Ledger uses MySQL and Kafka with clear ownership. Ports bind to loopback. Health and readiness probes are planned. | PASS |
| VI. Supply Chain & Linting | ESLint, Checkstyle, SpotBugs, Semgrep, SCA, and secret scans stay in the gate set. | PASS |
| VII. Web UX/QA Automation | Playwright journeys cover the portal audit view and web admin flows. | PASS |
| VIII. Cache-Safe Authorization & IDOR Defense | Ledger and contribution reads scope in the query before pagination. Denial tests use exact codes and assert zero side effects. | PASS |
| IX. Transactional Consistency | Audit forwarding stays post-commit through the outbox. Ledger entries use one outcome per event. | PASS |
| X. Fail-Safe Configuration & Test Integrity | Flyway migrations are deterministic and reversible. Exact invariants are asserted. Compose ports are loopback. | PASS |
| XI. Adversarial Threat Modeling | Each part gets red-team and defensive review with negative tests. | PASS |
| XII. Code Modularity & File Hygiene | Feature modules and layer files are the core of Part A. Size gates block merge. | PASS |

No violation exists. No exception entry is needed.

**Post-design re-check (Phase 1 complete)**: PASS. The data model scopes reads in the query, the contracts expose 405 for ledger mutations, the audit event envelope carries the dedup id, and the quickstart covers every gate.

## Project Structure

### Documentation (this feature)

```text
specs/028-platform-stabilization/
├── plan.md              # This file
├── research.md          # Phase 0 output
├── data-model.md        # Phase 1 output
├── quickstart.md        # Phase 1 output
├── contracts/           # Phase 1 output
│   ├── member-profile-api.openapi.yaml
│   ├── contributions-api.openapi.yaml
│   ├── audit-ledger-api.openapi.yaml
│   └── audit-event.schema.json
└── tasks.md             # Phase 2 output (/speckit-tasks)
```

### Source Code (repository root)

```text
src/api/
├── api-service/                    # Member profile, password change, announcements
├── auth/                           # Audit producer; auth-local audit-log read
├── announcement/                   # Post-commit outbox audit producer
├── contributions-service/          # Categories, intents, webhooks, history, receipts
├── audit-ledger-service/           # Append-only ledger; Dockerfile added here
└── modules/                        # Shared jwt, grpc-proto, coverage

src/web/
├── nginx.conf                      # Ledger upstream and location route
└── src/
    ├── components/                 # Shared UI primitives
    ├── features/                   # Feature modules (members, audit, contributions)
    ├── hooks/
    ├── pages/
    └── services/

src/mobile/
└── src/
    ├── api/
    ├── auth/
    ├── components/
    ├── features/                   # Feature modules (profile, announcements, contributions)
    ├── hooks/
    ├── navigation/                 # Member tabs and navigator
    ├── screens/
    └── security/

deploy/helm/church-platform/templates/   # Ledger Deployment, Service, ConfigMap, NetworkPolicy

docker-compose.yaml
docker-compose.e2e.yaml
```

**Structure Decision**: Keep the existing multi-stack monorepo. Do not add a new top-level project. Each part lands in the owning component: frontend in `src/web` and `src/mobile`, member flows in `api-service`, money flows in `contributions-service`, ledger in `audit-ledger-service`, and deployment in `deploy/helm` plus the compose files.

## Complexity Tracking

No constitution violation exists. The table is empty.

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| None | - | - |
