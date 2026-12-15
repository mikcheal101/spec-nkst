# Implementation Plan: Member Verification Review

**Branch**: `026-member-verification-review` | **Date**: 2026-12-15 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/026-member-verification-review/spec.md`

**Decision-maker**: Hirekaan Micheal Hemen is the sole human decision-maker. No agent approves exceptions or release.

## Summary

Clerks review member baptism and communicant details in a church-scoped queue. Clerks approve or reject with a validated reason. Admins alone revoke verified status. The system gates restricted capabilities by server-side state. The audit ledger records every view and decision. The plan reuses the existing verification service and the existing audit ledger. Workers run in groups of up to 10 on disjoint files.

## Technical Context

**Language/Version**: Java 25 LTS for backend services. TypeScript strict for web and mobile.

**Primary Dependencies**: Spring Boot 4 for backend services. React with Tailwind for web. React Native with Expo for mobile.

**Storage**: MySQL holds relational truth with versioned Liquibase migrations. MongoDB holds documents where approved. Redis holds ephemeral state only. Kafka carries async events.

**Testing**: Backend uses JUnit, Mockito, JaCoCo, Testcontainers. Web uses Vitest, React Testing Library, Playwright. Mobile uses Jest or Vitest, React Native Testing Library, Detox or approved equivalent.

**Target Platform**: Linux servers for backend. Web runs on Chrome, Firefox, Safari, Edge. Mobile runs on iOS and Android targets.

**Project Type**: Web service plus mobile app plus backend microservices.

**Performance Goals**: One review completes in under 3 minutes. Gating state takes effect within 1 minute of decision. Queue pages hold at most 100 rows.

**Constraints**: Scope checks run before caching and before pagination. Audit ledger accepts appends only and holds no secrets. File ceilings apply: 180 lines for screens, 200 lines for logic classes, 35 lines per method, 300 lines per test file. Automation stays opt-in. The version-token and idempotency columns ship as one additive Liquibase migration with a tested rollback. This feature adds no endpoint throttling; the contract promises no 429.

**Scale/Scope**: Church-scoped queue with state and date filters. Five user stories, 23 functional requirements (FR-001 through FR-021 plus FR-011A and FR-015A), 8 success criteria. One new review surface plus extensions to existing verification and audit paths.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

- I. Stack integrity: PASS. Java 25, Spring Boot 4, React TS, Expo. No new runtime.
- II. Contract first: PASS. OpenAPI contract added before code. Migration additive only with rollback.
- III. Zero-trust and RBAC: PASS. Server-side church scope, fail-closed, no self-approval, no client scope trust.
- IV. Tests and 95% gates: PASS. Unit, integration, contract, E2E layers each target >=95% on in-scope paths with negative tests.
- V. Observability and data platform: PASS. Structured secret-free logs with correlation IDs. MySQL truth. Private networks.
- VI. Supply chain and lint: PASS. Semgrep, SCA, secret scans, ESLint strict, Checkstyle, SpotBugs block on CRITICAL and HIGH.
- VII. Scoped web QA: PASS. Playwright covers critical clerk journeys on 4 browsers. WCAG 2.1 AA. 375 px width.
- VIII. Cache-safe auth and IDOR defense: PASS. Scope in DB query before paging. No principal-blind cache.
- IX. Transactions and audit: PASS. Atomic gating update. Outbox after commit only. Exact-count audit asserts.
- X. Fail-safe config and test integrity: PASS. Deterministic reversible migrations. No `git add .`. Exact asserts.
- XI. Threat model: PASS. IDOR, privilege escalation, self-approval, race, and leak tests required.
- XII. Modularity and hygiene: PASS. Thin controllers, services, validators, adapters, views. Ceilings enforced.

No gate fails. No exception needed.

## Project Structure

### Documentation (this feature)

```text
specs/026-member-verification-review/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
└── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
```

### Source Code (repository root)

```text
src/
├── api/
│   ├── api-service/src/main/java/.../member/   # verification service, queue query, decisions
│   └── audit-ledger-service/                    # append-only audit sink
├── web/
│   ├── src/pages/                               # clerk review queue, decision dialogs
│   └── e2e/                                     # Playwright clerk journeys
└── mobile/
    └── src/                                     # member status views, gating checks
```

**Structure Decision**: The feature extends the existing member bounded context and audit ledger service. Web adds one review surface under `src/web/src/pages/`. Mobile adds status display only. No new top-level project.

## Complexity Tracking

> **Fill ONLY if Constitution Check has violations that must be justified**

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| None | No violation exists | No simpler path applies |
