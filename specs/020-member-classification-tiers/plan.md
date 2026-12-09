# Implementation Plan: Member Classification Tiers

**Branch**: `020-member-classification-tiers` | **Date**: 2026-12-08 | **Spec**: `specs/020-member-classification-tiers/spec.md`

**Input**: Feature specification from `specs/020-member-classification-tiers/spec.md`

**Decision authority**: Hirekaan Micheal Hemen is the sole human decision-maker. The 27-agent squad acts only as automated review personas. The squad uses a maximum of 10 parallel workers at one time. Each worker edits only disjoint files.

**Language rule**: This plan uses ASD-STE100. Each sentence is short. Each sentence uses active voice. Each sentence uses one term for one concept.

## Summary

The feature adds three mutually exclusive tiers (`Guest`, `Standard Member`, `Verified Communicant`) scoped to one church. The backend enforces tier and scope on every request with per-request server-side tier re-checks. Upgrades follow validated paths with optimistic locking. Suspension limits the member to Guest-level access. Revocation removes all access. Each sermon and contribution carries a per-item eligibility flag. Each Guest creation, tier change, and blocked attempt writes one secret-free audit event. Audit failure rolls back the mutation. Web and mobile refresh tier state, purge cached restricted data on downgrade, and render tier guidance at 375px width. The plan reuses `MemberProfile`, `ScopeService`, `SecurityUtils`, and `AuditLog`. The plan adds a tier enum with version column, eligibility flags, uncached guard layers, and UI indicators.

## Technical Context

**Language/Version**: Java 25 LTS for backend services. TypeScript strict for web and mobile. React for web. React Native with Expo for mobile. Node.js 26 LTS is primary. Node.js 24 LTS is permitted only where a verified build dependency requires it.

**Primary Dependencies**: Spring Boot 4 microservices (`announcement`, `api-service`, `auth`, `jwt`). Web uses Vite, Vitest, React Testing Library, Playwright. Mobile uses Jest, React Native Testing Library, and Detox, Maestro, or Appium. Existing domain assets are `MemberProfile` with `CommunicantStatus`, `ScopeService`, `SecurityUtils`, and `AuditLog` with `AuditLogRepository`.

**Storage**: MySQL stores relational truth (members, tiers, eligibility flags, audit events). Schema changes use reviewed versioned migrations. Migrations are additive and reversible. Redis stores only ephemeral state with TTL and fallback. Kafka carries async tier-change events through the transactional outbox. MongoDB stores only non-relational data per existing collection contracts.

**Testing**: Backend uses JUnit, Mockito, JaCoCo, Spring Boot test slices, Testcontainers. Web uses Vitest and Playwright. Mobile uses Jest and device E2E on iOS and Android targets. Each required layer targets 95% or higher coverage. Security regression covers tier boundaries and cross-church denial.

**Target Platform**: Linux containers for backend. Web targets Chrome, Firefox, Safari, and Edge latest, including 375px viewport width. Mobile targets iOS and Android from one shared codebase.

**Project Type**: Multi-project system with backend services, web application, and mobile application.

**Performance Goals**: Unauthenticated Guest creation attempts receive denial in under 1 second. Guests reach general announcements within 2 minutes of sign-in. Backend denies excess privilege with zero staleness. Tier changes appear consistently on web and mobile within 60 seconds of commit.

**Constraints**: Authorization runs server-side on every protected request. Scope filtering runs in the database query before pagination. Denied and nonexistent protected resources return identical `403` responses where existence disclosure is a risk. Mobile purges cached restricted data on downgrade or revocation. UI meets WCAG 2.1 AA at 375px width and uses only approved icon primitives.

**Scale/Scope**: One member belongs to exactly one church. Three tiers are exhaustive. Eligibility flags are per sermon and per contribution. One audit event is written per Guest creation, tier change, and blocked attempt.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

- **I. Architecture boundaries**: Pass. Changes stay inside owning modules. Web uses React with TypeScript and Tailwind CSS. Mobile uses React Native with Expo from `src/mobile`. Backend uses Java Spring Boot 4 in `src/api`. Java 25 LTS and active Node.js LTS pins remain unchanged.
- **II. Contract-first**: Pass. The eligibility flag arrives as an additive nullable column with backfill. No breaking API change occurs. Tier transition endpoints use versioned contracts with old and new behavior coverage.
- **III. Zero-trust and RBAC**: Pass. Scope derives only from verified server-side principal claims. Client-supplied IDs receive validation against the authorized subtree. Missing or malformed claims deny the request fail-closed. No self-registration endpoint is added. No self-elevation path exists.
- **IV. 95% coverage**: Pass. The plan requires unit, integration, contract, security regression, and E2E layers with 95% or higher coverage and retained reports. No skip is permitted without a time-bound exception approved by Hirekaan Micheal Hemen.
- **V. Observability and data platform**: Pass. Logs are structured and secret-free and carry correlation ID. MySQL remains the relational truth store. Redis remains non-authoritative. Kafka use follows documented topic ownership.
- **VI. Supply chain and linting**: Pass. ESLint with TypeScript strict mode gates web and mobile. Checkstyle and SpotBugs gate backend. Semgrep, SCA scans, and secret scans run in CI and block on findings unless a time-bound risk acceptance exists.
- **VII. Playwright journeys**: Pass. Critical journeys cover Guest denial, onboarding upgrade, communicant approval, session refresh, downgrade purge, and 375px rendering with accessibility checks.
- **VIII. Cache-safe authorization and IDOR defense**: Pass. Guards run in an uncached layer before cached reads. Scope filtering runs in the query before pagination. Omitted optional fields keep no-change semantics. Negative tests cover cache reuse across principals and multi-page scoped results.
- **IX. Transactions and audit**: Pass. Side effects publish only after commit through the outbox. Audit failure rolls back the mutation. Audit payloads use Jackson serialization. Tests assert exact audit counts and reason codes.
- **X. Configuration and test integrity**: Pass. Migrations include precheck preconditions and index existence checks with `COUNT(DISTINCT index_name)`. Ports bind to loopback locally. Assertions verify exact status codes and exact scoped totals. No raw Unicode emojis enter UI code. No hardcoded secrets enter bundles.
- **XI. Threat modeling**: Pass. Threat notes cover IDOR, privilege escalation, broken object and function authorization, session staleness, injection, log leakage, exposed surfaces, and transition race conditions. Negative tests assert exact denial codes and zero side effects.
- **XII. Modularity and file hygiene**: Pass. Guards, validators, hooks, services, and views stay in single-responsibility files. UI files stay at or below 180 lines. Logic files stay at or below 200 lines. Functions stay at or below 35 lines. Test files stay at or below 300 lines. ESLint and Checkstyle size gates block violations unless Hirekaan Micheal Hemen records a formal exception.

## Project Structure

### Documentation (this feature)

```text
specs/020-member-classification-tiers/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
└── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
```

### Source Code (repository root)

```text
src/api/
├── announcement/        # announcement read guards, audience + eligibility + scope filters
├── api-service/         # member domain: tier enum, transitions, onboarding + communicant approval
├── auth/                # AuditLog sink, principal claims, shared guard contracts
└── jwt/                 # token claims consumed only as hints, never as authority

src/web/src/
├── pages/               # tier-gated routes, denial states, 375px layouts
├── components/          # tier indicator, guidance banners from approved icon catalog
├── hooks/               # headless tier state, session refresh, no JSX
├── services/            # API clients for tiers, announcements, contributions
└── context/             # session scope binding to assigned church

src/mobile/src/
├── screens/             # tier-gated screens, deep-link guard entry points
├── components/          # tier indicator, guidance views from approved icon catalog
├── hooks/               # headless tier state, offline purge logic, no JSX
├── api/                 # service clients for tiers, announcements, contributions
└── security/            # keystore session handling, scope binding, guard adapters
```

**Structure Decision**: The feature reuses the existing multi-project layout. Backend tier logic lives in `api-service` member domain with guard contracts shared from `auth`. Announcement filtering lives in `announcement`. Audit writes use the existing `auth` audit sink. Web changes live under `src/web/src` by layer. Mobile changes live under `src/mobile/src` by layer. No new top-level project is added.

## Complexity Tracking

No constitution violation requires justification. No entry is recorded.
