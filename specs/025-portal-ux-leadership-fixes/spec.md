# Feature Specification: Portal UX Leadership Fixes

**Feature Branch**: `025-portal-ux-leadership-fixes`

**Created**: 2026-12-14

**Status**: Draft

**Input**: User description: "Specify the UI/UX, layout, icon, dropdown, breadcrumb, search-input, modal, session-preservation, member-contact validation, table action alignment, dead navigation removal, pastor/elder/deacon/leadership management, Settings -> Manage Users usability, unrequested governance feature/copy removal, and dead code cleanup fixes across /profile, shared cards, Create Church modal, /churches/:id, Assign Sub-Church Administrator modal, Temporary Password modal, member creation/editing, data tables, sidebar navigation, leadership management, and /settings for authorized portal users (including SUPER_ADMIN), with Hirekaan Micheal Hemen as sole human decision-maker. Write all outputs in ASD-STE100 (Simplified Technical English) and follow Constitution Article VIII (max 180 lines per *.tsx, max 200 lines per *.ts/*.java, max 35 lines per function/method, UI/logic/validation separation, no raw Unicode emojis, and >=95% test coverage). Do not commit or push changes until Hirekaan Micheal Hemen approves."

**Decision Owner**: Hirekaan Micheal Hemen is the sole human decision-maker. Do not commit. Do not push. Wait for approval from Hirekaan Micheal Hemen.

**Language Rule**: Write all user copy, labels, help text, and documents in ASD-STE100 (Simplified Technical English). Use short sentences. Use approved icons only. Do not use raw Unicode emojis.

**Technical Limits**: Obey Constitution Article XII / Article VIII limits. Keep each `*.tsx` file at or below 180 lines. Keep each `*.ts` / `*.java` file at or below 200 lines. Keep each function/method at or below 35 lines. Separate UI, logic, and validation. Keep test coverage at or above 95 percent for each required layer.

## Clarifications

### Session 2026-12-14

- Q: How should the leadership flow create pastors, elders, and deacons — by assignment of existing members or by creation of new accounts? → A: Assign leadership titles to existing members only; no new account creation in this flow.
- Q: Which phone number rule should member validation enforce? → A: Require 7 to 15 digits with optional leading plus.
- Q: How should the Manage Users page handle the policy-restricted "Direct Permissions" action? → A: Remove the control entirely from the row.
- Q: What should happen when a user visits a legacy admin route such as `/admins` or `/invite-admin`? → A: Redirect to a valid management view.
- Q: What should removal of a leadership title do to the member record? → A: Keep member, mark title inactive.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Correct profile access and stable loading (Priority: P1)

An authorized portal user (including SUPER_ADMIN) opens `/profile` and uses the Personal Info and Security tabs without false errors.

**Why this priority**: False "Access denied" banners and stuck loaders block trust in the whole portal. Correct access control is safety-critical.

**Independent Test**: Sign in as SUPER_ADMIN, open `/profile`, and confirm that no false denial shows, the form stays usable, and all loaders settle. This test delivers a correct profile page on its own.

**Acceptance Scenarios**:

1. **Given** a signed-in SUPER_ADMIN on `/profile` with Personal Info active, **When** the page loads all sections, **Then** the account profile form shows and no "Access denied" banner shows.
2. **Given** a signed-in SUPER_ADMIN on `/profile`, **When** a secondary section request returns 403 or 404 or no member record exists, **Then** the main form stays usable and no global denial blocks the user.
3. **Given** a signed-in SUPER_ADMIN on `/profile`, **When** all data settles, **Then** zero loading indicators keep spinning and the user can edit and save.
4. **Given** an unauthorized or cross-tenant access attempt, **When** the request is checked server-side, **Then** access stays denied (fail-closed) with a correct error message.

---

### User Story 2 - Phone-first member contact handling (Priority: P1)

An administrator creates or edits a member with a phone number and with no email address.

**Why this priority**: Phone number is the required contact. Email is optional. The current rule blocks valid members.

**Independent Test**: Create two members with valid phone numbers (7 to 15 digits, optional leading plus) and blank email, edit one member, and confirm persistence and list display. This test delivers valid member onboarding on its own.

**Acceptance Scenarios**:

1. **Given** the member form, **When** the admin enters a valid phone number (7 to 15 digits, optional leading plus) and leaves email blank, **Then** creation succeeds and the member shows in the list.
2. **Given** the member form, **When** the admin leaves phone number blank or enters fewer than 7 or more than 15 digits, **Then** validation stops submission with a clear error.
3. **Given** two members without email addresses, **When** both are saved, **Then** both persist with null email and no unique-constraint error occurs.
4. **Given** the member form, **When** the admin views labels, **Then** Phone number is marked required and Email shows no required mark.

---

### User Story 3 - Session-safe temporary password flow (Priority: P1)

An administrator creates a member, copies the temporary password, and closes the modal without loss of session.

**Why this priority**: Logout on member creation breaks the admin workflow and risks credential confusion.

**Independent Test**: Create a member, click "Copy password", close with "I have saved it", and confirm the admin session stays active. This test delivers a safe handover on its own.

**Acceptance Scenarios**:

1. **Given** a signed-in admin creates a member, **When** the "Temporary password" modal opens, **Then** the surface is clean and high-contrast and all text is easy to read.
2. **Given** the "Temporary password" modal, **When** the admin views the password row, **Then** a clear gap separates the password string and the "Copy password" button with no overlap.
3. **Given** the "Temporary password" modal, **When** the admin clicks "Copy password" and then "I have saved it", **Then** the admin stays signed in with zero logout redirect.

---

### User Story 4 - Leadership management for pastors, elders, and deacons (Priority: P2)

An authorized user (including SUPER_ADMIN) assigns, views, updates, and removes leadership titles (pastor, elder, deacon, other) on existing members only. The flow does not create new accounts.

**Why this priority**: Permissions list PASTORS actions but the portal has no clear flow. Leadership work is blocked.

**Independent Test**: As SUPER_ADMIN, assign a pastor title to an existing member, view the assignment, update it, then remove it, and confirm member and church views reflect each change. Repeat for elder and deacon. This test delivers leadership control on its own.

**Acceptance Scenarios**:

1. **Given** a signed-in SUPER_ADMIN, **When** the user opens the leadership flow, **Then** a clear entry point exists with no dead link and the flow offers existing members for title assignment only.
2. **Given** the leadership flow, **When** the user assigns a pastor, elder, or deacon title to an existing member, **Then** the assignment shows in member and church views.
3. **Given** an existing leadership assignment, **When** the user updates or removes it, **Then** removal keeps the member record and marks the title inactive, and all views reflect the change; unauthorized users cannot use the flow.

---

### User Story 5 - Usable Settings Manage Users page (Priority: P2)

An authorized administrator opens `/settings` Manage Users ("Church Users") and controls roles, status, and credentials.

**Why this priority**: Unclear purpose and broken dropdowns/buttons stop account administration.

**Independent Test**: As SUPER_ADMIN, open Manage Users, assign a role, disable/enable an account, and reset credentials, with clear feedback at each step. This test delivers account control on its own.

**Acceptance Scenarios**:

1. **Given** `/settings` Manage Users, **When** the page shows, **Then** helper text explains that admins manage roles, account status, and credential resets here.
2. **Given** a user row, **When** the admin opens "Assign role...", **Then** the dropdown opens, a role can be selected, and the change saves with feedback.
3. **Given** a user row, **When** the admin uses "Disable"/"Enable" and "Reset Credentials", **Then** each action works with clear spacing, labels, confirmation, and result feedback.
4. **Given** a policy-restricted action (such as direct permissions), **When** it is unavailable, **Then** the control is removed from the row and no dead control shows.

---

### User Story 6 - Clean portal layout and control polish (Priority: P2)

An authorized user works across `/profile`, shared cards, Create Church modal, `/churches/:id`, search inputs, assignment modals, tables, and sidebar with clean layout on desktop and 375px mobile.

**Why this priority**: Visual defects (focus rings, icons, dropdowns, breadcrumbs, search icons, modal size, table alignment, dead links) reduce usability and trust.

**Independent Test**: Walk the affected screens on desktop and 375px width and confirm each layout rule below. This test delivers a clean portal surface on its own.

**Acceptance Scenarios**:

1. **Given** any card container, **When** the user clicks or focuses an input inside it, **Then** the outer card shows no blue focus ring while inputs and buttons keep their own focus rings.
2. **Given** `/profile`, **When** the tab pill bar shows above "Account profile", **Then** vertical spacing is at or above 24px (1.5rem).
3. **Given** profile text inputs, **When** a field has a value or focus, **Then** zero centered "Clear" text links show below fields and one inline trailing clear button sits inside each input with no text overlap.
4. **Given** the Create Church modal, **When** it opens, **Then** zero Facebook ("f") icons show and one church/building icon aligns inline with "Church Details".
5. **Given** the "Parent Church" dropdown, **When** it opens, **Then** all options are legible (contrast at or above 4.5:1) and the menu shows above the "Cancel"/"Save" footer with no clipping.
6. **Given** `/churches/:id`, **When** the breadcrumb shows, **Then** back arrow, "Churches", "/", and church name sit on one horizontal centerline.
7. **Given** "Search assignments...", **When** it shows, **Then** the search icon sits inside the left edge of the input with aligned placeholder text and no overlap.
8. **Given** the "Assign Sub-Church Administrator" modal, **When** it opens, **Then** the dialog is wide (about 672px on desktop) with clean spacing and no cramped table.
9. **Given** table views with an ACTIONS column, **When** rows show, **Then** action buttons align directly below the ACTIONS header with no drift or clipping.
10. **Given** the sidebar, **When** it shows, **Then** no "Admins" link shows and any legacy `/admins` or `/invite-admin` route redirects cleanly to a valid management view.

---

### User Story 7 - Removal of unrequested governance and dead code (Priority: P3)

A maintainer reviews the touched modules and finds no unrequested governance copy and no dead code.

**Why this priority**: Clutter increases maintenance cost and confuses users. Cleanup must not break active function.

**Independent Test**: Search touched files for removed labels and dead symbols and run lint, build, and tests with zero regressions. This test delivers a clean codebase on its own.

**Acceptance Scenarios**:

1. **Given** the touched screens, **When** the user reads labels, **Then** unrequested governance terms and placeholder controls are gone.
2. **Given** the touched modules, **When** a reviewer inspects code, **Then** unused components, hooks, helpers, imports, routes, branches, and commented blocks are removed while shared utilities and tests stay intact.
3. **Given** the cleanup, **When** lint, build, and tests run, **Then** zero regressions occur.

### Edge Cases

- Secondary profile sub-request fails with 403 while main account data is valid: main form stays usable, no global denial.
- Secondary profile sub-request fails with 404 or missing member record for a platform admin: show neutral "not applicable" state, keep form interactive.
- Genuine cross-tenant church ID in URL: deny fail-closed with correct error, no data leak.
- Email field receives spaces only: normalize to null before validation and persistence.
- Phone field receives spaces, letters, or fewer than 7 or more than 15 digits: reject with clear error, keep existing records unchanged.
- Phone validation strips common separators (spaces, dashes, parentheses) before the digit count; letters always fail.
- Mobile self-service member flow stays separate from web portal member admin flow.
- Parent Church list is empty or still loading: dropdown shows a readable empty/loading state above the footer.
- Long password string on 375px width: wraps or scrolls without overlap with the copy button.
- Clipboard API unavailable: copy action shows fallback instruction, session still preserved.
- Legacy `/admins` bookmark: redirects to the valid management view, never a dead page.
- Policy-restricted actions such as direct permissions show zero times in this fix; no explanation control exists on the row.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Profile access logic MUST isolate secondary section failures (403/404/missing member record) from the main account profile so an authorized user keeps full form use.
- **FR-002**: Profile loaders MUST settle to loaded data, neutral fallback, or not-applicable state with zero stuck indicators and zero blocked interaction.
- **FR-003**: Authorization checks MUST stay fail-closed server-side for unauthorized and cross-tenant attempts with accurate error messages.
- **FR-004**: Card containers MUST NOT render focus/focus-within/active outline rings on the outer card; interactive inputs and buttons MUST keep visible focus rings.
- **FR-005**: Profile tab pill bar MUST keep at minimum 24px (1.5rem) vertical spacing above the "Account profile" heading.
- **FR-006**: Text inputs MUST NOT show centered "Clear" text links below fields; each field MUST provide an inline trailing clear button inside the input with accessible name (example: "Clear full name"), adequate hit target (36-44px), and sufficient right padding to prevent text overlap.
- **FR-007**: Create Church modal MUST use an approved church/building icon (such as Church or Building2) in the badge and section header with zero Facebook icons, and the section icon MUST align inline with the "Church Details" title in a horizontal flex row.
- **FR-008**: "Parent Church" dropdown menu MUST render on an opaque surface with dark foreground text (contrast at or above 4.5:1), distinct hover/selected states, and readable empty/loading states.
- **FR-009**: "Parent Church" dropdown menu MUST layer above the modal footer (z-index above footer, unclipped by modal body overflow, portal if needed).
- **FR-010**: Church detail breadcrumb MUST render back arrow, "Churches" link, "/" separator, and church name in one horizontal inline-flex row with vertical center alignment and no wrapping of the arrow above the link.
- **FR-011**: Search inputs (including "Search assignments...") MUST place the magnifier icon inside a positioned wrapper, vertically centered at the left edge, with matching left input padding and zero text overlap.
- **FR-012**: "Assign Sub-Church Administrator" modal MUST use a wide dialog (about max-w-2xl / 672px on desktop) with responsive padding and clean spacing for filters and results table.
- **FR-013**: "Temporary password" modal MUST use a clean high-contrast light surface with dark text (contrast at or above 4.5:1) including the warning callout.
- **FR-014**: "Temporary password" modal MUST separate the password string and "Copy password" button with an explicit gap (12-16px / gap-3 to gap-4) and non-overlapping layout with wrap or scroll.
- **FR-015**: Member creation, "Copy password", and modal close ("I have saved it") MUST preserve the creating admin auth session; the system MUST NOT overwrite session storage with new member credentials and MUST NOT trigger logout redirect.
- **FR-016** (form layer): Member form MUST mark Phone number as required with clear error on empty or invalid input; valid means 7 to 15 digits with optional leading plus, spaces and separators stripped before check.
- **FR-017**: Member form MUST mark Email as optional, show no required mark on Email, validate format only when a non-empty value is present, and accept empty/omitted email.
- **FR-018**: Member create/update payloads MUST accept valid phone with empty/omitted/null email; backend MUST normalize blank or whitespace-only email to null before validation and persistence to prevent empty-string unique collisions.
- **FR-019** (server layer): Backend MUST reject missing or invalid phone numbers with clear validation errors without harm to existing member records or mobile self-service flows; invalid means not 7 to 15 digits with optional leading plus after stripping spaces and separators.
- **FR-020**: Table ACTIONS headers and row action button groups MUST share one alignment (right-aligned flex with uniform gap and vertical centering) so buttons sit directly below the header without clipping.
- **FR-021**: Sidebar configuration and component MUST remove the dead "Admins" entry; legacy `/admins` or `/invite-admin` routes MUST redirect to a valid management view (Manage Users or church list as appropriate).
- **FR-022**: Portal MUST expose an accessible flow for authorized roles (including SUPER_ADMIN) to assign, view, update, and remove leadership titles (pastor, elder, deacon, other) on existing members only, with consistent reflection in member and church views and separation of web portal and mobile member flows. Removal MUST keep the member record and mark the title inactive, never delete the member.
- **FR-023**: `/settings` Manage Users MUST show ASD-STE100 helper text that explains role, status, and credential control purpose; policy-restricted actions such as direct permissions MUST be removed from the row, not shown disabled.
- **FR-024**: `/settings` Manage Users role dropdowns ("Assign role...") and row actions ("Disable"/"Enable", "Reset Credentials", permitted actions) MUST open, execute, and give confirmation feedback with usable spacing for SUPER_ADMIN and other authorized roles.
- **FR-025**: Unrequested governance labels, guardrails, and placeholder controls MUST be removed or replaced with standard user/role/account controls; dead code (unreachable branches, unused components/hooks/helpers/imports/routes/commented blocks) MUST be removed without loss of shared utilities or tests.
- **FR-026**: All user-facing copy MUST use ASD-STE100; UI MUST use approved icon components only with zero raw Unicode emojis; layouts MUST verify clean on desktop and 375px mobile with zero horizontal overflow.
- **FR-027**: Changes MUST obey file and function size limits and UI/logic/validation separation; each required test layer MUST reach at or above 95 percent coverage with lint, build, unit, integration, contract, and Playwright E2E gates passing.

### Key Entities

- **Portal User / Administrator**: Signed-in web portal actor with role claims (including SUPER_ADMIN, church admin). Attributes: identity, role, authorized church subtree, account status.
- **Member**: Church member record. Attributes: full name, phone number (required), email (optional, null when blank), church assignment, leadership title if any.
- **Leadership Assignment**: Title link on an existing member record (pastor, elder, deacon, other). Attributes: title, church scope, status, assignment history. Constraint: no new account creation in this flow.
- **Temporary Credential**: Generated password for a new member with expiry timestamp. Attributes: password value, expiry, copy state, acknowledgement state. Constraint: never replaces creator session.
- **Church / Sub-Church**: Hierarchy node. Attributes: name, parent link, administrators, members, leaders.
- **User Account Control (Manage Users)**: Row-level control set. Attributes: role assignment, enabled/disabled status, credential reset state, policy restriction reason.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: SUPER_ADMIN opens `/profile` and completes a form save with zero false "Access denied" banners and zero stuck loaders in 10 of 10 trials.
- **SC-002**: Users click inside 5 sampled cards and observe zero outer-card focus rings while inputs and buttons keep visible focus in all 5 cases.
- **SC-003**: Measured gap between tab pills and "Account profile" is at or above 24px on desktop and 375px width.
- **SC-004**: Zero centered "Clear" text links remain; each of the 3 profile fields provides a working inline trailing clear button with zero text overlap on desktop and 375px width.
- **SC-005**: Zero Facebook icons remain in the Create Church modal; the church/building icon sits inline with "Church Details" on desktop and 375px width.
- **SC-006**: All "Parent Church" dropdown options meet contrast at or above 4.5:1 and show fully above the modal footer with zero clipping on desktop and 375px width.
- **SC-007**: Breadcrumb elements align on one horizontal centerline (center delta at or below 2px) on desktop and 375px width.
- **SC-008**: Search icon sits inside the input border, vertically centered, with zero text overlap on desktop and 375px width.
- **SC-009**: "Assign Sub-Church Administrator" dialog shows filter inputs and results table with zero cramped clipping on desktop and adapts cleanly at 375px width; filters stack vertically at 375px with zero horizontal overflow.
- **SC-010**: "Temporary password" text meets contrast at or above 4.5:1, password-to-button gap is at or above 12px with zero overlap on desktop and 375px width, and 10 of 10 copy-and-close trials keep the admin signed in with zero logout redirects.
- **SC-011**: Member creation with phone and no email succeeds end to end (UI, API, persistence) in 5 of 5 trials; blank phone fails validation in 5 of 5 trials; 3 consecutive no-email members persist without unique errors.
- **SC-012**: Row action buttons sit directly below the ACTIONS header with zero clipping in all sampled tables on desktop and 375px width.
- **SC-013**: Zero "Admins" entries show in sidebar on desktop and 375px width; legacy admin routes redirect to a valid view in all trials.
- **SC-014**: An authorized user completes assign, view, update, and remove of pastor, elder, and deacon titles on existing members end to end with zero dead links.
- **SC-015**: On Manage Users, role dropdowns open and save in 5 of 5 trials and Disable/Enable plus Reset Credentials complete with feedback; direct permissions controls show zero times.
- **SC-016**: Zero unrequested governance labels remain; lint, build, unit, integration, contract, and Playwright suites pass with coverage at or above 95 percent per required layer.

## Assumptions

- Authorized test accounts exist for SUPER_ADMIN and church admin roles with valid church scopes.
- Phone validation means 7 to 15 digits with optional leading plus after stripping spaces, dashes, and parentheses; no new international format is introduced in this fix.
- Email normalization (blank or whitespace-only becomes null) happens before uniqueness checks and persistence.
- Leadership titles reuse the existing backend permission and role/title model on existing members; new leader account creation is out of scope for this fix.
- "Parent Church" dropdown data comes from the existing church list endpoint already used by the Create Church modal.
- Temporary password generation and first-login rotation rules stay unchanged; only session handling, contrast, and spacing change.
- No commit or push occurs until Hirekaan Micheal Hemen gives explicit approval for that specific commit or push.
