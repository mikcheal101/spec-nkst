# Implementation Plan: Web-API Hygiene Cleanup

**Branch**: `015-web-api-hygiene-cleanup` | **Date**: 2026-12-06 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/015-web-api-hygiene-cleanup/spec.md`

## Summary

Project-wide code hygiene and architectural cleanup across the web frontend (`src/web/`), the mobile app (`src/mobile/`), and all backend API services (`src/api/`). Web/mobile work replaces raw graphic path strings and ad-hoc emblem characters with a single approved typed icon module, removes duplicate responsive headers, relocates magic bracket-hack styles into theme tokens or named utilities, enforces semantic landmarks and heading order, and migrates test hooks to stable identifiers. Backend work removes dead/duplicated code, unifies DTO/validation/error conventions per service, externalizes magic values, and redacts log/response leaks — with zero changes to routes, contracts, status codes, or documented behavior. Execution uses parallel reviewers (at most 5 at a time) across disjoint modules with a single conflict-free consolidation record. Clarifications locked: all backend services in scope, mobile fully included, reviewer-approved visual parity plus critical-journey snapshots, deletion only on reference search plus tests plus runtime evidence, specification owner approves icon additions.

## Technical Context

**Language/Version**: TypeScript (strict mode) for `src/web/` and `src/mobile/`; Java 25 LTS with Spring Boot 4 for `src/api/`; active Node.js LTS only — Node.js 26 LTS primary, Node.js 24 LTS only where a verified frontend or Expo build dependency requires it.

**Primary Dependencies**: Web — React, Tailwind CSS, Vite; Mobile — React Native (Expo), Tailwind CSS; Backend — Spring Boot 4 microservices (per-service modules under `src/api/`); shared contract modules as documented interfaces.

**Storage**: MySQL (relational system of record), MongoDB (document store), Redis (ephemeral cache only), Apache Kafka (async events). No schema or migration changes are expected; any migration found necessary follows the constitution expand/contract path with rollout/rollback rehearsal.

**Testing**: Web — Vitest + React Testing Library (unit/component), Playwright (critical-journey E2E, Chrome/Firefox/Safari/Edge, 1920/768/375px); Mobile — Jest/Vitest + React Native Testing Library, Detox/Maestro/Appium on iOS and Android targets; Backend — JUnit, Mockito, JaCoCo, Spring Boot test slices, Testcontainers; before/after response comparison on touched routes; structure scans (path-string search, landmark/heading audit, selector audit); secret scanning across properties/yaml/compose/scripts.

**Target Platform**: Web browsers (Chrome, Firefox, Safari, Edge latest) plus 375px mobile viewports with multi-locale text; iOS and Android (simulators/emulators/devices); Linux containers in CI/CD and deployment.

**Project Type**: Multi-surface cleanup (web frontend + mobile app + backend microservices). No new product surface, no new API, no new storage engine.

**Performance Goals**: Zero observable behavior change on all touched routes (identical status codes and response shapes); all required in-scope test layers pass at release gate with >=95% coverage evidence; zero visual regressions on critical journeys (reviewer-approved parity plus snapshots).

**Constraints**: Behavior preservation is absolute (FR-010 — any observed difference is a defect); at most 5 parallel reviewers at a time across disjoint modules with no same-file concurrent edits and one conflict-free consolidation record; Node.js 20/EOL/non-LTS forbidden; Java 25 LTS pinned; ASD-STE100 for all reports; sole human owner approves exceptions with owner/rationale/risk/expiry/remediation.

**Scale/Scope**: Full `src/web/` layout/page/component inventory, full `src/mobile/` screen/component inventory, every backend API service in the repository; 27-role reviewer squad as specified.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| # | Principle / Gate | Status | Evidence / Notes |
|---|------------------|--------|------------------|
| I | Architecture boundaries, Java 25 LTS, Node.js active LTS, stack discipline | PASS | No new framework/runtime/storage; web stays React+TS+Tailwind, mobile stays Expo+RN+TS+Tailwind, backend stays Spring Boot 4; Java 25 and Node 26/24 pins unchanged |
| II | Contract-first, backward compatibility | PASS | FR-010 forbids route/contract/status/behavior change; before/after comparison plus contract/integration suites required; no expand/contract needed unless a hidden break is found (then treated as defect) |
| III | Zero-trust, RBAC, credential lifecycle, TLS, secret scanning | PASS | No auth/RBAC logic change; redaction of secrets from logs/responses plus negative tests strengthens compliance; TLS 1.2/1.3 untouched |
| IV | 95% coverage mandate per layer | PASS | Unit/integration/contract/E2E evidence required at release gate; mobile E2E on iOS+Android; traceable matrix where quantitative E2E unavailable |
| V | Observability, data platform, attack surface | PASS | No storage-engine change; no new ports; log redaction reduces sensitive-data exposure; no Redis-authoritative change |
| VI | Supply chain, Wiz/Semgrep/SCA, linting, Node pinning | PASS | No new dependencies except possibly the typed icon module (reviewed, pinned, scanned); ESLint/Checkstyle/SpotBugs enforced; Wiz zero-deprecated-runtime holds |
| VII | Scoped Playwright UX/QA, mobile-friendly web | PASS | Playwright critical journeys + 375px/768px/1920px states; reviewer-approved parity + snapshots; negative journeys where auth surfaces touched |
| VIII | Cache-safe authorization, IDOR defense, query-level scoping | PASS | No authorization/caching/pagination logic change; scope handling untouched |
| IX | Transactional consistency, domain validation | PASS | No state-transition or event-publish change |
| X | Fail-safe config, code-hygiene prohibitions, exact invariants | PASS | This feature directly implements the hygiene prohibitions (no raw path strings, no ad-hoc emblems, no bracket hacks, no duplicate headers, no legacy hook classes) with mandatory automated verification |
| XI | Threat modeling, zero-vulnerability target | PASS | Threat-model notes + negative-test evidence for touched auth/scoping surfaces; unresolved findings block merge unless risk-accepted |
| W1 | STE100 documentation standard | PASS | All reports/audits/sign-offs in ASD-STE100 |
| W2 | Sole owner, AI squad personas, ≤5 parallel, disjoint files, domain checks | PASS | FR-014 encodes the parallel/file-safety/consolidation rules; per-persona automated domain checks required |
| W3 | Exception ledger discipline | PASS | Any gate/coverage/control waiver needs sole-owner approval with owner/approver/rationale/risk/remediation/ISO expiry; no open-ended waivers |

No gate violations. Complexity Tracking is not required.

**Post-design re-check (Phase 1 complete)**: Research, data model, contracts, and quickstart add no product surface, no migrations, no contract changes, and no new dependencies beyond the reviewed typed icon modules. All gates above remain PASS. No new violations; no Complexity Tracking entries.

## Project Structure

### Documentation (this feature)

```text
specs/015-web-api-hygiene-cleanup/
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
├── web/                          # React + TypeScript + Tailwind frontend
│   ├── src/                      # layouts, pages, components, theme, icon module
│   ├── e2e/                      # Playwright critical-journey tests
│   └── tests/                    # Vitest unit/component tests
├── mobile/                       # React Native (Expo) + TypeScript + Tailwind
│   ├── src/                      # screens, components, theme, icon module
│   └── tests/                    # Jest/Vitest unit/component tests
├── api/                          # Java Spring Boot 4 microservices (all services)
│   ├── announcement/
│   ├── api-service/
│   ├── auth/
│   └── modules/
└── shared/                       # versioned shared/contract modules (if present)

specs/015-web-api-hygiene-cleanup/
├── contracts/                    # audit-record schemas (finding, icon, convention, consolidation)
└── checklists/
    └── requirements.md           # spec quality checklist (already validated 16/16)
```

**Structure Decision**: In-place cleanup within the existing `src/web/`, `src/mobile/`, and `src/api/` trees. No new top-level project, no new service, no storage change. The only additive module permitted is the single approved typed icon module per client (web, mobile), each reviewed, pinned, and scanned before use.

## Complexity Tracking

> **Fill ONLY if Constitution Check has violations that must be justified**

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| — | — | — |

No violations; no entries required.
