# Feature Specification: Member Classification Tiers

**Feature Branch**: `020-member-classification-tiers`

**Created**: 2026-12-08

**Status**: Draft

**Input**: User description: "Create a specification defining member classification and privilege tiers across the backend, web member portal, and mobile application (iOS and Android), executed by a 27-agent squad (5 backend: 2 principal, 3 senior; 4 frontend web: 2 principal, 1 web architect, 1 senior; 4 mobile; 3 QA: 1 principal, 2 senior; 2 UI/UX: 1 principal, 1 senior; 3 principal infra; 3 principal DBAs; 6 security: 3 red team, 3 defensive security) running up to 10 subagents or parallel workers at a time across tier rules, transition workflows, backend/web/mobile authorization guards, and audit logging on disjoint files to speed up drafting. Write all specifications, plans, and audit outputs strictly in ASD-STE100 (Simplified Technical English) with Hirekaan Micheal Hemen as sole human decision-maker."

**Decision authority**: Hirekaan Micheal Hemen is the sole human decision-maker. No other human sign-off is necessary. The 27-agent squad acts only as automated review personas. The squad uses a maximum of 10 parallel workers at one time. Each worker edits only disjoint files. No two workers edit the same file at the same time.

**Language rule**: This specification uses ASD-STE100. Each sentence is short. Each sentence uses active voice. Each sentence uses one term for one concept. The term for scope is `church`. The term `church` means one tenant. The term for rank is `tier`. The term for the record is `audit event`.

## Clarifications

### Session 2026-12-08

- Q: What rule decides whether a Standard Member can open a specific sermon or contribution? → A: Each sermon and contribution carries its own eligibility flag controlled by church staff (Option B).
- Q: What access does a suspended member keep while suspension is active? → A: Same access as Guest, meaning only audience `all` announcements remain visible (Option B).
- Q: Must the backend re-check the current tier from authoritative data on every protected request? → A: Yes, every protected request re-checks tier server-side with zero staleness (Option A).
- Q: What must happen to a tier change when its audit write fails? → A: Roll back the tier mutation so no change commits without its audit event (Option A).
- Q: Can one member hold tiers in more than one church at the same time? → A: No, one member belongs to exactly one church (Option A).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Guest views only general announcements (Priority: P1)

A church admin or a clerk invites a Guest to one church. The Guest signs in on the web portal or on the mobile app. The Guest sees only announcements with audience `all` for that church. The Guest does not see sermons. The Guest does not see contributions. The Guest does not see targeted announcements. The Guest does not see communicant-only features.

**Why this priority**: This story protects restricted content. It blocks public access. It enforces fail-closed behavior. It delivers the minimum safe Guest experience.

**Independent Test**: Create one Guest through an admin invite. Sign in as that Guest on web and on mobile. Open announcements, sermons, contributions, and communicant screens. Confirm that only audience `all` announcements appear and that all other requests receive deterministic denial.

**Acceptance Scenarios**:

1. **Given** a Guest belongs to church A, **When** the Guest opens the announcement list, **Then** the system shows only announcements with audience `all` for church A.
2. **Given** a Guest belongs to church A, **When** the Guest requests a sermon, a contribution, a targeted announcement, or a communicant-only resource, **Then** the system returns `403 Forbidden` without data and without disclosure of resource existence.
3. **Given** an unauthenticated visitor, **When** the visitor opens web sign-up or mobile sign-up, **Then** the system shows no public Guest registration and rejects the request fail-closed.
4. **Given** a Guest of church A, **When** the Guest requests any resource of church B, **Then** the system returns `403 Forbidden` and shows no data from church B.

---

### User Story 2 - Member completes onboarding and becomes Standard Member (Priority: P1)

A Guest completes member onboarding for the assigned church. The system validates all prerequisites. The system moves the member from `Guest` to `Standard Member`. The Standard Member keeps access to general announcements. The Standard Member gains access to eligible contributions. The Standard Member remains blocked from communicant-only announcements and communicant-only features.

**Why this priority**: This story defines the first approved upgrade path. It adds member value. It keeps communicant content protected.

**Independent Test**: Move one Guest to Standard Member after complete onboarding. Sign in on web and on mobile. Confirm general announcements and eligible contributions open. Confirm communicant-only resources return `403 Forbidden`.

**Acceptance Scenarios**:

1. **Given** a Guest with complete onboarding data, **When** the system processes the upgrade, **Then** the tier becomes `Standard Member` for the same church and the change is visible on web and on mobile after session refresh.
2. **Given** a Guest with incomplete onboarding data, **When** the system processes the upgrade, **Then** the system rejects the transition and keeps tier `Guest`.
3. **Given** a Standard Member, **When** the member requests a communicant-only announcement or feature, **Then** the system returns `403 Forbidden` without data.

---

### User Story 3 - Clerk approves Verified Communicant (Priority: P1)

A Standard Member submits baptism details and communicant details. An authorized clerk or church admin of the same church reviews the details. The reviewer approves the details. The system moves the member from `Standard Member` to `Verified Communicant`. The member gains access to communicant-only announcements and communicant-only features in the assigned church.

**Why this priority**: This story unlocks full membership. It requires human approval. It prevents self-elevation.

**Independent Test**: Submit communicant details as a Standard Member. Approve the details as a clerk of the same church. Confirm the tier change. Confirm communicant-only content opens on web and on mobile.

**Acceptance Scenarios**:

1. **Given** a Standard Member with approved baptism and communicant details, **When** the clerk approves the record, **Then** the tier becomes `Verified Communicant` for the same church.
2. **Given** a Standard Member, **When** the member attempts self-approval, **Then** the system rejects the request fail-closed and keeps tier `Standard Member`.
3. **Given** a clerk of church A, **When** the clerk attempts approval for a member of church B, **Then** the system rejects the request fail-closed.

---

### User Story 4 - Admin suspends, downgrades, or revokes a tier (Priority: P2)

An authorized church admin or clerk suspends, downgrades, or revokes a member tier. The system applies the change immediately. Active web sessions refresh tier state. Active mobile sessions refresh tier state. The system purges cached restricted data on the device. The member loses access to restricted screens at once.

**Why this priority**: This story limits damage from misuse. It removes stale privilege. It keeps sessions consistent.

**Independent Test**: Downgrade one Verified Communicant to Standard Member during an active web session and an active mobile session. Confirm restricted screens close. Confirm cached restricted data is purged. Confirm new requests receive denial.

**Acceptance Scenarios**:

1. **Given** an active session with tier `Verified Communicant`, **When** an admin downgrades the member to `Standard Member`, **Then** the session refreshes tier state and communicant-only requests return `403 Forbidden`.
2. **Given** a mobile device with cached communicant data, **When** revocation occurs, **Then** the app purges cached restricted data and blocks offline access to restricted content.
3. **Given** a tier change, **When** the UI renders, **Then** the UI shows the current tier status and clear upgrade or verification guidance at 375px viewport width with approved icon primitives and zero raw Unicode emojis.

---

### User Story 5 - Audit ledger records tier events and blocked attempts (Priority: P2)

The system writes an audit event for each Guest creation, each tier change, and each blocked tier-escalation attempt. Each audit event is secret-free. Each audit event enters the append-only audit ledger. Reviewers can trace actor, scope, target, before-state, after-state, and correlation ID.

**Why this priority**: This story proves compliance. It supports incident review. It deters privilege abuse.

**Independent Test**: Create a Guest, upgrade the Guest twice, downgrade the Guest once, and attempt one unauthorized escalation. Read the audit ledger. Confirm one exact audit event per action with complete fields.

**Acceptance Scenarios**:

1. **Given** a clerk creates a Guest, **When** creation completes, **Then** the ledger holds one secret-free audit event with actor ID, actor role and scope, church ID, target member ID, before and after tiers, and correlation ID.
2. **Given** a blocked escalation attempt, **When** denial occurs, **Then** the ledger holds one audit event for the attempt and the response discloses no protected data.
3. **Given** concurrent tier updates, **When** two writers race, **Then** only one update wins, the loser receives a deterministic conflict response, and the ledger holds exactly one audit event per completed transition.

---

### Edge Cases

- Public self-registration bypass: unauthenticated callers attempt Guest creation on backend, web, and mobile. The system rejects each attempt fail-closed. The system writes an audit event for the attempt.
- Direct object access: a Guest requests a sermon, a contribution, or a targeted announcement by ID or by deep link. The system returns `403 Forbidden`. The system returns identical denial for nonexistent IDs to prevent existence disclosure.
- Stale credentials: web tokens and mobile keystore tokens hold an old tier after upgrade or downgrade. The system refreshes tier state on next use. The system denies access that exceeds the current tier. The system never grants stale privilege.
- Offline mobile cache: a downgraded or revoked member opens cached communicant data without network. The app blocks the cached content after purge rules apply. The app shows tier guidance instead.
- Cross-church IDOR: a member of church A supplies an ID from church B. The system validates scope server-side. The system denies the request. The system writes an audit event.
- Concurrent transitions: two admins update one member tier at the same time. Optimistic locking permits only one winner. The loser receives a conflict response. The ledger records only completed transitions.
- Narrow viewport: tier indicators and guidance render at 375px width. No control is clipped. No page scrolls horizontally. Touch targets meet accessible size. Contrast meets WCAG 2.1 AA.
- Clerk scope limit: a clerk attempts action outside the assigned church. The system denies the action. The system writes an audit event.
- Missing claims: a request arrives with missing, malformed, expired, or unverifiable tier or scope claims. The system denies the request fail-closed.
- Audit failure: the ledger write fails. The tier mutation rolls back. The system never leaves state and ledger in disagreement.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The system MUST define exactly three mutually exclusive tiers: `Guest`, `Standard Member`, and `Verified Communicant`.
- **FR-002**: The system MUST scope each tier to exactly one church. A member MUST hold no tier outside the assigned church.
- **FR-003**: The system MUST permit Guest creation and Guest invitation only by an authorized church admin or clerk of the target church.
- **FR-004**: The system MUST provide zero public self-registration endpoints and zero open sign-up flows for Guest creation on backend, web, and mobile.
- **FR-005**: The system MUST reject unauthenticated Guest creation attempts fail-closed with a standardized denial.
- **FR-006**: The system MUST restrict Guest access to announcements with audience `all` for the assigned church only.
- **FR-007**: The system MUST deny Guest access to sermons, contributions, targeted announcements, and communicant-only features with deterministic `403 Forbidden` responses.
- **FR-008**: The system MUST grant Standard Member access to general announcements and eligible contributions in the assigned church. Each sermon and each contribution MUST carry its own eligibility flag. Only authorized church staff of the same church MUST set the flag.
- **FR-009**: The system MUST deny Standard Member access to communicant-only announcements and communicant-only features with deterministic `403 Forbidden` responses.
- **FR-010**: The system MUST grant Verified Communicant access to communicant-only announcements and communicant-only features in the assigned church.
- **FR-011**: The system MUST permit upgrade from `Guest` to `Standard Member` only after complete member onboarding validation.
- **FR-012**: The system MUST permit upgrade from `Standard Member` to `Verified Communicant` only after approval of baptism and communicant details by an authorized clerk or church admin of the same church.
- **FR-013**: The system MUST reject self-approval and self-elevation of tier with a fail-closed denial.
- **FR-014**: The system MUST permit authorized suspension, downgrade, and revocation paths in addition to forward upgrades. While suspension is active, the system MUST restrict the member to Guest-level access: only announcements with audience `all` for the assigned church.
- **FR-015**: The system MUST enforce optimistic locking on tier transitions so concurrent updates cannot corrupt tier state.
- **FR-016**: The system MUST derive church scope only from verified server-side principal claims and authoritative authorization data.
- **FR-017**: The system MUST validate each client-supplied church ID, tenant ID, and object ID against the authorized scope of the principal before lookup, mutation, or response.
- **FR-018**: The system MUST enforce tier and scope checks on every backend endpoint, every query filter, every web route, every mobile tab, every mobile screen, and every deep-link handler. The system MUST NOT rely only on frontend or mobile UI hiding. The backend MUST re-check the current tier from authoritative server-side data on every protected request and MUST NOT honor a stale token tier.
- **FR-019**: The system MUST apply scope filtering in the database query before pagination. The system MUST NOT enforce scope by in-memory filtering of paged results.
- **FR-020**: The system MUST return identical `403 Forbidden` responses for denied and nonexistent protected resources where existence disclosure is a risk. Responses MUST NOT leak cross-church data.
- **FR-021**: The system MUST refresh tier state across active web and mobile sessions after upgrade, downgrade, or revocation without granting stale privilege.
- **FR-022**: The system MUST revoke access to restricted screens immediately on downgrade or revocation. The system MUST purge cached restricted mobile state on downgrade or revocation.
- **FR-023**: The system MUST render tier-status indicators and upgrade or verification guidance down to 375px viewport width with approved icon and emblem primitives and zero raw Unicode emojis.
- **FR-024**: The system MUST write a structured, secret-free audit event to the append-only audit ledger for each Guest creation, each tier change, and each blocked escalation attempt.
- **FR-025**: Each audit event MUST include actor ID, actor role and scope, church ID, target member ID, before-tier, after-tier, and correlation ID.
- **FR-026**: The system MUST serialize audit payloads with an approved JSON serializer. The system MUST NOT build audit JSON by string concatenation.
- **FR-027**: The system MUST publish external side effects only after successful commit, through a transactional outbox or after-commit hook. If the audit write fails, the system MUST roll back the tier mutation. No tier change commits without its audit event.
- **FR-028**: The system MUST structure tier guards, hooks, validators, and UI components under single-responsibility separation with file and function size ceilings and clean comments.
- **FR-029**: The system MUST meet all verification gates in this specification before merge, including coverage, static analysis, dependency scans, and zero-secret scans, or record a time-bound exception approved by Hirekaan Micheal Hemen.

### Key Entities

- **Member**: A person with an account in one church. Attributes: member ID, assigned church ID, current tier, onboarding status, communicant approval status, version number for optimistic locking.
- **Member classification tier**: The privilege rank of a member in one church. Values: `Guest`, `Standard Member`, `Verified Communicant`. Only one value is active per member per church.
- **Church**: The scope boundary for tiers, content, and administration. One church equals one tenant. Attributes: church ID, name, status.
- **Announcement**: A message with an audience. Attributes: announcement ID, church ID, audience (`all`, targeted group, communicant-only), content, status.
- **Sermon**: Restricted media content scoped to one church. Attributes: sermon ID, church ID, per-item eligibility flag set by church staff, status.
- **Contribution**: A restricted giving record or eligible giving action scoped to one church. Attributes: contribution ID, church ID, member ID, per-item eligibility flag set by church staff, status.
- **Tier transition**: A validated state change of tier. Attributes: transition ID, target member ID, church ID, before-tier, after-tier, actor ID, prerequisite evidence, version check, outcome.
- **Audit event**: A secret-free, append-only record. Attributes: event ID, event type, actor ID, actor role and scope, church ID, target member ID, before-tier, after-tier, correlation ID, timestamp.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Guests complete sign-in and reach general announcements in under 2 minutes on web and on mobile, and 95% of first attempts succeed without help-desk contact.
- **SC-002**: Zero public self-registration attempts succeed. All unauthenticated Guest creation attempts receive standardized denial in under 1 second.
- **SC-003**: 100% of Guest requests to sermons, contributions, targeted announcements, and communicant-only resources receive deterministic `403 Forbidden` with no data disclosure across backend, web, and mobile.
- **SC-004**: 100% of cross-church access attempts receive denial with no cross-church data disclosure, and each attempt produces one audit event.
- **SC-005**: 100% of tier upgrades meet prerequisite checks. Zero upgrades occur with incomplete onboarding or without required clerk or admin approval. Zero self-elevations succeed.
- **SC-006**: Tier changes appear consistently on web and on mobile within 60 seconds of commit. Zero downgraded sessions retain restricted access after refresh.
- **SC-007**: Tier indicators and guidance remain usable at 375px width. Zero pages show horizontal overflow. Zero restricted controls remain reachable after downgrade.
- **SC-008**: 100% of Guest creations, tier changes, and blocked escalation attempts produce exactly one secret-free audit event with complete fields.
- **SC-009**: Concurrent tier updates produce exactly one winner. The ledger records exactly one audit event per completed transition. No tier corruption occurs.
- **SC-010**: Release verification shows 95% or higher coverage for unit, integration, contract, security regression, and E2E layers, with zero unresolved critical or high findings or with a time-bound exception approved by Hirekaan Micheal Hemen.

## Assumptions

- The platform has no public sign-up route. All accounts start through administrative provisioning or controlled member onboarding.
- Church admins and clerks already exist with verified roles and scopes before Guest creation begins.
- One member belongs to exactly one church. Multi-church membership is out of scope.
- Baptism and communicant approval require human review by a clerk or church admin of the same church. Automatic approval is out of scope.
- Session refresh uses short-lived credentials and server-side tier checks. Token formats remain unchanged.
- The append-only audit ledger already exists or arrives with this feature as a tested dependency.
- Verification tooling follows the constitution: backend checks, web and mobile lint and type checks, SAST, dependency scans, and secret scans run in CI and block merge on violations unless Hirekaan Micheal Hemen approves a time-bound exception with owner, rationale, risk, expiry date, and remediation plan.
- The 27-agent squad works only on disjoint files with a maximum of 10 parallel workers. Hirekaan Micheal Hemen resolves all conflicts and approvals.
- UI icons use only the approved icon and emblem catalog. Raw Unicode emojis are prohibited in tier UI.

## Privilege Matrix

| Tier | Scope | Announcements audience `all` | Targeted announcements | Sermons | Contributions | Communicant-only features |
|---|---|---|---|---|---|---|
| Guest | Assigned church only | Permit | Deny (`403`) | Deny (`403`) | Deny (`403`) | Deny (`403`) |
| Standard Member | Assigned church only | Permit | Permit only if eligible and not communicant-only | Permit only if eligible | Permit only if eligible | Deny (`403`) |
| Verified Communicant | Assigned church only | Permit | Permit if eligible | Permit if eligible | Permit if eligible | Permit |

Rules:

- The matrix is exhaustive. No tier grants access outside the assigned church.
- Deny means deterministic `403 Forbidden` without data and without existence disclosure.
- Eligibility for Standard Member sermons and contributions comes only from the per-item eligibility flag set by authorized church staff, not from tier alone.

## Transition Rules

- Permitted forward path: `Guest` to `Standard Member` to `Verified Communicant`.
- Permitted control paths: suspension, downgrade by one or more tiers, and revocation to no access. Only an authorized church admin or clerk of the same church can trigger these paths. Suspension limits the member to Guest-level access.
- Each transition validates prerequisites, actor authority, church scope, and version number before commit.
- Optimistic locking controls each transition. The writer supplies the expected version. A version mismatch rejects the update with a deterministic conflict response.
- Failed validation prevents mutation. Failed audit write prevents silent commit. Side effects publish only after commit.

## Verification Gates

- Unit, integration, contract, security regression, and E2E suites MUST reach 95% or higher coverage for in-scope code and journeys.
- Security regression MUST include negative tier-boundary tests and cross-church tests on backend, web, and mobile.
- E2E MUST cover web and mobile journeys: Guest denial, onboarding upgrade, communicant approval, session refresh, downgrade purge, offline cache behavior, and 375px rendering.
- Lint, type, SAST, dependency, and secret gates MUST pass before merge, or a time-bound exception approved by Hirekaan Micheal Hemen MUST be recorded with owner, rationale, risk, expiry date, and remediation plan.

## Exception Ledger

- No exception is requested in this specification.
- Any future exception MUST name Hirekaan Micheal Hemen as approver and MUST include owner, rationale, risk assessment, expiry date in ISO format (YYYY-MM-DD), and remediation plan. Open-ended waivers are prohibited.
