# Feature Specification: Web UI Polish Remediation

**Feature Branch**: `017-web-ui-polish-remediation`

**Created**: 2026-12-07

**Status**: Draft

**Input**: User description: "Create a comprehensive UI/UX visual polish, contrast, and information-architecture remediation specification across src/web/ to bring all application screens to principal-grade design quality while preserving existing routes, workflows, API behavior, and data-testid/layout hooks, executed by a 27-agent squad (5 backend: 2 principal, 3 senior; 4 frontend web: 2 principal, 1 web architect, 1 senior; 4 mobile; 3 QA: 1 principal, 2 senior; 2 UI/UX: 1 principal, 1 senior; 3 principal infra; 3 principal DBAs; 6 security: 3 red team, 3 defensive security) running up to 15 subagents or parallel workers at a time across independent screens and workstreams while merging cleanly into one spec"

> Note (analysis L1, 2026-12-07): the original request above mentions "up to 15 subagents or parallel workers." The constitution file-safety cap limits concurrency to 10 (see FR-017 and Clarifications Session 2026-12-07); the 27-role squad defines personas, not concurrency. Input quoted verbatim as history.

## Clarifications

### Session 2026-12-07

- Q: How should the /members directory adapt on 375px mobile viewports? → A: Switch to stacked cards on mobile, table on tablet/desktop (Option B).
- Q: Which interaction pattern should clarify the create/invite admin action on /admins? → A: Dedicated modal dialog with descriptive title, subtitle, and explicit cancel (Option B).
- Q: At which breakpoint should the /profile password grid switch from two inputs per row to one per row? → A: Switch below 768px widths — all phones stacked, tablets and above two per row (Option B).
- Q: How should disabled primary buttons stay legible while still looking disabled? → A: Solid brand fill with white text at reduced opacity plus not-allowed cursor (Option A).
- Q: How broad should automated visual-regression snapshot coverage be for this remediation? → A: Snapshots for the five remediated screens, plus locale and contrast scans on all pages (Option B).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Readable primary actions everywhere (Priority: P1)

Every user who sees a primary/blue call-to-action button (Save, Create, Confirm, paginations, modal footers) sees white foreground text and icons on a solid brand fill in all states, and can tell what the button says and whether it is enabled.

**Why this priority**: Unreadable blue-on-blue buttons block every form and dialog in the product. Contrast is a WCAG 2.1 AA gate and affects all screens at once.

**Independent Test**: Open any screen with a primary button (e.g., login, members filter, announcements dialog, pagination), observe default, hover, keyboard-focus, and disabled states, and confirm the label and icon remain clearly readable.

**Acceptance Scenarios**:

1. **Given** a screen showing a primary button in its default state, **When** the user looks at the button label and icon, **Then** the text and icon appear white on a solid brand fill with contrast meeting WCAG 2.1 AA.
2. **Given** a primary button under pointer hover and under keyboard focus, **When** the user hovers or tabs to the button, **Then** the label remains white and readable and a visible focus indicator appears.
3. **Given** a disabled primary button, **When** the user views it, **Then** the button is recognizably disabled yet its label remains legible and does not collapse to blue-on-blue.

---

### User Story 2 - Clean profile page with usable password form (Priority: P1)

A signed-in user opens /profile and sees only translated, meaningful section headings and profile content (no raw keys such as profile.account.title, profile.account.description, onboarding.fields.fullName, onboarding.fields.email, onboarding.fields.phoneNumber, and no onboarding-only fields), and can change their password through a calm two-column grid that collapses to one column on narrow screens.

**Why this priority**: Raw i18n keys destroy trust on a personal page, and the password form is a critical-journey surface (credential change). Both are directly user-visible.

**Independent Test**: Visit /profile in supported locales, confirm no raw key strings appear, switch to the password/security tab, and resize from 375px mobile to 768px tablet to 1920px desktop confirming two-per-row on wide screens and one-per-row on mobile.

**Acceptance Scenarios**:

1. **Given** a user on /profile in any supported locale, **When** the page renders, **Then** every heading, label, and description shows translated human text and none of the listed raw keys appear.
2. **Given** a user on the password/security section on tablet or desktop width, **When** the four password inputs (Current Password, New Password, Confirm New Password, Step-up confirmation password) render, **Then** they appear in a balanced two-per-row grid with aligned lock/shield icons, even gutters, and generous vertical rhythm.
3. **Given** a user on a 375px-wide viewport, **When** the password grid renders, **Then** inputs stack one per row with zero horizontal overflow and zero clipped controls.

---

### User Story 3 - Readable church detail header and full-width tables (Priority: P2)

A church administrator opens /churches/:id and reads parent-church metadata as separate labeled values (not jammed together like "Parent Church009-PARENT-9GDN1493") and scans member/sub-church tables that use the full container width with balanced columns and clear empty/loading states.

**Why this priority**: Cramped metadata concatenation causes misreads of identity-critical data (which parent church, which code). Half-width tables waste space and hurt scannability on detail views.

**Independent Test**: Open several church detail pages ( churches with and without parents, with empty and populated tables) and confirm metadata spacing and table width/column behavior.

**Acceptance Scenarios**:

1. **Given** a church with a parent church name and code, **When** the detail header renders, **Then** label and value are visually separated with clear spacing so name and code never run together.
2. **Given** a populated detail table, **When** viewed on desktop and tablet, **Then** the table spans the full available container width with balanced proportions, aligned headers and cells, and no cramped half-width layout.
3. **Given** a church with no rows or while data loads, **When** the table area renders, **Then** a clear empty message or loading indicator appears in the same full-width frame.

---

### User Story 4 - Scannable members directory (Priority: P1)

A staff user opens /members and scans a calm list with generous row padding, clear name/role/status hierarchy, a structured filter/action toolbar, and balanced columns that adapt cleanly across mobile, tablet, and desktop instead of dense crowded rows.

**Why this priority**: /members is a high-traffic directory. Density ("soldier ants") slows lookup and increases mis-taps, especially on mobile.

**Independent Test**: Open /members with 0, few, and many rows on 375px, 768px, and 1920px viewports and confirm spacing, hierarchy, toolbar structure, and adaptation behavior.

**Acceptance Scenarios**:

1. **Given** a populated members list, **When** the user scans rows, **Then** rows have generous padding, the primary name stands out typographically from secondary metadata, and rows do not appear cramped or crowded.
2. **Given** the members toolbar, **When** the user looks for search, filters, and actions, **Then** controls appear in a structured, grouped toolbar with clear alignment rather than scattered controls.
3. **Given** a 375px viewport, **When** /members renders, **Then** content adapts to stacked cards with zero horizontal overflow and touch targets meeting accessible sizes.

---

### User Story 5 - Clear admins management and inviting action (Priority: P2)

An administrator opens /admins, sees the same calm spacing and hierarchy as /members, and immediately understands how to invite or create a new admin account versus browsing the existing directory (clear CTA placement with descriptive label/subtitle opening a dedicated modal dialog).

**Why this priority**: Ambiguous "Create Account" wording risks creating the wrong account type or confusing directory management with provisioning. Clarity here prevents privilege-provisioning mistakes.

**Independent Test**: Open /admins, locate the create/invite action without instruction, complete or cancel the flow, and confirm directory rows match /members rhythm.

**Acceptance Scenarios**:

1. **Given** a user on /admins, **When** the page renders, **Then** row spacing, typography, and toolbar structure match the /members standard.
2. **Given** a user who wants to add an admin, **When** they look for the action, **Then** a clearly placed CTA with a descriptive label and supporting subtitle distinguishes inviting/creating a new admin account from managing the existing list.
3. **Given** the create/invite modal dialog opens, **When** the user reads it, **Then** the dialog states what account will be created, who receives access, and how to cancel without changes.

---

### User Story 6 - No leftover polish defects on any routed page (Priority: P2)

A user visits every routed screen in src/web/ and never encounters raw translation keys, unreadable button contrast, jammed label-value pairs, half-width tables, or overcrowded lists; each page meets the same contrast, spacing, and responsive bar verified by automated checks.

**Why this priority**: Fixing five screens while leaving the same defect class on others ships an inconsistent product. A closing audit guarantees uniformity.

**Independent Test**: Walk the route inventory (dashboard, churches, church detail, members, person detail, pastors/elders/deacons, admins, contributions, announcements, projects, notifications, search, settings, onboarding, login/forgot/reset/first-login, profile) on desktop/tablet/mobile and in each supported locale, confirming the shared acceptance bar.

**Acceptance Scenarios**:

1. **Given** any routed page in any supported locale, **When** it renders, **Then** no raw i18n key pattern (dotted key string) is visible to the user.
2. **Given** any routed page, **When** buttons, metadata pairs, tables, and lists render at 1920px, 768px, and 375px, **Then** contrast meets WCAG 2.1 AA, label-value pairs have clear separation, tables use full width where specified, lists breathe, and there is zero horizontal overflow.

### Edge Cases

- What happens when a locale bundle is missing a key (fallback shows translated English text, never the raw key; missing-key warning is logged for diagnosis)?
- How does the password grid behave when validation errors appear under one or more fields (error text does not collapse the grid, shift columns, or clip icons)?
- How do church detail metadata and tables behave when parent data, rows, or codes are absent, very long, or contain mixed-language text (wrapping/truncation keeps separation; empty states explain what is missing)?
- How do /members and /admins behave with zero rows, one page, many pages, slow network, and failed loads (loading skeletons, empty illustrations with next action, and error retry preserve spacing)?
- How do disabled, loading, and focus-visible button states preserve white foreground and visible focus rings under forced-colors / high-contrast modes?
- How do 200%-zoom and 375px viewports affect toolbars, grids, and tables (wrapping/stacking with no clipped controls and no horizontal page scroll)?

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST render all primary/blue button variants with white (#FFFFFF) foreground text and icons on solid brand/blue fills across default, hover, and keyboard-focus states.
- **FR-002**: System MUST keep disabled primary buttons recognizably disabled via solid brand fill with white foreground text at reduced opacity plus not-allowed cursor (no blue-on-blue text in any state).
- **FR-003**: System MUST preserve all existing button routes, workflows, API calls, and data-testid/layout hooks while changing only visual presentation of buttons.
- **FR-004**: System MUST NOT display raw i18n key strings (including profile.account.title, profile.account.description, onboarding.fields.fullName, onboarding.fields.email, onboarding.fields.phoneNumber) on /profile; every visible string MUST resolve to translated human text in each supported locale.
- **FR-005**: System MUST remove unintended onboarding fields from /profile so only profile-appropriate content appears in the account section.
- **FR-006**: System MUST present the password/security section on /profile as a structured group containing Current Password, New Password, Confirm New Password, and Step-up confirmation password with aligned lock/shield icons.
- **FR-007**: System MUST lay out the password group in two inputs per row at 768px widths and above and one input per row below 768px, with even gutters and generous vertical rhythm that survives validation-error text.
- **FR-008**: System MUST render church detail (/churches/:id) parent/identity metadata as distinct label-value units with visual separation (spacing/flex/grid gaps) so names and codes never concatenate.
- **FR-009**: System MUST expand data tables on church detail views to the full available container width with balanced column proportions, aligned headers/cells, and clean empty and loading states.
- **FR-010**: System MUST present /members with generous row padding, clear typographic hierarchy (primary name distinct from secondary metadata), a structured filter/action toolbar, and balanced column widths.
- **FR-011**: System MUST adapt /members across 375px mobile, 768px tablet, and 1920px desktop with zero horizontal overflow, accessible touch targets, and stacked-card adaptation on mobile viewports (table on tablet/desktop).
- **FR-012**: System MUST present /admins with spacing, hierarchy, toolbar structure, and responsive behavior consistent with /members.
- **FR-013**: System MUST provide a clearly placed create/invite admin CTA that opens a dedicated modal dialog whose title, subtitle, and body copy distinguishes inviting/creating a new admin account from managing the existing directory, and states what will be created and how to cancel safely.
- **FR-014**: System MUST apply the shared bar (no raw i18n keys, WCAG 2.1 AA contrast with visible focus, separated label-value pairs, full-width tables where specified, breathable lists, zero horizontal overflow at 375px/768px/1920px) to every routed page in src/web/.
- **FR-015**: System MUST preserve existing routes, navigation, workflows, API behavior, authorization/RBAC behavior, and data-testid/layout hooks across all polished screens; changes are visual and information-architecture only.
- **FR-016**: System MUST verify the remediation with visual-regression snapshots for the five remediated screens (buttons, profile/password, church detail, members, admins) plus automated locale/key-leak and contrast (WCAG 2.1 AA) scans across every routed page and responsive viewport, with evidence retained per project QA gates.
- **FR-017**: System MUST coordinate parallel work across independent screens and workstreams (up to 10 concurrent workers per the constitution file-safety cap; the 27-role squad defines personas, not concurrency) so outputs merge into one conflict-free specification and implementation plan with disjoint file ownership.

### Key Entities

- **Surface design token**: Named visual decision (button fill and white foreground, focus ring, spacing/typography scale) applied consistently; attributes include variant name, states covered (default/hover/focus/disabled), and contrast target.
- **Screen remediation unit**: One routed page or tab (profile, password grid, church detail, members, admins, plus each remaining routed page); attributes include route, defect classes found, acceptance bar, and viewport/locale coverage.
- **Verification evidence**: Automated check result proving the bar; attributes include check type (visual/layout, contrast, locale scan, responsive), scope (screens × viewports × locales), and pass/fail with artifact location.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Users on any screen can read every primary button label and icon at a glance in default, hover, focus, and disabled states (100% of sampled primary buttons meet WCAG 2.1 AA contrast for text against fill in audit).
- **SC-002**: 100% of sampled /profile views across supported locales show zero raw i18n key strings, and test users locate the four password fields and complete a password change without confusion on first attempt in 9 of 10 trials.
- **SC-003**: 100% of sampled church detail views show separated parent metadata (zero concatenated name+code instances) and full-width tables with balanced columns on desktop and tablet.
- **SC-004**: Users can scan and locate a named member in the /members directory in under 30 seconds on desktop and under 45 seconds on mobile in usability spot-checks, with zero horizontal scrolling at 375px, 768px, and 1920px.
- **SC-005**: 9 of 10 test administrators identify the correct create/invite admin action on /admins without guidance and correctly describe what it does before confirming.
- **SC-006**: A full route walk (all routed pages × 3 viewports × all supported locales) records zero raw-key leaks, zero contrast failures below WCAG 2.1 AA on text/buttons, zero concatenated label-value pairs, and zero horizontal-overflow pages.
- **SC-007**: All remediation changes ship with passing automated visual/layout, contrast, locale, and responsive checks retained as reviewable artifacts, and with routes, workflows, API behavior, and data-testid hooks unchanged (zero regressions in existing journey tests).

## Assumptions

- Existing routes, navigation structure, API contracts, RBAC/authorization behavior, and data-testid/layout hooks stay unchanged; this effort is visual polish and information architecture only.
- Supported locales are those already bundled in src/web/; missing translations fall back to translated English text rather than raw keys.
- WCAG 2.1 AA is the contrast and focus-visibility standard per project constitution; brand/blue fills stay within the existing palette, adjusted only as needed for contrast.
- Viewport bar is 1920px desktop, 768px tablet, 375px mobile, plus 200%-zoom spot checks; zero horizontal overflow and no clipped controls at each width.
- Password rules, strength requirements, and step-up authentication behavior are unchanged; only grouping, grid, spacing, and icon alignment change.
- Admin create/invite still calls the existing provisioning API and authorization path; only CTA clarity and dialog/drawer copy and layout change.
- Parallel execution uses disjoint file ownership per worker (no two workers edit the same file at the same time, max 10 concurrent workers per constitution) and merges into one conflict-free result.
