<!--
Sync Impact Report
- Version change: 3.1.1 → 3.1.2
- Version change: 3.1.2 → 3.1.3 (PATCH: closed CE-011-01 and CE-013-01 after `014-web-tailwind-migration`; no principle change)
- Modified principles:
  - III. Zero-Trust Security, Credential Lifecycle & RBAC Enforcement: clarified deployment-time TLS policy expectations (modern TLS only, obsolete protocol/weak cipher rejection), production data-at-rest encryption requirement, and non-bypassable promotion gates for required quality/security checks.
  - XI. Adversarial Threat Modeling & Zero-Vulnerability Engineering: negative-test evidence must record exact denial/failure status or error code and assert zero unauthorized side effects for every touched security/control surface.
- Added sections: none
- Removed sections: none
- Templates/commands reviewed: .specify/templates/plan-template.md, tasks-template.md, spec-template.md, checklist-template.md, commands/*.md (no runtime contradictions found; templates remain generic)
- Follow-up TODOs: none — CE-011-01 and CE-013-01 were closed on 2026-12-05 by `014-web-tailwind-migration`
- Exception register: CE-011-01 and CE-013-01 moved to Closed on 2026-12-05 (remediation complete); no principle change
-->
# church-management-system Constitution

## Project

| Field | Value |
|---|---|
| **Name** | church-management-system |
| **Constitution Version** | 3.1.3 |
| **Ratified** | 2026-11-29 |
| **Last Amended** | 2026-12-05 |

---

## Core Principles

### I. Architecture Boundaries & Stack Integrity (NON-NEGOTIABLE)

The platform MUST maintain explicit architectural boundaries across its stack:

- **Web frontend (`src/web/`)**: The web application MUST be built with React using TypeScript and Tailwind CSS, following established project conventions and producing a maintainable, component-driven UI.
- **Mobile cross-platform app (`src/mobile/`)**: The mobile application MUST be built with React Native (Expo) using TypeScript and Tailwind CSS to deliver cross-platform iOS and Android experiences from a shared codebase in `src/mobile/`. Mobile implementations MUST follow established Expo/React Native project conventions, maintain platform-specific handling only where necessary, and preserve consistent behavior across supported platforms unless a platform difference is explicitly required and documented.
- **Backend (`src/api/`)**: Java Spring Boot 4 microservices exclusively. Spring Boot 3 MUST NOT be used because it carries known vulnerabilities. Each microservice MUST own its domain logic, runtime configuration, and data access behavior within its bounded context.

Each application/service MUST have clear ownership of its domain, persistence interactions, and published contracts. Cross-service coupling MUST occur only through documented interfaces (HTTP/gRPC APIs, approved shared contract modules, or asynchronous events).

Shared modules/libraries (e.g. security/JWT starters, proto/contract libraries) MUST be versioned, independently testable, and free of application-specific business rules.

New frameworks, runtimes, storage engines, or cross-cutting platform dependencies MUST align with the owning component's stack and include documented rationale; governance-impacting changes require a constitution amendment.

**Rationale**: Clear boundaries and stack discipline reduce coupling, enable independent evolution of web, mobile, and Spring Boot microservice components, and make failures diagnosable in a distributed system.

---

### II. Contract-First Evolution & Backward Compatibility (NON-NEGOTIABLE)

All external/internal APIs, service contracts, Kafka topics/event schemas, shared DTOs/protobufs, and
consumer-affecting database schemas MUST be treated as versioned contracts.

Before adding a database migration, generated column, index, or constraint, developers MUST verify existing
database columns, JPA/entity mappings, repository contracts, and current migration history for schema/entity
alignment. Migrations MUST be additive, necessary, and aligned to the actual persisted model; redundant or
misaligned schema changes MUST NOT be introduced.

Backward compatibility on all breaking schema/API migrations is mandatory by default. No breaking API,
event, schema, persistence contract, or client-visible behavior change may be merged without:

1. a written compatibility/impact analysis;
2. an explicit migration plan (e.g. expand/contract, dual-read/dual-write, versioned endpoint/topic/schema,
   or equivalent safe strategy);
3. rollout sequencing, verification steps, and a tested rollback plan;
4. consumer/stakeholder communication and migration timeline; and
5. automated contract/integration coverage validating old and new behavior during any compatibility window.

HTTP/gRPC APIs MUST remain compatible for existing clients unless a new major version is introduced and
affected consumers are migrated or explicitly supported.

Database schema changes MUST be forward-compatible across rolling deployments. Destructive operations
(drop/rename/type narrowing/constraint tightening with data risk) MUST follow expand-contract and include
safe data migration/backfill steps when data is added, removed, or rewritten.

Kafka producers and consumers MUST handle schema evolution safely. Event changes MUST be additive or
versioned; consumers MUST tolerate unknown fields/versioned payloads per contract; producers MUST NOT
silently change message semantics.

**Rationale**: Contract discipline prevents deployment-order failures, consumer breakage, and data loss across
microservices and asynchronous integrations. Verifying schema/entity alignment before migration work prevents
avoidable churn, broken fresh-install migrations, and drift between persistence and domain models.

---

### III. Zero-Trust Security, Credential Lifecycle & RBAC Enforcement (NON-NEGOTIABLE)

Zero-trust MUST be enforced at every trust boundary. Network location, cluster placement, service-to-service locality, or internal origin MUST NOT be treated as sufficient authorization.

Every protected UI action invoking protected behavior, API/service endpoint, event handler, and administrative operation MUST enforce authentication and authorization appropriate to its risk and trust boundary.

RBAC MUST be explicit, least-privilege, deny-by-default for protected resources, and auditable. Authorization decisions MUST be enforced server-side; client-side checks are UX aids only and MUST NOT be relied upon for security.

- Tenant/church hierarchy scope MUST be derived strictly from verified server-side principal claims and authoritative authorization data. Client-supplied church, tenant, or user IDs MUST NOT grant scope and MUST be validated against the principal's authorized subtree before use in any query, mutation, or response.
- Authorization MUST fail closed. Missing, malformed, expired, or unverifiable claims, authorization errors, and authorization-dependency failures MUST deny the operation with a standardized error and MUST NOT fall back to broader scope.
- Self-role assignment and self-elevation are prohibited. Role, permission, scope, and assignment mutations MUST be authorized by a principal with independent authority and MUST NOT accept the target principal's self-attestation.
- Any account created with a default, generated, imported, or otherwise predictable credential MUST complete mandatory password rotation at first successful login before protected access, data, or administrative capability is granted. The rotation MUST invalidate the predictable credential and be auditable.
- Authentication, password reset (including administrator-issued credential reset), credential verification, token refresh, and first-login rotation endpoints MUST enforce rate limiting with per-principal and per-source limits, returning standardized, non-disclosing `429` responses with `Retry-After`; a rate-limited attempt MUST change no state and MUST NOT disclose whether the account exists.

Secrets, credentials, private keys, tokens, and sensitive connection strings MUST NEVER be hardcoded, committed to source control, written to logs, or exposed in client bundles/responses. Use environment variables, secret stores, or approved runtime injection.

Secret scanning MUST cover all configuration formats, including `.properties`, `.yml`/`.yaml`, compose files, scripts (Bash, PowerShell, Python), and any other tracked config format. Scans MUST inspect file contents directly, MUST run independently of `.git` presence, and MUST NOT rely on repository metadata to locate candidate files.

Sensitive data in transit MUST use TLS. Local Docker Compose is a non-deployment development/test environment using synthetic credentials only; TLS is mandatory in deployed environments, and verification of deployed TLS is owned by the deployment specification (for example, the Kubernetes manifests). When deployed TLS verification is deferred, the deferral MUST name a reserved follow-up spec ID (for example, `TBD-K8S-DEPLOY`) in the plan, spec, tasks, and deployment documentation so the outstanding control remains auditable until that spec verifies it. Deployed public and credential-bearing internal transport MUST use modern TLS configuration, reject obsolete protocol versions and weak cipher suites, and provide auditable verification evidence.

Sensitive data at rest MUST be protected according to data classification and platform capabilities; production authoritative data stores and their persistent volumes/backups MUST be encrypted at rest, with encryption configuration and verification evidence captured in deployment/release artifacts.

Input validation, output encoding/serialization safety, secure defaults, and dependency vulnerability management MUST be applied to all exposed surfaces. Security review is mandatory for auth/RBAC, data access, cryptography, file handling, external integrations, and infrastructure-facing changes. Production promotion gates for required quality/security checks MUST be non-bypassable: an artifact that fails a required gate MUST NOT be manually deployed/promoted without a time-bound, approved exception recorded with owner, rationale, risk assessment, expiry date, and remediation plan.

**Rationale**: Zero-trust RBAC, fail-closed scope derivation, credential lifecycle controls, and complete secret scanning protect users and data from cross-tenant access, stolen credentials, and leaked secrets in distributed deployments.

---

### IV. Comprehensive Test Execution & 95% Coverage Mandate (NON-NEGOTIABLE)

All production changes MUST include a risk-appropriate automated test strategy. During active feature
implementation, teams MUST prioritize core functionality, targeted tests for touched behavior, and fast scoped
test runs that provide rapid feedback. Before feature completion, release-gate verification, or merge, all
required in-scope test layers MUST be properly executed (not skipped, not disabled, not pending) with auditable
evidence. Test-first/TDD is REQUIRED for new behavior and bug fixes: define/update tests, verify failure for
the intended reason, implement, then refactor while keeping tests green.

**Active development (mandatory fast feedback):** After each change to a touched file or flow, developers MUST run the targeted unit, integration, contract, and Playwright tests that cover that change. Targeted runs MUST complete and pass before the next implementation task begins; any failing targeted test MUST be fixed before further implementation work. Multi-layer coverage matrices, full cross-stack E2E suites, full critical-journey Playwright suites, and migration rollout/rollback rehearsals are release-gate activities and MUST NOT be used as mid-build convergence loops while tasks remain incomplete. Deferring these release activities does not waive or reduce the final obligation.

**Final release gate (mandatory):** minimum 95% test coverage for in-scope production code in every component
touched by a change, enforced per required test layer with auditable evidence in CI/review:

- **Unit tests**: MUST be executed and MUST achieve >=95% line/statement coverage and >=95% branch coverage
  for in-scope units/modules when tooling supports branch metrics; otherwise >=95% line/statement coverage plus
  explicit branch-risk review is required. Unit tests MUST cover business logic, validation, mapping, state transitions,
  and error/edge handling.

- **Integration tests**: MUST be executed and MUST achieve >=95% coverage of in-scope integration surfaces
  (routes/controllers/endpoints, repositories/data access, service wiring, messaging adapters, configuration
  boundaries, external dependency adapters, and MySQL/MongoDB/Redis/Kafka interactions when the component is touched). Integration
  tests MUST exercise real or production-representative dependencies using Testcontainers, local emulators, or approved harnesses.

- **Contract tests**: MUST be executed and MUST achieve >=95% coverage of in-scope public contract paths,
  including success, validation/error, authorization, idempotency for retriable operations, and backward-compatibility
  scenarios for changed APIs/events/schemas/protobufs.

- **End-to-end (E2E) tests**: MUST be executed and MUST achieve >=95% coverage of in-scope critical user
  journeys, business workflows, and cross-component scenarios affected by the change, run against an integrated
  environment representative of production behavior for the changed flow.
  - For the **web application (`src/web/`)**: E2E coverage MUST include in-scope critical journeys across
    Chrome, Firefox, Safari, and Edge.
  - For the **cross-platform mobile application (`src/mobile/`)**: E2E coverage MUST include in-scope critical
    journeys on iOS and Android simulators/emulators or devices, with platform-specific behavior validated for each affected platform.
  - **Cross-stack E2E (frontend-to-API and mobile-to-API)**: For any feature that spans the web or mobile
    client and one or more backend API services, E2E tests MUST exercise the full request/response flow from the
    client layer through to the API (`src/api/`) and back. These tests MUST run against a representative
    integrated environment using real or Testcontainers-backed services or an approved staging harness; mocking at
    the network boundary is insufficient for cross-stack E2E coverage. Cross-stack E2E scenarios MUST cover the
    critical happy paths, key error/failure paths, and authorization-sensitive flows introduced or modified by
    the feature. When a feature touches both web and mobile clients, cross-stack E2E coverage MUST be provided
    for both.
  - When quantitative E2E instrumentation is unavailable, teams MUST provide a traceable E2E
    coverage matrix demonstrating >=95% coverage of in-scope acceptance criteria/journeys, including browser/
    platform coverage for affected web/mobile and cross-stack flows, and MUST NOT claim compliance without that evidence.

**Coverage tooling by component:**

| Component | Unit / Integration | Contract / E2E |
|---|---|---|
| Web (`src/web/`) | Vitest, React Testing Library | Playwright |
| Mobile (`src/mobile/`) | Jest/Vitest, React Native Testing Library | Detox, Maestro, or Appium (or equivalent approved tool) |
| Backend (`src/api/`) | JUnit, Mockito, JaCoCo, Spring Boot test slices, Testcontainers | Contract tooling + integrated E2E harnesses for in-scope API surfaces |

Coverage reports for each required layer MUST be retained and reviewable in CI/PR.

Exclusions MUST be narrow, documented, and justified; generated code or unreachable defensive branches require an explicit justification. Exclusions MUST NOT be used to bypass meaningful coverage. Disabled/skipped tests are prohibited unless covered by a time-bound, approved exception with owner, rationale, and expiry date.

Bug fixes MUST include executed regression tests. Contract/schema changes MUST include executed compatibility tests. Security-sensitive changes MUST include executed negative and authorization tests.

CI and local verification gates MUST fail on any test failure, missing required test layer execution, coverage below 95% for any required in-scope test layer at release-gate/merge time, or unapproved coverage exception. An exception is valid only when documented with owner, rationale, risk assessment, expiry date, and remediation plan.

**Rationale**: Fast scoped feedback accelerates active development, but failures occur at unit, integration,
contract, and workflow boundaries; executing and evidencing high coverage across all layers at release gate
provides confidence in correctness, compatibility, and regression control.

---

### V. Observability, Operability, Data Platform & Attack Surface Discipline (NON-NEGOTIABLE)

Services and apps MUST be operable in production with structured logs, actionable metrics, and correlation/trace identifiers enabling end-to-end diagnosis across UI/API/service/Kafka/database flows.

Logs MUST be structured and privacy-aware: include sufficient debug context (correlation ID, operation, status, latency/error category) while excluding secrets and minimizing sensitive personal data.

**Data platform rules:**

- **MySQL** MUST be the system of record for all durable relational data. Schema changes MUST be managed through reviewed, versioned migrations (e.g. Flyway or Liquibase). MySQL MUST NOT be replaced with another relational engine without a constitution amendment.
- **MongoDB** MUST be used as the system of record for non-relational/document data. Each collection's schema expectations and indexing strategy MUST be documented. MongoDB MUST NOT be used for data that naturally belongs in a relational model.
- Production data access to MySQL and MongoDB MUST use least-privilege, individually attributed accounts, explicit approval, and audited break-glass procedures. Ad-hoc CLI or unapproved tooling access outside an approved incident/change record is prohibited. GUI admin tools are optional local conveniences and MUST NOT be required for schema management or production data access.
- Every database, Redis instance, Kafka broker/controller, gRPC endpoint, and admin interface MUST bind to a private network: `127.0.0.1` in local compose files and private subnets with TLS and authentication in deployed environments. Public exposure is prohibited unless an explicit, documented, time-bound exception with owner, rationale, and expiry date is approved; any approved exposure MUST still require TLS and authentication.
- **Redis** MUST be used only for caching, ephemeral coordination, rate limiting, or similarly non-authoritative state unless a specific design is explicitly approved. TTL/eviction/fallback behavior MUST be considered; Redis outages MUST NOT corrupt durable truth in MySQL or MongoDB.
- **Apache Kafka** MUST be used for asynchronous integration/event streaming with clear topic ownership, delivery/idempotency expectations, schema governance, retention, consumer group behavior, and replay considerations.

Integrations MUST define timeouts, retries with backoff/jitter, idempotency for retriable operations, dead-letter/error handling, and health/readiness checks.

Performance-sensitive changes MUST be measured. Designs MUST avoid N+1 queries, unbounded retries, unbounded queues/streams, uncontrolled memory growth, and missing pagination/limits on large datasets.

**Rationale**: Observability, disciplined data-platform use, least-privilege access, and private network binding reduce attack surface and preserve reliability, diagnosability, and safe evolution.

---

### VI. Supply Chain Security, Enforceable Vulnerability Gates & Linting (NON-NEGOTIABLE)

All first-party code and all third-party dependencies introduced or updated in church-management-system MUST be continuously vetted for known vulnerabilities and MUST meet enforceable quality and security gates before merge or production release.

**Vulnerability scanning:**

- **Wiz** MUST be used for cloud/infrastructure-layer security scanning, covering container images, infrastructure-as-code, cloud configuration posture, and runtime workload risk across the platform. Wiz findings at CRITICAL or HIGH severity MUST block deployment or be formally risk-accepted with owner, rationale, and expiry date before proceeding.
- **Semgrep** MUST be used for static application security testing (SAST) across all components (`src/web/`, `src/mobile/`, `src/api/`). Semgrep rulesets MUST include OWASP Top 10 patterns, secrets detection, injection risks, insecure deserialization, and component-appropriate security rules. Semgrep MUST run in CI on every PR. CRITICAL or HIGH SAST findings MUST block merge unless a time-bound risk acceptance with owner, rationale, and expiry date is recorded.
- Additional SCA (Software Composition Analysis) tooling MUST be applied to detect vulnerable third-party dependencies:
  - `src/web/` and `src/mobile/`: npm audit or equivalent (e.g. Snyk, Socket) MUST run in CI and block on CRITICAL or HIGH CVEs in direct and transitive dependencies unless a time-bound risk acceptance with owner, rationale, and expiry date is recorded.
  - `src/api/`: OWASP Dependency-Check, Snyk, or equivalent MUST run in CI and block on CRITICAL or HIGH CVEs in Java dependencies (Maven/Gradle) unless a time-bound risk acceptance with owner, rationale, and expiry date is recorded.
- Scan results for Wiz, Semgrep, and SCA tooling MUST be retained as CI artifacts and reviewable per PR/deployment.

**Third-party dependency governance:**

- All new third-party libraries and packages MUST be reviewed for: known CVEs, maintenance health (last release, open issues, abandonment signals), license compatibility, and necessity (prefer existing approved dependencies over introducing new ones).
- Dependencies MUST be pinned to exact or tightly bounded versions in all component manifests. Open/wildcard version ranges are prohibited.
- Dependencies flagged with CRITICAL or HIGH CVEs MUST be remediated or risk-accepted with owner, rationale, and expiry date under the following rules:
  - Critical: MUST be remediated before the next production deployment or risk-accepted with owner, rationale, and expiry date.
  - High: MUST be remediated within 7 days or risk-accepted with owner, rationale, and expiry date.
  - Medium/Low: MUST be tracked and remediated in the next scheduled maintenance window.

**Enforced linting and static analysis:**

- Strict linting MUST be enforced for all components and MUST run in CI on every PR, blocking merge on violations:
  - `src/web/`: ESLint with security-focused plugins (e.g. `eslint-plugin-security`, `eslint-plugin-react`, `@typescript-eslint`) configured to enforce type safety, secure coding patterns, and project conventions. TypeScript strict mode MUST be enabled.
  - `src/mobile/`: The same ESLint configuration as `src/web/`, adapted for React Native/Expo. TypeScript strict mode MUST be enabled.
  - `src/api/`: Checkstyle and SpotBugs (or an approved equivalent such as PMD) MUST enforce Java coding standards and flag common security anti-patterns. The SpotBugs security plugin MUST be enabled.
- Linting configuration MUST be committed to source control, version-controlled, and MUST NOT be suppressible globally without a constitution amendment. Per-line/per-rule suppressions are permitted only when accompanied by an inline comment justifying the exception.
- Semgrep rules and linting configurations MUST be reviewed and updated at least quarterly or when a significant new vulnerability class is disclosed.

**Enforced negative security testing:**

- Every PR touching authentication, authorization, RBAC, tenant/church scoping, or protected data access MUST include executed negative security tests for cross-tenant/cross-church isolation, privilege escalation (including self-role assignment), and unauthorized access.
- Missing negative security tests MUST block merge unless a time-bound risk acceptance with owner, rationale, and expiry date is recorded.

**Rationale**: First-party defects and vulnerable dependencies are primary attack vectors. Enforced SAST, SCA, Wiz, linting, and negative security tests provide layered defense and make risk acceptance explicit rather than implicit.

---

### VII. Scoped Web UX/QA Automation & Negative Security Tests (NON-NEGOTIABLE)

Playwright E2E coverage MUST target critical user journeys and key UI states introduced or modified in the web application (`src/web/`). The target is complete coverage of in-scope critical journeys, not exhaustive coverage of every decorative interaction.

**Scope and coverage:**

- Critical journeys MUST include login, registration (where the product supports self-registration; this platform has no public sign-up route and provisions accounts administratively), password reset, first-login password rotation, profile management, navigation into protected areas, sub-church/hierarchy creation and administrator assignment, authorization-denial paths, form submissions that mutate state, and any workflow designated critical by the risk assessment.
- Key UI states MUST include loading, empty, validation error, conflict, authorization denial, success, timeout/network failure, keyboard/focus, and responsive layouts at 1920px desktop, 768px tablet, and 375px mobile.
- All interactive components MUST have component/unit coverage for rendering and behavior; Playwright MUST cover those components when they participate in a critical journey or key UI state.
- Critical journeys MUST be verified on Chrome, Firefox, Safari, and Edge latest versions.
- Accessibility checks MUST verify ARIA labels, semantic HTML, color contrast >= WCAG AA, and visible focus indicators for critical journeys and key UI states. **WCAG 2.1 AA is the project accessibility standard** referenced by feature requirements and MUST be named explicitly in acceptance criteria.
- Negative security journeys for authorization-denied access, cross-church isolation, and privilege-escalation attempts MUST be included whenever a PR touches auth/RBAC/scoping behavior.

**Tooling and execution:**

- Playwright MUST be used for all web UX/QA E2E tests. No alternative E2E tool may be introduced without a constitution amendment.
- Tests MUST be written in TypeScript and stored in `src/web/e2e/` alongside existing test files.
- During active feature implementation, targeted Playwright runs for touched critical journeys MUST be run before moving to the next implementation task, and any failure MUST block further work until fixed.
- The full in-scope critical-journey Playwright suite MUST be executed and pass before feature completion, release-gate verification, or merge, and MUST block merge on any failure.
- Tests MUST produce HTML and JUnit reports retained as CI artifacts.
- Visual regression snapshots MUST be limited to critical workflows and key UI states; decorative or non-critical snapshots MUST NOT be used to satisfy this principle.

**Compliance and verification:**

- PRs MUST include:
  - links to Playwright test files covering critical journeys and key UI states introduced or modified;
  - evidence of targeted and release-gate test execution in CI (test output logs or screenshots); and
  - a brief UX/QA coverage summary listing verified critical journeys, key states, and negative security journeys.
- Exceptions MUST be time-bound and documented with owner, rationale, risk assessment, and expiry date.

**Rationale**: Scoped Playwright automation protects critical user journeys and key UI states without turning incidental UI details into release blockers, while mandatory negative journeys prevent auth/RBAC regressions from reaching users.

---

### VIII. Cache-Safe Authorization, Multi-Tenant IDOR Defense & Query-Level Scoping (NON-NEGOTIABLE)

Authorization and tenant/church scoping MUST be enforced before caching and before pagination:

- Authorization or scope checks MUST NOT be placed inside `@Cacheable` methods (or equivalent cached/memoized paths) unless the cache key includes the authenticated principal and its effective scope, and cache entries provably cannot be served to a different principal.
- The default design MUST authorize in an uncached layer (controller, facade, or uncached wrapper) before any cached read. Principal-scoped caches are permitted only when key isolation is proven by a regression test with two principals.
- Tenant/church hierarchy scope MUST be derived strictly from verified server-side principal claims and authoritative authorization data. Client-supplied IDs MUST NOT be trusted as scope; every client-supplied church/tenant/object ID MUST be validated against the principal's authorized subtree before the ID is used for lookup, mutation, or response construction.
- Every object reference crossing a trust boundary MUST have explicit ownership/containment validation to prevent IDOR and cross-tenant or cross-church access. A valid identifier alone MUST NOT authorize access.
- Self-role assignment and self-elevation are prohibited in every object/function authorization path. Scope-changing operations MUST be authorized independently of the target principal.
- Authorization MUST fail closed on missing claims, claim-verification errors, scope-resolution errors, and dependency failures. Errors MUST NOT broaden scope or skip object-level validation.
- Scope filtering MUST be applied in the database query (WHERE clause / repository predicate) before pagination. Filtering paged results in memory MUST NOT be used to enforce scope; pages and totals MUST reflect the scoped result set.
- Omitted optional fields on partial updates (`PATCH`, nullable DTO fields) MUST mean "no change". They MUST NOT be interpreted as destructive resets, nulling, or re-parenting. Explicit clearing or re-parenting MUST be expressed by a distinct, documented contract element (explicit flag, dedicated endpoint, or command).
- Every authorization-sensitive cached or paginated surface MUST have tests covering a cache hit by a second principal, a scoped result set spanning multiple pages, cross-tenant/cross-church denial with exact status/error codes, and zero side effects on denial.

**Rationale**: A cache key that ignores the principal turns one user's authorization check into another user's data access. Trusting client IDs, post-pagination filtering, or error fallbacks that broaden scope creates IDOR and cross-tenant data leakage. Treating omitted fields as resets silently destroys relationships and hierarchy state.

---

### IX. Transactional Consistency & Domain Validation (NON-NEGOTIABLE)

State transitions MUST preserve consistency between persistent state, domain invariants, and external consumers:

- Domain hierarchy, scope, and eligibility invariants MUST be validated before any state mutation, including soft deletes, assignments, status transitions, and audit writes. Validation failures MUST prevent the mutation.
- External side effects (Kafka/role events, notifications, webhooks) MUST be published only after a successful commit, via a transactional outbox or transaction synchronization (`afterCommit`). Publishing before commit is prohibited.
- Event publishing failures MUST fail the originating mutation cleanly (rollback or explicit, tested compensation). Logging and swallowing publish errors is prohibited.
- Structured audit payloads MUST be serialized with a proper JSON serializer (for example, Jackson `ObjectMapper`). Manual string concatenation or hand-rolled escaping is prohibited.
- Audit records MUST represent exactly one outcome per transition. Tests MUST assert exact audit counts and reason codes, not mere presence.

**Rationale**: Events emitted before commit or after swallowed failures leave the database and authorization consumers disagreeing about roles and privileges. Hand-built JSON yields invalid audit records that cannot be parsed or trusted during incident review.

---

### X. Fail-Safe Configuration, Tooling & Test Integrity (NON-NEGOTIABLE)

Configuration, migrations, developer tooling, and tests MUST fail safely and prove exact invariants:

- Schema migrations MUST precheck data validity before DDL or constraint mutations; fail-fast preconditions MUST execute before any unique key, index, or constraint is created or dropped. Index existence checks MUST use `COUNT(DISTINCT index_name)`, never raw `information_schema.statistics` row counts.
- Dev/test tooling MUST degrade gracefully when optional local binaries (browsers, Edge, test runners) are absent. Configuration loading MUST NOT throw for unrelated suites, and explicitly configured executable paths MUST be honored.
- Repository and Git automation MUST be opt-in, scoped to named files or directories, and use safe temp-file handling. Arbitrary caller-supplied paths MUST NOT be deleted; `git add .` MUST NOT be used by automation hooks.
- Local compose files MUST bind non-public infrastructure ports (databases, Redis, Kafka, admin UIs, gRPC) to loopback (`127.0.0.1`) unless an explicit, documented, time-bound exception with owner, rationale, and expiry date is approved. Deployed environments MUST use private subnets, TLS, and authentication for the same surfaces.
- Secret-scanning guards MUST inspect configuration file contents directly across `.properties`, `.yml`/`.yaml`, compose, and script formats, and MUST NOT depend on `.git` presence.
- Test assertions MUST verify exact invariants — exactly one winner, exactly one active row, exact status codes, exact error codes — not loose upper bounds (`<= 2`) or overly broad string matches (for example, any message containing "duplicate"). Security controls MUST NOT be mocked away in tests that claim to verify those controls.

**Rationale**: Unsafe tooling, host-wide ports, incomplete secret scans, and weak assertions turn real defects into passing builds. Exact invariants and fail-safe configuration keep local development repeatable and make review evidence trustworthy.

---

### XI. Adversarial Threat Modeling & Zero-Vulnerability Engineering (NON-NEGOTIABLE)

Every feature, endpoint, query, UI flow, and configuration change MUST be engineered, reviewed, and tested from an attacker's perspective before completion. Threat-model evidence MUST identify the trust boundaries crossed and the concrete defenses and negative tests for:

- IDOR and cross-tenant/cross-church access, including client-supplied identifiers and stale scope;
- privilege escalation, including self-role assignment and self-elevation;
- broken object-level and function-level authorization;
- credential and session weaknesses, including forced first-login rotation on predictable initial credentials, rate limiting, token refresh, and logout/revocation;
- injection and unsafe serialization/query construction;
- data leakage in logs, responses, caches, and error messages;
- exposed ports/services and unauthenticated administrative surfaces; and
- race conditions, duplicate writes, and TOCTOU gaps between authorization checks and mutations.

The target is zero known, unremediated CRITICAL or HIGH vulnerabilities. Any identified vulnerability or missing negative test MUST block completion and merge unless formally risk-accepted with owner, rationale, and expiry date. Risk acceptance MUST NOT substitute for a required negative test on an auth/RBAC/scoping change without explicit approval recorded in the PR.

Security regression tests MUST assert exact denial status/error codes, exact scoped result totals/content, and zero unauthorized side effects. Every negative security/control test evidence artifact MUST record the expected and observed exact denial/failure status or error code and explicitly confirm zero unauthorized side effects (no state change, no data leak, no privilege widening, no unauthorized network exposure). Threat-model notes, negative-test evidence, and risk-acceptance records MUST be included in the PR and retained as reviewable artifacts.

**Rationale**: Defensive engineering that starts from the attacker's perspective finds authorization gaps, credential weaknesses, and race conditions before release. Blocking completion on unresolved vulnerabilities or missing negative tests keeps the zero-vulnerability target enforceable.

---

## Technology & Platform Constraints

| Component | Stack |
|---|---|
| Web frontend (`src/web/`) | React, TypeScript, Tailwind CSS; build/test via Vite/Vitest/Playwright as configured |
| Mobile app (`src/mobile/`) | React Native (Expo), TypeScript, Tailwind CSS; cross-platform iOS + Android from shared codebase; documented platform-specific adaptations only when necessary |
| Backend (`src/api/`) | Java Spring Boot 4 microservices; Spring Boot conventions for configuration, dependency management, Actuator/health/operability, security, test slices, and integration testing |
| Storage (relational) | MySQL — primary durable relational store; schema changes via reviewed versioned migrations (Flyway/Liquibase); production data access via least-privilege, audited, approved break-glass procedures; private network + TLS + auth |
| Storage (non-relational) | MongoDB — document/non-relational data store; collection schemas and indexing documented; production data access via least-privilege, audited, approved break-glass procedures; private network + TLS + auth |
| Cache/Ephemeral | Redis — non-authoritative cache/ephemeral state only; TTL/eviction/fallback required; outages MUST NOT corrupt MySQL or MongoDB truth; private network + TLS + auth |
| Messaging | Apache Kafka — async events/streaming with documented contracts and compatibility; brokers/controllers on private network + TLS + auth |
| Security scanning | Wiz (infra/cloud/container posture) + Semgrep (SAST, all components) + SCA tooling (npm audit/Snyk for web+mobile; OWASP Dependency-Check/Snyk for Java) |
| Linting & static analysis | ESLint + TypeScript strict mode (`src/web/`, `src/mobile/`); Checkstyle + SpotBugs (`src/api/`) — all enforced in CI, blocking on violations |

**Configuration**: Runtime configuration MUST be externalized (no hardcoded environment-specific values). Component-specific build, lint, typecheck, and test commands MUST be documented or discoverable and enforced in CI for `src/web/`, `src/mobile/`, and each service/module under `src/api/`.

---

## Development Workflow & Quality Gates

Work MUST follow the spec-driven flow (spec → clarify → plan → tasks → implement → verify) with constitution compliance checked during clarification, planning, and review.

**Feature branching & spec creation (NON-NEGOTIABLE for `/speckit.specify`)**:

- Every spec created using `/speckit.specify` MUST be created on a new feature branch; the command MUST NOT
  create or update feature specs directly on long-lived shared branches (`main`, `master`, `staging`,
  `develop`, or equivalent protected integration branches) unless an explicitly approved, documented exception
  with owner, rationale, and expiry date is recorded.
- The new feature branch MUST be created from the current branch by default. If the user explicitly requests a
  different base, the base MUST be `staging` or another explicitly named branch; the selected base MUST be
  recorded in the command/spec context.
- Before writing spec artifacts, `/speckit.specify` MUST ensure the working tree is on the correct new feature
  branch (or create/switch to it through the approved `before_specify` hook/script flow). If branch creation/
  switching cannot be completed safely, the command MUST stop and report the blocker instead of writing spec
  files on an unintended branch.
- The spec directory/feature metadata MAY follow the active Spec Kit feature-directory conventions, but branch
  isolation is mandatory regardless of directory naming.

### Pre-Plan Clarification Gate (NON-NEGOTIABLE for `/speckit.plan` and `/speckit.implement`)

Before `/speckit.plan` or `/speckit.implement` runs, `/speckit.clarify` MUST systematically probe all ambiguous or underspecified areas, specifically: authentication; authorization/RBAC; multi-tenant/hierarchy scoping; credential/session lifecycle; error/edge cases; concurrency; and UX/data behavior. Targeted questions MUST continue until no material ambiguities remain. Any unresolved material ambiguity MUST block planning and implementation; it MUST be resolved in the spec rather than deferred to implementation.

### Verification Cadence & Release Gates (NON-NEGOTIABLE)

Active feature development and final release-gate verification MUST be explicitly separated:

- **During active feature implementation**: Teams MUST prioritize core functionality, targeted tests for
  touched behavior, and schema/entity alignment. Before adding migrations or generated columns, developers MUST
  verify existing database columns and JPA mappings. After each touched file/flow change, teams MUST run the
  targeted unit, integration, contract, and Playwright tests for that change before starting the next task; any
  failure MUST be fixed before moving on. Repeated audit/convergence loops, full per-layer coverage matrix
  generation, full critical-journey E2E suites, and release-gate evidence collection MUST NOT be required mid-build
  while core feature tasks and targeted tests are still incomplete.
- **At feature completion / release gate**: Once core feature tasks and targeted tests pass, teams MUST run
  convergence/audit checks and complete release-gate verification before merge. This includes all required
  in-scope test layers, per-layer >=95% coverage evidence or approved time-bound exceptions with owner/rationale/
  expiry date, Liquibase rollout/rollback rehearsals for schema changes, full cross-stack E2E runs for
  client/API features, full critical-journey Playwright suites for web changes, and quickstart/compliance sign-off evidence required by the feature artifacts.
- **No weakening of controls**: Deferring heavy verification to feature completion does NOT waive, reduce, or
  defer the final obligation. Missing release-gate evidence remains merge-blocking unless a time-bound, approved
  exception with owner, rationale, risk assessment, expiry date, and remediation plan is documented.

PRs MUST include:
- change summary and risk assessment;
- adversarial threat-model notes and negative-test evidence for touched surfaces;
- clarification record showing no material ambiguities remain for planning/implementation;
- test evidence for every required touched layer (unit/integration/contract/E2E); and
- rollout/rollback notes for operationally significant or contract/schema changes.

**Required gates before merge for touched components:**

1. targeted unit, integration, contract, and Playwright tests for every touched file/flow executed during active implementation with passing evidence;
2. full in-scope unit, integration, contract, cross-stack E2E, and critical-journey Playwright suites executed at release gate;
3. >=95% coverage evidence for each required in-scope test layer (unit, integration, contract, E2E or traceable journey matrix) or an approved time-bound exception with owner, rationale, and expiry date;
4. lint/static analysis (ESLint/Checkstyle/SpotBugs) and type checks, blocking on violations;
5. Semgrep SAST scan, blocking on CRITICAL or HIGH findings unless a time-bound risk acceptance with owner, rationale, and expiry date is recorded;
6. SCA dependency vulnerability scan (npm audit/Snyk and OWASP Dependency-Check/Snyk), blocking on CRITICAL or HIGH CVEs unless a time-bound risk acceptance with owner, rationale, and expiry date is recorded;
7. secret scanning across `.properties`, `.yml`/`.yaml`, compose, and script formats, independent of `.git` presence, blocking on committed secrets;
8. executed negative security tests for cross-tenant isolation, privilege escalation/self-role assignment, and unauthorized access on every auth/RBAC/scoping PR;
9. security/RBAC verification for protected surfaces, including exact denial codes and zero unauthorized side effects;
10. adversarial threat-model evidence confirming no unresolved vulnerability or missing negative test, unless formally risk-accepted with owner, rationale, and expiry date; and
11. backward-compatibility review and migration verification for any API/event/schema/persistence contract change.

CI and reviewers MUST block merge on any test failure, missing required gate evidence, unapproved coverage exception, CRITICAL/HIGH SAST or SCA finding without approved risk acceptance, unresolved vulnerability, or missing negative test.

Code review MUST explicitly confirm constitution compliance. Non-compliance MUST be remediated before merge unless formally approved as a temporary exception (documented with owner, rationale, risk assessment, expiry date, and remediation plan).

---

## Constitution Exception Register

Time-bound exceptions to a NON-NEGOTIABLE principle MUST be recorded here and referenced from the
affected feature artifacts. An entry is valid only with owner, rationale, risk assessment, expiry
date, and remediation plan (see Governance & Exceptions). When an entry expires it automatically
becomes a merge and release blocker until renewed or closed by remediation.

| ID | Principle | Scope | Owner | Rationale | Risk assessment | Expiry | Remediation plan | Status |
|----|-----------|-------|-------|-----------|-----------------|--------|------------------|--------|
| CE-011-01 | I. Architecture Boundaries & Stack Integrity — web stack mandates Tailwind CSS | `src/web` presentation layer for feature `011-member-onboarding-hardening` only | Platform Web Lead (feature owner, `011-member-onboarding-hardening`) | The existing `src/web` app has no Tailwind dependency and uses plain CSS (`App.css`). Retrofitting Tailwind inside a security-focused credential/onboarding feature would mix a platform-wide UI migration into credential work and inflate the change and risk surface. | Low: no new styling system or runtime dependency; no data or security behavior change; the deviation is pre-existing and confined to presentation; responsive Playwright cases (T115/T128) cover layout. | 2027-06-30 | Closed 2026-12-05: `014-web-tailwind-migration` removed Bootstrap, `App.css`, and `index.css` and moved `src/web` to Tailwind CSS, so the deviation no longer exists. | **Closed (2026-12-05)** |
| CE-013-01 | I. Architecture Boundaries & Stack Integrity — web stack mandates Tailwind CSS | `src/web` presentation layer for feature `013-church-admin-member-scoping` only | Platform Web Lead (feature owner, `013-church-admin-member-scoping`) | `013` is a security and authorization-scoping feature; retrofitting Tailwind inside it would mix a platform-wide UI migration into security work and inflate the change and risk surface. The deviation is pre-existing and confined to presentation. | Low: no new styling system, runtime dependency, data model, or security behavior; the existing `src/web` app already uses plain CSS; Playwright accessibility and responsive journeys cover layout and states. | 2027-06-30 | Closed 2026-12-05: `014-web-tailwind-migration` removed Bootstrap, `App.css`, and `index.css` and moved `src/web` to Tailwind CSS, so the deviation no longer exists. | **Closed (2026-12-05)** |

Approved by the project governance owner on 2026-12-02 as part of the `011-member-onboarding-hardening`
analysis remediation. `CE-013-01` was approved by the project governance owner on 2026-12-04 as part
of the `013-church-admin-member-scoping` analysis remediation. Both entries were closed on 2026-12-05
by the completed `014-web-tailwind-migration` (Tailwind is now the only styling system in `src/web`;
Bootstrap, `App.css`, and the legacy `index.css` are removed and a deterministic removal gate enforces
their absence). An expired entry is renewed only through a new recorded approval.

---

## Governance & Amendment

This constitution supersedes conflicting local practices for church-management-system engineering decisions. Narrower guidance documents MUST align with it.

### Amendment Procedure

Amendments require documented rationale, impact assessment, review of affected workflows/templates/commands, migration/communication plan when needed, semantic version bump, and explicit approval by the project governance owner or delegated reviewers. The constitution itself is the governance artifact; dependent templates and commands are read at runtime and MUST NOT be silently changed to contradict it.

### Versioning Policy

| Bump | When |
|---|---|
| **MAJOR** | Incompatible governance change, principle removal/redefinition, or material weakening/tightening of non-negotiable controls (security, compatibility, 95% test mandates) |
| **MINOR** | New principle/section or material expansion that does not redefine existing non-negotiable controls |
| **PATCH** | Clarification, wording, or non-semantic refinement |

### Compliance Review & Exceptions

Compliance MUST be reviewed during `/speckit.clarify`, `/speckit.plan`, PR review, and release-gate verification. Exceptions MUST be rare, explicit, time-bound, approved, recorded with owner/rationale/risk assessment/expiry date/remediation plan, and tracked to closure. Feature-scoped exceptions are recorded in the **Constitution Exception Register** above and cited by ID (`CE-<feature>-<nn>`) in the feature plan and spec; the register is authoritative, and a plan-level note without a matching register entry is not a valid exception. An expired exception automatically becomes a merge and release blocker until renewed or replaced by a remediation.

---

**Version**: 3.1.3 | **Ratified**: 2026-11-29 | **Last Amended**: 2026-12-05
