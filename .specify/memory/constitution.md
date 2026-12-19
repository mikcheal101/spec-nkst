<!--
Sync Impact Report
- Version change: 3.2.1 → 3.3.0 (MINOR: six owner-approved rules from the Odin round-3
  findings. III: a present-but-unparseable claim denies like a malformed claim. IV:
  recorded red-first proof and CI-wired guards. VII: sticky denial states need an exit.
  X: pre-release workloads must not depend on regular release resources. Verification
  Cadence: documentation and evidence claims re-verified against the final tree before
  push. No control weakened or removed; Last Amended 2026-12-19.)
- Prior history retained below (3.1.4 → 3.1.5 → 3.1.6 → 3.2.0 → 3.2.1 preserved unchanged).
- Version change: 3.2.0 → 3.2.1 (PATCH: XII now requires the exact size/complexity
  lint gate to run on the final tree immediately before every push or merge request,
  and a size-gate failure to be fixed by decomposition - never by squeezing lines,
  deleting meaningful assertions, or raising a ceiling without a recorded exception.
  Owner-requested after a CI max-lines failure on an already-pushed tree. No control
  weakened or removed; Last Amended 2026-12-19.)
- Prior history retained below (3.1.4 → 3.1.5 → 3.1.6 → 3.2.0 preserved unchanged).
- Version change: 3.1.6 → 3.2.0 (MINOR: new principle XII ratifies the Article VIII
  mandate — Code Modularity, Single-Responsibility & File Hygiene — across API,
  mobile, and web; no existing control weakened or removed; Last Amended 2026-12-08)
- Prior history retained below (3.1.4 → 3.1.5 → 3.1.6 patches preserved unchanged).
- Version change: 3.1.4 → 3.1.5 (PATCH: active Node.js LTS mandate, EOL prohibition, pinning and verification rules; Last Amended set to 2026-12-06 per instruction; no control weakened or removed)
- Version change: 3.1.5 → 3.1.6 (PATCH: recorded CE-015-01 time-bound exception for runtime pins V-01–V-08; no control weakened or removed)
- Modified principles:
  - Prior amendment (v3.1.4): I (Java 25 LTS mandate, mobile stack rules); III (TLS 1.2/1.3, reject SSLv3/TLS 1.0/TLS 1.1); IV (coverage baselines per layer with tool mapping); VII (mobile-friendly web rules); X (schema/configuration/test rules and code-hygiene prohibitions). All prior rules are preserved unchanged.
  - I. Architecture Boundaries & Stack Integrity: added active Node.js LTS mandate (Node.js 26 primary, Node.js 24 only where a verified dependency requires it) across web/mobile, Dockerfiles, IaC, CI/CD; forbade Node.js 20, EOL, and non-LTS runtimes with zero deprecated-runtime scan findings.
  - VI. Supply Chain Security, Enforceable Vulnerability Gates & Linting: added Node.js LTS pinning in `.nvmrc`/engines/Dockerfiles/CI, EOL prohibition, Wiz zero-deprecated-runtime requirement, and pre-merge verification of `npm ci`, builds, unit/integration tests, and Playwright/mobile checks.
  - XII (new, v3.2.0): Code Modularity, Single-Responsibility & File Hygiene (Article VIII
    mandate) — layer separation per stack, hard size ceilings (180/200/35/300),
    comment/runtime hygiene, ESLint + Checkstyle size/complexity gates. Existing I–XI unchanged.
  - VI reference (v3.2.0): linting row and gate item 4 now cite the XII size/complexity
    gates. No rule weakened.
- Modified sections:
  - Prior amendment (v3.1.4): Technology & Platform Constraints (Java 25 LTS, mobile engineering, mobile security/offline/state, mobile verification); Development Workflow & Quality Gates (STE100, sole owner, AI squad, parallel execution, domain checks, exception ledger); Governance & Amendment (sole-owner approval, no open-ended waivers). All prior rules are preserved unchanged.
  - Technology & Platform Constraints: pinned active Node.js LTS in web/mobile stack rows; extended Configuration with Node.js pinning, EOL ban, and pre-merge verification rules.
  - Governance & Amendment (v3.2.0): sole human decision-maker named explicitly as
    Hirekaan Micheal Hemen; approval authority unchanged.
- Added sections: XII. Code Modularity, Single-Responsibility & File Hygiene (Article VIII mandate)
- Removed sections: none
- Templates/commands reviewed: .specify/templates/plan-template.md, tasks-template.md, spec-template.md, checklist-template.md, commands/*.md (not modified; they read this constitution at runtime)
- Follow-up TODOs: none — no bracket tokens retained; Ratified date preserved from v3.1.3 lineage.
- Exception register: CE-011-01 and CE-013-01 remain Closed (2026-12-05); CE-015-01 recorded Active (expires 2026-12-20) for runtime-pin violations V-01–V-08. Size-ceiling exceptions under XII require a new register entry owned by Hirekaan Micheal Hemen with rationale, risk, expiry, and remediation plan.
-->
# church-management-system Constitution

## Project

| Field | Value |
|---|---|
| **Name** | church-management-system |
| **Constitution Version** | 3.3.0 |
| **Ratified** | 2026-11-29 |
| **Last Amended** | 2026-12-19 |

---

## Core Principles

### I. Architecture Boundaries & Stack Integrity (NON-NEGOTIABLE)

The platform MUST maintain explicit architectural boundaries across its stack.

- **Web frontend (`src/web/`)**: The web application MUST use React with TypeScript and Tailwind CSS. Developers MUST follow established project conventions. Developers MUST build a maintainable, component-driven UI.
- **Mobile cross-platform app (`src/mobile/`)**: The mobile application MUST use React Native with Expo, TypeScript, and Tailwind CSS. Developers MUST deliver iOS and Android experiences from one shared codebase in `src/mobile/`. Developers MUST follow established Expo and React Native conventions. Developers MUST keep platform-specific code to a minimum. Developers MUST keep behavior consistent across iOS and Android. A platform difference is permitted only when the specification documents the difference with rationale.
- **Backend (`src/api/`)**: Backend services MUST use Java Spring Boot 4 microservices exclusively. Developers MUST NOT use Spring Boot 3. Spring Boot 3 carries known vulnerabilities. Each microservice MUST own its domain logic. Each microservice MUST own its runtime configuration. Each microservice MUST own its data access behavior within its bounded context.
- **Java runtime**: All backend API services MUST use Java 25 LTS. All Maven and Gradle build files MUST target Java 25 LTS. All container Dockerfiles MUST use Java 25 LTS. All CI/CD pipelines MUST use Java 25 LTS. Teams MUST use supported LTS patch updates to fix security vulnerabilities. Teams MUST check dependency compatibility with Java 25. Teams MUST check plugin compatibility with Java 25. Teams MUST pin LTS patch versions.
- **Node.js runtime**: All `src/web/` code and all `src/mobile/` code MUST use an active Node.js LTS runtime. Node.js 26 LTS (Lithium) is the primary standard. Node.js 24 LTS (Krypton) is permitted only where a verified frontend or Expo build dependency requires it. All container Dockerfiles for web and mobile tooling MUST use an active Node.js LTS image. All IaC manifests MUST reference an active Node.js LTS image. All CI/CD pipelines for web and mobile MUST use an active Node.js LTS runtime. Node.js 20 is forbidden. Any End-of-Life runtime is forbidden. Any non-LTS runtime is forbidden. The ban applies to Dockerfiles, build images, package engines, and GitHub Actions workflows. Container scans and IaC scans (including Wiz) MUST report zero deprecated runtime findings.
- Each application and each service MUST own its domain. Each application and each service MUST own its persistence interactions. Each application and each service MUST own its published contracts. Cross-service coupling MUST occur only through documented interfaces. Documented interfaces are HTTP/gRPC APIs, approved shared contract modules, or asynchronous events.
- Shared modules and shared libraries (for example security/JWT starters and proto/contract libraries) MUST be versioned. Shared modules and shared libraries MUST be independently testable. Shared modules and shared libraries MUST NOT contain application-specific business rules.
- New frameworks, new runtimes, new storage engines, and new cross-cutting platform dependencies MUST align with the owning component stack. Changes MUST include documented rationale. Changes that affect governance require a constitution amendment.

**Rationale**: Clear boundaries and stack discipline reduce coupling. They permit independent evolution of web, mobile, and microservice components. They make failures diagnosable in a distributed system.

---

### II. Contract-First Evolution & Backward Compatibility (NON-NEGOTIABLE)

All external APIs, internal APIs, service contracts, Kafka topics, event schemas, shared DTOs, protobufs, and consumer-affecting database schemas MUST be treated as versioned contracts.

Before developers add a database migration, a generated column, an index, or a constraint, developers MUST verify existing database columns. Developers MUST verify JPA and entity mappings. Developers MUST verify repository contracts. Developers MUST verify current migration history for schema and entity alignment. Migrations MUST be additive. Migrations MUST be necessary. Migrations MUST align with the persisted model. Developers MUST NOT introduce redundant schema changes. Developers MUST NOT introduce misaligned schema changes.

Backward compatibility on all breaking schema and API migrations is mandatory by default. No breaking API change, event change, schema change, persistence contract change, or client-visible behavior change may merge without:

1. A written compatibility and impact analysis.
2. An explicit migration plan (for example expand/contract, dual-read/dual-write, versioned endpoint, versioned topic, versioned schema, or an equivalent safe strategy).
3. Rollout sequencing, verification steps, and a tested rollback plan.
4. Consumer and stakeholder communication with a migration timeline.
5. Automated contract and integration coverage that validates old behavior and new behavior during any compatibility window.

HTTP and gRPC APIs MUST remain compatible for existing clients. An exception requires a new major version. Affected consumers MUST migrate or receive explicit support.

Database schema changes MUST be forward-compatible across rolling deployments. Destructive operations (drop, rename, type narrowing, constraint tightening with data risk) MUST follow expand-contract. Destructive operations MUST include safe data migration steps. Destructive operations MUST include safe backfill steps when data is added, removed, or rewritten.

Kafka producers and Kafka consumers MUST handle schema evolution safely. Event changes MUST be additive or versioned. Consumers MUST tolerate unknown fields and versioned payloads per contract. Producers MUST NOT silently change message semantics.

**Rationale**: Contract discipline prevents deployment-order failures. It prevents consumer breakage. It prevents data loss across microservices and asynchronous integrations.

---

### III. Zero-Trust Security, Credential Lifecycle & RBAC Enforcement (NON-NEGOTIABLE)

Zero-trust MUST be enforced at every trust boundary. Network location MUST NOT grant authorization. Cluster placement MUST NOT grant authorization. Service-to-service locality MUST NOT grant authorization. Internal origin MUST NOT grant authorization.

Every protected UI action, API endpoint, service endpoint, event handler, and administrative operation MUST enforce authentication. Every protected surface MUST enforce authorization appropriate to its risk and trust boundary.

RBAC MUST be explicit. RBAC MUST use least privilege. RBAC MUST deny by default for protected resources. RBAC MUST be auditable. Authorization decisions MUST run server-side. Client-side checks are UX aids only. Client-side checks MUST NOT provide security.

- Tenant and church hierarchy scope MUST derive strictly from verified server-side principal claims and authoritative authorization data. Client-supplied church IDs, tenant IDs, and user IDs MUST NOT grant scope. Developers MUST validate each client-supplied ID against the authorized subtree of the principal before use in any query, mutation, or response.
- Authorization MUST fail closed. Missing claims MUST deny the operation. Malformed claims MUST deny the operation. Expired claims MUST deny the operation. Unverifiable claims MUST deny the operation. Authorization errors MUST deny the operation. Authorization-dependency failures MUST deny the operation. Failures MUST return a standardized error. Failures MUST NOT fall back to broader scope. A credential or token claim that is present but unparseable MUST be treated exactly like a malformed claim: deny. Leniency for a genuinely absent legacy claim MUST be explicit, documented, and covered by a test.
- Self-role assignment is prohibited. Self-elevation is prohibited. Role mutations, permission mutations, scope mutations, and assignment mutations MUST be authorized by a principal with independent authority. Mutations MUST NOT accept self-attestation from the target principal.
- Any account created with a default, generated, imported, or otherwise predictable credential MUST complete mandatory password rotation at first successful login. Rotation MUST occur before the account receives protected access, data, or administrative capability. Rotation MUST invalidate the predictable credential. Rotation MUST be auditable.
- Authentication endpoints, password reset endpoints (including administrator-issued credential reset), credential verification endpoints, token refresh endpoints, and first-login rotation endpoints MUST enforce rate limiting with per-principal limits and per-source limits. Rate-limited attempts MUST return standardized, non-disclosing `429` responses with `Retry-After`. A rate-limited attempt MUST change no state. A rate-limited attempt MUST NOT disclose whether the account exists.

Secrets, credentials, private keys, tokens, and sensitive connection strings MUST NEVER be hardcoded. They MUST NEVER be committed to source control. They MUST NEVER be written to logs. They MUST NEVER be exposed in client bundles or responses. Teams MUST use environment variables, secret stores, or approved runtime injection.

Secret scanning MUST cover all configuration formats, including `.properties`, `.yml`/`.yaml`, compose files, scripts (Bash, PowerShell, Python), and any other tracked config format. Scans MUST inspect file contents directly. Scans MUST run independently of `.git` presence. Scans MUST NOT rely on repository metadata to locate candidate files.

Sensitive data in transit MUST use TLS. Local Docker Compose is a non-deployment development and test environment that uses synthetic credentials only. TLS is mandatory in deployed environments. The deployment specification (for example Kubernetes manifests) owns verification of deployed TLS. When deployed TLS verification is deferred, the deferral MUST name a reserved follow-up spec ID (for example `TBD-K8S-DEPLOY`) in the plan, the spec, the tasks, and the deployment documentation. The outstanding control remains auditable until that spec verifies it. Deployed public transport MUST enforce TLS 1.2 or TLS 1.3. Deployed credential-bearing internal transport MUST enforce TLS 1.2 or TLS 1.3. Deployed transport MUST reject SSLv3. Deployed transport MUST reject TLS 1.0. Deployed transport MUST reject TLS 1.1. Deployed transport MUST reject weak cipher suites. Deployed transport MUST provide auditable verification evidence.

Sensitive data at rest MUST be protected per data classification and platform capabilities. Production authoritative data stores and their persistent volumes and backups MUST use encryption at rest. Teams MUST capture encryption configuration and verification evidence in deployment and release artifacts.

Input validation, output encoding and serialization safety, secure defaults, and dependency vulnerability management MUST apply to all exposed surfaces. Security review is mandatory for auth changes, RBAC changes, data access changes, cryptography changes, file handling changes, external integration changes, and infrastructure-facing changes. Production promotion gates for required quality and security checks MUST be non-bypassable. An artifact that fails a required gate MUST NOT be manually deployed or promoted without a time-bound, approved exception. The exception MUST record owner, rationale, risk assessment, expiry date, and remediation plan.

**Rationale**: Zero-trust RBAC, fail-closed scope derivation, credential lifecycle controls, modern TLS enforcement, and complete secret scanning protect users and data from cross-tenant access, stolen credentials, and leaked secrets.

---

### IV. Comprehensive Test Execution & 95% Coverage Mandate (NON-NEGOTIABLE)

All production changes MUST include a risk-appropriate automated test strategy. During active feature implementation, teams MUST prioritize core functionality, targeted tests for touched behavior, and fast scoped test runs that provide rapid feedback. Before feature completion, release-gate verification, or merge, all required in-scope test layers MUST be properly executed (not skipped, not disabled, not pending) with auditable evidence. Test-first/TDD is REQUIRED for new behavior and bug fixes. Teams MUST define or update tests first. Teams MUST verify failure for the intended reason. The red-first proof MUST be recorded: the test MUST be shown to fail against the pre-fix code for the intended reason. A test that passes before the fix is not evidence for it. Teams MUST then implement. Teams MUST then refactor while tests stay green.

**Active development (mandatory fast feedback)**: After each change to a touched file or flow, developers MUST run the targeted unit, integration, contract, and Playwright tests that cover that change. Targeted runs MUST complete and pass before the next implementation task begins. Any failing targeted test MUST be fixed before further implementation work. Multi-layer coverage matrices, full cross-stack E2E suites, full critical-journey Playwright suites, and migration rollout/rollback rehearsals are release-gate activities. Teams MUST NOT use release-gate activities as mid-build convergence loops while tasks remain incomplete. Deferral does not waive the final obligation.

**Final release gate (mandatory)**: Each touched component MUST meet minimum 95% test coverage for in-scope production code. Teams MUST enforce the mandate per required test layer with auditable evidence in CI and review:

- **Unit tests**: Teams MUST execute unit tests. Unit tests MUST achieve >=95% line/statement coverage. Unit tests MUST achieve >=95% branch coverage when tooling supports branch metrics. When tooling does not support branch metrics, teams MUST achieve >=95% line/statement coverage plus an explicit branch-risk review. Unit tests MUST cover business logic, validation, mapping, state transitions, and error/edge handling. Backend unit tooling is JaCoCo. Web unit tooling is Vitest. Mobile unit tooling is Jest or Vitest.
- **Integration tests**: Teams MUST execute integration tests. Integration tests MUST achieve >=95% coverage of touched integration surfaces (routes, controllers, endpoints, repositories, data access, service wiring, messaging adapters, configuration boundaries, external dependency adapters, and MySQL/MongoDB/Redis/Kafka interactions when the component is touched). Integration tests MUST exercise real or production-representative dependencies with Testcontainers, local emulators, or approved harnesses.
- **Contract tests**: Teams MUST execute contract tests. Contract tests MUST achieve >=95% coverage of touched public contract paths. Coverage MUST include success cases, validation/error cases, authorization cases, idempotency cases for retriable operations, and backward-compatibility cases for changed APIs, events, schemas, and protobufs.
- **End-to-end (E2E) tests**: Teams MUST execute E2E tests. E2E tests MUST achieve >=95% coverage of in-scope critical user journeys, business workflows, and cross-component scenarios affected by the change. E2E tests MUST run against an integrated environment representative of production behavior for the changed flow.
  - For the **web application (`src/web/`)**: E2E coverage MUST include in-scope critical journeys across Chrome, Firefox, Safari, and Edge. Coverage MUST include required viewports, browsers, and platforms for the change.
  - For the **cross-platform mobile application (`src/mobile/`)**: E2E coverage MUST include in-scope critical journeys on iOS targets and Android targets (simulators, emulators, or devices). Teams MUST validate platform-specific behavior for each affected platform.
  - **Cross-stack E2E (frontend-to-API and mobile-to-API)**: For any feature that spans the web client or mobile client and one or more backend API services, E2E tests MUST exercise the full request/response flow from the client layer through the API (`src/api/`) and back. Tests MUST run against a representative integrated environment with real services, Testcontainers-backed services, or an approved staging harness. Mocking at the network boundary is insufficient for cross-stack E2E coverage. Cross-stack E2E scenarios MUST cover critical happy paths, key error/failure paths, and authorization-sensitive flows introduced or modified by the feature. When a feature touches both web and mobile clients, cross-stack E2E coverage MUST cover both.
  - When quantitative E2E instrumentation is unavailable, teams MUST provide a traceable E2E coverage matrix. The matrix MUST demonstrate >=95% coverage of in-scope acceptance criteria and journeys, including browser/platform coverage for affected web/mobile flows and cross-stack flows. Teams MUST NOT claim compliance without that evidence.

**Coverage tooling by component**:

| Component | Unit / Integration | Contract / E2E |
|---|---|---|
| Web (`src/web/`) | Vitest, React Testing Library | Playwright |
| Mobile (`src/mobile/`) | Jest/Vitest, React Native Testing Library | Detox, Maestro, or Appium (or equivalent approved tool) |
| Backend (`src/api/`) | JUnit, Mockito, JaCoCo, Spring Boot test slices, Testcontainers | Contract tooling + integrated E2E harnesses for in-scope API surfaces |

Coverage reports for each required layer MUST be retained. Reports MUST be reviewable in CI/PR.

Exclusions MUST be narrow. Exclusions MUST be documented. Exclusions MUST be justified. Generated code and unreachable defensive branches require explicit justification. Exclusions MUST NOT bypass meaningful coverage. Disabled and skipped tests are prohibited unless a time-bound, approved exception with owner, rationale, and expiry date covers them.

Bug fixes MUST include executed regression tests. Contract and schema changes MUST include executed compatibility tests. Security-sensitive changes MUST include executed negative and authorization tests.

CI and local verification gates MUST fail on any test failure. Gates MUST fail on missing required test layer execution. Gates MUST fail on coverage below 95% for any required in-scope test layer at release-gate/merge time. Gates MUST fail on unapproved coverage exceptions. An exception is valid only when documented with owner, rationale, risk assessment, expiry date, and remediation plan. Every new test, guard, or lint rule MUST run inside the exact command CI executes for its layer. A guard outside the CI runner's include set MUST NOT be counted as coverage or enforcement.

**Rationale**: Fast scoped feedback accelerates active development. Failures occur at unit, integration, contract, and workflow boundaries. High coverage across all layers at release gate provides confidence in correctness, compatibility, and regression control.

---

### V. Observability, Operability, Data Platform & Attack Surface Discipline (NON-NEGOTIABLE)

Services and apps MUST be operable in production with structured logs, actionable metrics, and correlation/trace identifiers. Observability MUST enable end-to-end diagnosis across UI, API, service, Kafka, and database flows.

Logs MUST be structured and privacy-aware. Logs MUST include sufficient debug context (correlation ID, operation, status, latency/error category). Logs MUST exclude secrets. Logs MUST minimize sensitive personal data.

**Data platform rules**:

- **MySQL** MUST be the system of record for all durable relational data. Schema changes MUST use reviewed, versioned migrations (for example Flyway or Liquibase). Teams MUST NOT replace MySQL with another relational engine without a constitution amendment.
- **MongoDB** MUST be the system of record for non-relational/document data. Each collection MUST document schema expectations. Each collection MUST document its indexing strategy. Teams MUST NOT use MongoDB for data that naturally belongs in a relational model.
- Production data access to MySQL and MongoDB MUST use least-privilege, individually attributed accounts. Production data access MUST use explicit approval. Production data access MUST use audited break-glass procedures. Ad-hoc CLI access and unapproved tooling access outside an approved incident/change record are prohibited. GUI admin tools are optional local conveniences. GUI admin tools MUST NOT be required for schema management or production data access.
- Every database, Redis instance, Kafka broker/controller, gRPC endpoint, and admin interface MUST bind to a private network: `127.0.0.1` in local compose files and private subnets with TLS and authentication in deployed environments. Public exposure is prohibited unless an explicit, documented, time-bound exception with owner, rationale, and expiry date is approved. Any approved exposure MUST still require TLS and authentication.
- **Redis** MUST be used only for caching, ephemeral coordination, rate limiting, or similarly non-authoritative state unless a specific design is explicitly approved. TTL behavior, eviction behavior, and fallback behavior MUST be considered. Redis outages MUST NOT corrupt durable truth in MySQL or MongoDB.
- **Apache Kafka** MUST be used for asynchronous integration/event streaming with clear topic ownership, delivery/idempotency expectations, schema governance, retention, consumer group behavior, and replay considerations.

Integrations MUST define timeouts. Integrations MUST define retries with backoff/jitter. Integrations MUST define idempotency for retriable operations. Integrations MUST define dead-letter/error handling. Integrations MUST define health/readiness checks.

Performance-sensitive changes MUST be measured. Designs MUST avoid N+1 queries. Designs MUST avoid unbounded retries. Designs MUST avoid unbounded queues/streams. Designs MUST avoid uncontrolled memory growth. Designs MUST avoid missing pagination/limits on large datasets.

**Rationale**: Observability, disciplined data-platform use, least-privilege access, and private network binding reduce attack surface. They preserve reliability, diagnosability, and safe evolution.

---

### VI. Supply Chain Security, Enforceable Vulnerability Gates & Linting (NON-NEGOTIABLE)

All first-party code and all third-party dependencies introduced or updated in church-management-system MUST be continuously vetted for known vulnerabilities. Code and dependencies MUST meet enforceable quality and security gates before merge or production release.

**Vulnerability scanning**:

- **Wiz** MUST be used for cloud/infrastructure-layer security scanning. Wiz MUST cover container images, infrastructure-as-code, cloud configuration posture, and runtime workload risk across the platform. Wiz findings at CRITICAL or HIGH severity MUST block deployment. Wiz MUST report zero deprecated Node.js runtime findings. An exception requires formal risk acceptance with owner, rationale, and expiry date before proceeding.
- **Semgrep** MUST be used for static application security testing (SAST) across all components (`src/web/`, `src/mobile/`, `src/api/`). Semgrep rulesets MUST include OWASP Top 10 patterns, secrets detection, injection risks, insecure deserialization, and component-appropriate security rules. Semgrep MUST run in CI on every PR. CRITICAL or HIGH SAST findings MUST block merge unless a time-bound risk acceptance with owner, rationale, and expiry date is recorded.
- Additional SCA (Software Composition Analysis) tooling MUST detect vulnerable third-party dependencies:
  - `src/web/` and `src/mobile/`: npm audit or equivalent (for example Snyk, Socket) MUST run in CI and block on CRITICAL or HIGH CVEs in direct and transitive dependencies unless a time-bound risk acceptance with owner, rationale, and expiry date is recorded.
  - `src/api/`: OWASP Dependency-Check, Snyk, or equivalent MUST run in CI and block on CRITICAL or HIGH CVEs in Java dependencies (Maven/Gradle) unless a time-bound risk acceptance with owner, rationale, and expiry date is recorded.
- Scan results for Wiz, Semgrep, and SCA tooling MUST be retained as CI artifacts. Results MUST be reviewable per PR/deployment.

**Third-party dependency governance**:

- All new third-party libraries and packages MUST be reviewed for known CVEs, maintenance health (last release, open issues, abandonment signals), license compatibility, and necessity. Teams MUST prefer existing approved dependencies over new dependencies.
- Dependencies MUST be pinned to exact or tightly bounded versions in all component manifests. Open/wildcard version ranges are prohibited.
- Dependencies flagged with CRITICAL or HIGH CVEs MUST be remediated or risk-accepted with owner, rationale, and expiry date under the following rules:
  - Critical: Teams MUST remediate before the next production deployment or risk-accept with owner, rationale, and expiry date.
  - High: Teams MUST remediate within 7 days or risk-accept with owner, rationale, and expiry date.
  - Medium/Low: Teams MUST track and remediate in the next scheduled maintenance window.
- Backend dependencies and build plugins MUST pass Java 25 compatibility checks. Teams MUST pin Java 25 LTS patch versions in build files, container images, and pipelines.
- Frontend and mobile Node.js versions MUST be pinned to exact or tightly bounded LTS versions in `.nvmrc`. Versions MUST be pinned in `package.json` engines. Versions MUST be pinned in Dockerfiles. Versions MUST be pinned in CI workflows. Open/wildcard Node.js version ranges are prohibited. Node.js 20 is forbidden in Dockerfiles, build images, package engines, and GitHub Actions workflows. Any End-of-Life or non-LTS Node.js runtime is forbidden in the same surfaces. Teams MUST verify `npm ci` before merge. Teams MUST verify production builds before merge. Teams MUST verify unit tests and integration tests before merge. Teams MUST verify Playwright checks and mobile checks before merge.

**Enforced linting and static analysis**:

- Strict linting MUST be enforced for all components. Linting MUST run in CI on every PR. Linting MUST block merge on violations:
  - `src/web/`: ESLint with security-focused plugins (for example `eslint-plugin-security`, `eslint-plugin-react`, `@typescript-eslint`) MUST enforce type safety, secure coding patterns, and project conventions. TypeScript strict mode MUST be enabled.
  - `src/mobile/`: The same ESLint configuration as `src/web/`, adapted for React Native/Expo, MUST apply. TypeScript strict mode MUST be enabled.
  - `src/api/`: Checkstyle and SpotBugs (or an approved equivalent such as PMD) MUST enforce Java coding standards and flag common security anti-patterns. The SpotBugs security plugin MUST be enabled.
- Linting configuration MUST be committed to source control. Linting configuration MUST be version-controlled. Linting configuration MUST NOT be suppressible globally without a constitution amendment. Per-line/per-rule suppressions are permitted only with an inline comment that justifies the exception.
- Teams MUST review Semgrep rules and linting configurations at least quarterly. Teams MUST review them again when a significant new vulnerability class is disclosed.

**Enforced negative security testing**:

- Every PR touching authentication, authorization, RBAC, tenant/church scoping, or protected data access MUST include executed negative security tests for cross-tenant/cross-church isolation, privilege escalation (including self-role assignment), and unauthorized access.
- Missing negative security tests MUST block merge unless a time-bound risk acceptance with owner, rationale, and expiry date is recorded.

**Rationale**: First-party defects and vulnerable dependencies are primary attack vectors. Enforced SAST, SCA, Wiz, linting, and negative security tests provide layered defense and make risk acceptance explicit rather than implicit.

---

### VII. Scoped Web UX/QA Automation & Negative Security Tests (NON-NEGOTIABLE)

Playwright E2E coverage MUST target critical user journeys and key UI states introduced or modified in the web application (`src/web/`). The target is complete coverage of in-scope critical journeys, not exhaustive coverage of every decorative interaction.

**Scope and coverage**:

- Critical journeys MUST include login, registration (where the product supports self-registration; this platform has no public sign-up route and provisions accounts administratively), password reset, first-login password rotation, profile management, navigation into protected areas, sub-church/hierarchy creation and administrator assignment, authorization-denial paths, form submissions that mutate state, and any workflow designated critical by the risk assessment.
- Key UI states MUST include loading, empty, validation error, conflict, authorization denial, success, timeout/network failure, keyboard/focus, and responsive layouts at 1920px desktop, 768px tablet, and 375px mobile.
- Every sticky denial, error, or blocked UI state MUST offer an explicit user path out (retry where safe, dismiss, sign out or switch account). A state that traps the user MUST fail review.
- All interactive components MUST have component/unit coverage for rendering and behavior. Playwright MUST cover those components when they participate in a critical journey or key UI state.
- Critical journeys MUST be verified on Chrome, Firefox, Safari, and Edge latest versions.
- Accessibility checks MUST verify ARIA labels, semantic HTML, color contrast >= WCAG AA, and visible focus indicators for critical journeys and key UI states. **WCAG 2.1 AA is the project accessibility standard** referenced by feature requirements. Acceptance criteria MUST name WCAG 2.1 AA explicitly.
- Negative security journeys for authorization-denied access, cross-church isolation, and privilege-escalation attempts MUST be included whenever a PR touches auth/RBAC/scoping behavior.

**Mobile-friendly web requirement**:

- All web pages, layouts, and components in `src/web/` MUST support mobile viewports cleanly, including 375px width and multi-locale text expansion.
- Pages MUST have zero horizontal overflow. Pages MUST have zero clipped controls. Pages MUST provide accessible touch targets. Pages MUST provide clear focus states. Pages MUST meet WCAG 2.1 AA contrast.

**Tooling and execution**:

- Playwright MUST be used for all web UX/QA E2E tests. No alternative E2E tool may be introduced without a constitution amendment.
- Tests MUST be written in TypeScript. Tests MUST be stored in `src/web/e2e/` alongside existing test files.
- During active feature implementation, targeted Playwright runs for touched critical journeys MUST run before the next implementation task starts. Any failure MUST block further work until fixed.
- The full in-scope critical-journey Playwright suite MUST be executed and pass before feature completion, release-gate verification, or merge. Failures MUST block merge.
- Tests MUST produce HTML and JUnit reports retained as CI artifacts.
- Visual regression snapshots MUST be limited to critical workflows and key UI states. Decorative or non-critical snapshots MUST NOT satisfy this principle.

**Compliance and verification**:

- PRs MUST include:
  - links to Playwright test files covering critical journeys and key UI states introduced or modified;
  - evidence of targeted and release-gate test execution in CI (test output logs or screenshots); and
  - a brief UX/QA coverage summary listing verified critical journeys, key states, and negative security journeys.
- Exceptions MUST be time-bound and documented with owner, rationale, risk assessment, and expiry date.

**Rationale**: Scoped Playwright automation protects critical user journeys and key UI states without turning incidental UI details into release blockers. Mandatory negative journeys prevent auth/RBAC regressions from reaching users.

---

### VIII. Cache-Safe Authorization, Multi-Tenant IDOR Defense & Query-Level Scoping (NON-NEGOTIABLE)

Authorization and tenant/church scoping MUST be enforced before caching and before pagination.

- Authorization checks and scope checks MUST NOT be placed inside `@Cacheable` methods (or equivalent cached/memoized paths) unless the cache key includes the authenticated principal and its effective scope, and cache entries provably cannot serve a different principal.
- The default design MUST authorize in an uncached layer (controller, facade, or uncached wrapper) before any cached read. Principal-scoped caches are permitted only when key isolation is proven by a regression test with two principals.
- Tenant/church hierarchy scope MUST derive strictly from verified server-side principal claims and authoritative authorization data. Client-supplied IDs MUST NOT be trusted as scope. Every client-supplied church/tenant/object ID MUST be validated against the authorized subtree of the principal before the ID is used for lookup, mutation, or response construction.
- Every object reference crossing a trust boundary MUST have explicit ownership/containment validation to prevent IDOR and cross-tenant or cross-church access. A valid identifier alone MUST NOT authorize access.
- Self-role assignment and self-elevation are prohibited in every object/function authorization path. Scope-changing operations MUST be authorized independently of the target principal.
- Authorization MUST fail closed on missing claims, claim-verification errors, scope-resolution errors, and dependency failures. Errors MUST NOT broaden scope. Errors MUST NOT skip object-level validation.
- Scope filtering MUST be applied in the database query (WHERE clause / repository predicate) before pagination. Filtering paged results in memory MUST NOT enforce scope. Pages and totals MUST reflect the scoped result set.
- Omitted optional fields on partial updates (`PATCH`, nullable DTO fields) MUST mean "no change". Omitted fields MUST NOT be interpreted as destructive resets, nulling, or re-parenting. Explicit clearing or re-parenting MUST use a distinct, documented contract element (explicit flag, dedicated endpoint, or command).
- Every authorization-sensitive cached or paginated surface MUST have tests covering a cache hit by a second principal, a scoped result set spanning multiple pages, cross-tenant/cross-church denial with exact status/error codes, and zero side effects on denial.

**Rationale**: A cache key that ignores the principal turns one user authorization check into another user data access. Trusting client IDs, post-pagination filtering, and error fallbacks that broaden scope create IDOR and cross-tenant data leakage. Treating omitted fields as resets silently destroys relationships and hierarchy state.

---

### IX. Transactional Consistency & Domain Validation (NON-NEGOTIABLE)

State transitions MUST preserve consistency between persistent state, domain invariants, and external consumers.

- Domain hierarchy, scope, and eligibility invariants MUST be validated before any state mutation, including soft deletes, assignments, status transitions, and audit writes. Validation failures MUST prevent the mutation.
- External side effects (Kafka/role events, notifications, webhooks) MUST be published only after a successful commit, via a transactional outbox or transaction synchronization (`afterCommit`). Publishing before commit is prohibited.
- Event publishing failures MUST fail the originating mutation cleanly (rollback or explicit, tested compensation). Logging and swallowing publish errors is prohibited.
- Structured audit payloads MUST be serialized with a proper JSON serializer (for example Jackson `ObjectMapper`). Manual string concatenation is prohibited. Hand-rolled escaping is prohibited.
- Audit records MUST represent exactly one outcome per transition. Tests MUST assert exact audit counts and reason codes, not mere presence.

**Rationale**: Events emitted before commit or after swallowed failures leave the database and authorization consumers disagreeing about roles and privileges. Hand-built JSON yields invalid audit records that cannot be parsed or trusted during incident review.

---

### X. Fail-Safe Configuration, Tooling & Test Integrity (NON-NEGOTIABLE)

Configuration, migrations, developer tooling, and tests MUST fail safely and prove exact invariants.

- Schema migrations MUST be deterministic. Schema migrations MUST be reversible. Schema migrations MUST precheck data validity before DDL or constraint mutations. Fail-fast preconditions MUST execute before any unique key, index, or constraint is created or dropped. Index existence checks MUST use `COUNT(DISTINCT index_name)`. Checks MUST NOT use raw `information_schema.statistics` row counts.
- Configuration loading MUST fail closed on missing configuration. Configuration loading MUST fail closed on invalid configuration.
- Dev/test tooling MUST degrade gracefully when optional local binaries (browsers, Edge, test runners) are absent. Configuration loading MUST NOT throw for unrelated suites. Explicitly configured executable paths MUST be honored.
- Repository and Git automation MUST be opt-in. Automation MUST be scoped to named files or directories. Automation MUST use safe temp-file handling. Automation MUST NOT delete arbitrary caller-supplied paths. Automation hooks MUST NOT use `git add .`.
- Local compose files MUST bind non-public infrastructure ports (databases, Redis, Kafka, admin UIs, gRPC) to loopback (`127.0.0.1`) unless an explicit, documented, time-bound exception with owner, rationale, and expiry date is approved. Deployed environments MUST use private subnets, TLS, and authentication for the same surfaces.
- Pre-release workloads (Helm hook Jobs and equivalents) MUST NOT depend on regular release resources that do not exist when they run (ConfigMaps, Secrets, Namespace, ServiceAccounts). Dependencies MUST be rendered inline or waited for explicitly with a bounded timeout and a diagnosable failure.
- Secret-scanning guards MUST inspect configuration file contents directly across `.properties`, `.yml`/`.yaml`, compose, and script formats. Guards MUST NOT depend on `.git` presence.
- Test assertions MUST verify exact invariants — exactly one winner, exactly one active row, exact status codes, exact error codes — not loose upper bounds (`<= 2`) or overly broad string matches (for example any message containing "duplicate"). Security controls MUST NOT be mocked away in tests that claim to verify those controls.
- Code MUST enforce clean modular boundaries. Web code MUST use semantic HTML and heading hierarchy. Web code MUST use accessible aria attributes. Backend code MUST use strict validation, error handling, and observability.
- Component data MUST NOT contain raw hardcoded SVG path strings. UI icons and emblems MUST NOT use raw Unicode symbols. Styling MUST NOT use arbitrary bracket-hack styling or inline CSS-in-utility noise where theme tokens or named utilities belong. Layouts MUST NOT duplicate layout headers across breakpoints. Code MUST NOT use obsolete legacy CSS hook classes where semantic landmarks and data-testid attributes apply. Automated verification MUST run before merge and MUST block merge on violations.

**Rationale**: Unsafe tooling, host-wide ports, incomplete secret scans, weak assertions, and unhygienic UI code turn real defects into passing builds. Exact invariants and fail-safe configuration keep local development repeatable and make review evidence trustworthy.

---

### XI. Adversarial Threat Modeling & Zero-Vulnerability Engineering (NON-NEGOTIABLE)

Every feature, endpoint, query, UI flow, and configuration change MUST be engineered, reviewed, and tested from an attacker perspective before completion. Threat-model evidence MUST identify the trust boundaries crossed and the concrete defenses and negative tests for:

- IDOR and cross-tenant/cross-church access, including client-supplied identifiers and stale scope;
- privilege escalation, including self-role assignment and self-elevation;
- broken object-level and function-level authorization;
- credential and session weaknesses, including forced first-login rotation on predictable initial credentials, rate limiting, token refresh, and logout/revocation;
- injection and unsafe serialization/query construction;
- data leakage in logs, responses, caches, and error messages;
- exposed ports/services and unauthenticated administrative surfaces; and
- race conditions, duplicate writes, and TOCTOU gaps between authorization checks and mutations.

The target is zero known, unremediated CRITICAL or HIGH vulnerabilities. Any identified vulnerability or missing negative test MUST block completion and merge unless formally risk-accepted with owner, rationale, and expiry date. Risk acceptance MUST NOT substitute for a required negative test on an auth/RBAC/scoping change without explicit approval recorded in the PR.

Security regression tests MUST assert exact denial status/error codes, exact scoped result totals/content, and zero unauthorized side effects. Every negative security/control test evidence artifact MUST record the expected and observed exact denial/failure status or error code. Evidence MUST explicitly confirm zero unauthorized side effects (no state change, no data leak, no privilege widening, no unauthorized network exposure). Threat-model notes, negative-test evidence, and risk-acceptance records MUST be included in the PR and retained as reviewable artifacts.

**Rationale**: Defensive engineering that starts from the attacker perspective finds authorization gaps, credential weaknesses, and race conditions before release. Blocking completion on unresolved vulnerabilities or missing negative tests keeps the zero-vulnerability target enforceable.

---

### XII. Code Modularity, Single-Responsibility & File Hygiene (NON-NEGOTIABLE)

This principle ratifies the Article VIII mandate. Every file MUST own exactly one
responsibility. No god file or multi-responsibility class/module may mix HTTP/network
transport, auth/session/tenant gate checks, business/domain rules, state orchestration,
persistence/storage, and UI/view rendering in one file.

- **API / backend services (Java Spring Boot)**: Code MUST separate strictly into
  thin controllers (request/response mapping and auth/tenant context binding only),
  application/workflow services (use-case orchestration, idempotency, transaction
  boundaries), pure domain validators/policies/mappers, persistence/repository adapters,
  and security/audit/external-gateway clients (for example OpenBao, Paystack, and
  append-only audit sinks).
- **Mobile applications (React Native / Expo, iOS and Android)**: Code MUST separate
  strictly into types and domain constants (`*.types.ts`, `*.constants.ts`), pure
  validation and data mappers (`*.validation.ts`, `*.mapper.ts`) with zero React Native,
  Expo, network, or keystore imports, API/service clients (`*.service.ts`, `*.api.ts`),
  headless state/workflow hooks (`use*.ts`) with zero JSX or `StyleSheet` code, secure
  storage/auth gate adapters, and thin screen/component views (`*.tsx`) with extracted
  styles (`*.styles.ts` when styles exceed 40 lines).
- **Web applications**: Code MUST follow the same modular split across
  types/constants, pure validation/mappers, API/service adapters, headless hooks/state
  logic, and presentational components/styles.

**Hard size ceilings (NON-NEGOTIABLE)**:

- UI component and screen files (`*.tsx`) across mobile and web MUST NOT exceed 180
  lines, excluding imports and type declarations.
- Logic, hook, service, utility, controller, repository, and backend class files
  (`*.ts`, `*.java`) MUST NOT exceed 200 lines per file. Functions and methods across
  API, mobile, and web MUST NOT exceed 35 lines each.
- Test files (`*.test.ts`, `*.spec.ts`, `*Test.java`) MUST NOT exceed 300 lines each.
  Teams MUST split tests by user story or failure domain rather than append to
  monolithic test files.
- Teams MUST decompose before marking any task complete. An over-ceiling file blocks
  task completion and merge unless Hirekaan Micheal Hemen records a formal exception
  in the Constitution Exception Register with owner, rationale, risk assessment, expiry
  date, and remediation plan.

**Comment hygiene, runtime hygiene & automated gate enforcement**:

- Source comments across API, mobile, and web MUST NOT carry running task-ID diaries
  (such as `T106`, `T133`, `T144`, `T165`, `T195`) or multi-paragraph spec recaps.
  Inline comments MUST stay concise and MUST explain only non-obvious invariants,
  concurrency/idempotency rules, or security boundaries.
- Mobile, API, and web modules MUST NOT contain hardcoded secrets, raw tokens,
  unapproved Unicode emojis in UI code, or unverified environment assumptions.
- File-length, function-length, and complexity checks MUST run automatically via
  ESLint (`max-lines`, `max-lines-per-function`, `complexity`) and Checkstyle
  (`FileLength`, `MethodLength`, `CyclomaticComplexity`) alongside the existing lint,
  type-check, SAST, SCA, secret-scan, and >=95% coverage gates. Violations MUST block
  merge unless a formal time-bound exception by Hirekaan Micheal Hemen is recorded.
- The exact size/complexity lint command for every touched layer MUST run on the
  FINAL tree immediately before every push and every merge request. A green run on
  an earlier tree is not proof. A size-gate failure MUST be fixed by decomposing the
  file into single-responsibility units, and the fix MUST be re-verified with the
  full layer lint. Squeezing lines to duck the ceiling, deleting meaningful
  assertions, or raising a ceiling without a recorded exception is prohibited.

**Rationale**: Small single-purpose files keep transport, auth, domain, storage, and
rendering failures isolated and reviewable. Hard ceilings make decomposition automatic
instead of negotiated. Clean comments and automated size gates keep the codebase
auditable without weakening tenant fail-closed security, ASD-STE100, or coverage gates.

---

## Technology & Platform Constraints

| Component | Stack |
|---|---|
| Web frontend (`src/web/`) | React, TypeScript, Tailwind CSS; active Node.js LTS only (Node.js 26 LTS primary, Node.js 24 LTS only where a verified dependency requires it); exact or bounded pin in `.nvmrc`, `package.json` engines, Dockerfiles, CI workflows; build/test via Vite/Vitest/Playwright as configured; mobile-friendly viewports required including 375px |
| Mobile app (`src/mobile/`) | React Native (Expo), TypeScript, Tailwind CSS; active Node.js LTS only (Node.js 26 LTS primary, Node.js 24 LTS only where a verified Expo/build dependency requires it); exact or bounded pin in `.nvmrc`, `package.json` engines, Dockerfiles, CI workflows; cross-platform iOS + Android from shared codebase; documented platform-specific adaptations only when necessary; TypeScript strict mode; safe-area and keyboard-safe layouts |
| Backend (`src/api/`) | Java 25 LTS, Java Spring Boot 4 microservices; Spring Boot conventions for configuration, dependency management, Actuator/health/operability, security, test slices, and integration testing; pinned LTS patch versions; Java 25 dependency and plugin compatibility checks |
| Storage (relational) | MySQL — primary durable relational store; schema changes via reviewed versioned migrations (Flyway/Liquibase); deterministic and reversible migrations; production data access via least-privilege, audited, approved break-glass procedures; private network + TLS + auth |
| Storage (non-relational) | MongoDB — document/non-relational data store; collection schemas and indexing documented; production data access via least-privilege, audited, approved break-glass procedures; private network + TLS + auth |
| Cache/Ephemeral | Redis — non-authoritative cache/ephemeral state only; TTL/eviction/fallback required; outages MUST NOT corrupt MySQL or MongoDB truth; private network + TLS + auth |
| Messaging | Apache Kafka — async events/streaming with documented contracts and compatibility; brokers/controllers on private network + TLS + auth |
| Security scanning | Wiz (infra/cloud/container posture) + Semgrep (SAST, all components) + SCA tooling (npm audit/Snyk for web+mobile; OWASP Dependency-Check/Snyk for Java) |
| Linting & static analysis | ESLint + TypeScript strict mode (`src/web/`, `src/mobile/`) including `max-lines`, `max-lines-per-function`, `complexity` per XII; Checkstyle + SpotBugs (`src/api/`) including `FileLength`, `MethodLength`, `CyclomaticComplexity` per XII — all enforced in CI, blocking on violations |

**Configuration**: Runtime configuration MUST be externalized (no hardcoded environment-specific values). Node.js LTS versions MUST be pinned exactly or with tight bounds across `.nvmrc`, `package.json` engines, Dockerfiles, IaC manifests, and CI workflows. Node.js 20, End-of-Life runtimes, and non-LTS runtimes MUST NOT appear in those surfaces. Component-specific build, lint, typecheck, and test commands MUST be documented or discoverable and enforced in CI for `src/web/`, `src/mobile/`, and each service/module under `src/api/`. Teams MUST verify `npm ci`, production builds, unit/integration tests, and Playwright/mobile checks before merge.

**Mobile engineering constraints**:

- All code in `src/mobile/` MUST use strict TypeScript mode. Code MUST enforce clean modular boundaries. Code MUST use semantic accessibility labels and roles. Layouts MUST respect safe areas. Layouts MUST remain keyboard-safe. Touch targets MUST meet minimum accessible sizes. Behavior MUST stay consistent across iOS and Android unless the specification documents a platform difference with rationale.
- Mobile code MUST NOT contain hardcoded secrets, tokens, or sensitive data in bundles. Mobile code MUST NOT use unencrypted storage for sensitive data. Authorization MUST run server-side. Church and tenant scope checks MUST run server-side.
- Mobile code MUST handle slow networks and intermittent connections cleanly. Mobile code MUST implement retries safely. Mobile code MUST implement idempotency for retriable operations. Mobile code MUST implement loading, error, and empty states cleanly. Mobile code MUST NOT corrupt local state on failure.
- Mobile changes MUST include unit and component tests. Mobile changes MUST include contract and integration checks against backend APIs. Mobile changes MUST include mobile E2E tests on iOS targets and Android targets. Mobile changes MUST meet the >=95% coverage rule before merge.

---

## Development Workflow & Quality Gates

Work MUST follow the spec-driven flow (spec → clarify → plan → tasks → implement → verify) with constitution compliance checked during clarification, planning, and review.

**Documentation language (NON-NEGOTIABLE)**:

- All reports, summaries, audits, status updates, and sign-off documents MUST use ASD-STE100 (Simplified Technical English).
- Authors MUST use plain, exact technical words. Authors MUST write short, clear sentences. Authors MUST use one consistent term for one thing. Authors MUST use active voice. Authors MUST NOT summarize away rules. Authors MUST NOT use vague filler.

**Ownership and AI squad personas (NON-NEGOTIABLE)**:

- The repository owner is the sole human decision-maker. The process MUST NOT require extra human sign-offs. The process MUST NOT require multi-human review gates.
- The 27-role engineering squad operates as AI agent and subagent review personas. The squad runs automated checks across specifications, plans, task breakdowns, and implementations. The squad composition is:
  - 5 backend roles: 2 principal, 3 senior;
  - 4 frontend web roles: 2 principal, 1 web architect, 1 senior;
  - 4 mobile roles;
  - 3 QA roles: 1 principal, 2 senior;
  - 2 UI/UX roles: 1 principal, 1 senior;
  - 3 principal infrastructure roles;
  - 3 principal DBA roles;
  - 6 security roles: 3 red-team offensive reviewers, 3 defensive/AppSec reviewers.

**Parallel execution and file safety (NON-NEGOTIABLE)**:

- Teams MAY use up to 10 AI subagents or parallel workers at one time. Workers MUST operate across separate modules, services, or persona reviews.
- Two workers MUST NOT edit the same file at the same time. Outputs MUST merge into one conflict-free result.

**Automated domain checks (NON-NEGOTIABLE)**:

- Each active AI squad persona MUST check its own domain standards with automated checks before marking any task complete. Domain standards include architecture, accessibility, visual polish, schema and migration safety, infrastructure and observability, red-team threat modeling, defensive controls, and automated QA coverage.

**Squad security and clean-code enforcement (NON-NEGOTIABLE)**:

- Each implementation task MUST receive security review and clean-code review from assigned squad personas before the task closes.
- Security review MUST include one red-team persona and one defensive persona. Red-team MUST model threats. Red-team MUST probe IDOR, cross-church leak, privilege escalation, and fail-closed denial. Defensive MUST confirm server-side scope checks, exact denial codes, zero data leak, and zero side effects.
- Clean-code review MUST include the owning stack principal. Backend principal MUST confirm Java standards, validation, error shape, and ceilings. Web principal MUST confirm TypeScript strictness, ESLint gates, and accessible semantics. Mobile principal MUST confirm TypeScript strictness and safe-area behavior where mobile files change.
- Each worker MUST run the gates for its stack before it reports complete. Backend MUST run Checkstyle, SpotBugs, Semgrep, and secret scan. Web MUST run ESLint, TypeScript check, Semgrep, and secret scan. Mobile MUST run ESLint, TypeScript check, and secret scan.
- Each worker MUST record threat notes, gate results, and ceiling checks in its report. Missing evidence blocks task closure.
- The parent MUST reject any task report without security notes and clean-code notes. Merge MUST wait until all required personas sign off or a time-bound owner-approved exception exists.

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
- **Final-tree truthfulness**: Every documentation, evidence, or status claim (service docs, coverage figures,
  commit ranges, gate results) MUST be re-verified against the final tree immediately before push or merge
  request. Stale documentation is a merge blocker.

PRs MUST include:

- change summary and risk assessment;
- adversarial threat-model notes and negative-test evidence for touched surfaces;
- clarification record showing no material ambiguities remain for planning/implementation;
- test evidence for every required touched layer (unit/integration/contract/E2E); and
- rollout/rollback notes for operationally significant or contract/schema changes.

PR reports, summaries, audits, status updates, and sign-off documents MUST use ASD-STE100. Authors MUST write short, clear sentences in active voice with consistent terms.

**Required gates before merge for touched components:**

1. targeted unit, integration, contract, and Playwright tests for every touched file/flow executed during active implementation with passing evidence;
2. full in-scope unit, integration, contract, cross-stack E2E, and critical-journey Playwright suites executed at release gate;
3. >=95% coverage evidence for each required in-scope test layer (unit, integration, contract, E2E or traceable journey matrix) or an approved time-bound exception with owner, rationale, and expiry date;
4. lint/static analysis (ESLint/Checkstyle/SpotBugs) including XII file/function size and complexity gates, and type checks, blocking on violations;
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

**Exception and waiver ledger rules (NON-NEGOTIABLE)**:

- Any time-bound exception or waiver to a gate, coverage rule, or control MUST be approved by the sole human owner.
- The exception MUST be recorded in the active specification exception ledger or corrections ledger.
- The record MUST include owner, approver, rationale, risk assessment, concrete remediation plan, and an explicit ISO expiry date (YYYY-MM-DD).
- Open-ended waivers are prohibited.

| ID | Principle | Scope | Owner | Rationale | Risk assessment | Expiry | Remediation plan | Status |
|----|-----------|-------|-------|-----------|-----------------|--------|------------------|--------|
| CE-011-01 | I. Architecture Boundaries & Stack Integrity — web stack mandates Tailwind CSS | `src/web` presentation layer for feature `011-member-onboarding-hardening` only | Platform Web Lead (feature owner, `011-member-onboarding-hardening`) | The existing `src/web` app has no Tailwind dependency and uses plain CSS (`App.css`). Retrofitting Tailwind inside a security-focused credential/onboarding feature would mix a platform-wide UI migration into credential work and inflate the change and risk surface. | Low: no new styling system or runtime dependency; no data or security behavior change; the deviation is pre-existing and confined to presentation; responsive Playwright cases (T115/T128) cover layout. | 2027-06-30 | Closed 2026-12-05: `014-web-tailwind-migration` removed Bootstrap, `App.css`, and `index.css` and moved `src/web` to Tailwind CSS, so the deviation no longer exists. | **Closed (2026-12-05)** |
| CE-013-01 | I. Architecture Boundaries & Stack Integrity — web stack mandates Tailwind CSS | `src/web` presentation layer for feature `013-church-admin-member-scoping` only | Platform Web Lead (feature owner, `013-church-admin-member-scoping`) | `013` is a security and authorization-scoping feature; retrofitting Tailwind inside it would mix a platform-wide UI migration into security work and inflate the change and risk surface. The deviation is pre-existing and confined to presentation. | Low: no new styling system, runtime dependency, data model, or security behavior; the existing `src/web` app already uses plain CSS; Playwright accessibility and responsive journeys cover layout and states. | 2027-06-30 | Closed 2026-12-05: `014-web-tailwind-migration` removed Bootstrap, `App.css`, and `index.css` and moved `src/web` to Tailwind CSS, so the deviation no longer exists. | **Closed (2026-12-05)** |
| CE-015-01 | I. Architecture Boundaries & Stack Integrity — Node.js active LTS and Java 25 LTS runtime pins | Runtime pins for feature `015-web-api-hygiene-cleanup`: Node `26` LTS pins (`.nvmrc`, `package.json` engines, web Dockerfile, CI) and Java `25` LTS pins (backend POMs, Dockerfiles, CI); violations V-01–V-08 recorded in `specs/015-web-api-hygiene-cleanup/audit/toolchain.md` | Hirekaan Micheal Hemen (sole repository owner) | This feature enforces UI and code hygiene with static conventions only and ships no runtime upgrade. Runtime migrations stay in a dedicated follow-up infrastructure and runtime specification. This separation preserves baseline parity (T004) and avoids cross-stack build churn. | Low and bounded for this hygiene change. Existing CI and builds remain functional while runtime upgrades wait in queue. | 2026-12-20 | Execute a dedicated Node 26 LTS and Java 25 LTS migration specification immediately after this feature merges. Fix mobile ERESOLVE and Maven, Docker, and CI pins with full gate verification. | **Active** |
| CE-023-01 | XII. Code Modularity, Single-Responsibility & File Hygiene — Article VIII size ceilings (180/200/35/300) | Narrow line-scoped edits in four over-ceiling files for feature `023-portal-ux-layout-fixes` only: `src/web/src/services/api.ts` (1400 lines), `src/web/src/styles/base.css` (225 lines), `src/web/src/styles/utilities.css` (239 lines), `src/api/api-service/.../shared/security/SecurityUtils.java` (336 lines); no splits in this pass | Hirekaan Micheal Hemen (sole repository owner) | Narrow surgical changes resolve `023-portal-ux-layout-fixes` without destabilizing unrelated features in one pass. Full splits wait for a follow-up cycle. | Medium: edits stay on scoped lines only with strict line-scoped diffs, automated tests, and static plus security gates; growth past scoped lines is blocked by edit rules. | Merge and release of branch `023-portal-ux-layout-fixes`; no use past that point without a new record | Run a modularization pass right after this release cycle. Split each scoped file. Remove dead rules. Confirm ceilings with gates. | **Active** (approved 2026-12-13) |

Approved by the project governance owner on 2026-12-02 as part of the `011-member-onboarding-hardening`
analysis remediation. `CE-013-01` was approved by the project governance owner on 2026-12-04 as part
of the `013-church-admin-member-scoping` analysis remediation. Both entries were closed on 2026-12-05
by the completed `014-web-tailwind-migration` (Tailwind is now the only styling system in `src/web`;
Bootstrap, `App.css`, and the legacy `index.css` are removed and a deterministic removal gate enforces
their absence). An expired entry is renewed only through a new recorded approval. `CE-015-01` was approved by the sole repository owner, Hirekaan Micheal Hemen, on 2026-12-06 as part of the `015-web-api-hygiene-cleanup` implementation (runtime pins V-01–V-08 deferred to a dedicated follow-up migration spec, expiry 2026-12-20). `CE-023-01` was approved by Hirekaan Micheal Hemen on 2026-12-13 as part of the `023-portal-ux-layout-fixes` remediation (narrow edits in four over-ceiling files; T058 reads exception-aware for these files).

---

## Governance & Amendment

This constitution supersedes conflicting local practices for church-management-system engineering decisions. Narrower guidance documents MUST align with it.

All reports, summaries, audits, status updates, and sign-off documents MUST use ASD-STE100. Authors MUST use plain, exact technical words, short clear sentences, consistent terms, and active voice.

The sole human decision-maker is Hirekaan Micheal Hemen. Hirekaan Micheal Hemen approves all time-bound exceptions and waivers. The process MUST NOT require extra human sign-offs or multi-human review gates.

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

**Version**: 3.3.0 | **Ratified**: 2026-11-29 | **Last Amended**: 2026-12-19
