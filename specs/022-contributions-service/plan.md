# Implementation Plan: Contributions Service

**Branch**: `022-contributions-service` | **Date**: 2026-12-10 | **Spec**: specs/022-contributions-service/spec.md

**Input**: Feature specification from `/specs/022-contributions-service/spec.md`

**Note**: This template is filled in by the `/speckit-plan` command; its definition describes the execution workflow.

## Summary

The service delivers a standalone contributions microservice. Members discover church-scoped categories and pay in NGN or USD through Paystack checkout or gateway-issued virtual accounts. GBP support waits for a follow-up specification. Webhooks verify and settle payments automatically. Admins govern categories and view per-currency totals and secret-free audit trails. The design reuses the proven single-service pattern from the audit ledger service. Five clarification answers shape the plan: per-currency subtotals, gateway-issued dedicated accounts, existing role model, per-church idempotency scope, and a forward-only reversed state.

## Technical Context

**Language/Version**: Java 25 LTS, Spring Boot 4 microservice. Web flows use React TypeScript. Mobile flows use React Native with Expo.

**Primary Dependencies**: Spring Web, Spring Validation, Spring Data JPA, Flyway, Kafka clients, Jackson, Paystack HTTPS client. Test stack uses JUnit 5, Mockito, Testcontainers.

**Storage**: MySQL stores all durable contribution data through versioned migrations. Kafka carries contribution lifecycle events. Redis stays out of version 1 unless rate limiting needs it.

**Testing**: JUnit 5 with JaCoCo enforces 95% line and branch coverage. Spring Boot test slices with Testcontainers cover integration surfaces. Contract tests cover member, webhook, and admin paths. Playwright covers web journeys. Mobile checks cover iOS and Android targets.

**Target Platform**: Linux containers for the service. Modern browsers for web flows. iOS and Android apps for mobile flows.

**Project Type**: Standalone backend microservice with admin portal and member-facing web and mobile flows.

**Performance Goals**: A member completes checkout and sees a settled receipt in under 3 minutes. 99% of confirmed gateway payments settle within 5 minutes of webhook receipt.

**Constraints**: TLS 1.2 or higher on deployed transport. Deny-by-default RBAC. Scope filters run in the database query before pagination. Logs and audit events carry zero secrets. File ceilings apply: 200 lines per backend class, 35 lines per method, 300 lines per test file.

**Scale/Scope**: Categories and contributions scale per church. The design absorbs peak giving bursts through queued webhooks and idempotent settlement. One new microservice. Member and admin flows reuse the existing web and mobile shells.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

- Architecture (I): New standalone service owns its domain, config, data access, and contracts. Web and mobile reuse their stacks. Java 25 LTS. No Spring Boot 3. Status: PASS.
- Contracts (II): New REST and event contracts ship versioned. Migrations stay additive. No breaking change in version 1. Status: PASS.
- Zero-trust and RBAC (III, VIII): Server-side scope from verified claims. Deny by default. Fail closed. No client-supplied scope. Negative tests prove cross-church denial with exact codes. Status: PASS, enforced in design.
- Coverage (IV): 95% on unit, integration, contract, and journey layers. Test-first for new behavior. Status: PASS, enforced in tasks.
- Observability and data platform (V): Structured logs with correlation IDs. Zero secrets in logs. MySQL system of record. Kafka events with idempotency. Status: PASS.
- Supply chain and lint (VI, XII): Pinned dependencies. Checkstyle, SpotBugs, size gates. Semgrep and SCA block on high findings. Status: PASS.
- UX and QA (VII): Playwright covers member giving, admin governance, denial paths, WCAG 2.1 AA states. Status: PASS, enforced in tasks.
- Transactions and audit (IX): Outbox or after-commit publish. Serializer-built audit payloads. One outcome per transition. Status: PASS, enforced in design.
- Fail-safe config (X): Externalized config. Fail-closed startup. Exact-invariant assertions. Status: PASS.
- Threat model (XI): Red-team and defensive reviews with negative-test evidence. Status: PASS, enforced in tasks.
- Language and ownership: All outputs use ASD-STE100. Hirekaan Micheal Hemen is the sole human decision-maker. Parallel workers stay at or below 10. Zero concurrent edits to one file occur. Status: PASS.

No gate fails. No exception entry is needed.

*Post-design re-check (2026-12-10)*: Phase 0 research and Phase 1 artifacts add no new principle, no new runtime, no new storage engine, and no breaking contract. All six clarification answers are embedded in spec, data model, contracts, and quickstart. All gates hold. No exception entry is needed.

## Project Structure

### Documentation (this feature)

```text
specs/[###-feature]/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
└── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
```

### Source Code (repository root)

The new service mirrors the audit ledger service layout. No option labels apply.

```text
src/api/contributions-service/
├── pom.xml                        # Spring Boot 4 parent, Java 25, JaCoCo 95% gates
├── checkstyle.xml                 # FileLength 200, MethodLength 35
├── spotbugs-exclude.xml
├── src/main/java/contrib/
│   ├── ContributionsApplication.java
│   ├── controller/                # thin REST controllers, auth context binding only
│   ├── service/                   # use-case orchestration, idempotency, transactions
│   ├── domain/                    # pure validators, policies, mappers, state machine
│   ├── repository/                # persistence adapters, scoped queries
│   ├── security/                  # mTLS filter, scope resolver, grant store
│   ├── messaging/                 # gateway webhook consumer, outbox relay
│   └── config/                    # Flyway config, error handler, scrubber, Jackson
├── src/main/resources/
│   ├── application.yaml           # externalized config, secret placeholders only
│   └── db/migration/              # versioned Flyway migrations, additive only
└── src/test/
    ├── java/contrib/unit/         # pure JUnit 5 + Mockito, max 300 lines per file
    ├── java/contrib/contract/     # OpenAPI and schema conformance
    ├── java/contrib/integration/  # Testcontainers MySQL and Kafka
    └── resources/application.yaml # blank test secrets, containers provide truth

src/web/                          # member discovery and giving flows, admin portal
src/mobile/                       # member discovery and giving flows, iOS and Android

specs/022-contributions-service/
├── plan.md                        # This file
├── research.md                    # Phase 0 output
├── data-model.md                  # Phase 1 output
├── quickstart.md                  # Phase 1 output
├── contracts/                     # Phase 1 output
└── tasks.md                       # Phase 2 output, not created here
```

**Structure Decision**: The service lives at `src/api/contributions-service/` and copies the audit ledger service module shape file for file. Web flows extend `src/web/`. Mobile flows extend `src/mobile/`. Plan artifacts live under `specs/022-contributions-service/`.

## Complexity Tracking

No constitution violation exists in this plan. The design adds no extra project, no new runtime, and no new storage engine. The new service copies the proven single-service shape. No exception entry is needed.

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| None | — | — |

## Delivery Execution

The 27-agent squad delivers the work. Hirekaan Micheal Hemen is the sole human decision-maker. At most 10 parallel workers run at one time. Zero concurrent edits to one file occur. Workers own disjoint files or disjoint review domains. The parent merges results and runs all gates.

Worker domains: domain model and migrations; Paystack checkout integration; bank-transfer and webhook reconciliation; member discovery and giving flows; admin reporting; audit trail; red-team review; defensive review; QA coverage; infrastructure and deployment evidence.

All outputs use ASD-STE100. Each worker writes short sentences in active voice with one term for one thing.

## Plan Artifacts

- `research.md`: Phase 0 output. Records Paystack decisions and repository convention decisions.
- `data-model.md`: Phase 1 output. Entities, fields, relationships, validation rules, state machine.
- `contracts/`: Phase 1 output. REST and event contracts for member, webhook, and admin surfaces.
- `quickstart.md`: Phase 1 output. Runnable validation guide for the full giving flow.

## Release Evidence

CI runs Semgrep, SCA scans, and secret scans automatically on every PR. Merge needs clean reports or time-bound risk acceptance per constitution gates 5 through 7. The module gate in Phase 7 plus these CI reports close the evidence.
