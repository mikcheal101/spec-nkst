# Implementation Plan: Member Mobile Onboarding

**Branch**: `019-member-mobile-onboarding` | **Date**: 2026-12-07 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/019-member-mobile-onboarding/spec.md`

## Summary

The member-facing mobile app (React Native plus Expo, one shared codebase for iOS and Android) authenticates members with system-generated credentials, forces a non-bypassable password rotation on first login, guides the member through profile onboarding with photo upload, and gates restricted features by verification status. The backend (Java Spring Boot 4 microservices) owns the rotation gate, church scoping, validation, state transitions, and audit. Design detail lives in [research.md](./research.md), [data-model.md](./data-model.md), [contracts/](./contracts/auth-contract.md), and [quickstart.md](./quickstart.md).

## Technical Context

**Language/Version**: TypeScript in strict mode for `src/mobile/`; Java 25 LTS for `src/api/`.

**Primary Dependencies**: React Native plus Expo, Tailwind CSS (NativeWind), `expo-secure-store`, React Native Testing Library for mobile; Spring Boot 4, Jackson, Spring Data, Liquibase for backend.

**Storage**: MySQL as the system of record for relational data (Member, MemberProfile, VerificationStatus, ChurchScope, AuditEvent); tenant-scoped object storage for passport photos with keys bound to server-side church scope; Redis for rate-limit counters and ephemeral state only.

**Testing**: Mobile: Jest or Vitest plus React Native Testing Library plus Detox, Maestro, or Appium on iOS targets and Android targets. Backend: JUnit plus Mockito plus JaCoCo plus Testcontainers-backed integration slices. Contract tests against the versioned contracts. Cross-stack E2E from mobile through the API on a representative integrated environment. Each required layer reaches 95% or more on in-scope code.

**Target Platform**: iOS and Android from one shared `src/mobile/` codebase; all screens work down to 375 px width; WCAG 2.1 AA for status and onboarding screens.

**Project Type**: Mobile application plus web service (mobile plus API).

**Performance Goals**: A first-time member completes rotation, onboarding, and views the correct status screen in under 10 minutes on a standard device. Rate-limited attempts return 429 plus Retry-After with no state change.

**Constraints**: Rotation is non-bypassable and enforced on every backend endpoint for non-rotated members; credentials live only in the encrypted platform keystore or keychain; audit logs never hold plaintext passwords, tokens, or secrets; scope derives only from verified server-side principal claims; TLS 1.2 or higher on deployed transport. Deployed-TLS verification evidence is tracked under reserved follow-up TBD-K8S-DEPLOY.

**Scale/Scope**: Church-scoped member base; six entities; three versioned contracts (auth, profile, verification); nine quickstart validation scenarios.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

- **I. Architecture boundaries**: Pass. Mobile work stays in `src/mobile/` with React Native plus Expo and TypeScript. Backend work stays in Spring Boot 4 microservices under `src/api/`. No new framework, runtime, or storage engine. No shared-module business rules.
- **II. Contract-first**: Pass. Three versioned contracts (auth 1.0.0, profile 1.0.0, verification 1.0.0) are additive only. No breaking change. No destructive schema change; migrations stay additive and prechecked.
- **III. Zero-trust and credential lifecycle**: Pass. Forced rotation precedes all protected access. Rate limits use per-principal plus per-source counters with non-disclosing 429 plus Retry-After and no state change. Secrets never enter logs, bundles, or responses. Scope derives from verified claims only.
- **IV. 95% coverage**: Pass. Plan requires unit, integration, contract, mobile E2E and component, and cross-stack E2E layers, each at 95% or more on in-scope code, with retained reports. No exclusion requested.
- **V. Observability and data platform**: Pass. MySQL owns relational truth; Redis stays non-authoritative with TTL and fallback; structured privacy-aware logs carry correlation IDs and never carry secrets.
- **VI. Supply chain and linting**: Pass. ESLint plus strict TypeScript for mobile; Checkstyle plus SpotBugs for backend; Semgrep SAST plus SCA scans block on critical or high findings; secret scans cover config and script formats. Pinned dependencies only.
- **VII. Scoped UX and QA**: Pass. Playwright-equivalent mobile E2E covers critical journeys and key states (loading, empty, validation error, denial, success, timeout) at 375 px and above with WCAG 2.1 AA checks.
- **VIII. Cache-safe authorization and IDOR defense**: Pass. Authorization precedes caching and pagination; client IDs validate against the authorized subtree; scope predicates apply in the query; omitted PATCH fields mean no change; negative tests assert exact denial codes and zero side effects.
- **IX. Transactional consistency**: Pass. State transitions validate before mutation; side effects publish after commit via outbox or after-commit; audit payloads use a real JSON serializer with exact-count assertions.
- **X. Fail-safe configuration and test integrity**: Pass. Migrations are deterministic, reversible, and prechecked; ports bind to loopback locally; assertions verify exact invariants; no raw SVG paths, raw Unicode symbols, or bracket-hack styling.
- **XI. Threat modeling**: Pass. Research covers IDOR, privilege escalation, rotation bypass, injection, log leakage, exposed surfaces, and race windows, with negative-test evidence per surface.

Post-design re-check: Pass. Research R-01 through R-08, the data model, the three contracts, and the quickstart guide introduce no new violation. No exception entry required.

## Project Structure

### Documentation (this feature)

```text
specs/019-member-mobile-onboarding/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
│   ├── auth-contract.md
│   ├── profile-contract.md
│   └── verification-contract.md
└── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
```

### Source Code (repository root)

```text
src/mobile/
├── src/
│   ├── screens/         # sign-in, forced rotation, onboarding, status screens
│   ├── components/      # forms, photo upload, status display
│   ├── hooks/           # session, draft, verification-status hooks
│   └── theme/           # tokens and shared styles
└── tests/               # unit, component, contract, mobile E2E

src/api/
├── auth/                # login, rotation gate, rate limits, token lifecycle
├── api-service/         # member, profile, media, verification endpoints
└── modules/             # shared contract and security modules
```

**Structure Decision**: Mobile plus API. Mobile code lives in `src/mobile/` (Expo, one codebase for iOS and Android). Backend code lives in existing `src/api/` microservices (`auth` for credential lifecycle and gating; `api-service` for profile, media, and verification). No new top-level project. No new storage engine.

## Complexity Tracking

No violation exists. No entry required.
