# Feature Specification: Web UI Styling System Migration to Tailwind CSS

**Feature Branch**: `014-web-tailwind-migration`

**Created**: 2026-12-05

**Status**: Draft

**Input**: User description: "Migrate the entire src/web/ frontend application from Bootstrap and App.css to Tailwind CSS while preserving existing user workflows, routing, and API behavior."

## Scope Context

The web application currently draws its visual styling from two layers: a third-party
component stylesheet (Bootstrap 4.6.2) and a project-owned stylesheet (`src/App.css`,
~3,000 lines, ~343 custom classes) plus a small global stylesheet (`src/index.css`). The
application has 22 page components across 27 route entries, 6 layout/framework components
plus 9 shared components, 70 non-test source files, ~1,000 class-name usages, and 7
supported interface locales.

The project constitution mandates Tailwind CSS for `src/web/`. Two time-bound
exceptions currently waive that mandate (`CE-011-01`, `CE-013-01`); this feature is the
remediation that closes them. Requirements below describe observable outcomes only.

### Design reference

The migration also adopts a new visual direction supplied as design references in
`reference/`:

| Reference | Covers |
|---|---|
| `reference/001.jpeg` | Signed-in dashboard: navigation surface, top bar, KPI cards, data table, content composition |
| `reference/002.jpeg` | Mobile composition: branded header, prominent primary action, quick-action grid, bottom tab treatment |
| `reference/003.jpeg` | Sign-in: split-screen branded panel, credential card, form styling and helper links |

The references define the target visual language: a deep navy navigation surface with a
bright cyan active state, a light airy content background, white rounded cards with subtle
borders, prominent numeric summaries, pill-shaped status badges, generous spacing, and a
strong typographic hierarchy. They are illustrative of style and layout patterns, not a
feature catalogue: the references' extra metrics, charts, and destinations are not being
introduced. The existing dashboard content is restyled as reference-style KPI cards only.

## Clarifications

### Session 2026-12-05

- Q: When the migration encounters an area that is currently visually inconsistent or looks like a defect, should the new styling reproduce it exactly or correct it? → A: Correct all visual inconsistencies found during the migration.
- Q: How should the new styling reach users — one coordinated release or progressive route-by-route switching? → A: One coordinated release; the whole application switches at once, old styling removed in the same release, revertible as one unit. The supplied design references define the target visual direction.
- Q: Should the feature adopt only the reference visual style, or also rebrand the product and add the reference's extra destinations? → A: Visual style only; keep the current product name, logo, navigation destinations, and screen content.
- Q: The dashboard reference shows a trend chart and differently named summary metrics — should this feature build the chart and change the metrics? → A: Restyle the existing dashboard only; keep the current five summary metrics, present them as reference-style KPI cards, and add no chart or new data requests.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Sign-in and account-access journeys keep the same flow and behavior (Priority: P1)

A person who is not yet signed in visits the application, signs in, recovers or resets a
password, completes a forced first-login password change, or completes required profile
onboarding. Every screen, message, and control on this path renders correctly with a
consistent treatment and behaves as it did before the styling migration.

**Why this priority**: This is the entry gate for every user. A styling defect here stops
all access to the product, so it is the first slice that must be independently demonstrable.

**Independent Test**: Complete sign-in, failed sign-in, forgot-password, reset-password,
first-login rotation, and onboarding flows end-to-end in a browser at desktop, tablet, and
mobile widths and confirm identical behavior, messaging, and visual structure.

**Acceptance Scenarios**:

1. **Given** a signed-out visitor, **When** they open the sign-in screen at 1920px, 768px,
   and 375px widths, **Then** the form, labels, helpers, primary/secondary actions, password
   visibility toggle, and language switcher are fully styled, legible, and keyboard-operable.
2. **Given** a signed-out visitor, **When** they submit invalid credentials, **Then** the
   inline and page-level error presentation, including lockout or rate-limit messaging, is
   visually consistent and announced to assistive technology as it was before the migration.
3. **Given** a user whose password must change at first login, **When** they complete the
   rotation flow, **Then** validation feedback, strength/requirements guidance, and success
   confirmation render correctly and the user proceeds to the same destination as before.
4. **Given** a user with incomplete required profile data, **When** they complete onboarding,
   **Then** step progression, field validation, and the final state are presented identically.
5. **Given** a user who requests a password reset, **When** the reset link is opened,
   **Then** the reset screen presents the same fields, rules, and outcomes as before.

---

### User Story 2 - Authenticated navigation and application shell remain intact (Priority: P1)

A signed-in user works inside the main application shell: sidebar navigation, header,
global search, notifications indicator, role-based menu items, and responsive collapse on
smaller screens.

**Why this priority**: Every protected journey depends on the shell. If navigation or
layout breaks, all downstream pages are unusable regardless of their own styling.

**Independent Test**: Sign in with roles that produce different menu sets, navigate every
menu entry, collapse/expand the shell at each supported breakpoint, and use global search
from the header without leaving the page.

**Acceptance Scenarios**:

1. **Given** an authenticated user, **When** the shell loads, **Then** sidebar, header, and
   content regions occupy the same visual structure and proportions as before the migration.
2. **Given** an authenticated user at 375px width, **When** they open and close navigation,
   **Then** the menu overlays without obscuring unreachable controls, body scroll locking
   behaves as before, and focus returns to the trigger.
3. **Given** a user with a restricted role, **When** the shell renders, **Then** the same
   menu items are shown or hidden as before and no previously hidden item becomes reachable.
4. **Given** an authenticated user, **When** they use global search, **Then** suggestions,
   empty results, loading, and error states appear in the same positions with the same
   keyboard interactions (arrow keys, Enter, Escape).
5. **Given** any route change, **When** the new page renders, **Then** the active navigation
   item, page title area, and breadcrumb/heading treatment remain visually distinct.

---

### User Story 3 - Member, leadership, and church management screens keep their workflows (Priority: P2)

Administrators and church leaders view lists, filter and paginate tables, open person and
church details, create or edit records in dialogs, and see church-scope restrictions
communicated in the interface.

**Why this priority**: These screens carry the highest volume of daily operational work and
the most complex UI states (tables, dialogs, filters, empty/error states).

**Independent Test**: For each management screen, exercise list → filter → paginate →
open detail → create/edit dialog → validation error → success, at three viewport widths,
and confirm identical content, ordering, and outcomes.

**Acceptance Scenarios**:

1. **Given** a member list with many records, **When** the user filters, sorts, and pages,
   **Then** row density, column alignment, sticky headers, truncation, and horizontal
   overflow on narrow screens keep the same usable behavior with a unified table treatment.
2. **Given** a create/edit dialog, **When** it opens, **Then** overlay, focus trap,
   Escape-to-close, field grouping, required-field markers, inline validation, and
   primary/secondary actions are presented with the same unified dialog and form treatment
   and behave as before.
3. **Given** a user outside a church's authorized scope, **When** a scoped screen loads,
   **Then** scope warnings, disabled actions, and alternative messaging remain visible and
   equally prominent.
4. **Given** a screen with no records, a failed request, or a slow request, **When** it
   renders, **Then** empty, error, and loading/skeleton states are visually distinct and
   occupy stable layout space (no jump on data arrival).
5. **Given** a person or church detail page, **When** the user reviews summary cards,
   metadata, and related-record sections, **Then** hierarchy, labels, and values align and
   wrap consistently with other detail screens for long names and localized strings.

---

### User Story 4 - Finance, communications, and project screens preserve their presentation (Priority: P3)

Users review contributions and financial summaries, manage announcements, read and clear
notifications, track projects, and review global search results, including monetary
formatting and confirmation dialogs.

**Why this priority**: Lower interaction complexity than core management screens, but these
views carry formatted numeric data and asynchronous feedback that are easy to regress.

**Independent Test**: Visit each screen with representative data, switch locale and
currency formatting, trigger a confirmation and a success/error toast, and compare against
recorded pre-migration reference captures.

**Acceptance Scenarios**:

1. **Given** contribution data, **When** summaries and tables render, **Then** currency,
   grouping, totals emphasis, and alignment are presented identically.
2. **Given** an announcement list, **When** the user reads or composes an announcement,
   **Then** long-body text, metadata, and empty states are presented as before.
3. **Given** a destructive action, **When** the confirmation prompt appears, **Then** it is
   layered above all other content, readable, keyboard-dismissible, and visually consistent.
4. **Given** a completed or failed action, **When** the toast appears, **Then** it does not
   cover primary controls at any supported width and matches the established visual language.
5. **Given** the notification center, **When** items are unread/read or the list is empty,
   **Then** visual emphasis and counts remain distinguishable without relying on color alone.
6. **Given** a global search query, **When** `/search` renders results, **Then** matched
   church cards, the query echo, and loading/empty/error states use the same card, badge,
   and spacing treatment as the rest of the application, and opening a result follows the
   same destination as before.

---

### User Story 5 - Settings, profile, and governance screens keep administrative clarity (Priority: P3)

Administrators manage settings, role/permission governance, account credentials, and their
own profile, including security-sensitive confirmations and credential reveal.

**Why this priority**: Lower traffic but higher consequence; visual ambiguity in governance
or credential screens creates security-adjacent mistakes.

**Independent Test**: Open each settings/profile/governance screen with representative
permissions, change a preference, reveal a generated credential, and confirm identical
labels, warnings, and outcomes.

**Acceptance Scenarios**:

1. **Given** an administrative user, **When** settings and governance tables render,
   **Then** grouped sections, permission indicators, and action affordances follow the
   unified presentation and are not visually conflated.
2. **Given** a credential reveal interaction, **When** the user shows/hides it, **Then** the
   concealed/revealed states are unmistakable, the same copy is used, and no styling change
   causes the secret to be exposed by default or left visible after the control is closed.
3. **Given** a profile form, **When** the user edits and saves, **Then** field grouping,
   inline validation, save/cancel affordances, and success/failure feedback are unchanged.
4. **Given** a security gate that blocks or redirects a user, **When** it renders, **Then**
   its message, emphasis, and available actions are presented exactly as before.

---

### Edge Cases

- **Long localized strings**: the longest translations in all 7 supported locales must not
  clip, overlap controls, or hide actions at 375px, nor break table columns.
- **Long entity names**: organization, person, and role names at realistic maximum lengths
  must wrap or truncate without changing row height expectations or hiding actions.
- **Very small and very large viewports**: 375px, 768px, 1920px, and 200% zoom/text-only
  zoom must preserve reachability of every control.
- **Reduced motion**: users who request reduced motion must not receive transitions or
  animations that were previously suppressed or that trigger discomfort.
- **Focus visibility**: every interactive element must retain a visible focus indicator at
  WCAG AA contrast, including custom controls (combobox, credential reveal, dialogs).
- **Overlay stacking**: toasts and confirmation prompts must never be trapped behind modals
  or the mobile navigation overlay.
- **Slow/failed requests**: loading skeletons and error states must not cause layout shift
  when data resolves, and must remain readable at all breakpoints.
- **Visual baselines**: automated visual comparisons will intentionally differ from the
  pre-migration baseline; every intentional visual change must be documented with
  before/after evidence, and an unexplained difference is a defect, not an accepted change.
- **Unstyled fallback**: if any screen is missed, it must fail visibly in review rather than
  silently ship with missing layout; the release must not expose a partly styled route.
- **Reference vs product mismatch**: the references show destinations and analytics that the
  current product does not have; those must not appear as dead navigation items, disabled
  teases, or placeholder screens.
- **Mobile reference pattern**: patterns shown only in the mobile reference (bottom tabs,
  floating primary action) must be applied only where they map onto an existing web
  workflow, without adding or hiding capabilities.
- **Print/browser find-in-page**: document structure must remain readable when printing and
  text remain findable (no text rendered as images or hidden behind styling only).

## Requirements *(mandatory)*

### Functional Requirements

**Behavior preservation**

- **FR-001**: Every existing route path, redirect, and access guard MUST behave exactly as
  before, including unauthenticated redirects, forced password-change redirects, onboarding
  redirects, and permission-denied destinations.
- **FR-002**: All data interactions MUST be unchanged: the same endpoints, request payloads,
  query parameters, headers, authorization handling, caching behavior, and error handling.
  The migration MUST NOT add, remove, or reorder network requests.
- **FR-003**: All form behavior MUST be preserved: validation rules and messages, submit
  disabling during submission, dirty/cancel behavior, and success/error outcomes.
- **FR-004**: All user-visible copy, translation keys, pluralization, and locale switching
  MUST remain available and render in all 7 supported locales.

**Design reference adoption**

- **FR-005**: Every route and shared component in `src/web/` MUST render fully styled, with
  no unstyled, partially styled, or misaligned region, at 375px, 768px, and 1920px widths.
- **FR-006**: The interface MUST adopt the reference visual language: deep navy navigation
  surface with a bright cyan active state and hover treatment, light neutral content
  background, white card surfaces with subtle borders and rounded corners, generous and
  consistent spacing, a clear typographic hierarchy, and restrained elevation.
- **FR-007**: Primary actions MUST be visually dominant and consistent: a single
  high-emphasis accent treatment for the main action on a screen, clearly secondary
  treatment for everything else, and compact icon-plus-label affordances in navigation and
  quick actions.
- **FR-008**: Sign-in and account-access screens MUST follow the referenced split
  composition — a branded panel carrying product identity and supportive messaging alongside
  a credential card — collapsing to a single readable column at narrow widths.
- **FR-009**: The signed-in shell MUST follow the referenced composition: sidebar navigation
  with icon-and-label items and one unmistakable active item, a top bar carrying context
  selector, search, account and notification affordances, and a card-based content area.
- **FR-010**: Summary and status presentation MUST follow the reference: prominent numeric
  or KPI summaries grouped in cards, and status communicated with labeled pill badges whose
  text remains readable without relying on color alone. On the dashboard, the existing five
  summary metrics MUST be presented in this KPI-card style; no trend chart, additional
  metric, or new data request is introduced.
- **FR-011**: Data-heavy views MUST follow the reference table treatment: a clear header row,
  comfortable row rhythm, aligned columns, avatar/initial treatment where the current product
  already shows a person, and horizontal containment on narrow screens.
- **FR-012**: Comparable elements of the same purpose (buttons, fields, alerts, table
  headers, cards, dialogs) MUST use one consistent treatment across all screens. Every
  inconsistency discovered during the migration MUST be corrected rather than reproduced,
  and MUST NOT alter workflow, information hierarchy, content, or which actions are available.
- **FR-013**: Every corrected visual inconsistency MUST be recorded with its screen, the
  before/after evidence, and the unified treatment applied.
- **FR-014**: Product identity and existing content MUST be preserved: the current product
  name, logo, navigation destinations, page titles, section labels, and existing screen
  content remain unchanged. The references' extra destinations (for example attendance,
  events, voting, reports) MUST NOT be added as navigation items, teased, or rendered as
  inactive placeholders.
- **FR-015**: All component states MUST be presented consistently with the new visual
  language: default, hover, active, focus-visible, selected/current, disabled, loading,
  empty, validation-error, and success.
- **FR-016**: Responsive behavior MUST be preserved: shell collapse and overlay, table
  overflow/scroll, form column reflow, and dialog sizing at each supported breakpoint.
- **FR-017**: Asynchronous feedback surfaces (transient notifications, confirmation prompts,
  skeletons, progress indicators) MUST keep their behavior, placement, stacking, and be
  restyled to match the reference visual language.

**Accessibility and internationalization**

- **FR-018**: The interface MUST continue to meet **WCAG 2.1 AA**, including semantic
  structure, programmatic labels, color contrast, visible focus indicators, and
  non-color-only communication of status.
- **FR-019**: Keyboard and assistive-technology behavior MUST be preserved: tab order,
  focus trapping and restoration in dialogs, Escape-to-close, arrow-key navigation in
  composite controls, and live-region announcements for asynchronous updates.
- **FR-020**: All supported locales MUST render without clipping, overlap, or hidden actions
  at the smallest supported viewport.

**Interface contracts and quality**

- **FR-021**: Test-facing and automation-facing hooks MUST be preserved or explicitly and
  consistently re-expressed: existing test identifiers, accessible names/roles, and text
  anchors used by automated journeys MUST keep working, or every affected test MUST be
  updated in the same change with equivalent behavioral assertions.
- **FR-022**: The legacy styling dependency and legacy project stylesheet MUST no longer be
  loaded or required by any screen; no route may depend on leftover legacy styles.
- **FR-023**: The shipped presentation payload MUST decrease meaningfully when compared with
  the current combined styling payload, and unused styles MUST NOT ship.
- **FR-024**: The existing content-security posture MUST NOT be weakened to accommodate the
  new styling approach (no new external style origins, no new inline-style requirements
  beyond what is already permitted).
- **FR-025**: Existing automated verification MUST remain at least as strong: unit,
  component, and end-to-end suites MUST pass without removing or weakening assertions;
  presentational-class assertions MAY be replaced only by equivalent behavioral or
  accessible-role assertions.
- **FR-026**: Visual comparison baselines for critical journeys and key UI states MUST be
  regenerated, reviewed, and approved as part of this feature, and the approved set MUST
  cover the sign-in, shell, dashboard, management, and settings/governance journeys.
- **FR-027**: This change MUST be revertible as one coordinated unit without data migration,
  and reverting MUST restore the previous appearance and behavior.
- **FR-028**: Completion MUST close governance exceptions `CE-011-01` and `CE-013-01` and
  record that the web presentation layer now complies with the constitution's stack rule.

### Key Entities *(include if feature involves data)*

- **UI Surface**: A routed page or shared component that users see and interact with. Each
  surface has a route/entry point, states, interactions, and a required visual baseline.
- **Design Reference**: A supplied target image (`reference/001.jpeg`, `002.jpeg`,
  `003.jpeg`) that defines palette, typography, spacing, layout patterns, and component
  treatments. Authoritative for appearance; not a source of new scope.
- **Visual Language Element**: A reusable presentation decision named by the references —
  navigation surface, accent and primary action, card surface, summary card, status badge,
  table treatment, auth split panel — each of which must appear consistently everywhere it
  applies.
- **Design Token Set**: The named visual decisions (colors and their semantic roles,
  spacing, type scale, radii, elevation) that must be expressed once and reused everywhere.
- **Interaction State**: A named condition of a surface (default, hover, focus, active,
  disabled, loading, empty, error, success) that must remain visually distinct.
- **Visual Baseline**: An approved reference capture of a critical journey or key state used
  to detect unintended visual drift.
- **Locale Bundle**: The translated content for one supported language, used to verify text
  expansion and clipping behavior.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% of routes and shared components render with no unstyled or broken-layout
  regions across Chrome, Firefox, Safari, and Edge at 375px, 768px, and 1920px.
- **SC-002**: 100% of the existing unit/component test suite and 100% of the in-scope
  critical-journey end-to-end suite pass on all four browsers, with no skipped or disabled
  tests introduced.
- **SC-003**: Zero new critical or serious accessibility violations in automated checks, and
  100% of previously passing accessibility journeys continue to pass.
- **SC-004**: Shipped presentation payload is reduced by at least 50% versus the current
  combined styling payload, measured on the production build.
- **SC-005**: The dashboard reaches its primary content within 2.5 seconds on a simulated
  fast 3G/4G connection, with cumulative layout shift not exceeding 0.1.
- **SC-006**: All 7 locales render every critical journey without clipped, overlapping, or
  hidden text or controls at 375px.
- **SC-007**: 100% of approved visual baselines for critical journeys and key states match
  the final implementation; every intentional visual change is documented with before/after
  evidence, and no undocumented visual difference remains at release.
- **SC-008**: Zero user-visible behavior deltas: navigation destinations, form outcomes,
  authorization decisions, and error/success messaging are identical to the pre-migration
  reference journey matrix.
- **SC-009**: Users complete the sign-in and member-creation journeys in the same or less
  time than the pre-migration baseline in usability walkthroughs, with no increase in
  mis-clicks on primary actions.
- **SC-010**: The migration introduces zero additional runtime styling dependencies beyond
  the single approved styling system.
- **SC-011**: Comparable elements of the same purpose (buttons, fields, alerts, table
  headers, cards, dialogs) present one consistent treatment on every screen, verified by a
  documented consistency audit with zero unjustified exceptions.
- **SC-012**: A design review against `reference/001.jpeg`–`006.jpeg`
  finds every mandated visual element (navigation surface, accent and primary actions, card
  surfaces, summary cards, status badges, table treatment, auth split layout) faithfully
  adopted, with zero unresolved review findings.
- **SC-013**: The interface is recognizably the same product in a new visual language: all
  existing navigation destinations, labels, and screen content remain present, verifiable by
  an inventory comparison showing zero removed destinations or content areas.
- **SC-014**: Users complete the sign-in, dashboard, and member-management journeys on the
  new design without any increase in task errors versus the pre-migration baseline in
  usability walkthroughs.

### Review Protocol (SC-009, SC-012, SC-013, SC-014)

Ambiguous review terms are operationalized as follows so the outcome is reproducible
(analysis finding A1):

- **Usability walkthroughs (SC-009, SC-014)**: 5 participants per journey, recruited from
  existing church administrators who represent the roles that use the screen. Each participant
  completes the same scripted journey on the pre-migration build and the new build at 1920px
  and 375px, think-aloud, without coaching. Pass = median completion time no greater than the
  baseline median, zero new task errors, and no increase in mis-clicks on primary actions.
  Results, per-participant timings, and the script are recorded in
  `evidence/usability.md`.
- **Design review (SC-012)**: two reviewers (one design, one frontend) score every mandated
  element in `data-model.md` §3 against `reference/001.jpeg`–`006.jpeg`. Pass = zero
  unresolved findings; each accepted deviation is recorded with rationale in
  `evidence/corrections.md`.
- **Consistency audit (SC-011)**: one reviewer checks every element category listed in
  `data-model.md` §3 on every converted surface. Pass = zero unjustified exceptions, recorded
  in `evidence/consistency-audit.md`.
- **Inventory comparison (SC-013)**: the pre-migration route/menu/label inventory (T094) is
  diffed against the post-migration capture (T102). Pass = zero removed destinations, labels,
  or content areas.

## Assumptions

- **Parity target**: Workflow, routing, data behavior, information architecture, existing
  navigation destinations, and all interactive outcomes stay identical. Appearance changes
  to the direction defined by the design references, using the reference palette,
  typography, spacing, and component treatments. The dashboard is restyled only: it keeps
  its current five summary metrics and adds no chart, no new metrics, and no new data
  requests. No new product capability is introduced.
- **No dark theme toggle**: The reference's navy navigation surface is part of the standard
  light interface; a user-selectable dark theme is not in scope.
- **Scope boundary**: Only `src/web/` presentation changes. Routing, state management,
  API/service code, backend services, and the mobile application are out of scope.
- **Third-party feedback libraries**: The existing transient-notification and confirmation
  libraries are retained for behavior parity and restyled to match the reference visual
  language (accent, surface, typography, radius) rather than replaced.
- **Supported browsers**: Latest versions of Chrome, Firefox, Safari, and Edge, consistent
  with current project standards.
- **Test tooling**: Existing unit, component, and end-to-end testing tools remain in use;
  the approved styling system is the only addition to the build.
- **Baseline approval**: Regenerating visual baselines is an expected, reviewable part of
  the migration and is approved as part of release-gate verification.
- **Design ownership**: The supplied design references are authoritative for visual
  direction (palette, typography, spacing, surfaces, component shape). Existing product
  content, labels, navigation destinations, and workflows remain authoritative for what the
  interface contains.
- **Governance**: Closing `CE-011-01` and `CE-013-01` is in scope and expected at completion.
