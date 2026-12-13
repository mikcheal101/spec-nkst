# Feature Specification: Portal UX and Layout Fixes

**Feature Branch**: `023-portal-ux-layout-fixes`

**Created**: 2026-12-13

**Status**: Draft

**Input**: User description: "Update the web portal UX and layout specification to resolve live-testing defects across post-password-rotation navigation, onboarding progress UI, dashboard states/cards, profile API/tier resolution, sidebar hover styling, and the church detail view shown in the screenshot, executed by a 27-agent squad (5 backend: 2 principal, 3 senior; 4 frontend web: 2 principal, 1 web architect, 1 senior; 4 mobile; 3 QA: 1 principal, 2 senior; 2 UI/UX: 1 principal, 1 senior; 3 principal infra; 3 principal DBAs; 6 security: 3 red team, 3 defensive security) running up to 10 subagents or parallel workers at a time across auth/onboarding UX, dashboard/profile/tier integration, and navigation/table layout fixes on disjoint files to speed up drafting. Write all specifications, plans, and audit outputs strictly in ASD-STE100 (Simplified Technical English) with Hirekaan Micheal Hemen as sole human decision-maker. (6 defect groups with Constitution Article VIII ceilings and verification gates, text as provided below.)"

**Language rule**: Write all text in this specification in ASD-STE100. Use short sentences. Use one instruction in each sentence. Use simple verbs. Do not use idioms. Do not use raw Unicode emojis. Use approved UI icon primitives only.

**Decision rule**: Hirekaan Micheal Hemen is the sole human decision-maker. Agents must not approve scope changes. Agents must send all decisions to Hirekaan Micheal Hemen.

## Clarifications

### Session 2026-12-13

- Q: When the profile page receives a true fail-closed denial (403 or 404) for an unauthorized or cross-tenant user, what must the page show? → A: Dedicated "Access denied" panel with guidance to contact the church administrator; no Retry button and no profile data.
- Q: Where must the squad apply the fix for the false `403` on tier and the false `404` on profile? → A: Both sides: backend aligns route and authorization checks, frontend aligns profile and tier hooks, each per test evidence.
- Q: How many steps must the new visual stepper on `/onboarding` support? → A: Two steps now (Password, Profile) with an extensible design for future steps.
- Q: Which exact fallback copy must dashboard widgets show when data or provider state is missing? → A: "Unable to load" plus "Please contact your technical team if this persists."

## User Scenarios & Testing *(mandatory)*

Story numbers do not set run order. P1 stories (US1, US2, US4) run before P2 stories (US3, US5).

### User Story 1 - Sign in again after password change (Priority: P1)

The user changes the password. The session refresh fails after the change. The portal shows a clear banner. The banner contains the text "Your password changed, but the session could not be refreshed. Sign in with the new password." The banner contains a button with the label "Sign in with new password". The user activates the button. The portal clears stale session tokens. The portal navigates directly to `/login`.

**Why this priority**: Users lock out of the portal without this path. It blocks all work after password rotation. It is a critical journey (first-login rotation and password change).

**Independent Test**: Test this story alone. Change the password with a refresh failure. Confirm that the button shows. Activate the button. Confirm that the portal clears tokens and shows `/login`.

**Acceptance Scenarios**:

1. **Given** the password change succeeds but the refresh fails, **When** the portal shows the notification, **Then** the notification shows an accessible "Sign in with new password" button.
2. **Given** the user activates the button, **When** the action runs, **Then** the portal clears stale tokens and navigates to `/login`.
3. **Given** a keyboard-only user tabs to the banner, **When** focus reaches the button, **Then** a visible focus indicator shows and Enter activates it.

---

### User Story 2 - Visual onboarding progress (Priority: P1)

The user opens `/onboarding`. The portal shows a visual multi-step progress component. The component shows a horizontal progress bar. The component shows step indicators with three states: completed, active, and pending. The portal no longer shows the plain text step list ("Password / Password is set" and "2 / Profile / Profile is not complete yet"). The layout stays usable at 375 px viewport width. Icons use approved UI icon primitives only.

**Why this priority**: Onboarding is a critical journey. Users cannot see their progress now. Poor progress UI causes drop-off.

**Independent Test**: Test this story alone. Open `/onboarding` at 1920 px, 768 px, and 375 px. Confirm the bar and the step states. Confirm zero horizontal overflow at 375 px.

**Acceptance Scenarios**:

1. **Given** the user completed the password step, **When** `/onboarding` renders, **Then** the password step shows the completed state and the profile step shows the active state.
2. **Given** a viewport width of 375 px, **When** `/onboarding` renders, **Then** the stepper shows no horizontal overflow and all steps stay readable.
3. **Given** a screen reader parses the stepper, **When** it announces progress, **Then** it announces the current step and the total step count.

---

### User Story 3 - Clean dashboard cards and fallback copy (Priority: P2)

The user opens `/dashboard`. Widgets without data or without a provider show friendly text. The portal shows "Unable to load" as the default fallback. The portal shows short guidance: "Please contact your technical team if this persists." The portal never shows "Unavailable: No provider configured" to users. Full diagnostics stay in structured telemetry and console logs only. The four dashboard module cards (Members, Contributions, Churches, Projects) show clear hierarchy, `cardBase` borders with `shadow-card` elevation, hover states, and icon badges with WCAG 2.1 AA contrast.

**Why this priority**: Technical error text confuses non-technical users. Flat cards hide the information hierarchy. This affects every dashboard user.

**Independent Test**: Test this story alone. Open `/dashboard` with a missing provider. Confirm friendly fallback text. Confirm that diagnostics stay out of the UI. Confirm card styles and contrast.

**Acceptance Scenarios**:

1. **Given** a widget has no provider, **When** the dashboard renders, **Then** the widget shows "Unable to load" plus the guidance text.
2. **Given** the same state, **When** an engineer checks telemetry, **Then** the full diagnostic record exists in structured logs.
3. **Given** a contrast check runs on card badges, **When** results return, **Then** all badge text meets WCAG 2.1 AA.

---

### User Story 4 - Profile and tier load without false errors (Priority: P1)

The user opens `/profile`. The portal loads the profile and tier cleanly. The portal never shows "Authenticated user not found — Retry" for an authorized user in the correct church scope. Backend route and authorization checks align with frontend profile and tier hooks. Unauthorized and cross-tenant requests still receive fail-closed `403` or `404` responses.

**Why this priority**: Authorized users cannot use the profile page now. The false `403` on `GET /api/v1/members/me/tier` and false `404` on `GET /api/v1/profile` block a critical journey. The fix must not weaken tenant isolation.

**Independent Test**: Test this story alone. Sign in as an authorized user. Open `/profile`. Confirm that profile and tier load with no error banner. Then request cross-tenant data. Confirm fail-closed denial.

**Acceptance Scenarios**:

1. **Given** an authenticated user in the authorized church scope, **When** the user opens `/profile`, **Then** profile and tier load with no error banner.
2. **Given** a cross-tenant profile request, **When** the backend receives it, **Then** the backend returns fail-closed `403` or `404` with zero data leakage and zero side effects.
3. **Given** an expired or missing credential, **When** the tier endpoint receives the request, **Then** the backend denies the request fail-closed.
4. **Given** a true fail-closed denial reaches the profile page, **When** the page renders, **Then** it shows a dedicated "Access denied" panel with guidance to contact the church administrator, with no Retry button and no profile data.

---

### User Story 5 - Sidebar glow, clean church view, wide admin table (Priority: P2)

The user opens the portal sidebar. Hover on a navigation link shows a text glow or luminance shift. Hover shows no underline. Active links show the same glow treatment. The user opens a church detail view (example: SABO CATHEDRAL). The workspace container shows no thick blue border. Keyboard `:focus-visible` indicators stay on interactive controls only. The "Sub-Church Administrators" card spans the full content width of the summary card above it. Table headers ("Assignee User ID", "Status", "Scope", "Assigned At", "Actions"), search and filter controls, and pagination use spacing from the shared spacing scale. The table scrolls cleanly at 375 px width.

**Why this priority**: The border and cramped table degrade readability. Underline hover looks unpolished. These defects appear in live testing on a high-visibility view.

**Independent Test**: Test this story alone. Hover sidebar links. Open the church detail view. Measure the admin table width against the summary card. Check 375 px behavior.

**Acceptance Scenarios**:

1. **Given** pointer hover on a sidebar link, **When** the style applies, **Then** the link shows a glow or luminance shift with no underline.
2. **Given** the church detail view renders, **When** the workspace shows, **Then** no thick container border surrounds it, and `:focus-visible` outlines show on controls only.
3. **Given** desktop and tablet viewports, **When** the admin section renders, **Then** its width matches the summary card width and columns use spacing from the shared spacing scale.
4. **Given** a 375 px viewport, **When** the admin table renders, **Then** horizontal scroll keeps all columns reachable with no clipped controls.

---

### Edge Cases

- What happens when session refresh fails and stored tokens are already empty? The button must still navigate to `/login` safely.
- What happens when the user activates the sign-in button twice? The second activation must not cause an error.
- What happens when all dashboard providers fail at once? Each widget shows fallback copy. The page layout stays stable.
- What happens when the tier endpoint returns `403` for a truly unauthorized user? The profile page shows a correct denial state, not a retry loop.
- What happens when the admin table has zero rows? The section keeps full width and shows an empty state.
- What happens when the admin table has many pages? Pagination stays usable at 375 px.
- What happens when a screen reader user navigates the stepper? Step state and count stay announced.
- What happens when contrast tools measure muted fallback text? All text meets WCAG 2.1 AA.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The portal MUST show a "Sign in with new password" button in the post-password-change banner when session refresh fails.
- **FR-002**: Activation of the button MUST clear stale session tokens and navigate directly to `/login`.
- **FR-003**: The button MUST meet WCAG 2.1 AA contrast and show a visible keyboard focus indicator.
- **FR-004**: The portal MUST render a visual multi-step progress component on `/onboarding` with a horizontal bar and completed/active/pending step states. The component MUST cover two steps now (Password, Profile) with an extensible design for future steps. Contract `component-props.md` governs the interface.
- **FR-005**: The stepper MUST remain fully usable at 375 px width with zero horizontal overflow.
- **FR-006**: The stepper MUST use approved UI icon primitives. Raw Unicode emojis are forbidden.
- **FR-007**: Dashboard widgets MUST show "Unable to load" plus non-technical guidance ("Please contact your technical team if this persists.") when data or provider state is missing. Technical error strings MUST NOT appear in the UI.
- **FR-008**: Full widget diagnostics MUST go to structured telemetry and console logs only.
- **FR-009**: The four dashboard module cards (Members, Contributions, Churches, Projects) MUST show hierarchy, borders/elevation, hover states, and icon badges with WCAG 2.1 AA contrast.
- **FR-010**: An authorized in-scope user MUST load `/profile` (profile plus tier) with no false error banner.
- **FR-011**: Backend and frontend checks MUST align so valid church-scoped requests succeed and unauthorized or cross-tenant requests receive fail-closed `403` or `404` with zero data leakage and zero side effects. Each side MUST verify its part per test evidence before change.
- **FR-012**: Sidebar links MUST glow on hover and active states. The glow uses token `--text-glow-accent` (`0 0 8px rgba(2, 132, 199, 0.55)`). Hover text uses `#ffffff` against resting `#c2d2e2`. Underline MUST stay `none`. Scope is `.sidebar .sidebar-item:hover` and `.sidebar .sidebar-item.active`.
- **FR-013**: Targets `.cd-page` and `.cd-summary` MUST carry no border. Inner cards keep their own borders. `:focus-visible` indicators MUST stay on interactive controls only.
- **FR-014**: The `.cd-admin-card` MUST match the `.cd-summary` content width within 1 px on desktop and tablet. SC-007 governs the measurement.
- **FR-015**: The admin table MUST support responsive scroll at 375 px with no clipped controls.
- **FR-016**: All modified and split files MUST respect Constitution Article VIII ceilings: max 180 lines per `*.tsx` excluding imports and type declarations, max 200 lines per `*.ts` / `*.java`, max 35 lines per function or method, separation of types/constants, logic/hooks, services, styles/views, zero task-ID comment diaries, zero raw Unicode emojis.
- **FR-017**: All text in specifications, plans, and audit outputs for this feature MUST use ASD-STE100.
- **FR-018**: Hirekaan Micheal Hemen MUST remain the sole human decision-maker for scope and exceptions.

### Key Entities

- **Session Token Set**: Stale credentials after password rotation. The portal clears this set before navigation to `/login`.
- **Onboarding Step**: One stage of onboarding with a state of completed, active, or pending.
- **Dashboard Widget State**: Loading, ready, empty, or failed. Failed state shows friendly copy in UI and full detail in logs.
- **Module Card**: One of Members, Contributions, Churches, Projects. Each card shows an icon badge, a value, and a hover state.
- **Profile Record**: Authenticated user profile within the authorized church scope.
- **Tier Grant**: Membership tier from `GET /api/v1/members/me/tier`. Valid scope returns data. Invalid scope returns fail-closed denial.
- **Church Detail View**: Summary card plus "Sub-Church Administrators" card. Both cards share one content width.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Users reach `/login` through the banner button in under 10 seconds after a refresh failure, with stale tokens cleared on every attempt.
- **SC-002**: The automated Playwright check passes on first render at 1920 px, 768 px, and 375 px. The DOM shows one completed step. The DOM shows one active step. The DOM shows `aria-current="step"`. The DOM shows text "Step X of Y".
- **SC-003**: Zero technical error strings (example: "No provider configured") appear in dashboard UI text during fallback states.
- **SC-004**: 100% of authorized in-scope profile page loads complete with no false error banner across Chrome, Firefox, Safari, and Edge.
- **SC-005**: 100% of unauthorized and cross-tenant profile/tier requests receive fail-closed denial with zero data leakage and zero side effects.
- **SC-006**: Zero hover underlines remain on sidebar links. Targets `.cd-page` and `.cd-summary` carry no border.
- **SC-007**: The admin card width matches the summary card width within 1 px on desktop and tablet. All table columns stay reachable at 375 px.
- **SC-008**: All modified files pass Article VIII ceilings with zero violations. All gates pass: ESLint, TypeScript strict mode, Checkstyle, SpotBugs, Semgrep SAST, SCA scans, zero-secret scans, and >=95% coverage across unit, integration, contract, security regression, and Playwright E2E suites including 375 px viewports.

## Verification Gates

- **VG-001**: Unit suite (Vitest/Jest, JaCoCo/JUnit) reaches >=95% line and branch coverage on touched code.
- **VG-002**: Integration suite covers touched routes, hooks, and service wiring at >=95% of touched surfaces with real or production-representative dependencies.
- **VG-003**: Contract suite covers touched public paths (success, validation error, authorization, idempotency) at >=95%.
- **VG-004**: Security regression suite asserts exact denial codes for cross-tenant profile/tier access and confirms zero side effects.
- **VG-005**: Playwright E2E suite covers all five user stories on Chrome, Firefox, Safari, and Edge at 1920 px, 768 px, and 375 px, with HTML and JUnit reports retained.
- **VG-006**: ESLint, TypeScript strict mode, Checkstyle, SpotBugs, Semgrep SAST, SCA scans, and secret scans all pass with zero blocking findings.
- **VG-007**: Accessibility checks confirm WCAG 2.1 AA contrast and visible focus indicators on all new or changed controls.

## Assumptions

- Existing authentication, church scoping, and tier services stay in place. This feature fixes alignment only.
- The design system provides approved icon primitives, glow tokens, and card elevation tokens.
- No new backend endpoint is required. Route and check alignment uses existing contracts.
- The screenshot church detail view (SABO CATHEDRAL) represents the standard church detail layout.
- Mobile app changes are out of scope. Web portal (`src/web/`) plus touched backend checks only.
- Test files follow the 300-line ceiling and split by user story or failure domain.
- Size-ceiling exceptions need a formal record by Hirekaan Micheal Hemen with owner, rationale, risk, expiry, and remediation plan.
