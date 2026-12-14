# Feature Specification: Web Portal Access Hardening

**Feature Branch**: `024-web-portal-access-hardening`

**Created**: 2026-12-13

**Status**: Draft

**Input**: User description: "Create a specification to enforce web portal role restrictions, fix first-login sign-out navigation, remove the admins page and invite-admin flow, fix the new announcement modal layout/contrast and HTTP 500 error, and fix the baptism checkbox styling in the add-member flow, executed by a 27-agent squad (5 backend: 2 principal, 3 senior; 4 frontend web: 2 principal, 1 web architect, 1 senior; 4 mobile; 3 QA: 1 principal, 2 senior; 2 UI/UX: 1 principal, 1 senior; 3 principal infra; 3 principal DBAs; 6 security: 3 red team, 3 defensive security) running up to 10 subagents or parallel workers at a time across web role gating/admin removal, first-login sign-out/member form UX, and announcement modal/backend 500 fixes on disjoint files to speed up drafting. Write all specifications, plans, and audit outputs strictly in ASD-STE100 (Simplified Technical English) with Hirekaan Micheal Hemen as sole human decision-maker."

**Decision-maker**: Hirekaan Micheal Hemen is the sole human decision-maker. No other human sign-off is required. No multi-human review gate is required.

**Language rule**: Authors write all specifications, plans, and audit outputs in ASD-STE100 (Simplified Technical English). Authors use short sentences. Authors use active voice. Authors use one term for one thing. Authors use plain technical words.

**Squad rule**: A 27-role AI squad executes this work. The squad contains 5 backend roles (2 principal, 3 senior), 4 web frontend roles (2 principal, 1 web architect, 1 senior), 4 mobile roles, 3 QA roles (1 principal, 2 senior), 2 UI/UX roles (1 principal, 1 senior), 3 principal infrastructure roles, 3 principal DBA roles, and 6 security roles (3 red-team offensive reviewers, 3 defensive reviewers). The squad runs a maximum of 10 parallel workers at one time. Workers edit disjoint files only. Two workers never edit the same file at the same time.

## Clarifications

### Session 2026-12-13

- Q: What must the web portal show when a plain member without an authorized role opens a protected web page? → A: Show inline unauthorized-access page with safe next action, keep session, no auto-redirect (Option A).
- Q: What must the server do with removed invite-admin endpoints after the admins page removal? → A: Delete endpoints and handlers fully, return standard not-found for old calls (Option A).
- Q: How must the system handle two identical announcement submissions that arrive at the same time? → A: Create one record and treat a retry with the same idempotency key as the same success with the same id, while a simultaneous race without a shared key creates one record and rejects the loser with 409 Conflict (Option A).
- Q: Which single control must the Baptism section use in the add-member form? → A: One toggle switch with clear on/off state, label, and >=44px target (Option B).
- Q: How must the system interpret an announcement expiry time with no zone offset, such as `2026-12-23T01:31`? → A: Treat value as local time in church operating zone (Option A).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Web portal permits only authorized roles (Priority: P1)

A plain member opens the web portal. The system denies access. The system shows a clear unauthorized-access message. The system keeps the member session safe. An authorized leader opens the web portal. The system permits access.

**Why this priority**: This story protects leadership data. It blocks unauthorized access. It preserves member self-service on the mobile application.

**Independent Test**: Test this story alone. Sign in as a plain member and open the web portal. Confirm denial. Sign in as each authorized role and open the web portal. Confirm access.

**Acceptance Scenarios**:

1. **Given** a signed-in user with no authorized role (baptised plain member), **When** the user opens any protected web portal route, **Then** the web portal shows an inline unauthorized-access page with a safe next action, keeps the session active, and does not auto-redirect.
2. **Given** a signed-in user with no authorized role (non-baptised plain member), **When** the user calls any protected web portal API, **Then** the API returns `403 Forbidden` with a standard error and changes no state.
3. **Given** a signed-in user with one authorized role (`ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, or an explicitly assigned leadership title), **When** the user opens the web portal, **Then** the system permits access to the permitted pages and APIs.
4. **Given** a plain member on the mobile application, **When** the member uses member self-service, **Then** the mobile application permits the function and the web portal denial does not affect mobile access. **Given** a user with an authorized leadership or admin role on the mobile application, **When** the user attempts member self-service, **Then** the mobile application denies the request with a standard error and changes no state.

---

### User Story 2 - First-login sign-out redirects to login at once (Priority: P1)

A new user stands on the `/first-login` page. The user selects sign-out. The system clears session tokens and state at once. The system moves the user to `/login` at once. The system does not hang. The system does not delay.

**Why this priority**: This story protects session safety. It gives users a predictable exit. It removes a stuck state.

**Independent Test**: Test this story alone. Open `/first-login`. Select sign-out. Confirm immediate redirect to `/login` and cleared session.

**Acceptance Scenarios**:

1. **Given** a user on `/first-login` with an active session, **When** the user selects sign-out, **Then** the system clears tokens and session state and redirects to `/login` within 2 seconds.
2. **Given** a user who signed out from `/first-login`, **When** the user selects back navigation or reopens a protected route, **Then** the system does not restore the old session and requests sign-in again.

---

### User Story 3 - Admins page and invite-admin flow are removed (Priority: P2)

An authorized user opens navigation. The system shows no admins page link. The user enters an old admins route directly. The system does not show the old page. The user searches for an invite-admin control. The system shows no invite-admin control. Church and sub-church administration remains available through existing authorized roles.

**Why this priority**: This story removes dead function. It reduces maintenance load. It keeps administration scoped to authorized roles.

**Independent Test**: Test this story alone. Inspect navigation, routes, and controls. Confirm zero admins page entry points and zero invite-admin actions.

**Acceptance Scenarios**:

1. **Given** any signed-in web portal user, **When** the user views navigation, **Then** no admins page link appears.
2. **Given** a user who opens a removed admins route directly, **When** the request reaches the web portal, **Then** the web portal shows a standard not-found page and offers a valid next action.
3. **Given** an authorized leader, **When** the leader manages church or sub-church administration, **Then** the existing authorized role functions continue to work without the removed invite-admin flow.

---

### User Story 4 - Announcement modal layout is clear and creation never fails with 500 (Priority: P1)

An authorized user opens the new announcement modal. The modal shows the Priority selector with four options (`LOW`, `MEDIUM`, `HIGH`, `URGENT`). The text `URGENT` shows fully with no clipping. The `Expires At` field keeps clear spacing from Priority. Selected visible roles show dark readable text with high contrast. The user submits a valid announcement. The system creates the announcement and returns success. The system never returns `500` for a valid payload.

**Why this priority**: This story restores a core communication flow. It fixes readability. It fixes a server failure on valid input.

**Independent Test**: Test this story alone. Open the modal at desktop and 375px width. Check layout and contrast. Submit the reference valid payload. Confirm success.

**Acceptance Scenarios**:

1. **Given** the new announcement modal is open, **When** the user views the Priority selector, **Then** all four options show full text with zero clipping and `URGENT` is never truncated.
2. **Given** the new announcement modal is open, **When** the user views Priority beside `Expires At`, **Then** clear spacing separates the two fields and no overlap occurs.
3. **Given** the user selects one or more visible roles, **When** the selection renders, **Then** each selected option keeps dark readable text that meets WCAG 2.1 AA contrast against its background.
4. **Given** a valid payload such as title `Chirstmass carol`, content `We are having our carol this week`, priority `HIGH`, `expiresAt` `2026-12-23T01:31`, and `rolesAllowed` [`SUPER_ADMIN`, `PASTOR`], **When** the client submits `POST /api/v1/announcements`, **Then** the system returns `201` or `200` with the created announcement and never returns `500`.
5. **Given** an invalid announcement payload (missing title, missing content, bad priority, bad timestamp, bad role), **When** the client submits the payload, **Then** the system returns `400` or `422` with a clear field error and changes no state.

---

### User Story 5 - Add-member Baptism control uses one clean control (Priority: P2)

An authorized user opens the add-member form. The user moves to the Baptism section. The section shows one toggle switch only with a clear on/off state. The system never layers a square checkbox over a switch pill. The label aligns cleanly with the control. The control works at 375px width.

**Why this priority**: This story removes visual confusion. It improves accessibility. It keeps data entry accurate.

**Independent Test**: Test this story alone. Open the add-member form. Inspect the Baptism section at 375px, 768px, and desktop widths. Operate the control by pointer, touch, and keyboard.

**Acceptance Scenarios**:

1. **Given** the add-member form is open, **When** the user views the Baptism section, **Then** exactly one toggle switch appears for the baptism state.
2. **Given** the Baptism control is visible, **When** the user operates it by pointer, touch, or keyboard, **Then** the state toggles reliably and the label text never clips.
3. **Given** the Baptism control at 375px width, **When** the user views and touches it, **Then** the touch target measures at least 44px, alignment stays clean, contrast meets WCAG 2.1 AA, and no raw Unicode emoji appears.

---

### Edge Cases

- A user holds both a plain member record and an authorized leadership assignment. The system treats the user as authorized. The system permits web portal access.
- A user holds an explicitly assigned leadership title that is not in the base list. The system treats the title as authorized when the title record marks leadership authority. The system denies access when the title record does not mark leadership authority.
- A session token expires during a web portal request. The system returns a standard authentication error. The system does not leak protected data.
- A user opens a removed admins route from a bookmark. The system returns a standard not-found response. The system offers a valid next action.
- The sign-out request on `/first-login` races with token expiry. The system still clears local state. The system still redirects to `/login`.
- The announcement `expiresAt` value arrives as local time without zone (`2026-12-23T01:31`) or as full ISO time with zone. The system parses both forms deterministically. The system rejects an unparsable value with `400` or `422`.
- The announcement payload contains an unknown role or an unknown priority. The system rejects the payload with `400` or `422`. The system returns no `500`.
- Two identical announcement submissions arrive at the same time without a shared idempotency key. The system creates one record only. The system rejects the losing submission with `409 Conflict`. A retry with the same idempotency key returns the same success with the same id. The system never returns `500`.
- The Baptism control receives rapid repeated input. The system records one deterministic value. The display matches the stored value.
- The viewport width is 375px with large text settings. The announcement modal and the Baptism section show zero horizontal overflow and zero clipped text.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The system MUST restrict web portal access to authorized roles only (`ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, or an explicitly assigned leadership title with leadership authority). `CHURCH_ADMIN` is a first-class portal role, not a title. The list is verified against `ERole` and `AuthorityRoles`.
- **FR-002**: The system MUST deny web portal access to plain members (baptised and non-baptised members without an authorized role) on every protected web portal page.
- **FR-003**: The system MUST enforce the web portal role check on the server for every protected web portal API. The server MUST return `403 Forbidden` for plain members. Client checks MUST act as UX aids only.
- **FR-004**: The system MUST show an inline unauthorized-access page on the web portal when a plain member attempts access. The page MUST keep the session active. The page MUST NOT auto-redirect. The message MUST offer a safe next action (for example return to home or open the mobile application).
- **FR-005**: The system MUST enforce strict mutual client separation. The web portal serves leadership and admin roles only and denies plain members. The mobile application (iOS and Android) serves plain members for self-service only and denies leadership and admin roles. Web portal denial MUST NOT block mobile member functions. Mobile denial MUST NOT block web portal functions.
- **FR-006**: The system MUST clear active session tokens and session state immediately when the user selects sign-out on `/first-login`.
- **FR-007**: The system MUST redirect the user to `/login` immediately after sign-out on `/first-login` without hang and without delay longer than 2 seconds.
- **FR-008**: The system MUST remove the standalone admins management page, including its route, navigation links, and page components.
- **FR-009**: The system MUST delete the invite-admin feature fully, including UI controls, client service calls, and server endpoints and handlers. Old calls to removed endpoints MUST receive a standard not-found response with zero side effects.
- **FR-010**: The system MUST keep church and sub-church administration available through existing authorized roles after removal of the admins page.
- **FR-011**: The system MUST render the new announcement modal wide enough to show all Priority options (`LOW`, `MEDIUM`, `HIGH`, `URGENT`) with zero text clipping.
- **FR-012**: The system MUST keep clear spacing between the Priority selector and the `Expires At` field with zero overlap at desktop and 375px widths.
- **FR-013**: The system MUST render selected visible-role options with dark readable text that meets WCAG 2.1 AA contrast. The system MUST NOT render white-on-white or unreadable selected text.
- **FR-014**: The system MUST accept a valid `POST /api/v1/announcements` payload and return `201` or `200`. The system MUST NEVER return `500` for a valid payload.
- **FR-015**: The system MUST parse `expiresAt` deterministically. A timestamp without zone offset means local time in the church operating zone. A full ISO timestamp with zone offset means the exact instant with its offset.
- **FR-016**: The system MUST validate announcement fields (title, content, priority, `expiresAt`, `rolesAllowed`) and return `400` or `422` with clear field errors for invalid input. The system MUST change no state on validation failure.
- **FR-017**: The system MUST persist valid announcements safely and record audit data with exact outcome counts in a local transactional database row in the announcement service. The system MUST forward the row to `audit-ledger-service` only through a post-commit transactional outbox per Constitution Principle IX. Identical repeated submissions with the same idempotency key MUST act as one idempotent operation. A retry with the same key MUST return the same success with the same announcement id and MUST NOT create a duplicate record. Simultaneous identical submissions without a shared idempotency key MUST create one record only. The system MUST reject the losing submission with `409 Conflict` and zero duplicate rows.
- **FR-018**: The system MUST render exactly one Baptism control in the add-member form as one toggle switch with a clear on/off state. The system MUST NEVER layer a square checkbox over a switch pill.
- **FR-019**: The system MUST provide a Baptism control with a touch target of at least 44px, clean label alignment, zero text clipping, WCAG 2.1 AA contrast, and zero raw Unicode emojis.
- **FR-020**: Modified and split files MUST obey Article VIII ceilings: `*.tsx` files stay within 180 lines, `*.ts` and `*.java` files stay within 200 lines, functions and methods stay within 35 lines each, with clean separation of types, constants, validation, hooks, services, and styles/views, and zero task-ID comment diaries.
- **FR-021**: The system MUST meet verification gates before merge: passing unit, integration, contract, security regression, and Playwright E2E suites (including 375px viewports), ESLint, TypeScript strict mode, Checkstyle, SpotBugs, Semgrep SAST, SCA dependency scans, and zero-secret scans, with at least 95% coverage on each required layer.

### Key Entities

- **User**: A signed-in person. Key attributes: identity, assigned roles, leadership titles, baptism state, session state.
- **Authorized role**: A leadership or administrative role permitted on the web portal. Values: `ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, plus explicitly assigned leadership titles with leadership authority. `CHURCH_ADMIN` is a first-class portal role. The mobile application denies all authorized roles for self-service.
- **Plain member**: A member without any authorized role, baptised or non-baptised. The web portal denies this user. The mobile application serves this user.
- **Session**: Active authentication state and tokens. Sign-out clears this state. Expiry invalidates this state.
- **Announcement**: A leadership message. Key attributes: title, content, priority (`LOW`, `MEDIUM`, `HIGH`, `URGENT`), expiry time (`expiresAt`), visible roles (`rolesAllowed`), audit record.
- **Baptism state**: A yes/no attribute on the add-member form. The form captures this state with one single control.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% of plain member attempts to open protected web portal pages receive denial with a clear message, and 100% of plain member calls to protected web portal APIs receive `403 Forbidden` with no state change.
- **SC-002**: 100% of users with an authorized role (`ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, or an explicitly assigned leadership title) gain web portal access to their permitted pages within 5 seconds or less after sign-in.
- **SC-003**: 100% of sign-out actions on `/first-login` clear session state and complete redirect to `/login` within 2 seconds with zero hangs in test runs.
- **SC-004**: Zero reachable admins page routes, links, or invite-admin controls remain in the web portal, and existing authorized church administration flows complete successfully in 100% of test runs.
- **SC-005**: 100% of valid announcement submissions (including the reference payload with priority `HIGH` and `expiresAt` `2026-12-23T01:31`) return `201` or `200` with zero `500` responses across test runs.
- **SC-006**: 100% of invalid announcement submissions return `400` or `422` with a clear field error and cause zero state changes.
- **SC-007**: The announcement modal shows `URGENT` with zero clipped characters and keeps clear spacing from `Expires At` at desktop, tablet, and 375px widths in 100% of visual checks, and selected visible roles meet WCAG 2.1 AA contrast in 100% of checks.
- **SC-008**: The Baptism section shows exactly one control with a touch target of at least 44px, zero text clipping, WCAG 2.1 AA contrast, and zero raw Unicode emojis at 375px width and above in 100% of checks.
- **SC-009**: Each required test layer (unit, integration, contract, security regression, Playwright E2E) reaches at least 95% coverage of the changed behavior, and ESLint, TypeScript strict mode, Checkstyle, SpotBugs, Semgrep, SCA, and secret scans report zero blocking findings.
- **SC-010**: 100% of modified files meet Article VIII ceilings (180 lines per `*.tsx`, 200 lines per `*.ts`/`*.java`, 35 lines per function/method) unless Hirekaan Micheal Hemen records a time-bound exception with owner, rationale, risk, expiry date, and remediation plan.

## Assumptions

- The role store already distinguishes plain members from authorized roles and explicitly assigned leadership titles.
- The mobile application already supports member self-service, so web portal denial does not remove any member function.
- Church and sub-church administration functions already exist under authorized roles and do not depend on the removed admins page.
- The reference announcement payload in User Story 4 represents a valid business case when the sender holds permission to target the listed roles.
- Timestamp `2026-12-23T01:31` means local time in the church operating zone when no zone offset is present.
- WCAG 2.1 AA is the accessibility standard for contrast, touch target, focus, and label checks.
- Test viewports include 1920px desktop, 768px tablet, and 375px mobile widths.
- The 27-role AI squad acts as automated review personas only and does not replace the sole human decision-maker.

## Dependencies

- Access to the existing role and leadership-title records for authorization checks.
- Access to the existing session and token services for sign-out clearing and redirect.
- Access to the existing announcement API, persistence, and audit sink for creation and validation fixes.
- Access to the existing add-member form and member service for the Baptism control fix.
- Availability of CI gates for tests, coverage, lint, SAST, SCA, and secret scans.

## Out of Scope

- Changes to mobile member self-service behavior beyond enforcement of the mutual separation rule and regression verification.
- New leadership roles or new permission models beyond the listed authorized roles and explicitly assigned leadership titles.
- New announcement delivery channels beyond creation and storage.
- Platform-wide UI redesign beyond the announcement modal and Baptism control fixes in this specification.

## Exception Ledger

- No exception is requested in this specification. Any file that exceeds Article VIII ceilings requires a new entry approved by Hirekaan Micheal Hemen with owner, rationale, risk assessment, expiry date, and remediation plan before merge.

## Verification Gates

- Targeted unit, integration, contract, and Playwright tests pass for each touched file and flow before the next task starts.
- Full in-scope suites pass at release gate with at least 95% coverage per required layer or an approved time-bound exception.
- Playwright E2E covers role denial, sign-out redirect, removed admins routes, announcement modal layout and creation, and Baptism control across Chrome, Firefox, Safari, and Edge, including 375px width.
- Negative security tests confirm exact `403` denial codes, cross-church isolation, no privilege escalation, and zero unauthorized side effects.
- ESLint, TypeScript strict mode, Checkstyle, SpotBugs, Semgrep SAST, SCA scans, and secret scans pass with zero blocking findings.
