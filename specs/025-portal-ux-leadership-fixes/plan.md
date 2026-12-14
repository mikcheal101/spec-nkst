# Implementation Plan: Portal UX Leadership Fixes

**Branch**: `025-portal-ux-leadership-fixes` | **Date**: 2026-12-14 | **Spec**: specs/025-portal-ux-leadership-fixes/spec.md

**Input**: Feature specification from `specs/025-portal-ux-leadership-fixes/spec.md`

**Decision Owner**: Hirekaan Micheal Hemen is the sole human decision-maker. Do not commit. Do not push. Wait for approval.

**Language Rule**: All user copy and all documents use ASD-STE100. Use short sentences. Use active voice. Use approved icons only.

## Summary

Fix portal access errors, layout defects, member contact rules, session loss, leadership flow, Manage Users usability, and dead code across `/profile`, Create Church modal, `/churches/:id`, member forms, tables, sidebar, leadership pages, and `/settings`. Keep fail-closed security. Preserve admin session. Require phone (7 to 15 digits, optional plus). Treat email as optional with blank-to-null normalization. Assign leadership titles to existing members only. Remove Direct Permissions control. Redirect legacy admin routes. All work obeys Article XII size limits and 95 percent coverage gates.

## Technical Context

**Language/Version**: TypeScript 5 with React 18 (web `src/web/`); Java 25 LTS with Spring Boot 4 (API `src/api/`)

**Primary Dependencies**: React Router, TanStack React Query, Tailwind CSS, Vitest + React Testing Library, Playwright (web); Spring Boot Web/Validation/Data JPA, Flyway/Liquibase, JUnit + Mockito + JaCoCo + Testcontainers (API); lucide-react approved icons only

**Storage**: MySQL (relational truth for members, churches, assignments, users); MongoDB (documents where used); Redis (ephemeral only); existing migration chain stays additive

**Testing**: Web: Vitest unit/component, Playwright E2E at 1920px, 768px, 375px on Chrome/Firefox/Safari/Edge; API: JUnit unit, slice + Testcontainers integration, contract tests; gates require 95 percent per required layer

**Target Platform**: Web portal (desktop + 375px mobile, zero horizontal overflow, WCAG 2.1 AA); backend services on Java 25 LTS containers

**Project Type**: Web application (portal) + backend API services

**Performance Goals**: Profile and list screens settle without stuck loaders; dropdowns and modals open without visible lag; no N+1 queries on member/church/assignment reads; paged lists use server-side scoping before pagination

**Constraints**: Fail-closed auth; server-side scope checks; no client-supplied ID trusted as scope; no session overwrite on member create; max 180 lines per `*.tsx`, max 200 lines per `*.ts`/`*.java`, max 35 lines per function; UI/logic/validation separation; ASD-STE100 copy; no raw Unicode emojis; WCAG AA contrast at or above 4.5:1

**Scale/Scope**: Touched surfaces only: Profile, shared cards, Create Church modal, ChurchDetail + assign modal, member forms, tables, sidebar, Pastors/Elders/Deacons pages, Settings Manage Users; no new microservice; no runtime migration in this fix

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

- [x] I. Boundaries: web stays React+TS+Tailwind; API stays Java 25 + Spring Boot 4; no new runtime or store.
- [x] II. Contracts: member contact change is additive and backward compatible (email optional, null normalization); no destructive migration; legacy admin routes redirect, no silent removal.
- [x] III. Zero-trust: fail-closed profile and cross-tenant denial; server-side scope; no self-elevation; session preserved for creator, never replaced by new member credentials.
- [x] IV. Tests: TDD required; targeted runs during build; full gates at release with 95 percent per layer and evidence.
- [x] V. Observability/ops: structured logs with correlation ID; no secrets in logs; private network bindings unchanged.
- [x] VI. Supply chain/lint: ESLint + Checkstyle/SpotBugs with size gates; Semgrep + SCA block on CRITICAL/HIGH; secret scan on all config formats.
- [x] VII. Playwright: critical journeys (profile, member create, leadership assign, Manage Users) on 4 browsers and 3 viewports including 375px.
- [x] VIII. Cache/IDOR: scope in query before pagination; no principal-blind cache; omitted email means no change on PATCH, never destructive reset.
- [x] IX. Transactions: hierarchy and eligibility checks before mutation; outbox/afterCommit for events; exact audit counts with JSON serializer.
- [x] X. Config/tooling: deterministic reversible migrations with prechecks; no hardcoded secrets; exact assertions; no hardcoded SVG path strings in data; no bracket-hack styling.
- [x] XI. Threat model: IDOR, privilege escalation, broken authZ, credential/session, injection, log leakage, exposed surfaces, TOCTOU covered with negative tests and exact denial codes.
- [x] XII. Modularity/hygiene: thin controllers, pure validators/mappers, headless hooks, thin views; hard ceilings enforced by gates; no task-ID diary comments; STE100 for all reports.
- [x] Workflow: spec → clarify complete (5 answers recorded); no material ambiguity blocks planning; no commit/push without Hirekaan Micheal Hemen approval.

Post-design re-check: PASS. Design adds no new service, no new store, no new runtime, no destructive migration, no scope widening.

## Project Structure

### Documentation (this feature)

```text
specs/025-portal-ux-leadership-fixes/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
└── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
```

### Source Code (repository root)

```text
src/web/src/
├── pages/
│   ├── Profile.tsx + Profile.accountSection.tsx + Profile.personalForm.tsx + Profile.fields.tsx
│   ├── Churches.tsx + ChurchDetail.tsx + ChurchDetailAssignModal.tsx + ChurchDetailAdminTable.tsx
│   ├── Members.tsx + members/
│   ├── Pastors.tsx + PastorDetail.tsx + Elders.tsx + Deacons.tsx
│   └── Settings.tsx
├── components/
│   ├── LayoutSidebar.tsx + LayoutNav.tsx + Layout.tsx
│   ├── ChurchCombobox.tsx
│   └── icons/ (approved icon set only)
├── hooks/
│   ├── useAuth.ts + usePeople.ts + useChurches.ts + useRoles.ts
└── shared/ + styles/

src/api/api-service/src/main/java/.../
├── member/ (controller, service, validator/mapper, repository)
├── pastor/ + elder/ + deacon/ (assignment on existing members)
├── churchAdmin/ (sub-church assignment)
└── user/ (Manage Users role/status/credential reset)

src/web/e2e/ (portal-ux-leadership-fixes specs)
src/web/src/**/*.test.tsx (Vitest)
src/api/.../*Test.java + *IT.java (JUnit/Testcontainers)
```

**Structure Decision**: Monorepo with `src/web/` portal and `src/api/` services. No new top-level project. Leadership reuses existing pastor/elder/deacon modules on existing member records. Tests co-locate with sources per stack conventions.

## Complexity Tracking

> No constitution violations. No exceptions requested.

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| None | Design stays within existing modules and gates | N/A |
