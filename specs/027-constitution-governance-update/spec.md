# Feature Specification: Constitution Governance Update

**Feature Branch**: `027-constitution-governance-update`

**Created**: 2026-12-15

**Status**: Draft

**Input**: User description: "Update the project constitution to codify feature-based frontend organization, strict UI/logic/validation/API separation, web-versus-mobile scope boundaries, mandatory phone with optional email member rules, admin session preservation on member creation/credential copy, append-only immutable audit ledger rules, dead code and unrequested feature cleanup, ASD-STE100 copy, Constitution Article VIII sizing and coverage limits, and explicit approval by Hirekaan Micheal Hemen before any commit or push."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Governance owner anchors frontend modularity rules (Priority: P1)

Hirekaan Micheal Hemen updates the constitution so feature-based organization, layer separation, and size limits apply to all future work by default.

**Why this priority**: Without anchored rules, each specification repeats the same limits. One update removes ambiguity for all later work.

**Independent Test**: Open the constitution and confirm each rule from this specification appears once with clear wording. Confirm no rule contradicts Article VIII or Principle IX.

**Acceptance Scenarios**:

1. **Given** the ratified constitution, **When** the owner reviews the modularity articles, **Then** feature-based folder boundaries appear with UI, state, validation, and API separation duties.
2. **Given** the ratified constitution, **When** the owner reviews sizing rules, **Then** the limits appear as 180 lines per view file, 200 lines per logic file, 35 lines per function, zero raw emojis, ASD-STE100 wording, and 95 percent test coverage.
3. **Given** a new specification, **When** its author reads the constitution, **Then** the author finds the same limits without a search in old specifications.

---

### User Story 2 - Teams follow clear client and data rules (Priority: P2)

Administrators, members, and reviewers follow one set of scope, contact, session, and ledger rules.

**Why this priority**: Clear scope stops web features from entering the member application and stops member features from entering the management portal. Clear data rules protect contact integrity, sessions, and audit trust.

**Independent Test**: Trace each rule to one constitution statement. Confirm web duties, mobile duties, phone duties, session duties, and ledger duties each have one owner article.

**Acceptance Scenarios**:

1. **Given** the constitution, **When** a reviewer checks client scope, **Then** administrative and approval duties belong to the web portal and member duties belong to the mobile application with no overlap.
2. **Given** the constitution, **When** a reviewer checks member contact rules, **Then** phone number is mandatory and email is optional and blank email normalizes to null.
3. **Given** the constitution, **When** a reviewer checks session and ledger rules, **Then** member creation and credential copy preserve the active administrator session, external audit forwarding stays non-blocking after commit, and the audit ledger stays append-only with no edit and no delete.
4. **Given** the mobile scope, **When** a reviewer checks the feature list, **Then** the list contains sign-in, password change, profile update on the admin-created base profile, contributions, and announcements with a compact tab bar and no premature features and no dead links.

---

### User Story 3 - Hygiene and approval gate stays enforced (Priority: P3)

Authors remove dead code and wait for owner approval before they commit or push.

**Why this priority**: Dead code hides risk. Unapproved pushes bypass governance. One gate controls both.

**Independent Test**: Confirm the constitution orders dead-code removal during cleanup and implementation and names Hirekaan Micheal Hemen as the sole approver for commit and push.

**Acceptance Scenarios**:

1. **Given** a cleanup task, **When** the author finishes work, **Then** dead code, dead routes, dead navigation items, and unrequested features are removed.
2. **Given** any code change under this feature, **When** the author reaches commit time, **Then** the change stays uncommitted until Hirekaan Micheal Hemen approves.

---

### Edge Cases

- What happens when a proposed rule conflicts with Article VIII or Principle IX? The update resolves the conflict in favor of the existing article and records the resolution. No contradiction remains.
- How does the update handle a future exception request? The request uses the existing exception register with owner, rationale, risk, expiry date, and remediation plan. No open-ended waiver is permitted.
- What happens when mobile needs a new member feature? The new feature requires a specification and a constitution check. Premature scope growth is denied.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Constitution MUST state that frontend code uses feature-based folder boundaries with one clear duty per module.
- **FR-002**: Constitution MUST separate view components, state and hook logic, validation and normalization, and API and storage access into distinct modules.
- **FR-003**: Constitution MUST keep the size limits of 180 lines per view file, 200 lines per logic file, 35 lines per function or method, and 300 lines per test file unless a recorded owner-approved exception exists.
- **FR-004**: Constitution MUST require ASD-STE100 wording with short clear sentences, one term for one thing, active voice, and zero raw Unicode emojis in all reports, summaries, audits, status updates, and sign-off documents.
- **FR-005**: Constitution MUST require 95 percent test coverage for each required test layer at release gate or a recorded time-bound owner-approved exception.
- **FR-006**: Constitution MUST assign administrative, role and permission management, and staff and clerk approval duties to the web portal only.
- **FR-007**: Constitution MUST limit the mobile application to member sign-in, password change, profile update on the admin-created base profile, contributions, and announcements with a compact tab bar.
- **FR-008**: Constitution MUST prohibit premature mobile features and dead links in the mobile application.
- **FR-009**: Constitution MUST state that member phone number is mandatory and member email is optional and that blank email normalizes to null.
- **FR-010**: Constitution MUST require that member creation and temporary password copy preserve the active administrator session.
- **FR-011**: Constitution MUST require that external audit forwarding stays non-blocking after commit.
- **FR-012**: Constitution MUST require that the audit ledger stays append-only with no edit operation and no delete operation.
- **FR-013**: Constitution MUST require removal of dead code, dead routes, dead navigation items, and unrequested features during cleanup and implementation.
- **FR-014**: Constitution MUST require explicit approval by Hirekaan Micheal Hemen before any commit or push under this change.
- **FR-015**: Constitution update MUST keep zero contradictions with Article VIII sizing and coverage rules and Principle IX transactional consistency rules.
- **FR-016**: Changes under this feature MUST stay uncommitted and unpushed until Hirekaan Micheal Hemen reviews and approves them.

### Key Entities

- **Constitution Article**: A named governance rule with duties, limits, and rationale. It owns one scope area and cross-references related articles.
- **Scope Boundary Rule**: A statement that assigns a duty to the web portal or to the mobile application. It prevents overlap and premature scope.
- **Data Integrity Rule**: A statement that controls member contact values, session preservation, and ledger immutability.
- **Approval Gate**: A control that names Hirekaan Micheal Hemen as sole approver for commit, push, exception, and waiver decisions.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Governance owner finds all 16 functional requirements stated in the constitution in under 10 minutes with zero missing items.
- **SC-002**: Independent review of the updated articles reports zero contradictions with sizing, coverage, and transactional consistency rules.
- **SC-003**: Authors of the next 3 specifications cite the new constitution articles instead of old specification text for scope and sizing decisions.
- **SC-004**: Zero commits and zero pushes occur under this change before the owner records approval.
- **SC-005**: 100 percent of reports and sign-off documents under this change use short clear sentences with consistent terms and zero raw emojis.

## Assumptions

- The constitution file is `.specify/memory/constitution.md` and the update follows the existing amendment procedure with rationale and version bump.
- The update changes governance text only and ships no product code and no migration.
- Hirekaan Micheal Hemen is the sole human approver and the 27-role squad acts in advisory review roles only.
- Existing Article VIII ceilings and Principle IX outbox and audit rules stay in force and this update extends them without weakening them.
