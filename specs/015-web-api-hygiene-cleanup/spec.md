# Feature Specification: Web-API Hygiene Cleanup

**Feature Branch**: `015-web-api-hygiene-cleanup`

**Created**: 2026-12-06

**Status**: Draft

**Input**: User description: "Create a project-wide code hygiene and architectural cleanup specification covering both the web frontend (src/web/) and backend API services in alignment with the updated constitution, executed by a 27-agent squad (5 backend: 2 principal, 3 senior; 4 frontend web: 2 principal, 1 web architect, 1 senior; 4 mobile; 3 QA: 1 principal, 2 senior; 2 UI/UX: 1 principal, 1 senior; 3 principal infra; 3 principal DBAs; 6 security: 3 red team, 3 defensive security) running up to 5 subagents or parallel workers at a time across disjoint modules and consolidating into a single consistent specification. In src/web/, audit and refactor layouts, pages, and components to replace raw SVG path strings and ad-hoc Unicode emblems with typed icon components and accessible aria-hidden attributes, eliminate duplicate responsive headers, move magic bracket styles and background patterns into theme tokens or named utility classes, enforce semantic landmarks (main, aside, header) and heading hierarchy, and standardize test selectors using data-testid while removing obsolete legacy CSS hook classes. Across backend API services, audit and clean up dead/duplicate code, inconsistent DTO/validation/error conventions, hardcoded magic values, and leaky log/response boundaries while preserving existing routes, contracts, and behavior. Include clear acceptance criteria, verification steps, and edge cases across both web and API surfaces."

## Clarifications

### Session 2026-12-06

- Q: Which backend API services fall inside the cleanup scope? → A: All backend API services in the repository.
- Q: Is the mobile app source included in this cleanup or excluded from it? → A: Mobile included fully with the same rules as web.
- Q: What visual standard decides that a relocated style is acceptable? → A: Reviewer-approved parity plus visual snapshots on critical journeys only.
- Q: What proof is required before dead code may be deleted? → A: Reference search plus passing tests and runtime evidence.
- Q: Who approves the addition of a new named icon to the catalog? → A: Specification owner approves each addition.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Consistent web pages with clean accessible structure (Priority: P1)

A church administrator and a member open web pages (login, dashboard, member areas, navigation states) and experience one consistent header per viewport, clear page landmarks, a logical heading order, and readable pages at desktop and mobile widths with no visual regressions.

**Why this priority**: Duplicate headers, broken landmarks, and ad-hoc styling directly affect every user on every page. A single consistent page structure is the foundation for accessibility, testability, and all later cleanup.

**Independent Test**: Can be fully tested by opening each in-scope page at desktop and 375px mobile widths, navigating by keyboard and screen reader landmarks, and confirming one header, correct landmarks, ordered headings, and stable visual snapshots — and delivers a uniform accessible page shell.

**Acceptance Scenarios**:

1. **Given** an in-scope page is open at desktop width, **When** the reviewer inspects the visible header area and the page structure, **Then** exactly one header is visible and the page exposes the correct landmarks (header, main, and aside where applicable).
2. **Given** an in-scope page is open, **When** the reviewer moves through headings in order, **Then** headings follow a logical hierarchy with no skipped or duplicated page-title levels.
3. **Given** a page is viewed at 375px width, **When** the reviewer scrolls and resizes multi-locale content, **Then** there is zero horizontal overflow and zero clipped controls.

---

### User Story 2 - Understandable icons and stable test selectors (Priority: P1)

A frontend maintainer and a QA engineer locate any icon or emblem in the codebase, find a single named typed icon component with an accessible name or decorative marking, and locate elements in tests through stable selectors rather than fragile legacy hooks.

**Why this priority**: Raw graphic path strings and ad-hoc symbol characters are untyped, unsearchable, and inaccessible. Stable selectors are required for reliable automated checks. Both block safe future changes.

**Independent Test**: Can be fully tested by searching the frontend source for raw graphic path data and ad-hoc emblem characters, auditing icon usage for accessible attributes, and running the selector-based test suite — and delivers a typed icon set plus stable selectors.

**Acceptance Scenarios**:

1. **Given** the frontend source is searched for raw graphic path strings in component data, **When** the audit completes, **Then** zero raw path strings remain outside the single approved typed icon module.
2. **Given** an icon is decorative, **When** it renders, **Then** it is hidden from assistive technology; **Given** an icon conveys meaning, **When** it renders, **Then** it exposes an accessible label or role.
3. **Given** the automated checks run, **When** they locate interactive elements, **Then** they use stable test identifiers and no obsolete legacy CSS hook classes remain as test hooks.

---

### User Story 3 - Backend behavior unchanged with cleaner internals (Priority: P2)

An API consumer (web client, mobile client, integrator) calls existing routes with existing payloads and receives identical status codes, response shapes, and error contracts, while a backend maintainer sees no dead code, no duplicated logic, consistent request/response conventions, and no sensitive data leaking into logs or responses.

**Why this priority**: Internal cleanup must never change observable behavior. Preserving routes, contracts, and behavior while removing dead code and leaks protects consumers and reduces operational risk.

**Independent Test**: Can be fully tested by running the existing contract and integration suites plus a before/after response comparison on touched routes, alongside a dead-code/duplication scan — and delivers cleaner internals with byte-equivalent observable contracts.

**Acceptance Scenarios**:

1. **Given** a touched API route with a valid request, **When** the request is sent before and after cleanup, **Then** status code, response shape, and documented behavior are identical.
2. **Given** a touched API route with an invalid request, **When** validation fails, **Then** the error code and error shape follow the single documented convention for that service.
3. **Given** application logs and error responses are inspected, **When** a reviewer looks for secrets, tokens, credentials, or overly detailed internals, **Then** none are present.

---

### User Story 4 - Single consolidated review across parallel workstreams (Priority: P2)

A specification owner receives one consistent cleanup specification produced by parallel reviewers working across disjoint modules (at most 5 at a time), with no conflicting findings and one merged acceptance record.

**Why this priority**: Parallel review accelerates the audit but risks conflicting or duplicated findings. A single consolidation rule guarantees the specification stays coherent and actionable.

**Independent Test**: Can be fully tested by assigning disjoint modules to parallel reviewers, collecting their findings, and running the consolidation check — and delivers one conflict-free specification with clear ownership per finding.

**Acceptance Scenarios**:

1. **Given** parallel reviewers are assigned disjoint modules, **When** their findings are merged, **Then** no two findings claim overlapping file ownership and the merged record contains zero unresolved conflicts.
2. **Given** the merged specification is reviewed, **When** the owner checks traceability, **Then** every finding maps to one acceptance criterion and one verification step.

---

### Edge Cases

- What happens when a page legitimately needs two visually distinct bars (e.g., global navigation plus a contextual toolbar)? The specification distinguishes a single page `header` landmark from supplementary toolbars so contextual bars are not misclassified as duplicate headers.
- What happens when an icon has no exact equivalent in the typed set? The finding records the gap, proposes the closest approved variant or a new named addition, and blocks removal of the old usage until the typed equivalent exists.
- How does the cleanup handle multi-locale text expansion at 375px width? Expanded strings must wrap or truncate per the approved pattern without overflow, clipped controls, or lost touch targets.
- What happens when dead code appears reachable only through reflection, generated code, or an uncommon runtime path? The finding requires positive proof of unreachability (references, tests, runtime evidence) before removal; uncertain cases are marked keep-and-document rather than deleted.
- What happens when two modules define similar but subtly different validation or error shapes? The specification records the difference as intentional or unifies to the single convention without changing observable behavior; silent unification of different semantics is forbidden.
- How are hardcoded values distinguished from legitimate constants? True configuration and environment-dependent values move to externalized configuration; genuinely fixed domain constants become named constants with a single definition.
- What happens when a log or response field is suspected of carrying sensitive data? The field is treated as sensitive until proven otherwise, redacted from logs/responses, and covered by a negative test.
- What happens when parallel reviewers report the same shared component from different modules? The consolidation step assigns single ownership to the shared component finding and cross-references it from each affected module.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The specification MUST define the exact in-scope inventory of web (`src/web/`) and mobile (`src/mobile/`) layouts, pages/screens, and components under review, per module owner.
- **FR-002**: The specification MUST require replacement of every raw graphic path string in component data with a typed icon component from a single approved icon module. Each new named icon addition MUST be approved by the specification owner before the old usage is removed.
- **FR-003**: The specification MUST require replacement of every ad-hoc symbol/emblem character used as an icon with a typed icon component carrying an accessible label/role or a decorative marking as appropriate.
- **FR-004**: The specification MUST require exactly one page header landmark per page per viewport; supplementary toolbars MUST be classified distinctly and MUST NOT use a second page-header landmark.
- **FR-005**: The specification MUST require relocation of all magic bracket-hack styles and ad-hoc background patterns into theme tokens or named utility classes; inline magic values MUST NOT remain. Acceptance is reviewer-approved visual parity plus visual snapshots on critical journeys only; pixel-perfect identity with the old magic-hack rendering is not required.
- **FR-006**: The specification MUST require semantic landmarks (`header`, `main`, `aside` where applicable) on every in-scope page, with exactly one `main` per page.
- **FR-007**: The specification MUST require a logical heading hierarchy on every in-scope page (single page-title level, no skipped levels).
- **FR-008**: The specification MUST require stable test identifiers for interactive and asserted elements and require removal of obsolete legacy CSS hook classes as test hooks.
- **FR-009**: The specification MUST require a backend audit of every backend API service in the repository (full scope; no service excluded), covering dead code, duplicated logic, DTO/validation/error convention drift, hardcoded magic values, and log/response boundary leaks. Deletion of dead code requires positive proof of unreachability: reference search plus passing tests plus runtime evidence; uncertain cases MUST be kept and documented rather than deleted.
- **FR-010**: The specification MUST forbid changes to existing routes, request/response contracts, status codes, and documented behavior; any observed difference MUST be treated as a defect and reverted or formally approved as a contract change.
- **FR-011**: The specification MUST require unification of DTO, validation, and error conventions to one documented convention per service without altering observable behavior.
- **FR-012**: The specification MUST require externalization of environment-dependent values and single-definition named constants for fixed domain values.
- **FR-013**: The specification MUST require redaction of secrets, tokens, credentials, and sensitive personal data from logs and responses, with negative-test coverage for each touched boundary.
- **FR-014**: The specification MUST define parallel execution rules: at most 5 reviewers at a time, disjoint module assignment, no two reviewers editing the same file concurrently, and a single conflict-free consolidated record.
- **FR-015**: The specification MUST define acceptance criteria, verification steps (including fast targeted checks during work and full release-gate evidence before sign-off), and edge-case handling for both web and API surfaces.
- **FR-016**: The specification MUST require accessibility checks for every touched web and mobile surface: landmarks, heading order, icon accessible names or decorative markings, visible focus indicators, and contrast per the project accessibility standard. The web hygiene rules (FR-002 through FR-008) apply equally to mobile surfaces.

### Key Entities

- **Hygiene Finding**: A single audit observation (location, category such as icon/landmark/style/selector/dead-code/convention-drift/leak, severity, proposed remediation, owning reviewer, acceptance criterion, verification step).
- **Icon Catalog Entry**: A named typed icon (name, meaning, decorative vs. meaningful, accessible label or marking rule, approved usage sites).
- **Convention Record**: The single documented DTO/validation/error convention per backend service that all touched code must follow.
- **Consolidation Record**: The merged conflict-free specification output mapping every finding to an owner, an acceptance criterion, and a verification result.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Reviewers can locate any icon or emblem from a single named catalog, and zero raw graphic path strings or ad-hoc emblem characters remain in component data.
- **SC-002**: Every in-scope page shows exactly one header per viewport with correct landmarks and heading order, confirmed by automated structure checks and manual keyboard/screen-reader review.
- **SC-003**: All in-scope pages render at 375px width and with expanded multi-locale text with zero horizontal overflow and zero clipped controls.
- **SC-004**: All touched API routes return identical status codes and response shapes before and after cleanup, verified by a before/after comparison plus passing contract and integration suites.
- **SC-005**: Zero secrets, tokens, credentials, or sensitive personal data appear in logs or responses for touched surfaces, verified by scan results and negative tests.
- **SC-006**: The merged specification contains zero unresolved conflicts and every finding traces to one owner, one acceptance criterion, and one verification result.

## Assumptions

- The existing route inventory, API contracts, and documented behaviors are available as the baseline for before/after comparison; where a baseline is missing, reviewers reconstruct it first and record it as an assumption with owner approval.
- The project accessibility standard named in the constitution applies to all touched web surfaces.
- The typed icon module may be newly created or extended as part of this work; icon names and accessible-label conventions are defined within the specification and approved by the specification owner.
- Theme tokens or named utility classes exist or may be added as the approved home for relocated styles; visual parity (not pixel-perfect identity where the old value was a magic hack) is judged by reviewer approval plus visual regression evidence on critical journeys.
- Parallel reviewers coordinate through disjoint module assignments recorded in the consolidation record; shared components get single ownership with cross-references.
- Full release-gate evidence (structure scans, contract/integration suites, accessibility checks, visual regression on critical journeys) is required before sign-off; fast targeted checks run during the work but do not substitute for the gate.
