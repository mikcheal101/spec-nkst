# Feature Specification: Member Mobile Onboarding

**Feature Branch**: `019-member-mobile-onboarding`

**Created**: 2026-12-07

**Status**: Draft

**Input**: Member-facing mobile application (strictly separate from the admin portal) covering authentication, mandatory first-login password rotation, profile onboarding, and verification-status gating. Sole human decision-maker: Hirekaan Micheal Hemen. All specifications, plans, and audit outputs use ASD-STE100. The 27-role AI squad reviews this work with up to 10 parallel workers.

## Clarifications

### Session 2026-12-07

- Q: How long does a provisioned temporary password stay valid before it expires? → A: 7 days after provisioning (Option B).
- Q: What password complexity rule does the rotation screen enforce for the new password? → A: Minimum 12 characters with upper, lower, digit, and special character (Option C).
- Q: What file types and size bounds does the passport photo upload enforce? → A: JPG, JPEG, PNG, and WEBP, 10 KB minimum, 5 MB maximum (Option B, confirms FR-105–FR-107).
- Q: Is `unverified` a separate verification status, or only a general term for `onboarding_incomplete`? → A: General term only; system values stay four-valued (Option A, confirms FR-302).
- Q: Which member features count as restricted and require `verified` status? → A: Contributions plus restricted member directory and workflows only (Option A, confirms FR-310).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - First login and forced rotation (Priority: P1)

A provisioned member opens the mobile app. The member enters the system-generated username and the temporary password. The system shows the rotation screen. The member sets a new password. The system grants access to onboarding only after rotation completes.

**Why this priority**: No member reaches onboarding or any authenticated route without rotation. This story protects all accounts that start with predictable credentials.

**Independent Test**: Provision one member. Log in with the temporary password. Confirm the app blocks all routes except rotation. Complete rotation. Confirm onboarding opens.

**Acceptance Scenarios**:

1. **Given** a provisioned member with an unused valid temporary password, **When** the member logs in with the correct username and temporary password, **Then** the system shows the rotation screen and blocks all other mobile routes until rotation completes.
2. **Given** a member supplies a wrong username or a wrong temporary password, **When** the member attempts login, **Then** the system denies access, shows no rotation screen, and discloses no account existence.
3. **Given** a member temporary password is expired, **When** the member attempts login, **Then** the system denies access and requires admin re-provisioning.
4. **Given** a member started rotation but did not complete rotation, **When** the member restarts the app or retries any authenticated action, **Then** the system shows the rotation screen again and blocks onboarding routes and authenticated routes.
5. **Given** a member authenticated with a temporary password but did not complete rotation, **When** the member calls any onboarding contract or any authenticated contract directly, **Then** the backend denies the call and makes no state change except audit.
6. **Given** a member is on the rotation screen, **When** the member submits the temporary password as the new password, **Then** the system rejects the new password and keeps the rotation gate active.

---

### User Story 2 - Profile onboarding and photo upload (Priority: P2)

A member with a rotated password completes onboarding. The member uploads one passport photo. The member enters residential address details. The member enters baptism status and communicant status with details. The member saves a partial draft, resumes later, and submits a complete profile. The system moves the profile to `pending_verification`.

**Why this priority**: The church cannot verify a member without complete onboarding data and a valid photo.

**Independent Test**: Log in with rotated credentials. Save a partial draft. Resume and confirm values persist. Submit a complete valid profile. Confirm status becomes `pending_verification`.

**Acceptance Scenarios**:

1. **Given** the member completed all required fields with a valid passport photo, **When** the member submits the profile, **Then** the system moves the profile to `pending_verification` and confirms that verification has started.
2. **Given** the member selects a file with an unsupported MIME type, **When** the member attempts upload, **Then** the system rejects the file and states the accepted file types.
3. **Given** the member selects a photo larger than 5 MB, **When** the member attempts upload, **Then** the system rejects the file and states the 5 MB limit.
4. **Given** the member submitted a complete profile and the network dropped before a response arrived, **When** the member reconnects and retries submit, **Then** the system creates no duplicate profile and no duplicate media object and returns one final result.
5. **Given** the member saved a partial draft with address only and no passport photo, **When** the member reopens onboarding, **Then** the system restores the saved address values and shows that the passport photo is still missing.
6. **Given** the profile misses one or more required fields, **When** the member submits the profile, **Then** the system rejects the submit, lists each missing field, and does not change verification state.
7. **Given** another member in any church already uses the entered phone, **When** the member submits the profile, **Then** the system rejects the submit, identifies `phone` as the conflicting field, and states that the phone already exists.

---

### User Story 3 - Verification gating and status screens (Priority: P2)

A member opens the app after submit. A `pending_verification` member sees wait guidance. A `rejected` member sees rejection reasons with correction steps and a resubmit action. A `verified` member accesses restricted features. An `unverified` or `pending_verification` member cannot open restricted features in navigation or through direct API calls.

**Why this priority**: Gating prevents unverified access to restricted church data and guides rejected members back to approval.

**Independent Test**: Set each status in turn. Confirm the app shows the correct screen. Attempt restricted navigation and direct API access for each non-verified status. Confirm denial. Approve and reject through admin transition. Confirm audit events.

**Acceptance Scenarios**:

1. **Given** the member has `pending_verification`, **When** the member opens the app, **Then** the app shows the status screen with wait guidance.
2. **Given** the member has `rejected`, **When** the member opens the app, **Then** the app shows rejection reasons and correction steps and a resubmit action.
3. **Given** the member has `verified`, **When** the member opens contributions or restricted directory or workflows, **Then** the system grants access within the member church scope.
4. **Given** the member has `onboarding_incomplete`, **When** the member selects a restricted feature in navigation, **Then** the app blocks the feature and shows the status screen.
5. **Given** the member has `pending_verification`, **When** the member sends a direct request to a restricted API, **Then** the backend denies the request.
6. **Given** the member has `pending_verification`, **When** the admin approves the member, **Then** the system sets status to `verified` and records an audit event.
7. **Given** the member has `pending_verification`, **When** the admin rejects the member with reasons, **Then** the system sets status to `rejected`, shows reasons to the member, and records an audit event.
8. **Given** the member has `rejected`, **When** the member corrects the issues and resubmits, **Then** the system sets status to `pending_verification`.
9. **Given** the member has `verified`, **When** the admin attempts a `verified` to `pending_verification` move without an allowed path, **Then** the system rejects the change and keeps the current status.

---

### Edge Cases

- The temporary password is expired at login time. The system denies login and records an audit event.
- The temporary password is invalid, malformed, or already replaced. The system denies login with a non-disclosing error.
- Rotation interrupts through app close, crash, network loss, or token expiry. The system keeps the member gated on next action.
- The member attempts bypass through direct API call, deep link, cached screen, or replayed token. The backend denies each attempt.
- Repeated auth failures trigger rate limit. The system returns 429 plus Retry-After, makes no state change, and discloses no account existence.
- Concurrent rotation attempts occur from two devices. Only one rotation succeeds. The other attempt fails closed with an audit event.
- A member attempts access to another church scope. The system denies access and records an audit event.
- The system rejects an invalid MIME type and keeps the prior valid draft unchanged.
- The system rejects an oversized file and keeps the prior valid draft unchanged.
- The system rejects an undersized file under 10 KB and states the minimum size.
- A network drop during upload creates no partial media record visible to the member, per FR-116.
- A network drop during submit creates no duplicate profile and permits one idempotent retry, per FR-116.
- The system rejects a duplicate phone in any church.
- The system rejects a duplicate email in any church.
- Phone and email comparison ignores case and surrounding spaces for email, and ignores formatting differences for phone, across all churches.
- A member with no draft starts onboarding from an empty state.
- A member with a `pending_verification` profile cannot resubmit and cannot edit onboarding fields.
- The member loses network during resubmit. The system keeps the prior status and shows a retry action.
- The member has no status. The backend denies restricted access. The app shows the status screen.
- The member belongs to church A and requests data for church B. The backend denies the request.
- The admin submits rejection with no reason. The system rejects the action and keeps `pending_verification`.
- The member double-taps resubmit. The system creates one pending request and records one audit event.
- The member session expires on the status screen. The app requires sign-in again and does not expose restricted data.
- The member uses an old app version. The app still blocks restricted features for non-verified statuses.

## Requirements *(mandatory)*

### Functional Requirements

**Authentication and forced rotation**

- **FR-001**: The system SHALL authenticate a member with username plus temporary password on first login.
- **FR-002**: The system SHALL force rotation before any onboarding route.
- **FR-003**: The system SHALL force rotation before any authenticated route.
- **FR-004**: The system SHALL force rotation on every backend endpoint for a member who has not completed rotation.
- **FR-005**: The system SHALL deny direct API bypass attempts without completed rotation.
- **FR-006**: The denial in FR-005 SHALL fail closed.
- **FR-007**: The system SHALL enforce password complexity on rotation.
- **FR-008**: The system SHALL reject a new password that equals the temporary password.
- **FR-009**: The system SHALL reject reuse of the temporary password after rotation.
- **FR-010**: The system SHALL store credentials in the encrypted platform keystore or keychain only.
- **FR-011**: The system SHALL never store passwords in unencrypted storage.
- **FR-012**: The system SHALL rate-limit authentication attempts and rotation attempts.
- **FR-013**: The system SHALL return standard non-disclosing 429 plus Retry-After on rate limit.
- **FR-014**: The system SHALL make no state change when it applies a rate limit.
- **FR-015**: The system SHALL disclose no account existence in auth errors or rate-limit responses.
- **FR-016**: The system SHALL record one audit event per authentication outcome.
- **FR-017**: The system SHALL record one audit event per rotation outcome.
- **FR-018**: Audit logs SHALL contain no plaintext passwords.
- **FR-019**: Audit logs SHALL contain no plaintext tokens.
- **FR-020**: Audit logs SHALL contain no secrets.
- **FR-021**: The system SHALL derive church scope from verified principal claims for every request.
- **FR-022**: The system SHALL reject any request that accesses data outside the member church scope.

**Profile onboarding and media upload**

- **FR-101**: The system SHALL require one passport photo before submit.
- **FR-102**: The system SHALL require full residential address details before submit. Required details are street, city, state, and country. Postal code is required only when the selected country uses postal codes.
- **FR-103**: The system SHALL require baptism status before submit. Status is either `baptized` or `not_baptized`. When status is `baptized`, the system SHALL require baptism date and baptism place.
- **FR-104**: The system SHALL require communicant status before submit. Status is either `communicant` or `not_communicant`. When status is `communicant`, the system SHALL require communicant date and communicant place.
- **FR-105**: The system SHALL accept only JPG, JPEG, PNG, and WEBP files for the passport photo.
- **FR-106**: The system SHALL reject files larger than 5 MB with a clear reason.
- **FR-107**: The system SHALL reject files smaller than 10 KB with a clear reason.
- **FR-108**: The system SHALL store each passport photo in tenant-scoped secure object storage. The system SHALL isolate files by church. A member SHALL access only files from the member's own church.
- **FR-109**: The system SHALL check ownership on every media read.
- **FR-110**: The system SHALL check ownership on every media write.
- **FR-111**: The client SHALL validate all onboarding fields before submit.
- **FR-112**: The server SHALL validate all onboarding fields again on submit. The server is authoritative. The server SHALL reject invalid input even when client validation passes.
- **FR-113**: The system SHALL save a partial draft automatically and on user action. A draft MAY omit required fields. The system SHALL preserve all entered values and the uploaded passport photo reference.
- **FR-114**: The system SHALL restore the latest draft on resume, with all saved values and the saved passport photo preview intact.
- **FR-115**: The system SHALL move a profile to `pending_verification` only from a complete and valid state. The transition is deterministic. The system SHALL reject submit when any required field is missing or invalid.
- **FR-116**: The system SHALL prevent corrupt state after a network drop. The system SHALL keep the last known good draft, permit safe retry, and make submit idempotent. A retry SHALL NOT create a duplicate profile or a duplicate media object.
- **FR-117**: The system SHALL enforce unique phone globally across all churches.
- **FR-118**: The system SHALL enforce unique email globally across all churches.
- **Note (retired)**: FR-119 and FR-120 (per-church phone/email allowance) are retired by the global-uniqueness decision; phone and email are unique across all churches per FR-117 and FR-118.
- **FR-121**: The system SHALL return an exact conflict signal on duplicate phone or email. The signal identifies the conflicting field and states that the value already exists.
- **FR-122**: All onboarding screens SHALL work down to 375 px width with no horizontal overflow, no clipped controls, and accessible-size touch targets.
- **FR-123**: The system SHALL require explicit member consent for church use of the passport photo before upload completes. Upload without consent is rejected.

**Verification gating and admin transitions**

- **FR-301**: The system SHALL assign one verification status to each member.
- **FR-302**: The system SHALL use only these status values: `onboarding_incomplete`, `pending_verification`, `verified`, `rejected`.
- **FR-303**: The app SHALL show the status screen for `onboarding_incomplete`, `pending_verification`, and `rejected`.
- **FR-304**: The app SHALL show wait guidance on the status screen for `pending_verification`.
- **FR-305**: The app SHALL show rejection reasons and correction steps on the status screen for `rejected`. Rejection reasons are mandatory; correction steps are optional (null/empty renders as `[]`) per the ratified T148 optional reading.
- **FR-306**: The app SHALL enable restricted features only for `verified`.
- **FR-307**: The app SHALL block navigation to restricted features for all other statuses.
- **FR-308**: The backend SHALL deny restricted API requests for all other statuses.
- **FR-309**: The backend SHALL deny access when status is missing or unknown.
- **FR-310**: The system SHALL define restricted features as church-scoped contributions and restricted member directory and workflows.
- **FR-311**: The system SHALL return the member to `pending_verification` after the member resubmits.
- **FR-312**: Only an admin SHALL move a member from `pending_verification` to `verified`.
- **FR-313**: Only an admin SHALL move a member from `pending_verification` to `rejected`.
- **FR-314**: The admin SHALL provide at least one rejection reason for each rejection.
- **FR-315**: The system SHALL record each status change in an audit event.
- **FR-316**: The system SHALL validate each admin transition before it applies the change.
- **FR-317**: The system SHALL reject invalid transitions.

### Scoping notes (T141 — sign-off GRANTED 2026-12-07 by Hirekaan Micheal Hemen; review 2027-03-07)

- **FR-004 login-ops carve-out (sign-off GRANTED 2026-12-07; review 2027-03-07)**: A1 first login, A2 forced rotation, A3 standard login, sign-out, and the rotation-status read form the gated entry surface. Every other endpoint denies a member who has not completed rotation. This note scopes FR-004. It changes no normative behavior text.
- **FR-015 token-integrity scoping (sign-off GRANTED 2026-12-07; review 2027-03-07)**: Residual `AUTH_*` codes are token-integrity signals. They are not identity oracles. They disclose no account existence. This note scopes FR-015. It changes no normative behavior text.
- **FR-021 api-service scoping (sign-off GRANTED 2026-12-07; review 2027-03-07)**: Auth enforces self-only access. Api-service enforces church scope on church-scoped operations. Auth derives no church claim. This note scopes FR-021. It changes no normative behavior text.

### Key Entities *(include if feature involves data)*

- **Member**: Member identifier, full name, contact handle, home church reference, verification status, creation time, update time.
- **MemberProfile**: Profile identifier, member reference, display name, photo reference, onboarding completion flag, correction notes.
- **VerificationStatus**: Status value, effective time, actor reference, rejection reasons, correction steps, audit reference.
- **ChurchScope**: Church identifier, church name, member roster boundary, contribution boundary, workflow boundary.
- **MediaAsset**: Asset identifier, owner member reference, church scope reference, asset type, storage reference, consent flag.
- **AuditEvent**: Event identifier, event time, actor reference, subject member reference, prior status, new status, reason text.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A first-time member completes rotation, onboarding, and views the correct status screen in under 10 minutes on a standard device.
- **SC-002**: 100% of non-verified access attempts to restricted features fail closed in navigation and in backend.
- **SC-003**: 100% of restricted API calls include a status check and a church-scope check.
- **SC-004**: Zero cross-church data disclosures occur during acceptance tests.
- **SC-005**: 100% of rejections show at least one reason. Correction steps are optional (null/empty renders as `[]`) per the ratified T148 optional reading.
- **SC-006**: 100% of resubmits return the member to `pending_verification`.
- **SC-007**: 100% of admin approvals and rejections produce an audit event with actor and time and reason.
- **SC-008**: 95% of status screens remain readable and actionable at 375 px width.
- **SC-009**: Verified members access contributions and restricted directory and workflows without support help in 95% of sessions.
- **SC-010**: Rejected members understand what to fix without support help in 90% of cases.
- **SC-011**: Status screens and onboarding screens meet WCAG 2.1 AA for text contrast, focus order, and touch target size.
- **SC-012**: Test coverage reaches 95% or more across unit suites, integration suites, contract suites, and mobile E2E-component suites.
- **SC-013**: ESLint, TypeScript strict mode, Checkstyle, SpotBugs, Semgrep SAST, SCA scans, and secret scans pass with zero unaccepted findings. The codebase contains zero raw secrets. Status screens and onboarding screens contain zero unapproved icon changes and zero unapproved emblem changes.

## Assumptions

- Church admins provision member accounts with first name, middle name, last name, email, and phone number. The system generates the username and the temporary password.
- Church admins share credentials out-of-band. This spec does not define the out-of-band channel.
- A temporary password expires 7 days after provisioning. An expired temporary password requires admin re-provisioning.
- Password complexity requires a minimum length of 12 with upper, lower, digit, and special character. Hirekaan Micheal Hemen approves any change to this rule.
- The admin portal UI is out of scope. Only the member mobile app and its auth, profile, and verification API contracts are in scope.
- The mobile app targets iOS and Android from one shared codebase. Behavior stays consistent across both targets.
- This spec uses `unverified` as a general term for `onboarding_incomplete`. The system value remains `onboarding_incomplete`.
- Deployed-TLS verification evidence is tracked under reserved follow-up TBD-K8S-DEPLOY.
