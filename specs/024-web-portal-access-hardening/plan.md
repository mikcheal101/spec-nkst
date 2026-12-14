# Implementation Plan: Web Portal Access Hardening

**Branch**: `024-web-portal-access-hardening` | **Date**: 2026-12-13 | **Spec**: `specs/024-web-portal-access-hardening/spec.md`

**Input**: Feature specification from `specs/024-web-portal-access-hardening/spec.md`

**Decision-maker**: Hirekaan Micheal Hemen is the sole human decision-maker. No other human sign-off is required.

**Language rule**: Authors write all plans and audit outputs in ASD-STE100 (Simplified Technical English). Authors use short sentences. Authors use active voice. Authors use one term for one thing.

## Summary

The web portal must admit authorized roles only (`ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, plus explicitly assigned leadership titles with authority), deny plain members with a clear inline page, enforce strict mutual separation with the mobile application (mobile iOS and Android serve plain members only and deny leadership and admin roles), redirect first-login sign-out to login at once, remove the admins page and invite-admin flow fully, fix the announcement modal layout and the 500 error on valid payloads, and fix the Baptism control to one toggle switch. The plan splits work into three disjoint streams: web role gating and admin removal, first-login sign-out and member form UX, and announcement modal and backend 500 fix. Each stream uses disjoint files. A maximum of 10 parallel workers applies. All outputs meet Article VIII ceilings and 95% coverage gates.

## Technical Context

**Language/Version**: TypeScript strict mode on Node.js 26 LTS (web); Java 25 LTS on Spring Boot 4 (API).

**Primary Dependencies**: React + Tailwind CSS (web `src/web/`); Spring Boot 4 microservices (API `src/api/`); React Native + Expo (mobile, unchanged except regression checks and the conditional T063 deny-path fix).

**Storage**: MySQL (relational record store, Flyway/Liquibase migrations); MongoDB (document store where used); Redis (ephemeral cache only); Kafka (async events). No new store is required.

**Testing**: Web: Vitest + React Testing Library (unit/component), Playwright + TypeScript in `src/web/e2e/` (E2E, Chrome/Firefox/Safari/Edge, 1920px/768px/375px). API: JUnit + Mockito + JaCoCo + Spring Boot slices + Testcontainers (unit/integration), contract tests for touched API paths. Coverage gate: 95% per required layer.

**Target Platform**: Web portal (desktop/tablet/mobile viewports); backend services on private subnets with TLS; mobile application (iOS and Android) as mutual-separation regression surface (plain members pass, leadership and admin roles fail).

**Project Type**: Web application + backend microservices + mobile regression surface.

**Performance Goals**: First-login sign-out redirect completes within 2 seconds. Announcement creation returns success for valid payloads with no 500 responses. Modal renders with zero clipped text at 375px width.

**Constraints**: Article VIII ceilings (180 lines per `*.tsx`, 200 lines per `*.ts`/`*.java`, 35 lines per function/method). New ESLint and Checkstyle size rules apply to touched and new files first and honor active exception CE-023-01. Pre-existing unrelated over-ceiling files stay out of scope and fail no build. Zero task-ID comment diaries. Zero raw Unicode emojis in UI code. WCAG 2.1 AA for contrast, touch target (44px minimum), focus, labels. Deny-by-default RBAC enforced on the server. Client checks are UX aids only.

**Scale/Scope**: Touched surfaces only: web portal routes/guards/navigation, first-login page, announcement modal + `POST /api/v1/announcements`, add-member Baptism section, removed admins/invite-admin code. Mobile scope is regression and negative-access verification only, plus a conditional deny-path fix in T063 if verification fails. No other mobile behavior change is in scope.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Status | Evidence |
|-----------|--------|----------|
| I. Architecture boundaries and stack | PASS | Web stays React+TS+Tailwind in `src/web/`; API stays Spring Boot 4 in `src/api/`; mobile unchanged except regression checks and the conditional T063 deny-path fix. |
| II. Contract-first and compatibility | PASS | Removed invite-admin endpoints return standard not-found (clarified Q2); no silent semantic change; contract tests cover old calls. |
| III. Zero-trust RBAC, deny by default | PASS | Server enforces role check on every protected API (`403` for plain members); client gate is UX aid; no self-elevation path. |
| IV. 95% coverage, test-first | PASS | Plan requires targeted tests per touched flow plus full in-scope suites at release gate with per-layer 95% evidence. |
| V. Observability and data platform | PASS | Structured logs with correlation IDs; no secrets in logs; MySQL remains record store; Redis stays ephemeral. |
| VI. Supply chain, SAST, lint gates | PASS | ESLint + strict TS, Checkstyle + SpotBugs, Semgrep, SCA, secret scans block merge on violations. |
| VII. Scoped Playwright UX and a11y | PASS | E2E covers denial page, sign-out redirect, removed routes, modal layout, Baptism control at 375px; WCAG 2.1 AA checks. |
| VIII. Cache-safe auth and IDOR defense | PASS | Role check runs in uncached layer before cached reads; scope derives from server claims; exact denial codes tested. |
| IX. Transactional consistency | PASS | Announcement creation keeps one record per logical create; retry with the same idempotency key returns the same id; simultaneous identical submissions without a shared key create one record and reject the loser with `409 Conflict`; audit uses a local transactional database row in the announcement service, with a post-commit transactional outbox only when forwarding to `audit-ledger-service`. |
| X. Fail-safe config and test integrity | PASS | Invalid payloads return `400`/`422` with field errors and zero state change; exact assertions required. |
| XI. Threat model and zero vulnerabilities | PASS | Negative tests for cross-church denial, privilege escalation, unauthorized create; threat notes in PR. |
| XII. Modularity and file hygiene | PASS | Splits keep ceilings; no god files; concise comments only. |

No constitution exception is requested. Any ceiling breach requires a new entry approved by Hirekaan Micheal Hemen before merge.

## Project Structure

### Documentation (this feature)

```text
specs/024-web-portal-access-hardening/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
│   ├── announcement-create.md
│   ├── web-denial.md
│   └── removed-routes.md
└── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
```

### Source Code (repository root)

```text
src/web/src/
├── pages/                  # FirstLogin, routes, removed admins page deletion
├── components/             # Announcement modal, Baptism toggle, denial page
├── context/                # AuthContext session clearing
├── services/               # API clients (announcement, invite-admin removal)
├── hooks/                  # Headless role-gate and form hooks
├── shared/                 # i18n (admins strings removal), constants
└── styles/                 # Modal and toggle styles (Tailwind tokens)

src/web/e2e/                # Playwright journeys (denial, sign-out, modal, Baptism)
src/web/tests/              # Vitest unit/component tests

src/api/announcement/       # Announcement microservice
├── api/                    # AnnouncementController
├── application/service/    # AnnouncementServiceImpl (create, idempotency, timestamps)
├── domain/                 # Announcement model, validators, mappers
└── infrastructure/         # Persistence adapters, audit sink

src/api/api-service/        # Gateway/dashboard (AnnouncementClient wiring if touched)
src/api/auth/               # Auth guards and role claims (if touched)

src/mobile/src/auth/        # Mobile role guard (conditional T063 deny-path fix only)
```

**Structure Decision**: The plan uses the existing web + microservice layout. Web changes stay in `src/web/src/` split by type/validation/service/hook/view/style. API changes stay in `src/api/announcement/` split by controller/service/domain/infrastructure. No new top-level project is created.

## Complexity Tracking

> No constitution violations require justification. The table stays empty.

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| None | — | — |

## Phase 0: Research (see `research.md`)

- Decision D1: Inline unauthorized-access page for plain members (clarified Q1). No auto-redirect. Session stays active.
- Decision D2: Full deletion of admins page and invite-admin endpoints (clarified Q2). Old calls receive standard not-found.
- Decision D3: Idempotent announcement creation with concurrency guard (clarified Q3 plus H1-M4 resolution). A retry with the same idempotency key returns the same id. Simultaneous identical submissions without a shared key create one record only. The loser receives `409 Conflict`. One audit row is written in a local transactional database row in the announcement service. Forwarding to `audit-ledger-service` uses a post-commit transactional outbox per Principle IX only.
- Decision D4: One toggle switch for Baptism (clarified Q4). No layered checkbox. Duplicate `members/` and `Members/` files merge into one canonical file that matches standard repository directory casing. All imports point to the canonical file.
- Decision D5: Zoneless `expiresAt` means church operating zone local time (clarified Q5). Full ISO with offset keeps its instant.
- Decision D6: 500 root-cause fix for the announcement backend (code inspection confirms three escape paths: duplicate-title unique violation on retry, gRPC church-resolution failure, enum/body-mapping failure; `GlobalExceptionHandler` lacks mappings for `HttpMessageNotReadable`/`DataIntegrityViolation`/gRPC errors; no audit write and no idempotency exist today). The fix adds typed handlers, an idempotency guard, unknown-role rejection, church-zone timestamp normalization, and an audit write.
- Decision D7: Strict mutual client separation (H1 resolution). The web portal admits `ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, plus explicitly assigned leadership titles with authority. The web portal denies plain members. The mobile application admits plain members for self-service and denies leadership and admin roles. Verification covers iOS and Android targets with positive and negative cases.

## Phase 1: Design (see `data-model.md`, `contracts/`, `quickstart.md`)

- Data model documents User, Authorized role, Plain member, Session, Announcement, Baptism state with fields, validation rules, and state transitions.
- Contracts document announcement creation (success/error shapes), web denial behavior, and removed-route behavior.
- Quickstart documents runnable validation for each user story, including 375px checks and negative security journeys.

## Post-Design Constitution Re-check

- Re-check passes with no new violations. Design adds no new store, no new framework, no new public contract beyond fixed behavior. All changes stay inside touched modules. Coverage, lint, SAST, SCA, and secret gates still apply unchanged.
