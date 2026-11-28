# Implementation Plan: Sub-Church Creation and Administrator Assignment

**Branch**: `009-subchurch-admin-management` | **Date**: 2026-11-27 | **Spec**: [spec.md](./spec.md)
**Input**: Feature specification from `/specs/009-subchurch-admin-management/spec.md`

## Summary

Deliver authenticated church-administrator workflows for creating sub-churches under an administered parent church and managing sub-church administrator assignments (assign/change/reassign/remove) within the administered hierarchy. The plan extends existing church/member/scope primitives in `src/api/api-service` and church management UI in `src/web` with strict server-side hierarchy authorization, normalized duplicate/conflict safeguards, auditable assignment lifecycle records, and traceable automated coverage across backend unit/integration and frontend unit/Playwright E2E layers.

## Technical Context

**Language/Version**: Java 17, Spring Boot 3.x (api-service); TypeScript 5.x, React 18, Vite (web)  
**Primary Dependencies**: Spring Web/Security/Validation/Data JPA, Lombok, Liquibase, JUnit 5/Mockito/Spring MockMvc/Testcontainers as configured; React Router, TanStack Query, i18next, Vitest/React Testing Library, Playwright  
**Storage**: MySQL as durable relational source of truth for churches, members, church scopes, and administrator assignment/audit records; Redis non-authoritative only if already used by existing flows (no new Redis truth)  
**Testing**: Maven/JUnit/Mockito/Spring Boot test slices/integration tests in `src/api/api-service`; Vitest + RTL and Playwright E2E in `src/web`  
**Target Platform**: Linux/Docker-hosted Spring Boot microservices + modern desktop/mobile browsers for web  
**Project Type**: Web application (backend `src/api/*`, frontend `src/web`)  
**Performance Goals**: Standard CRUD/admin actions return user-visible confirmation or actionable error within 10s under normal conditions; hierarchy authorization checks add negligible overhead to existing church-management requests  
**Constraints**: Authenticated current user only; actor must have active church-admin assignment for parent church; create only under administered parent; assignment target must be sub-church inside administered hierarchy (never managed parent); duplicate sub-church = same parent + name match after trim/case-insensitive; duplicate assignment = conflict/error no data change; assigned sub-church admin scope includes target sub-church and child sub-churches, never outside actor hierarchy; assignment lifecycle includes assign/change/reassign/remove with audit trail; no partial writes on deny/conflict/validation failure; standardized error payloads; ENGR-002 files and `specs/007-engr-003-backend-auth-super-admin-verification/checklists/release-gate.md` updated by explicit user direction on 2026-11-28 (supersedes the earlier untouched constraint)
**Scale/Scope**: Parent-church hierarchy management for church admins; expected low thousands of churches per deployment, small admin sets per church, and low concurrency with explicit duplicate/concurrency safeguards

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Gate | Status | Notes |
|------|--------|-------|
| I. Architecture Boundaries & Stack Integrity | PASS | Changes confined to existing React/TS web app and Java Spring Boot api-service; no new runtime/framework/storage engine. |
| II. Contract-First Evolution & Backward Compatibility | PASS WITH PLAN | Reuse existing church endpoints where possible; any new/changed admin-assignment or audit contract will be documented in OpenAPI/contracts with compatibility/impact notes and migration sequencing. Destructive schema changes avoided; expand/contract for any data-shape evolution. |
| III. Zero-Trust Security & RBAC Enforcement | PASS | Every create/assign/change/remove endpoint enforces authentication and server-side hierarchy authorization at submit time; client checks UX-only. No secrets/PII logged. |
| IV. Comprehensive Test Execution & 95% Coverage Mandate | PASS WITH PLAN | Feature spans web+API: requires backend unit, backend integration, frontend unit, and Playwright cross-stack E2E. Plan includes traceable matrix and per-layer >=95% in-scope evidence or approved time-bound exception before merge. |
| V. Observability, Operability & Data Platform Discipline | PASS | Structured/auditable action records, correlation-aware errors, MySQL migration discipline, no Redis truth, no direct DB access pattern changes. |
| VI. Supply Chain Security, Vulnerability Management & Enforced Linting | PASS | No new dependencies planned; existing ESLint/TS strict/Checkstyle/SpotBugs/Semgrep/SCA CI gates apply. |
| VII. Automated UX & QA Tests for All Web User-Facing Features | PASS WITH PLAN | New/changed church-admin hierarchy workflows require Playwright UX/E2E coverage for happy path, validation, authz denial, duplicate/conflict, and error states. |

**Post-Design Re-check**: PASS. Phase 1 artifacts (research, data model, OpenAPI contract, quickstart) keep changes within existing web/api-service boundaries, define hierarchy-aware server-side authorization, duplicate/conflict semantics, auditable assignment lifecycle, and a layered test/coverage plan. No constitution violations require Complexity Tracking.

## Project Structure

### Documentation (this feature)

```text
specs/009-subchurch-admin-management/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   └── subchurch-admin-management.openapi.yaml
└── tasks.md             # /speckit.tasks output (not created here)
```

### Source Code (repository root)

```text
src/
├── api/
│   └── api-service/
│       ├── src/main/java/com/mikkytrionze/churchmanagement/
│       │   ├── church/api/                 # Church/sub-church endpoints, request/response DTOs
│       │   ├── church/application/         # Church service/mapper/use-case orchestration
│       │   ├── church/domain/              # Church/UserChurchScope models, repositories, domain services
│       │   ├── churchAdmin/api/            # Admin assignment lifecycle endpoints (existing, to evolve)
│       │   ├── churchAdmin/application/    # Assignment lifecycle service, audit/event integration
│       │   ├── churchAdmin/domain/         # Assignment domain model/gateway/contracts
│       │   ├── member/domain/              # Member eligibility/admin flags as needed
│       │   └── shared/security|exception|audit|dto/
│       ├── src/main/resources/db/changelog/
│       │   └── v2/                         # Liquibase migrations for assignment/audit/schema changes
│       └── src/test/java/com/mikkytrionze/churchmanagement/
│           ├── church/
│           ├── churchAdmin/
│           └── integration/ or targeted ITs
└── web/
    ├── src/
    │   ├── pages/Churches.tsx
    │   ├── pages/ChurchDetail.tsx
    │   ├── hooks/useChurches.ts
    │   ├── hooks/usePeople.ts
    │   ├── services/api.ts
    │   ├── context/AuthContext.tsx / auth guards as needed
    │   └── shared/components|utils/
    └── e2e/
        └── church-hierarchy-admin*.spec.ts
```

**Structure Decision**: Use existing web + api-service structure. Implement sub-church creation through existing church module and admin assignment lifecycle through churchAdmin/church/member/shared modules. No new microservice; keep domain ownership in api-service bounded contexts already present.

## Complexity Tracking

> No constitution violations requiring justification at planning time.
