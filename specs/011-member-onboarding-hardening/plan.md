# Implementation Plan: Member Onboarding & First-Login Credential Hardening

**Branch**: `011-member-onboarding-hardening` | **Date**: 2026-12-02 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/011-member-onboarding-hardening/spec.md`

## Summary

Make member onboarding trustworthy and remove predictable credentials from the platform:

1. Replace the 200-item church dropdown with an accessible, authorization-scoped search/pagination combobox that consumes the existing paginated church endpoint and never presents a capped result set as complete.
2. Turn the add-member dialog into a bounded scroll container (sticky header/actions, focus management, virtual-keyboard-safe) that works at 375px, 768px, and 1920px.
3. Emit exactly one truthful outcome notification per creation attempt, including credential-issuance status and a single display of the generated temporary password.
4. Enforce first-login rotation for every account issued a generated, default, imported, or predictable credential (members, provisioned admins/staff, seeded root super-admin): 12+ character composition policy, identity/common-password rejection, 30-day temporary-credential expiry, rate limiting, session revocation, and audit — enforced server-side in both `auth` and `api-service`.
5. Force the seeded super-admin through both password rotation and profile completion (full name, email, phone) before any administrative capability, with a dedicated onboarding gate.
6. Add an idempotent, paginated rollout backfill that flags existing accounts whose active credential still matches the predictable initial value, without mass password resets.

## Technical Context

**Language/Version**: Java 21, Spring Boot 4.0.6 (`auth` and `api-service`); TypeScript ~5.8, React 19.0, Vite 6.3

**Primary Dependencies**: Spring Web/Security/Validation/Data JPA/Liquibase/Actuator/Micrometer, Kafka, Redis, MySQL; TanStack Query 5, React Router 7, react-hot-toast, i18next; JUnit 5/Mockito/MockMvc/Testcontainers; Vitest 4 + React Testing Library; Playwright 1.60

**Storage**: MySQL via Liquibase is authoritative for `users`, credentials, members, churches, scopes, and audit. Redis remains non-authoritative for rate limiting and step-up tokens. Kafka carries the existing `member-created`/`user-updated` integration events; no plaintext credential is ever placed on Kafka. No new datastore or dependency is introduced.

**Testing**: Maven/JUnit/Mockito/Spring Boot slices/Testcontainers (MySQL, Redis, Kafka) in `src/api/auth` and `src/api/api-service`; Vitest + RTL in `src/web`; Playwright cross-stack E2E in `src/web/e2e`. Release-gate evidence requires >=95% **line/statement and branch** coverage for in-scope backend units (JaCoCo), >=95% coverage of in-scope integration and contract surfaces, and >=95% line/branch coverage for in-scope web modules (Vitest coverage), or a documented time-bound exception.

**Target Platform**: Linux/Docker-hosted Spring Boot microservices behind nginx; modern desktop and mobile browsers.

**Project Type**: Web application with microservice backend (`src/api/auth`, `src/api/api-service`) and React frontend (`src/web`).

**Performance Goals**: Church search p95 < 500 ms server-side over a 25-church corpus and selectable in < 10 s with <= 3 interactions after typing (SC-001, SC-002), verified by `T141`/`T142`; member-creation notification latency is measured from the client receiving the final `POST /api/v1/members` response (`response` event) to the outcome notification becoming visible, p95 <= 2 s across success, validation, conflict, authorization, and unexpected-error cases (SC-004) in the integrated Playwright journey (`T128`/`T143`), not a unit-test DOM; super-admin onboarding duration is measured from the gated sign-in response to the first successful administrative route render, including one validation recovery, with each measured account < 2 min (SC-010); provisioning latency and failures are recorded by the `T126` metrics; sign-in and first-login rotation p95 < 2 s over 40 samples each (SC-013), asserted by `T143` in the integrated `T128` run. All quantitative timing (SC-004, SC-010, SC-013) is asserted in `T128`; `T101`/`T085` are behavioral only. Timing is collected by the `T144` helper and written to `src/web/test-results/timing.json` by `T143`.

**Constraints**: Zero plaintext credential storage or logging; one-time display only; TLS in the Kubernetes deployment for the credential-bearing internal call and public API (verified by the reserved follow-up spec `TBD-K8S-DEPLOY`); local Docker Compose is a non-deployment dev/test stack with synthetic credentials only; 30-day temporary-credential expiry; 12+ character composition policy; canonical phone formatting at write and sign-in; church required; no step-up deadlock during first login; server-side enforcement in every service, not just hidden UI; additive migrations; all API claims/response changes additive; church scope derived server-side and filtered before pagination; existing member search/list behavior unchanged; four-browser Playwright coverage; no new runtime libraries.

**Scale/Scope**: 25 churches in the selector performance corpus, tens of thousands of member accounts, two backend services, one web app, 5 user stories, 58 functional requirements, 13 success criteria.

**Deployment assumptions**: Local Docker Compose is a non-deployment development/test stack using synthetic credentials only. TLS termination for the public API and TLS/mTLS for the credential-bearing internal hop are required in the Kubernetes deployment and are verified by the reserved follow-up spec **`TBD-K8S-DEPLOY`**; this feature verifies local container configuration and documents the deferred control (T134/T136). `TBD-K8S-DEPLOY` is the durable tracking ID for that deferral and must be named wherever deferred TLS verification is referenced.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Gate | Status | Notes |
|------|--------|-------|
| I. Architecture Boundaries & Stack Integrity | PASS WITH RECORDED EXCEPTION `CE-011-01` | All work stays inside the existing React/TypeScript web app and Spring Boot 4 services. Credential and identity state remain owned by `auth`; member/church records remain owned by `api-service`. The only new cross-service call is an authenticated internal credential-provisioning endpoint. **Recorded exception**: the current `src/web` app has no Tailwind dependency and uses plain CSS (`App.css`); this feature follows the existing convention rather than introducing a partial Tailwind setup. See `CE-011-01` below for owner, risk, expiry, and remediation. |
| II. Contract-First Evolution & Backward Compatibility | PASS WITH PLAN | User columns, JWT claims, sign-in fields, member-create response fields, and a new internal endpoint are additive. Existing endpoints keep their shapes; new fields are optional for old consumers. Liquibase changes are additive with preconditions. A compatibility matrix and old/new consumer tests are required in `research.md` Decision 9. |
| III. Zero-Trust Security, Credential Lifecycle & RBAC Enforcement | PASS | Gates are enforced in `auth` and `api-service` filters from verified token claims plus authoritative user state; deny-by-default; fail closed. Temporary passwords are generated server-side, shown once, never logged or stored in plaintext. Rate limits reuse `RateLimitService` on sign-in, credential verification at sign-in, credential reset, token refresh, and first-login rotation, returning `429` + `Retry-After`; first-login rotation avoids the step-up deadlock while still requiring the current temporary password. Credential-bearing hops (internal provisioning and the member-create response) use TLS in deployed environments; local compose is development-only. |
| IV. Comprehensive Test Execution & 95% Coverage Mandate | PASS WITH PLAN | Layered plan covers unit (policy, canonicalization, state machine), integration (Liquibase, repositories, filters, internal endpoint with Testcontainers), contract (additive schemas), web unit, and cross-stack Playwright journeys. Targeted runs gate each implementation task; release gate requires >=95% per in-scope layer or a time-bound exception. |
| V. Observability, Operability, Data Platform & Attack Surface Discipline | PASS WITH PLAN | Structured audit events for issuance, rotation, reset, onboarding, and backfill summary; metrics for gate denials, provisioning latency/failures, and expired credentials. Internal endpoint is not exposed through nginx and requires a shared service secret over the private compose network. Backfill is paginated and bounded. |
| VI. Supply Chain Security, Enforceable Vulnerability Gates & Linting | PASS | No new runtime dependency. Password policy uses the JDK plus a small embedded common-password denylist. ESLint/Checkstyle/SpotBugs/Semgrep/SCA/secret scanning remain enforced. |
| VII. Scoped Web UX/QA Automation & Negative Security Tests | PASS WITH PLAN | Playwright covers searchable church selection, required-church blocking, dialog scrolling at three widths, single success/error notification, forced rotation, super-admin onboarding, expired credential, and direct-navigation denial, across the release-gate browsers, with accessibility assertions. |
| VIII. Cache-Safe Authorization, Multi-Tenant IDOR Defense & Query-Level Scoping | PASS | The selector reuses the existing scoped church endpoint (`searchByIdIn`/`searchAll`), which applies scope in SQL before pagination. No new cache stores authorization results. Negative tests use two principals and multi-page scoped results. |
| IX. Transactional Consistency & Domain Validation | PASS WITH PLAN | Member insert commits inside an explicit `TransactionTemplate` boundary **before** credential provisioning and event publication. `member-created` uses the durable outbox described in `data-model.md` §6 (table, `claimed_at`/`claimed_by` lease, `event_id` dedup via `member_processed_events`) and §5 (row written in the member transaction, post-commit dispatch with broker-ack checks and bounded retries). A rollback publishes nothing and leaves no row. Provisioning runs only after commit; a failure leaves the member `PENDING`/`FAILED` and never rolls it back. Retry discriminates by canonical username with no orphan identity and emits no credential-issued success event. |
| X. Fail-Safe Configuration, Tooling & Test Integrity | PASS | Liquibase prechecks column/index existence with safe guards; internal endpoint fails closed when the secret is absent; tests assert exact status/error codes and exact audit counts, not loose matches. |
| XI. Adversarial Threat Modeling & Zero-Vulnerability Engineering | PASS WITH PLAN | Threat model covers credential interception, replay, expiry bypass, refresh-token escape from the gate, direct API calls during onboarding, privilege escalation, internal-endpoint spoofing, IDOR on member ids, and race conditions in provisioning. Negative tests and threat notes are required artifacts. |

**Post-Design Re-check**: PASS. The Phase 1 artifacts keep identity state authoritative in `auth`, enforce gates in both services, make all contracts additive, avoid plaintext persistence, and keep church scoping query-level. No Complexity Tracking entry is required.

### Constitution Exception Record

**CE-011-01 — Principle I (web stack mandates Tailwind CSS), time-bound**

Authoritative entry: `.specify/memory/constitution.md` → *Constitution Exception Register*. This table mirrors it for plan review.

| Field | Value |
|-------|-------|
| Principle | I. Architecture Boundaries & Stack Integrity — `src/web` MUST use React + TypeScript + Tailwind CSS |
| Scope | `src/web` presentation layer for `011-member-onboarding-hardening` only; no other component |
| Owner | Platform Web Lead (feature owner, `011-member-onboarding-hardening`) |
| Rationale | The existing `src/web` app has no Tailwind dependency and uses plain CSS (`App.css`). Retrofitting Tailwind inside this security-focused feature would mix a platform-wide UI migration into credential/onboarding work and inflate the change and risk surface. |
| Risk assessment | Low: no new styling system or runtime dependency, no data/security behavior change; the deviation is pre-existing and confined to presentation. Visual regression risk is covered by the responsive Playwright cases (T115/T128). |
| Expiry date | 2027-06-30 |
| Remediation plan | A dedicated follow-up spec migrates the whole web app to Tailwind CSS and closes `CE-011-01`; tracked on the feature roadmap and re-reviewed before the expiry date. |
| Status | Open, time-bound. Automatically becomes a release blocker on 2027-06-30 until renewed or remediated (Constitution Governance & Exceptions). |

## Project Structure

### Documentation (this feature)

```text
specs/011-member-onboarding-hardening/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── threat-model.md                                  # T130
├── e2e-coverage-matrix.md                           # T145
└── contracts/
    ├── identity-credentials.openapi.yaml
    └── member-onboarding.openapi.yaml
```

### Source Code (repository root)

```text
src/
├── api/
│   ├── auth/
│   │   ├── src/main/java/com/mikkytrionze/auth/
│   │   │   ├── user/
│   │   │   │   ├── api/
│   │   │   │   │   ├── AuthController.java              # sign-in/refresh/sign-out; sign-up removed (T146)
│   │   │   │   │   ├── FirstLoginController.java        # NEW: rotate temporary credential
│   │   │   │   │   ├── OnboardingController.java        # NEW: admin self-profile/status
│   │   │   │   │   ├── UserGovernanceController.java    # generated password on provisioning
│   │   │   │   │   ├── InternalCredentialController.java# NEW: internal provisioning + relink (no nginx route)
│   │   │   │   │   ├── request/FirstLoginChangePasswordRequest.java   # NEW
│   │   │   │   │   ├── request/OnboardingProfileRequest.java          # NEW
│   │   │   │   │   ├── response/OnboardingStatusResponse.java         # NEW
│   │   │   │   │   └── response/SecurityState.java                    # NEW: canonical security claims
│   │   │   │   ├── application/
│   │   │   │   │   ├── service/
│   │   │   │   │   │   ├── AuthServiceImpl.java
│   │   │   │   │   │   ├── CredentialLifecycleService.java   # NEW
│   │   │   │   │   │   ├── CredentialAuditService.java       # NEW
│   │   │   │   │   │   ├── PasswordPolicyService.java        # NEW
│   │   │   │   │   │   ├── TemporaryCredentialService.java   # NEW
│   │   │   │   │   │   ├── OnboardingService.java            # NEW
│   │   │   │   │   │   ├── ExistingCredentialBackfill.java   # NEW (ApplicationRunner)
│   │   │   │   │   │   └── UserGovernanceService.java
│   │   │   │   │   └── validation/
│   │   │   │   ├── domain/
│   │   │   │   │   ├── model/User.java                  # additive credential/profile fields
│   │   │   │   │   └── repository/UserRepository.java   # lookups for backfill/profile
│   │   │   │   └── infrastructure/
│   │   │   │       ├── security/SecurityStateFilter.java # NEW: deny gated access
│   │   │   │       ├── security/InternalServiceTokenFilter.java # NEW: /internal guard
│   │   │   │       ├── security/AuthTokenFilter.java     # B1 claim matrix
│   │   │   │       └── config/WebSecurityConfig.java
│   │   │   ├── common/application/strategy/impl/MemberCreatedStrategy.java
│   │   │   └── common/infrastructure/observability/CredentialMetrics.java # NEW
│   │   ├── src/main/resources/
│   │   │   ├── db/changelog/v2/015-alter-users-credential-onboarding-fields.xml  # users columns + indexes only
│   │   │   ├── db/changelog/v2/016-create-member-processed-events.xml           # auth consumer dedup table
│   │   │   ├── db/changelog/v2/017-create-credential-backfill-state.xml         # backfill cursor table
│   │   │   └── security/common-passwords.txt             # small denylist resource
│   │   └── src/test/java/com/mikkytrionze/auth/...
│   └── api-service/
│       ├── src/main/java/com/mikkytrionze/churchmanagement/
│       │   ├── member/
│       │   │   ├── api/MemberController.java             # create result + issuance retry
│       │   │   ├── api/response/MemberCreateResponse.java# NEW
│       │   │   ├── application/service/MemberServiceImpl.java
│       │   │   ├── infrastructure/credentials/CredentialProvisioningClient.java # NEW
│       │   │   └── infrastructure/messaging/outbox/MemberEventOutbox*.java # NEW outbox + dispatcher
│       │   ├── shared/
│       │   │   ├── security/JwtAuthFilter.java           # security-state denial
│       │   │   ├── security/SecurityStateReader.java     # NEW: canonical claim reader
│       │   │   └── util/PhoneNumberNormalizer.java       # NEW
│       │   └── profile/                                  # unchanged member profile path
│       ├── src/main/resources/db/changelog/v2/016-member-event-outbox.xml # NEW
│       └── src/test/java/com/mikkytrionze/churchmanagement/...
├── web/
│   ├── src/
│   │   ├── components/
│   │   │   ├── ChurchCombobox.tsx                        # NEW accessible search selector
│   │   │   ├── CredentialReveal.tsx                      # NEW one-time credential panel
│   │   │   └── SecurityGate.tsx                          # NEW rotation/onboarding redirect
│   │   ├── context/AuthContext.tsx                       # parse security-state claims
│   │   ├── hooks/
│   │   │   ├── useChurches.ts                            # search hook, no 200 cap
│   │   │   ├── usePeople.ts                              # create result typing
│   │   │   ├── useSecurityState.ts                       # NEW first-login/onboarding API
│   │   │   └── useBodyScrollLock.ts                      # NEW dialog body-scroll lock (T118)
│   │   ├── pages/
│   │   │   ├── Members.tsx                               # selector, dialog scroll, notifications
│   │   │   ├── FirstLogin.tsx                            # NEW rotation page
│   │   │   ├── Onboarding.tsx                            # NEW super-admin profile page
│   │   │   ├── Profile.tsx                               # post-onboarding profile editing (T099)
│   │   │   └── Settings.tsx                              # provisioning credential display
│   │   ├── services/api.ts                               # new endpoints/types
│   │   ├── shared/i18n/*.json
│   │   ├── shared/utils/securityState.ts                 # NEW: parse additive claims (T026)
│   │   ├── App.tsx                                       # /first-login, /onboarding routes
│   │   └── App.css                                       # dialog scroll/sticky actions
│   ├── scripts/
│   │   ├── prepare-e2e-auth.mjs                          # bootstrap onboarding + rotation-safe fixture
│   │   └── seed-churches-25.mjs                          # NEW 25-church E2E loader (T142)
│   └── e2e/
│       ├── church-selector-performance.spec.ts           # NEW 25-church paging/latency (T142)
│       ├── member-onboarding-hardening.spec.ts           # NEW cross-stack journey (T115/T128)
│       └── helpers/
│           ├── axe.ts                                    # existing a11y helper (T115/T128)
│           └── timing.ts                                 # NEW timing helper (T144)
└── docker-compose.yaml                                   # INTERNAL_AUTH_TOKEN wiring only
```

The `api-service` performance fixture and test are
`src/test/resources/fixtures/churches-25.sql` and
`src/test/java/com/mikkytrionze/churchmanagement/performance/ChurchSelectorScaleTest.java` (T141).

The tree lists new and materially changed production files; the complete file set — including existing
files modified by Phase 9 (`ProfileSecurityController.java`, `AuthController.java`, `AuthServiceImpl.java`,
`UserLookupServiceImpl.java`, the removed `SignupRequest.java`, and the web `useAuth.ts`/`Settings.tsx`) and
all test files — is enumerated in `tasks.md`.

**Structure Decision**: Keep the existing web + microservice layout. Identity and credential state stay in `auth`; member/church data stay in `api-service`; the web app extends existing pages/hooks. No new service is introduced.

## Phase 0: Outline & Research

All unknowns are resolved in [research.md](./research.md). Key outcomes:

- Credential provisioning is a synchronous, authenticated internal `auth` call made by `api-service` after the member transaction commits (explicit `TransactionTemplate` boundary). The member and `member_outbox_events` row commit atomically; dispatch, lease, retry, and `event_id` deduplication follow `data-model.md` §6 (table, lease, dedup) and §5 (provisioning flow). Plaintext exists only in the provisioning and create responses; Kafka never carries it. If provisioning fails after commit the member remains saved with `PENDING`/`FAILED`; retry discriminates repeats by canonical username (`memberId` is audit correlation only) and never creates a second identity.
- One-time display is response-only. A lost response is recovered through an authorized reset, never by re-reading storage.
- Mandatory rotation and onboarding are represented as additive JWT claims plus authoritative user state; both `auth` and `api-service` filters deny gated access, fail closed, and re-evaluate on refresh.
- First-login rotation uses a dedicated endpoint that requires the temporary password but not step-up, removing the current deadlock while keeping normal change-password step-up.
- Password policy is a single server-side component (12+ chars, upper/lower/number/symbol, identity/common rejection) applied to member provisioning, admin provisioning, self-service change, reset, and first-login rotation. `ProfileSecurityController` and the `UserGovernanceService` reset/provision paths must delegate to it; direct `PasswordEncoder.encode` calls on caller-supplied passwords are prohibited by the C1 bypass guard.
- The `member-created` consumer (`MemberCreatedStrategy`) is link-only: it never creates an account and never sets a credential. It resolves the canonical username already created by internal provisioning and applies the `user-updated` link through `auth`'s single publisher; if the account does not exist yet, it defers/retries within the bounded consumer policy instead of creating one. Credential retry and reconciliation trigger the same publisher through `POST /internal/v1/credentials/relink`, so `api-service` never publishes `user-updated` itself.
- The public `POST /api/v1/auth/sign-up` route is removed, including `registerUser`, `SignupRequest`, the security allow-list entry, and the web `authApi.register`/`useRegister` wiring; administrative provisioning uses `POST /api/v1/users`.
- Phone canonicalization is a deterministic formatting-only normalizer duplicated in `auth` and `api-service` with identical unit-test vectors, because adding a shared module would change every service Docker build for a small pure function.
- User credential/onboarding state is stored as additive columns on `users`; no new credential table is needed.
- Existing affected accounts are flagged by a bounded, idempotent runtime backfill that compares BCrypt hashes to the predictable value; no password is mass-reset.
- The super-admin profile is owned by `auth` under `/api/v1/auth/onboarding`, because the seeded identity has no member record and the existing member profile endpoint requires one.
- The church selector reuses the existing scoped `GET /api/v1/churches` search (name/address/parent) with page-based fetching; no backend search change is required.
- The E2E bootstrap is migrated to complete seeded onboarding and to rotate generated fixture credentials through the new first-login endpoint.

## Phase 1: Design & Contracts

- [data-model.md](./data-model.md) defines the additive `users` fields, credential/onboarding state machine, validation rules, DTOs, and the Liquibase migration/rollback.
- [contracts/identity-credentials.openapi.yaml](./contracts/identity-credentials.openapi.yaml) defines sign-in claim/response extensions, first-login rotation, onboarding profile/status, generated admin provisioning, and the internal provisioning endpoint.
- [contracts/member-onboarding.openapi.yaml](./contracts/member-onboarding.openapi.yaml) defines the member-create result, credential-status/retry contract, and the existing church search contract used by the selector.
- [quickstart.md](./quickstart.md) defines runnable end-to-end validation scenarios for church selection, dialog behavior, notifications, rotation, expiry, onboarding, rollout backfill, and negative-security paths.

### Implementation sequencing (for `/speckit.tasks`)

1. Add the Liquibase migration, `User` fields, repositories, password-policy service, phone normalizer, and unit tests.
2. Add sign-in/refresh security-state claims, the cross-service gate filters, first-login rotation endpoint, and negative tests.
3. Add internal credential provisioning, idempotency, member-create result/status/retry, the member event outbox and dispatcher, and integration tests.
4. Add super-admin onboarding endpoints and gate, then the rollout backfill with an operational switch.
5. Update admin provisioning to generate credentials and return them once; update the provisioning UI; remove the public sign-up route and migrate the web admin flow to `POST /api/v1/users`.
6. Rebuild the church selector, dialog scrolling, required-church validation, and outcome notifications with web unit tests.
7. Add `/first-login` and `/onboarding` pages, AuthContext gating, and route guards.
8. Update the E2E bootstrap and add the cross-stack Playwright spec; run targeted suites per task, then release-gate evidence.
