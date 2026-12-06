# Feature Specification: Java 25 and Node.js 26 LTS Runtime Upgrade

**Feature Branch**: `016-java25-node26-upgrade`

**Created**: 2026-12-06

**Status**: Draft

**Input**: User description: "Upgrade all backend runtimes to Java 25 LTS. Upgrade all frontend runtimes to Node.js 26 LTS Lithium. Upgrade all mobile runtimes to Node.js 26 LTS Lithium. Upgrade all container runtimes to Node.js 26 LTS Lithium. Upgrade all IaC runtimes to Node.js 26 LTS Lithium. Upgrade all CI/CD runtimes to Node.js 26 LTS Lithium. Resolve Wiz finding T115. Close constitution exception-ledger entries V-01 through V-08. Align the work with constitution.md. Upgrade backend scope in src/api/. Upgrade all backend API services. Upgrade all shared modules. Upgrade all Maven build files. Upgrade all Gradle build files. Upgrade all backend Dockerfiles. Move backend runtimes from Java 17 to Java 25 LTS. Move backend runtimes from Java 21 to Java 25 LTS. Pin Java 25 LTS to Eclipse Temurin 25 LTS. Verify Spring Boot 4 compatibility. Verify Maven plugin compatibility. Verify SpotBugs compatibility. Verify Checkstyle compatibility. Verify JaCoCo compatibility. Verify Testcontainers compatibility. Fix code broken by removed Java APIs. Fix code broken by deprecated Java APIs. Upgrade active web runtimes in src/web/ from Node.js 20 to Node.js 26 LTS Lithium. Upgrade active web runtimes in src/web/ from Node.js 22 to Node.js 26 LTS Lithium. Upgrade active mobile runtimes in src/mobile/ from Node.js 20 to Node.js 26 LTS Lithium. Upgrade active mobile runtimes in src/mobile/ from Node.js 22 to Node.js 26 LTS Lithium. Pin Node.js 26 LTS Lithium in .nvmrc files. Pin Node.js 26 LTS Lithium in package.json engines. Pin Node.js 26 LTS Lithium in web Dockerfiles. Pin Node.js 26 LTS Lithium in mobile Dockerfiles. Pin Node.js 26 LTS Lithium in IaC manifests. Pin Node.js 26 LTS Lithium in Playwright tooling. Pin Node.js 26 LTS Lithium in axe-core tooling. Resolve the pre-existing mobile npm ERESOLVE dependency conflict. Fix pre-existing compile errors in RegistrationScreen.tsx. Fix pre-existing compile errors in useBaptism.ts. Preserve existing product behavior. Update all CI/CD workflows in .github/workflows/. Update all GitHub Actions to use Java 25 LTS. Update all GitHub Actions to use Node.js 26 LTS Lithium. Remove all deprecated Node.js 20 references. Achieve zero deprecated runtime findings in Wiz container scans. Achieve zero deprecated runtime findings in Wiz IaC scans. Recognize Hirekaan Micheal Hemen as the sole human decision-maker. Do not require additional human sign-offs. Do not require multi-human review gates. Execute the work with the 27-role AI squad. Use 5 backend roles including 2 principal roles and 3 senior roles. Use 4 frontend web roles including 2 principal roles, 1 web architect role, and 1 senior role. Use 4 mobile roles. Use 3 QA roles including 1 principal role and 1 senior role. Use 2 UI/UX roles including 1 principal role and 1 senior role. Use 3 principal infra roles. Use 3 principal DBA roles. Use 6 security roles including 3 red team roles and 3 defensive security roles. Run up to 10 parallel workers. Assign disjoint services to each worker. Assign disjoint modules to each worker. Assign disjoint CI files to each worker. Prevent concurrent edits to the same file. Write all specifications in ASD-STE100. Write all plans in ASD-STE100. Write all audit logs in ASD-STE100. Write all verification reports in ASD-STE100. Enforce 95 percent test coverage across unit suites. Enforce 95 percent test coverage across integration suites. Enforce 95 percent test coverage across contract suites. Enforce 95 percent test coverage across E2E suites. Use 4-browser Playwright for web E2E suites. Use iOS checks for mobile suites. Use Android checks for mobile suites. Enforce ESLint gates. Enforce strict TypeScript compiler gates. Enforce Checkstyle gates. Enforce SpotBugs gates. Enforce Semgrep SAST gates. Enforce SCA dependency scan gates. Enforce secret scan gates. Enforce Wiz container scan gates. Enforce Wiz IaC scan gates. Address minimal Linux container libraries such as libatomic1 on slim images. Address transitive dependency conflicts. Enforce TLS 1.2 transport. Enforce TLS 1.3 transport. Provide deterministic rollback procedures for failed services. Provide deterministic rollback procedures for failed builds. Close exception-ledger items V-01 through V-08 after successful verification. Complete closure before the 2026-12-20 expiry date."

## Clarifications

### Session 2026-12-06

- Q: Which pin form must the plan use for every Java and Node.js runtime version? → A: Exact pins everywhere (one fixed Temurin patch, one fixed Node.js version in every surface).
- Q: How must the team prove backend behavior is byte-identical after the Java upgrade? → A: Existing contract and integration suites plus a recorded request/response diff run against old and new runtimes.
- Q: In which order must the team upgrade and verify the runtime surfaces? → A: Phased by layer: backend first, then web and mobile, then CI workflows, with a verify gate after each layer.
- Q: Are local developer environment files part of this upgrade? → A: Yes, include local environment files (version-manager configs, dev containers) using the same exact pins.
- Q: Must the team prove performance parity before closing the upgrade? → A: Yes, lightweight parity check: benchmark key operations on old and new runtimes and allow no more than 5% regression on any key operation (see FR-020).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Backend services run on a supported Java LTS with no behavior change (Priority: P1)

All backend API services, shared modules, build files, and service container images use Java 25 LTS. The system keeps all current product behavior. No API contract changes. No data changes. No auth semantic changes.

**Why this priority**: Unsupported Java runtimes carry unpatched security risk. The constitution mandates Java 25 LTS. This story removes that risk for all backend services.

**Independent Test**: Build each backend service with the new runtime, run its full test suite, and deploy it to a staging environment. Run existing contract and integration checks against it. All checks pass with byte-identical API behavior.

**Acceptance Scenarios**:

1. **Given** a backend service built with the new Java runtime, **When** an operator runs the full unit, integration, and contract suites, **Then** all suites pass and coverage meets the 95% gate.
2. **Given** a backend service running on the new Java runtime, **When** a client sends any existing valid request, **Then** the response matches the response from the old runtime exactly.
3. **Given** a backend container image built from the updated Dockerfile, **When** a scanner inspects the image, **Then** the scanner reports no deprecated Java runtime finding.

---

### User Story 2 - Web application runs on a supported Node.js LTS with no behavior change (Priority: P1)

The web application uses Node.js 26 LTS in all pinned surfaces. All pages, journeys, and accessibility behavior (WCAG 2.1 AA) stay identical. Playwright and axe-core tooling run on the new runtime.

**Why this priority**: Node.js 20 is forbidden by the constitution. Web Dockerfiles still reference Node.js 20. This story removes all deprecated web runtime references.

**Independent Test**: Install dependencies with a clean install, run the production build, run unit tests and the 4-browser Playwright suite. All pass. A scanner reports zero deprecated runtime findings for web surfaces.

**Acceptance Scenarios**:

1. **Given** the web codebase pinned to the new Node.js runtime, **When** an operator runs a clean install and production build, **Then** both complete with no errors.
2. **Given** the web application built with the new runtime, **When** a user completes any critical journey in Chrome, Firefox, Safari, or Edge, **Then** the journey completes exactly as before with no visual or behavioral difference, and axe-core checks against WCAG 2.1 AA pass.
3. **Given** the updated web Dockerfile and IaC manifests, **When** a scanner inspects them, **Then** the scanner reports no deprecated Node.js runtime finding.

---

### User Story 3 - Mobile application installs and builds cleanly on the new runtime with no behavior change (Priority: P1)

The mobile application uses Node.js 26 LTS in all pinned surfaces. The pre-existing dependency install conflict is resolved. The pre-existing compile errors in the registration screen and the baptism hook are fixed. iOS and Android behavior stays identical.

**Why this priority**: The mobile install conflict blocks all mobile verification. The compile errors block type checking. Both must be fixed before any mobile release gate can pass.

**Independent Test**: Run a clean install, type check, unit tests, and iOS plus Android checks. All pass. App behavior on both platforms matches prior behavior screen by screen for touched files.

**Acceptance Scenarios**:

1. **Given** the mobile codebase on the new Node.js runtime, **When** an operator runs a clean dependency install, **Then** the install completes with no dependency resolution errors.
2. **Given** the fixed registration screen and baptism hook, **When** an operator runs strict type checking, **Then** type checking passes with no errors and runtime behavior is unchanged.
3. **Given** the mobile application built with the new runtime, **When** a tester runs the critical journeys on iOS and Android targets, **Then** all journeys pass on both platforms.

---

### User Story 4 - Delivery pipelines run on supported runtimes with zero deprecated references (Priority: P2)

All CI/CD workflows and automated actions use Java 25 LTS and Node.js 26 LTS. No workflow references Node.js 20 or any end-of-life runtime. Wiz container and IaC scans report zero deprecated runtime findings.

**Why this priority**: Pipelines that run on forbidden runtimes reproduce the banned risk on every build. This story closes the enforcement gap at the gate itself.

**Independent Test**: Trigger the full pipeline on the feature branch. Inspect every workflow log for the active runtime version. Run Wiz scans. All jobs pass and scans report zero deprecated runtime findings.

**Acceptance Scenarios**:

1. **Given** the updated workflows, **When** an operator searches all workflow files for deprecated runtime references, **Then** the search returns zero matches.
2. **Given** a full pipeline run on the feature branch, **When** the run completes, **Then** all required jobs pass and each job log shows a supported runtime.
3. **Given** the rebuilt container images and IaC manifests, **When** Wiz scans complete, **Then** container and IaC scans report zero deprecated runtime findings.

---

### User Story 5 - Exception-ledger items V-01 through V-08 close with evidence before expiry (Priority: P2)

Each deferred runtime-pin item V-01 through V-08 closes with traceable verification evidence. Closure happens before the 2026-12-20 expiry date. The sole human decision-maker approves closure.

**Why this priority**: Open exceptions past expiry become governance violations. This story converts deferrals into verified closures.

**Independent Test**: Review the exception ledger. Each item V-01 through V-08 shows a closed state, linked scan evidence, and an approval record dated before expiry.

**Acceptance Scenarios**:

1. **Given** successful verification of all runtime upgrades, **When** the owner reviews the exception ledger, **Then** each item V-01 through V-08 is marked closed with linked evidence.
2. **Given** the closed ledger, **When** an auditor checks closure dates against the expiry date, **Then** all closures predate 2026-12-20.

### Edge Cases

- What happens when a slim container image lacks a system library the new runtime needs (for example libatomic1)? The build or image test fails fast with a clear error. The image adds the minimum required library. The image stays minimal otherwise.
- How does the system handle a transitive dependency that conflicts with the new runtime? The plan prefers a version upgrade of the dependent package. Overrides or pins are a last resort. Each override is recorded with owner, rationale, and expiry.
- How does the system handle code that uses a Java API removed in the new release? The build fails at compile time. The fix uses the supported replacement API. Contract and integration tests prove identical behavior.
- How does transport security stay enforced after the upgrade? Deployed public and credential-bearing transport still enforces TLS 1.2 or TLS 1.3 only. Older protocol versions stay rejected. Verification evidence is recorded.
- What happens when any service or build fails verification? The rollout stops. The team follows the deterministic rollback procedure. The system returns to the last verified state. No partial upgrade stays in production.
- What happens when a mobile fix risks behavior change? The fix is minimal. Existing tests prove unchanged behavior. New regression tests lock the behavior.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: All backend API services, shared modules, and build files MUST target Java 25 LTS with an exact pinned patch version.
- **FR-002**: All backend container images MUST use an exact pinned Eclipse Temurin 25 LTS base image.
- **FR-003**: All backend build plugins and analysis tools (Maven plugins, Checkstyle, SpotBugs, JaCoCo, Testcontainers) MUST run in versions compatible with Java 25.
- **FR-004**: All code that breaks under removed or deprecated Java APIs MUST be fixed to use supported replacement APIs with zero behavior change.
- **FR-005**: The web application MUST pin an exact Node.js 26 LTS version in `.nvmrc`, `package.json` engines, Dockerfiles, IaC manifests, and CI workflows.
- **FR-006**: The mobile application MUST pin an exact Node.js 26 LTS version in `.nvmrc`, `package.json` engines, Dockerfiles, IaC manifests, and CI workflows.
- **FR-007**: The mobile dependency install MUST complete with no dependency resolution errors.
- **FR-008**: The registration screen and baptism hook compile errors MUST be fixed with no product behavior change.
- **FR-009**: Playwright and accessibility tooling MUST run on Node.js 26 LTS.
- **FR-010**: No Dockerfile, IaC manifest, package engine, or workflow MUST reference Node.js 20, any end-of-life runtime, or any non-LTS runtime.
- **FR-011**: All CI/CD workflows MUST run backend jobs on the exact pinned Java 25 LTS version and web/mobile jobs on the exact pinned Node.js 26 LTS version.
- **FR-012**: The system MUST enforce the 95% coverage gate for each required test layer (unit, integration, contract, E2E) before merge.
- **FR-013**: The system MUST pass ESLint, TypeScript strict mode, Checkstyle, SpotBugs, Semgrep SAST, SCA scans, secret scans, and Wiz container/IaC scans before merge.
- **FR-014**: The rollout MUST proceed in phases (backend first, then web and mobile, then CI workflows) with a verify gate after each phase. The rollout MUST include a deterministic rollback procedure that returns every touched surface to its last verified state on verification failure. A failed phase MUST roll back before the next phase starts.
- **FR-015**: Exception-ledger items V-01 through V-08 MUST close with linked verification evidence before 2026-12-20.
- **FR-016**: All work MUST run with up to 10 parallel workers across disjoint files only. Two workers MUST NOT edit the same file at the same time.
- **FR-017**: All specifications, plans, audit logs, and verification reports MUST use ASD-STE100 (Simplified Technical English).
- **FR-018**: No change in this feature MUST alter product behavior, API contracts, auth semantics, or persisted data. Any observed behavior difference is a defect. Backend parity MUST be proven by passing contract and integration suites plus a recorded request/response diff run that compares old-runtime and new-runtime responses.
- **FR-019**: Local developer environment files (version-manager configs, dev-container definitions) MUST use the same exact pinned runtime versions as shipped surfaces.
- **FR-020**: The team MUST benchmark key operations on old and new runtimes and MUST allow no more than 5% regression on any key operation. Larger deltas need owner-recorded approval. Key operations: backend service startup time, highest-traffic read request latency, full test-suite duration; web production build duration; mobile clean-install plus type-check duration.

### Key Entities

- **Runtime Pin**: A declared runtime version in a build file, manifest, Dockerfile, IaC file, or workflow. Attributes: surface location, current version, target version. Pin form is always exact (one fixed version per runtime, no ranges).
- **Exception-Ledger Item**: A deferred governance finding with owner, rationale, risk note, expiry date, and closure evidence. Items V-01 through V-08 cover the runtime-pin deferrals.
- **Verification Evidence**: A retained artifact that proves a gate passed. Examples: test reports, coverage reports, scan reports, pipeline logs, recorded request/response diff results.
- **Rollback Plan**: An ordered procedure that returns all touched surfaces to the last verified state. Attributes: trigger condition, ordered steps, verification of restored state.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: All backend services build, test, and deploy on a vendor-supported Java LTS with zero behavior change reported by users.
- **SC-002**: The web application completes all critical user journeys in 4 browsers with results identical to the pre-upgrade baseline.
- **SC-003**: The mobile application installs, type-checks, and passes iOS and Android checks with zero install or compile errors.
- **SC-004**: Every required test layer reports at least 95% coverage on touched code with no skipped or disabled tests without a time-bound approval.
- **SC-005**: Container and infrastructure scans report zero deprecated runtime findings.
- **SC-006**: All exception-ledger items V-01 through V-08 are closed with linked evidence before 2026-12-20.
- **SC-007**: Any verification failure triggers the rollback procedure for its phase and the system returns to its last verified state with no partial upgrade left in production.

## Assumptions

- The owner (Hirekaan Micheal Hemen) is the sole human decision-maker. No additional human sign-offs are required.
- Exact LTS patch versions are locked in contracts/runtime-pins.contract.md (Temurin 25.0.5.1+2, Node.js 26.14.0). Implementation applies them verbatim in every surface.
- Node.js 24 is permitted only where a verified dependency requires it, per the constitution. The default target is Node.js 26 LTS everywhere.
- Spring Boot 4 supports Java 25. Plugin and tool upgrades follow vendor compatibility matrices.
- The mobile dependency conflict is resolved by version upgrades first. Overrides are a last resort with recorded approval.
- The mobile compile fixes are minimal and behavior-preserving. New regression tests lock existing behavior.
- Rollback means return to the last verified branch state and image set. No data migration is involved.
- The 27-role AI squad runs as review personas with automated domain checks. Parallel workers edit disjoint files only.
