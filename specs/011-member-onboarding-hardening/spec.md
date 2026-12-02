# Feature Specification: Member Onboarding & First-Login Credential Hardening

**Feature Directory**: `specs/011-member-onboarding-hardening`

**Feature Branch**: `011-member-onboarding-hardening`

**Created**: 2026-12-02

**Status**: Draft

**Input**: User description: "Covering: (1) replacing the 200-item capped church dropdown on the create-member form with a searchable and paginated church selector; (2) making the add-member form scrollable; (3) showing a clear confirmation/error notification after adding a member; (4) addressing the security concern where a newly created member's phone number acts as both initial username and password without a forced first-login password change / prompt (requiring a first-login password change flow/notification and clear credential lifecycle requirements); and (5) requiring a seeded super-admin account to change its initial password and update its super-admin profile details on first login before accessing full administrative features. Include acceptance criteria and edge cases."

## Clarifications

### Session 2026-12-02

- Q: Which accounts must be forced to change a predictable initial password at first login? → A: New and existing affected accounts — every account whose active credential is still a generated or otherwise predictable initial value, including members already created with phone-as-password, is flagged and must rotate at its next successful sign-in.
- Q: How should a newly created member receive their initial (temporary) sign-in credential? → A: Shown once to the creating administrator in the creation confirmation, for out-of-band hand-over. No messaging or email delivery is in scope, and the plaintext credential is never stored, retrievable later, or written to logs.
- Q: Which super-admin profile details must be completed before full administrative access is granted? → A: Full name, email address, and phone number.
- Q: Should mandatory first-login password rotation also apply to administrator and staff accounts provisioned with a generated or default password, or only to members and the seeded root super-admin? → A: All accounts holding a generated, default, imported, or otherwise predictable credential, including separately provisioned administrator and staff accounts; the rule is platform-wide, not member-only.
- Q: What password policy must new passwords and generated temporary passwords satisfy? → A: Minimum 12 characters with at least one upper-case letter, one lower-case letter, one number, and one symbol; reject values derived from the account identity and common passwords.
- Q: How should a member's phone number, which is also the sign-in username, be normalized before storage and duplicate checks? → A: Canonicalize formatting only — trim and remove spaces, dashes, dots, brackets, and a leading `+`, preserving the dialled digits and any leading zero; the same canonicalization applies at sign-in and in backfill comparisons.
- Q: Should generated initial/temporary passwords expire if the account holder does not sign in within a set period? → A: Yes — they expire 30 days after issuance; after expiry only an authorized reset can issue a new temporary credential.
- Q: Must a church be selected before a new member can be saved? → A: Yes — church selection is required for member creation; the form blocks submission and identifies the church field until a church is chosen.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Find and Select Any Authorized Church When Adding a Member (Priority: P1)

As an authorized administrator adding a member, I want to search all churches I am allowed to manage and page through the results, so that I can confidently assign the correct church even when the organization has more churches than a single result batch can show and the right one is not on the first screen.

**Why this priority**: The current selector only offers a fixed first batch of churches. When the directory grows past that batch, administrators cannot select the correct church at all, which blocks the primary member-creation workflow or causes members to be filed under the wrong church. This is the highest-value correction to member onboarding.

**Independent Test**: Can be fully tested by loading an environment with more churches than a single result batch, opening the add-member form, searching for a church that would previously have been unreachable, selecting it, submitting, and verifying the member is saved with the selected church.

**Acceptance Scenarios**:

1. **Given** the administrator is authorized for more churches than fit in one result batch, **When** they open the add-member form's church selector, **Then** the selector loads the first batch and offers a search input, with no fixed total-item cap on what can ultimately be selected.
2. **Given** the selector is open, **When** the administrator types part of a church name, **Then** matching churches are returned across the entire authorized directory, including churches that were beyond the first batch, with a visible loading indication while results are fetched.
3. **Given** a search matches more churches than fit in one batch, **When** the administrator advances to further results (by scrolling or paging), **Then** additional matches load while preserving the entered query and any current selection.
4. **Given** matching churches exist, **When** results are displayed, **Then** each result shows enough context to distinguish it (for example church name, address, and parent church), and the currently selected church is visibly marked.
5. **Given** the administrator searches by church address or parent church name, **When** results are displayed, **Then** churches matching on those attributes are returned.
6. **Given** no church matches the query, **When** the search completes, **Then** an explicit "no matching churches" state is shown with guidance to adjust the search, and the typed query is preserved.
7. **Given** a church is selected and the administrator then edits the search text, **When** the results refresh, **Then** the existing selection is retained, still identified by name, and is not silently cleared.
8. **Given** the administrator is editing an existing member whose church is outside the first result batch or current query, **When** the form opens, **Then** that member's church is shown as the selected value even before searching.
9. **Given** the administrator is not authorized for some churches, **When** they search or page through results, **Then** only authorized churches appear, and any result totals reflect only the authorized set.
10. **Given** the church search fails or times out, **When** the administrator is using the selector, **Then** an actionable error with a retry option is shown, and the current selection and typed query are not lost.
11. **Given** the administrator is using only a keyboard or a screen reader, **When** they operate the selector, **Then** they can open it, type, review results, select a church, and clear the selection with announced state changes and a visible focus indicator.
12. **Given** the administrator is creating a member and no church is selected, **When** they attempt to submit, **Then** submission is blocked, the church field is identified as required with field-level guidance, focus moves to the selector, no member is created, and all other entered values are preserved.

---

### User Story 2 - Replace a Generated Initial Password Before Accessing Anything (Priority: P1)

As a newly created member, I want to be required to set my own password the first time I sign in, so that the phone number known to the administrator who registered me cannot be used to access my account, my giving history, or my personal data.

**Why this priority**: A member account whose password equals its phone number is accessible to anyone who knows that phone number, and the credential is never invalidated. This is a direct account-takeover path affecting every newly created member and every existing member created the same way. The same rule applies to every other account issued a generated or default credential, including administrators and staff.

**Independent Test**: Can be fully tested by creating a member, receiving the one-time initial credential as the creating administrator, signing in as that member, verifying that no protected content can be reached before the password is changed, changing the password, and verifying the initial credential no longer works.

**Acceptance Scenarios**:

1. **Given** an authorized administrator successfully creates a member, **When** creation completes, **Then** the system generates a unique temporary initial password that satisfies the password policy and is not derived from the member's phone number, name, email address, or date of birth, and displays it exactly once to the creating administrator with guidance to hand it over securely and a warning that it will not be shown again.
2. **Given** a member account holds an initial password, **When** the member signs in with it for the first time, **Then** they are placed in a mandatory password-change flow and cannot reach any protected page, data, or feature until they set a new password, regardless of how they navigate.
3. **Given** the member is in the mandatory password-change flow, **When** they submit a new password that satisfies the policy and differs from the initial password, their phone number, their username, and their email address, **Then** the new password is saved, the initial password is permanently invalidated, other sessions are ended, an audit record is created, and normal member access is granted according to their role.
4. **Given** the member submits a new password that is too short, too weak, mismatched with its confirmation, or equal to the initial password, phone number, username, or email address, **When** they submit, **Then** the change is rejected with specific corrective guidance, nothing is changed, and the member remains gated.
5. **Given** repeated incorrect sign-in attempts with an initial or temporary password, **When** the attempt limit is reached, **Then** the system applies rate limiting with a clear, non-disclosing message and no way to bypass the gate.
6. **Given** the member abandons or refreshes the password-change flow, **When** they return or sign in again, **Then** they are still required to change the password before any protected access.
7. **Given** an existing member account was created before this feature and its active credential still matches the predictable initial value (its phone number), **When** that member next signs in successfully, **Then** the same mandatory rotation applies before any protected access.
8. **Given** an administrator resets a member's password, **When** the reset completes, **Then** a new one-time temporary credential is issued and shown once, the account is flagged for mandatory rotation again, and any previous temporary credential is invalid.
9. **Given** a member's account is disabled, suspended, or deleted, **When** someone attempts to sign in with the initial or a temporary credential, **Then** access is denied and the credential cannot be used to enter the rotation flow.
10. **Given** the creating administrator needs the initial credential again after dismissing the confirmation, **When** they look for it, **Then** the plaintext is not retrievable anywhere; the documented recovery path is an authorized password reset that issues a new one-time credential.
11. **Given** an administrator or staff account is provisioned with a generated or default password by an authorized operator, **When** that person signs in for the first time, **Then** the same mandatory rotation applies before any protected or privileged access, and the one-time credential is displayed only to the provisioning operator.
12. **Given** a temporary credential is more than 30 days old, **When** the account holder attempts to sign in with it, **Then** sign-in is denied with a clear, non-disclosing message directing them to request an authorized reset, and no rotation or protected access is possible with the expired credential.

---

### User Story 3 - Complete Mandatory Super-Admin Onboarding Before Administering (Priority: P1)

As the platform operator of a freshly deployed environment, I want the seeded super-admin account to be forced to replace its publicly known initial password and supply its real identifying details before it can administer anything, so that a default credential cannot be used to take over the platform.

**Why this priority**: The seeded super-admin holds the broadest authority in the system and its initial credential is predictable. Until that credential is replaced and the account is attributable to a real person, every administrative capability is exposed.

**Independent Test**: Can be fully tested by signing in to a freshly seeded environment with the initial super-admin credential, verifying that administrative features are unreachable, completing the password change and profile details, and verifying that administration becomes available and that the details persist.

**Acceptance Scenarios**:

1. **Given** a freshly seeded super-admin account, **When** it signs in with its initial credential, **Then** it is required to both replace the initial password and complete its super-admin profile with full name, email address, and phone number before full administrative access is granted.
2. **Given** the super-admin completes only the password change, **When** they attempt to use administrative features, **Then** those features remain unavailable and the outstanding profile requirement is shown.
3. **Given** the super-admin completes only the profile details, **When** they attempt to use administrative features, **Then** those features remain unavailable and the outstanding password requirement is shown.
4. **Given** the super-admin completes both requirements in either order, **When** the last requirement is satisfied, **Then** full administrative access is granted, a success confirmation is shown, and the completion is audited.
5. **Given** the super-admin enters an invalid email address, an invalid phone number, or a blank name, **When** they save the profile step, **Then** the input is rejected with field-level guidance, the profile is not marked complete, and administrative access stays blocked.
6. **Given** onboarding is incomplete, **When** the super-admin navigates directly to an administrative page or reopens the application, **Then** they are denied and returned to the outstanding onboarding step, and previously entered values are preserved.
7. **Given** onboarding is incomplete, **When** the super-admin attempts any privileged operation directly rather than through the navigation, **Then** the operation is denied without side effects, not merely hidden from the interface.
8. **Given** the seeded super-admin identity has no linked member record or church affiliation, **When** onboarding runs, **Then** profile completion still succeeds without requiring a member record or church assignment.
9. **Given** onboarding was interrupted after saving a partial profile, **When** the super-admin returns, **Then** the saved values are prefilled and the remaining steps are clearly indicated.
10. **Given** onboarding is complete, **When** the super-admin views their profile, **Then** the full name, email address, and phone number are shown and can be edited later, with changes audited.
11. **Given** a deployment where the seeded account is the only active super-admin, **When** onboarding is enforced, **Then** the operator still retains a working path to complete onboarding and at least one active super-admin always exists.

---

### User Story 4 - Trust the Outcome of Adding a Member (Priority: P2)

As an administrator adding a member, I want an unmistakable confirmation when the member is saved and a clear, actionable error when it is not, so that I know whether to hand over credentials, correct the form, or retry, instead of guessing from a silently closed dialog.

**Why this priority**: Ambiguous outcomes cause duplicate members, repeated submissions, and members who never receive usable credentials. It builds on the corrected form and church selection but is independently valuable.

**Independent Test**: Can be fully tested by submitting a valid member (success path), an invalid member (validation path), and a request that fails unexpectedly (error path), verifying the notification, the retained input, the resulting list state, and that no duplicate member is created by repeated submissions.

**Acceptance Scenarios**:

1. **Given** the administrator submits a valid new member, **When** creation is confirmed, **Then** a success notification names the member, states whether sign-in credentials were issued, is announced to assistive technology, remains readable long enough or until dismissed, and appears exactly once per creation.
2. **Given** creation succeeds, **When** the form closes, **Then** the new member is visible in the members list without a manual refresh; if the new member is hidden by the active search, filter, sort, or page, the system explains this and offers a way to reveal them.
3. **Given** the member is saved but sign-in credentials could not yet be issued, **When** the administrator sees the result, **Then** the system explicitly states that the member was saved but credentials are pending or failed, offers a retry for credential issuance, and does not claim the member can sign in.
4. **Given** the submission fails validation, **When** the response is received, **Then** the system shows an error summary and field-level messages, moves focus to the first invalid field, shows no success confirmation, and preserves all entered values.
5. **Given** the submission fails because of authorization, a duplicate phone number, a conflict, or an unexpected error, **When** the administrator sees the result, **Then** the message states the cause in actionable terms, offers a next step, and preserves the form contents.
6. **Given** the administrator clicks submit repeatedly or retries after a timeout, **When** the requests are processed, **Then** at most one member is created and the administrator sees a single truthful outcome.
7. **Given** the request is still in progress, **When** the administrator waits, **Then** a pending indication is visible, the submit action is unavailable for duplicate submission, and no success is reported before confirmation.

---

### User Story 5 - Use the Add-Member Form on Any Screen Size (Priority: P2)

As an administrator adding a member on a laptop, tablet, or phone, I want the form content and its actions to remain reachable by scrolling, so that I can complete every field — including the longer baptism section — without losing the submit button or fighting a clipped dialog.

**Why this priority**: The form contains many fields and can exceed the viewport, particularly on smaller screens and when validation messages appear. Unreachable fields or actions make member creation impossible for mobile administrators.

**Independent Test**: Can be fully tested at 375px, 768px, and 1920px widths, with the baptism section enabled and validation messages shown, by scrolling through every field, reaching the primary and secondary actions, and submitting without horizontal scrolling or clipped content.

**Acceptance Scenarios**:

1. **Given** the add-member form is open on a 375px-wide screen, **When** the administrator scrolls, **Then** every section and field can be reached, the form header remains identifiable, and the primary and cancel actions remain reachable without horizontal scrolling.
2. **Given** the form is taller than the viewport, **When** the administrator opens it, **Then** scrolling is contained within the form so the page behind it does not move, and page scrolling is restored after the form closes.
3. **Given** the on-screen keyboard appears on a phone, **When** a lower field receives focus, **Then** that field is scrolled into view and is not hidden behind the keyboard or the form actions.
4. **Given** validation messages or the expanded baptism section increase the form height, **When** they appear, **Then** the scrollable area adjusts and no content or action is clipped.
5. **Given** the administrator uses a keyboard, **When** they tab through the form, **Then** focus order follows the visual order, focus stays within the form while it is open, and closing the form returns focus to the control that opened it.
6. **Given** the administrator has entered data, **When** they attempt to close the form by the close control, outside click, or Escape, **Then** they are asked to confirm discarding unsaved changes, and declining keeps the form and its data intact.
7. **Given** the administrator prefers reduced motion, **When** the form opens and closes, **Then** non-essential animation is suppressed.

### Edge Cases

**Church selection**

- The authorized church directory contains more churches than one result batch can show (the selector performance fixture uses 25 churches with page size 20), including duplicate or near-duplicate names; results must remain distinguishable and every authorized church must be reachable.
- The administrator's authorization scope is narrow, empty, or changes during the session; the selector must never expose unauthorized churches or present a scoped total as the full directory.
- A church is renamed or deleted while the form is open, or a selected church is later removed from the authorized scope; the selection must be reported clearly and submission that would attach a member to an invalid church must fail with an actionable message.
- The query contains leading or trailing spaces, mixed case, punctuation, diacritics, non-Latin characters, or an excessively long string; the system must normalize or reject it safely and return a clear result state without error.
- The search returns zero results, the first page only, or an error after a previous successful search; the earlier selection must not be lost.
- The same church is created twice with the same name in different hierarchies; results must include parent context so the correct one can be chosen.
- The administrator attempts to submit a new member without selecting a church, or clears the selection before submitting; submission must be blocked with the church field identified as required, no member may be created, and all other entered values must be preserved.
- An existing member being edited has no church because it predates the requirement; saving must require a church to be selected and must fail with actionable guidance until one is chosen.
- The network is slow or offline; the selector must show loading or an actionable failure rather than appearing empty.

**Form usability**

- Very long church names, long validation text, browser autofill, and browser zoom or large text must not force horizontal scrolling or clip actions.
- The user resizes the window or rotates the device while the form is open; the layout must remain usable and the current values preserved.
- The form is opened for editing a member whose church, baptism details, or optional fields are empty; the scroll and focus behavior must remain predictable.

**Creation outcomes**

- The member record is saved but account provisioning or credential issuance fails, is delayed, or is retried; the system must not report a fully successful, sign-in-ready outcome.
- The member transaction rolls back after validation; no credential provisioning call, account, or creation event may occur, and no orphan identity may remain.
- Provisioning fails after the member commit; the member must stay saved with a distinct pending/failed credential status, and retry must be idempotent on the canonical username without duplicating the member or identity; `memberId` is audit correlation only.
- The response is lost after the member was saved; a retry must not create a duplicate member, and the administrator must be able to discover the existing member.
- Two administrators submit the same person's phone number concurrently; exactly one account/member identity must result, and the other must receive a clear conflict message.
- The administrator's session expires during submission; the entered data must be preserved where possible and a re-authentication path offered without creating duplicates.
- The success notification is dismissed quickly or the user navigates immediately; the member must still be discoverable and the credential must not be silently lost without the documented recovery path.

**Credential lifecycle**

- A member abandons the first-login flow, closes the browser, loses connectivity, or returns days later; the gate must persist until rotation succeeds.
- The initial or temporary credential expires, is guessed repeatedly, or is used from multiple devices; rate limiting (per principal and per source) and session revocation must apply without disclosing account existence.
- The member chooses a new password identical to the temporary credential or identical to the phone number; it must be rejected. Password-history/reuse prevention beyond the current credential and identity-derived values is out of scope (see Out of Scope).
- The member cannot satisfy a second-factor or step-up requirement during first login; the mandatory rotation must still be completable and must not deadlock.
- An administrator resets the password of a member who never completed first-login rotation; only the newest temporary credential must work, and the member must remain gated until rotation.
- Accounts are disabled, suspended, deleted, or reassigned while holding an initial credential; no path may allow sign-in or rotation to complete.
- A member has no email address or no linked profile record; credential rotation must not depend on those being present.
- The initial credential is exposed in a screenshot, chat, or shoulder-surfing; because it is single-use-until-rotated and one-time displayed, later retrieval must be impossible, and an authorized reset must be the only recovery.
- Backfill identifies an existing account whose credential no longer matches the predictable initial value (already changed); it must not be forced to rotate again.
- An account is created by an import or another provisioning path with a generated credential; the same rotation requirement must apply.
- A separately provisioned administrator or staff account collides with an existing member's phone number or username; provisioning must be rejected as a conflict rather than creating an ambiguous sign-in identity.

**Super-admin onboarding**

- The super-admin refreshes, deep-links, or reopens the application at any incomplete step; the gate must persist and saved values must be prefilled.
- The super-admin completes one requirement, signs out, and returns; only the outstanding requirement may remain.
- The profile email or phone is already used by another account; the system must apply its documented uniqueness rules and explain the conflict without exposing another account's details.
- The super-admin is the only active root administrator and cannot complete onboarding; a documented recovery path must exist so the platform is never left without an active root administrator.
- The seeded account's initial credential hash is shared across environments; onboarding must still force a change and must not accept the initial credential as the new password.
- Administrative capabilities are attempted directly (bookmarked address, stored request, parallel session) before onboarding completes; every attempt must be denied with no side effects.
- The super-admin's profile details are later changed or cleared; required fields must not be removed silently, an explicit empty value may clear a field only from a complete profile and must re-arm the gate, and an empty clear while the profile is already incomplete must be rejected.
- A member or any other non-super-admin account has empty full name, email address, or phone number; it must never be profile-gated, and the migration/backfill must leave its profile gate disabled.

## Requirements *(mandatory)*

### Functional Requirements

**Accessibility standard**: every "accessibility standard" reference in this spec means **WCAG 2.1 AA** — correct ARIA/semantic labels, a contrast ratio of at least 4.5:1 for normal text, and a visible focus indicator (Constitution VII).

#### Church Selection

- **FR-001**: The add-member form MUST provide a church selector that searches the entire set of churches the administrator is authorized for, matching church name, address, and parent church name.
- **FR-002**: The church selector MUST present results in batches with a way to reach further results, and MUST NOT impose a fixed total cap that makes any authorized church unselectable.
- **FR-003**: The church selector MUST NOT present a truncated result set as the complete set; it MUST show loading, end-of-results, and scoped totals truthfully.
- **FR-004**: Church results and totals MUST be restricted to the administrator's authorized churches on every search and every batch, independent of any client-supplied identifier.
- **FR-005**: The selector MUST preserve and visibly identify the current selection across searches, batches, and result refreshes.
- **FR-006**: The selector MUST show each result with enough identifying context (name, address, parent church) to distinguish similarly named churches.
- **FR-007**: The selector MUST show an explicit empty state with recovery guidance when no church matches, preserving the typed query.
- **FR-008**: The selector MUST surface search failures with a retry path without losing the query or the current selection.
- **FR-009**: The selector MUST support keyboard-only operation, screen-reader announcements, and visible focus, and MUST meet the WCAG 2.1 AA accessibility standard defined above.
- **FR-010**: The selector MUST safely normalize or reject malformed, excessively long (over 100 characters after trimming), or unsafe queries and return a clear result state; queries are trimmed before use, and a rejected query preserves the current selection and typed text.
- **FR-011**: The selector MUST initialize deterministically: blank in create mode, and the member's current church selected and named in edit mode, even when that church is outside the initial batch. In create mode, church selection is mandatory: until a church is chosen the form MUST block submission, identify the church field as required with field-level guidance, and MUST NOT call the creation operation.

#### Form Usability

- **FR-012**: The add-member form MUST contain its own scrolling region so that all fields, the expanded baptism section, and the primary and cancel actions are reachable at 375px, 768px, and 1920px widths without horizontal scrolling or clipped controls.
- **FR-013**: The form MUST keep its identity (title) and its primary actions available while the content scrolls.
- **FR-014**: When a field receives focus, including after the on-screen keyboard appears, the form MUST scroll that field into view.
- **FR-015**: While the form is open, the page behind it MUST NOT scroll; page scrolling MUST be restored when the form closes.
- **FR-016**: Focus MUST move into the form when it opens, remain trapped within it while open, and return to the invoking control when it closes.
- **FR-017**: If the form contains unsaved changes, closing by any means MUST request confirmation; declining MUST preserve the entered data.
- **FR-018**: The form MUST respect the user's reduced-motion preference for non-essential animation.

#### Creation Outcome Notifications

- **FR-019**: A confirmed member creation MUST produce exactly one success notification that names the member and states the credential issuance status.
- **FR-020**: The success notification MUST be announced to assistive technology, MUST remain readable for at least 5 seconds unless dismissed, and MUST meet the project's contrast standard.
- **FR-021**: A failed creation MUST produce a non-success notification that states the cause in actionable terms and offers a next step; no success notification may appear.
- **FR-022**: Validation failures MUST be presented as a summary plus field-level messages, with focus moved to the first invalid field, and all entered values preserved.
- **FR-023**: The system MUST prevent duplicate submissions and MUST create at most one member per intended creation, including retries after timeouts.
- **FR-024**: A pending state MUST be visible while creation is in progress, and success MUST NOT be reported before authoritative confirmation.
- **FR-025**: After confirmed creation, the new member MUST be discoverable in the members list without a manual refresh; when hidden by active search, filter, sort, or page, the system MUST explain this and offer a way to reveal them.
- **FR-026**: When the member is saved but sign-in credentials are not yet issued, the system MUST report that distinct state, offer a credential-issuance retry, and MUST NOT claim sign-in readiness. The member record MUST be committed before credential provisioning is attempted; a provisioning failure MUST NOT roll back the saved member, create a second member or identity, or emit a credential-issued success event (the `member-created` integration event is written to a durable outbox in the member transaction and published after commit, with at-least-once transport deduplicated by event id, per the transactional-consistency rule), and a member rollback MUST result in no provisioning call, no outbox row, and no orphan identity.
- **FR-027**: Each creation attempt MUST resolve to a single truthful outcome even when the response is delayed, lost, or retried.

#### Credential Lifecycle (All Accounts)

- **FR-028**: When any account is created or provisioned with a generated or default credential — including members, administrator and staff accounts, and the seeded root super-admin — the system MUST generate a unique temporary initial password that satisfies the password policy defined in FR-033 and is not derived from the account holder's phone number, username, name, email address, or date of birth.
- **FR-029**: The temporary initial password MUST be displayed exactly once to the authorized operator who created or provisioned the account, MUST NOT be stored in plaintext, MUST NOT be retrievable after that display, and MUST NOT appear in logs, error messages, exports, URLs, or later responses. If an account exists without an active credential — for example because an earlier provisioning attempt was interrupted — provisioning MUST complete it and still display the temporary password exactly once; only an account that already holds an active credential is treated as a repeat with no plaintext.
- **FR-030**: Any account holding an initial or temporary credential MUST be in a mandatory-rotation state from issuance until a successful rotation. The temporary credential MUST expire 30 days after issuance, measured from the recorded `password_issued_at` at generation (including member creation, provisioning, reset, and rollout backfill), not from first sign-in; an expired credential MUST NOT be usable, and recovery MUST require an authorized reset that issues a fresh temporary credential with a new 30-day validity.
- **FR-031**: An account in the mandatory-rotation state MUST be denied all protected pages, data, and features upon sign-in and MUST be directed to the password-change flow, regardless of navigation path or entry point.
- **FR-032**: The mandatory-rotation flow MUST be completable immediately after signing in with the temporary credential and MUST NOT require a second factor or step-up verification the account holder cannot yet satisfy.
- **FR-033**: This requirement is the single normative password policy and the source referenced by FR-028. A password MUST be at least 12 characters with at least one upper-case letter, one lower-case letter, one number, and one symbol; MUST match its confirmation; MUST NOT be a common password; and MUST NOT equal or contain the temporary credential, the username, the phone number, the email address, or the account holder's name. The same policy MUST apply to every password-setting flow, including generation, administrative provisioning, self-service change, reset, and first-login rotation.
- **FR-034**: A successful rotation MUST permanently invalidate the temporary credential, revoke other sessions, record an audit event without the secret, and grant access according to the account's role.
- **FR-035**: A rejected rotation MUST change nothing and MUST leave the account gated, with specific corrective guidance.
- **FR-036**: Sign-in, password reset (including the credential reset in FR-038), credential verification at sign-in, token refresh, and first-login rotation endpoints MUST be rate limited per principal and per source using the platform's configured limits, returning a standardized, non-disclosing `429` response that includes `Retry-After` when the limit is reached; a rate-limited attempt MUST change no state and MUST NOT disclose whether the account exists.
- **FR-037**: Abandoning, refreshing, or returning later to an incomplete rotation MUST preserve the gate and allow the account holder to resume.
- **FR-038**: An administrator-initiated password reset MUST issue a new one-time temporary credential, invalidate any previous temporary credential, and re-enter the mandatory-rotation state.
- **FR-039**: At rollout, every existing account whose active credential still matches its predictable initial value — its phone number for member accounts, or the **legacy** predictable seeded default that predates this feature for the root super-admin — MUST be placed in the mandatory-rotation state and forced to rotate at its next successful sign-in, without a mass reset that could lock account holders out. A freshly seeded super-admin is not an exception: its credential is generated per FR-028 and must be rotated.
- **FR-040**: Disabled, suspended, or deleted accounts MUST be denied sign-in and MUST NOT be able to enter or complete the rotation flow.
- **FR-041**: While in the mandatory-rotation state, an account MUST be limited to changing its password, viewing its own minimal identity, and signing out.
- **FR-042**: Before uniqueness checks, storage, display as a username, and sign-in comparison, a phone number MUST be canonicalized by trimming it and removing spaces, dashes, dots, brackets, and a leading `+`, while preserving the dialled digits and any leading zero. Creation or provisioning MUST reject a canonical phone number or username that already identifies another account with a clear conflict message, and MUST NOT issue a credential or create a duplicate identity. The same canonicalization MUST be applied when identifying existing affected accounts at rollout.
- **FR-043**: Credential issuance, rotation success, rotation failure, reset, and administrative override MUST each produce an audit event containing actor, time, outcome, and no secret material.

#### Super-Admin Onboarding

- **FR-044**: Only the freshly seeded root super-admin account MUST be created with the durable profile gate enabled (an explicit `profile_required` marker whose migration default is `false` for every other account); it MUST be placed in a mandatory onboarding state requiring both replacement of its initial credential and completion of full name, email address, and phone number. The seed MUST set `profile_required = true`, `must_change_password = true`, `password_issued_at`, and `temporary_password_expires_at`, while leaving full name, email address, and phone number empty for onboarding to collect.
- **FR-045**: Both onboarding requirements MUST be independently required and may be completed in either order; full administrative access MUST be granted only after both are satisfied, and accounts without the profile gate MUST NOT be required to complete profile details.
- **FR-046**: The onboarding state MUST clearly show which requirements remain and MUST preserve partially entered values across interruptions.
- **FR-047**: Profile details MUST be validated (non-blank full name, valid email address, valid phone number) and MUST be persisted and attributable to the account.
- **FR-048**: Onboarding enforcement MUST apply to every administrative capability independently of the interface, denying direct, bookmarked, or replayed attempts with no side effects.
- **FR-049**: Before onboarding completes, the account MUST be permitted only to change its password, edit its own onboarding profile, view its onboarding status, and sign out.
- **FR-050**: Profile completion MUST NOT require a pre-existing member record or church affiliation.
- **FR-051**: Onboarding completion MUST be audited and confirmed to the operator.
- **FR-052**: Enforcing onboarding MUST preserve the invariant that at least one active root super-admin exists, and MUST NOT be bypassable through role or assignment changes.
- **FR-053**: For accounts carrying the profile gate, after onboarding the super-admin profile details MUST remain visible and editable, with changes audited. Required fields MUST NOT be silently removed: an explicit empty value MAY be submitted on an update to clear a required field and re-arm the completeness requirement, but such an empty clear MUST be rejected when the profile is already incomplete.

#### Cross-Cutting Security, Accessibility & Compatibility

- **FR-054**: All gates described here MUST be enforced authoritatively and MUST fail closed if authorization, credential state, or onboarding state cannot be determined.
- **FR-055**: No credential, secret, or sensitive personal data may be written to logs, returned in error details, or exposed in client-visible state beyond the single permitted display. The temporary credential MUST only traverse TLS-protected connections in deployed environments — including the internal provisioning call and the member-create response — and local compose is a development-only stack that MUST NOT carry production credentials.
- **FR-056**: Denials for gated accounts MUST use consistent, non-disclosing messages and MUST produce no unauthorized side effects.
- **FR-057**: All new and changed interfaces (selector, form, notifications, onboarding steps) MUST meet the WCAG 2.1 AA accessibility standard defined above, including labels, announcements, contrast, and focus visibility.
- **FR-058**: Existing member listing, search, scoping, and role behavior MUST remain unchanged for unaffected users, and no new privilege may be granted by this feature.

### Key Entities

- **Church**: A congregation in the hierarchy, identified by name, address, and parent church; the selector's searchable and scoped subject.
- **Member**: A person recorded by an administrator, including contact phone, church (required), and optional baptism details; the record created by the form.
- **Sign-in Account**: The member's or administrator's authentication identity, with a username (currently the phone number), a credential, an account status, and roles.
- **Credential State**: The lifecycle position of an account's password — `TEMPORARY` (initial/temporary credential awaiting rotation; an authorized reset returns here), `ACTIVE` (compliant password in use), or `EXPIRED` (temporary credential past its 30-day validity). Rotation is required whenever a generated or predictable credential is active.
- **Temporary Credential Issuance**: The record that a one-time credential was generated, displayed, and issued, including who issued it, when it expires (30 days after issuance), and when it was consumed or invalidated; the secret itself is not retained.
- **Super-Admin Profile**: The identifying details (full name, email address, phone number) attached to an administrative identity, with an explicit `profile_required` completeness gate enabled only for the seeded root super-admin.
- **Onboarding State**: The per-account combination of credential rotation and, only for accounts carrying the profile gate, required profile completion that determines whether full administrative access is allowed.
- **Audit Event**: An immutable record of credential issuance, rotation, reset, onboarding completion, and administrative profile changes, without secrets.

### Credential & Onboarding State Transitions

- **Initial credential issued** → account enters *rotation required*; no protected access is possible.
- **Rotation required + valid new password** → account becomes *active*; temporary credential invalid; other sessions revoked.
- **Active + administrator reset** → account returns to *rotation required* with a new one-time credential.
- **Seeded super-admin first sign-in** → *rotation required* and *profile incomplete*; both must clear.
- **Rotation completed while profile incomplete** → administrative access remains blocked until profile completion.
- **Profile completed while rotation outstanding** → administrative access remains blocked until rotation.
- **Both completed** → full administrative access; state changes are audited.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% of authorized churches are reachable and selectable from the add-member form in environments containing at least 25 churches; no result set is silently capped.
- **SC-002**: An administrator can locate and select a specific church among 25 churches in under 10 seconds using no more than three interactions after typing the search term, with server-side church-search p95 under 500 ms. An "interaction" is one deliberate committed action after typing: opening the selector, selecting one result, or advancing one page; keystrokes that compose the search term are not counted.
- **SC-003**: 100% of add-member form fields and both form actions are reachable and operable at 375px, 768px, and 1920px widths with zero horizontal scrolling and zero clipped controls.
- **SC-004**: 95% or more of member-creation attempts produce a clear success or error notification within 2 seconds of the client receiving the authoritative server response, verified across success, validation, conflict, authorization, and unexpected-error cases. The sample is **40 attempts per outcome case (200 total)**, collected in the integrated cross-stack browser environment (Playwright) rather than a unit-test DOM. The interval starts when the final `POST /api/v1/members` response is received by the client and ends when the outcome notification is visible; it is not measured from the server commit.
- **SC-005**: Zero duplicate members are created by repeated submissions or retries in the test matrix.
- **SC-006**: 100% of accounts holding an initial or temporary credential are denied protected access until rotation succeeds, verified for every entry path in the test matrix.
- **SC-007**: Zero temporary credentials are retrievable after their single display, and zero appear in logs, responses, exports, or error messages in security testing.
- **SC-008**: 100% of newly created or provisioned accounts holding a generated credential, and 100% of identified existing affected accounts, complete mandatory rotation before their first protected action.
- **SC-009**: 100% of seeded super-admin test accounts are denied administrative capability until both the password change and profile completion are satisfied.
- **SC-010**: A super-admin can complete onboarding in under 2 minutes from first sign-in, including recovering from one validation error, measured in the integrated browser journey.
- **SC-011**: Zero regressions in existing member listing, search, scoping, and role behavior, confirmed by the existing regression suites.
- **SC-012**: Support requests attributed to "church not found when adding a member" and "unclear whether member was added" fall by at least 50% within one release cycle after launch. This is a post-launch business KPI; it is not verified by a pre-merge task.
- **SC-013**: 95% or more of sign-ins and first-login rotations render the first authorized protected route within 2 seconds in the integrated browser journey. The sample is **40 sign-ins and 40 first-login rotations**, measured from the auth response to the first protected-route render.

## Assumptions

- The web administrator application is the only user interface delivered by this feature; the gates are authoritative for all clients, including mobile, and mobile onboarding/selector interfaces are out of scope.
- Temporary credentials expire 30 days after issuance, measured from the recorded `password_issued_at` at generation (not first sign-in), and are never auto-extended; expired credentials are recovered only through an authorized reset.
- Phone numbers are entered using one organizational convention; canonicalization removes formatting characters only and does not reconcile local-format versus country-code variants, which remain distinct values and must be resolved administratively.
- The mandatory-rotation rule is platform-wide: it applies to every account issued a generated, default, imported, or predictable credential, including members, administrator and staff accounts, and the seeded root super-admin.
- Initial credentials are handed over out of band by the creating administrator; no SMS or email delivery is introduced.
- The member's phone number remains the sign-in username; only the password lifecycle changes.
- The password policy is strengthened to a 12-character minimum with upper-case, lower-case, number, and symbol, plus common-password and identity-derived rejection; existing rate-limiting mechanisms, session revocation, and audit infrastructure are reused rather than replaced.
- The church directory already supports authorization-scoped search and paging; this feature changes how the selector consumes it, not the underlying scoping rules.
- A church is required for every member; the form blocks creation until one is selected, and legacy members without a church must have one assigned when next saved.
- "Existing affected accounts" means accounts whose active credential still matches their phone number at rollout; accounts that already changed their credential are not forced to rotate again.
- The super-admin profile fields (full name, email, phone) are new attributes of the administrative identity; the seeded identity has no member record.
- The profile-completeness gate is opt-in through an explicit `profile_required` marker that defaults to `false`: only the seeded root super-admin starts with it enabled, and members and non-super-admin accounts are never profile-gated.
- A one-time backfill will flag affected existing accounts during a controlled rollout; it is additive and reversible, and no passwords are mass-reset.
- Deployment preserves at least one active root super-admin and includes a documented recovery path if onboarding cannot be completed.
- Administrators who create members are authorized to see the one-time credential for the member they just created.
- The platform does not support public self-registration: accounts are created only by an authorized administrator or provisioner. The existing `POST /api/v1/auth/sign-up` endpoint and its web client are removed by this feature, and administrative provisioning uses `POST /api/v1/users` (T146).
- Local Docker Compose is strictly a non-deployment development/test environment using synthetic credentials only and is not a production target. The "deployed environments" TLS qualifier in FR-055 is therefore intentional and does not dilute Constitution III.
- Full deployed TLS termination is verified by the reserved follow-up spec **`TBD-K8S-DEPLOY`**; this feature verifies local container configuration and documents the planned TLS/HTTPS requirement, deferring deployed enforcement to that spec. `TBD-K8S-DEPLOY` is the durable tracking ID for this deferral and must be named wherever deferred TLS verification is referenced.
- Backward-compatibility and rollout review for the new credential and profile state is required before release, per project governance.
- The current web app uses plain CSS (`App.css`) rather than Tailwind CSS. This is the time-bound, recorded exception `CE-011-01` in the constitution Exception Register (mirrored in `plan.md`; owner: Platform Web Lead; expiry: 2027-06-30; remediation: a dedicated follow-up spec migrates the whole web app to Tailwind). This feature follows the existing convention and introduces no partial Tailwind setup.

## Out of Scope

- SMS, email, or push delivery of credentials or onboarding reminders.
- Mobile application onboarding and member-creation interfaces.
- Member self-registration; the existing public sign-up route is removed, so all accounts are administrator-provisioned. Self-service credential recovery beyond the documented administrator reset is also out of scope.
- Bulk member import, bulk credential rotation, and credential migration for non-phone identities.
- Password-history/reuse prevention beyond rejecting the current temporary credential and identity-derived values (FR-033).
- Time-based account lockout as a separate control; rate limiting (FR-036) is the throttling mechanism for this feature.
- Redesign of member listing, member search, or role/permission management.
- Multi-factor authentication enrollment as part of first login.
