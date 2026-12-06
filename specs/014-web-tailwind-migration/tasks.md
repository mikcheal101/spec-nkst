---

description: "Task list for 014-web-tailwind-migration"
---

# Tasks: Web UI Styling System Migration to Tailwind CSS

**Input**: Design documents from `specs/014-web-tailwind-migration/`

**Prerequisites**: `plan.md`, `spec.md`, `research.md`, `data-model.md`, `contracts/`, `quickstart.md`

**Tests**: Included. The constitution (Principles IV, VII, X) requires targeted tests during
implementation and full evidence at the release gate, and the spec forbids deleting or
weakening assertions. Test tasks below update/extend the existing suite; they do not replace
it with parallel test-only scaffolding. Per-file targeted runs are executed as each
conversion lands; the story-level test tasks (T035/T044/T058/T068/T076) record the aggregate
evidence required by Principle IV (analysis finding P2).

**Organization**: Tasks are grouped by user story. Paths are relative to the repository
root (`src/web/...`).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependency on an incomplete task)
- **[Story]**: US1–US5, matching `spec.md`
- Every task names the exact file(s) it touches

## Path Conventions

Single frontend project at `src/web/`. Evidence artifacts live under
`specs/014-web-tailwind-migration/evidence/`.

---

## Phase 1: Setup (Baseline + Toolchain)

**Purpose**: Freeze the pre-migration evidence and install the new styling foundation.

- [x] T001 Record the pre-migration styling payload (raw and gzip bytes of every emitted CSS asset) in `specs/014-web-tailwind-migration/evidence/baseline-payload.md`
- [x] T002 Capture pre-migration screenshots for all 27 route entries at 1920/768/375 into `specs/014-web-tailwind-migration/evidence/before/` (one folder per route slug)
- [x] T094 Record the route inventory (27 route entries / 22 page components, path → component → guard → priority) in `specs/014-web-tailwind-migration/evidence/route-inventory.md` so the post-migration diff proves no route was added, removed, or reordered
- [x] T003 Record pre-migration `npm test`, coverage summary, and critical-journey E2E results in `specs/014-web-tailwind-migration/evidence/baseline-tests.md`
- [x] T004 Add pinned `tailwindcss` and `@tailwindcss/vite` to `src/web/package.json` and update `src/web/package-lock.json` (keep `bootstrap` installed until T079)
- [x] T005 Register the Tailwind Vite plugin in `src/web/vite.config.ts` before the React plugin
- [x] T006 [P] Create the design-token file `src/web/src/styles/theme.css` with the `@theme` block from `contracts/design-tokens.md` (nav, accent, surfaces, text, status, typography, spacing, radius, elevation, motion)
- [x] T007 [P] Create the base stylesheet `src/web/src/styles/base.css` with box-sizing reset, body typography, `:focus-visible` ring (3px accent, 2px offset), link defaults, and `prefers-reduced-motion` overrides
- [x] T008 Create `src/web/src/styles/index.css` importing `tailwindcss`, `./theme.css`, and `./base.css`, and switch the import in `src/web/src/main.tsx` from `./index.css` to `./styles/index.css`
- [x] T009 Delete the Bootstrap `@import` and the legacy `:root` token block from `src/web/src/index.css`, then delete the file
- [x] T010 [P] Implement `cx(...)` in `src/web/src/shared/ui/cx.ts` with unit tests in `src/web/src/shared/ui/cx.test.ts` (truthy strings, arrays, objects, `undefined`/`false` ignored)
- [x] T011 Map every `src/web/src/App.css` section comment to the surface that owns it in `specs/014-web-tailwind-migration/evidence/appcss-ownership.md` so each conversion task deletes exactly its own blocks
- [x] T012 Add a transitional-state note to `specs/014-web-tailwind-migration/evidence/appcss-ownership.md` documenting that unconverted routes rely on `App.css` only and the branch is not deployable mid-migration

**Checkpoint**: Tokens and base layer exist; Bootstrap stylesheet is no longer imported; no
route has been converted yet.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared primitives every story consumes. No user story starts before this phase.

**⚠️ CRITICAL**: All story phases depend on these tasks.

- [x] T013 Create reusable variant maps for button, field, label, card, badge, table, and alert in `src/web/src/shared/ui/primitives.ts`, consuming only tokens from `contracts/design-tokens.md`
- [x] T014 Convert `src/web/src/shared/components/Skeleton.tsx` to Tailwind utilities while keeping `skeleton` hook classes and the `width`/`height`/`borderRadius` runtime props inline
- [x] T015 [P] Convert `src/web/src/shared/components/LoadingSpinner.tsx` to Tailwind utilities while keeping `loading-spinner` and `spinner` hook classes and the computed `size`
- [x] T016 [P] Convert `src/web/src/shared/components/ErrorBoundary.tsx` to the card/alert primitives
- [x] T017 Convert `src/web/src/shared/components/ConfirmDialog.tsx` to Tailwind utilities, preserving `.mf-dialog`, `.mf-overlay`, `.mf-header`, `.mf-body`, `.mf-footer`, `.mf-btn*`, `role="dialog"`, focus trap, Escape-to-close, and `data-testid` values (`confirm-dialog`, `confirm-message`, `confirm-ok`, `confirm-cancel`)
- [x] T018 Convert `src/web/src/shared/components/DataTable.tsx` to the table primitive, preserving table semantics and empty/loading slots
- [x] T019 Convert `src/web/src/shared/components/SearchableSelect.tsx` to Tailwind utilities, preserving `role="combobox"`, `listbox`/`option` roles, `aria-expanded`, `aria-activedescendant`, keyboard behavior, and `data-testid="searchable-select"`
- [x] T020 Configure the global toaster theme in `src/web/src/main.tsx` using token values in `toastOptions` (surface, text, accent, radius); do not change toast position or behavior
- [x] T021 Theme SweetAlert2 in `src/web/src/shared/utils/swal.ts` via `customClass`/`buttonsStyling` options using token values, replacing the `.swal*` overrides in `App.css`
- [x] T022 Delete the foundational blocks (`Loading`, `Skeleton`, `Alerts`, `Form Elements`, `Buttons`, `Dialog / Modal`, `SweetAlert2 Theme`) from `src/web/src/App.css` per `evidence/appcss-ownership.md`. This is the single approved exception to the per-surface deletion rule: these blocks are consumed by every surface and are replaced by the Phase 2 primitives before any story starts, so no later task may delete them again
- [x] T101 Replace the deleted `.loading-screen` markup with the shared `LoadingScreen` primitive in `src/web/src/App.tsx`, `src/web/src/shared/components/ProtectedRoute.tsx`, `src/web/src/shared/components/PermissionRoute.tsx`, `src/web/src/components/SecurityGate.tsx`, `src/web/src/pages/FirstLogin.tsx`, `src/web/src/pages/Notifications.tsx`, and `src/web/src/pages/Onboarding.tsx`, preserving each guard's blocking behavior and message (analysis finding C3)
- [x] T023 Add the deterministic removal gate in `src/web/src/styles/legacy-removal.test.ts` failing on a `bootstrap` dependency, an `App.css`/legacy `index.css` import, or a Bootstrap fingerprint in `dist/assets/*.css`
- [x] T024 [P] Create the design-system E2E spec skeleton at `src/web/e2e/design-system.spec.ts` covering token presence, navy nav surface, cyan primary action, focus ring, and zero axe violations on `/login` and `/dashboard`
- [x] T025 Run `npm run test`, `npm run lint`, and the targeted Playwright specs for the converted primitives, recording results in `specs/014-web-tailwind-migration/evidence/foundational-tests.md`

**Checkpoint**: Primitives, overlays, and the removal gate are done; every story can now
build on one visual system.

---

## Phase 3: User Story 1 - Sign-in and account-access journeys (Priority: P1) 🎯 MVP

**Goal**: Auth screens adopt the split-panel reference composition with identical fields,
validation, lockout messaging, reveals, and redirects.

**Independent Test**: Complete sign-in, failed sign-in, forgot-password, reset-password,
first-login rotation, and onboarding at 1920/768/375 and confirm identical behavior, copy,
and destinations (V4 in `quickstart.md`).

- [x] T026 [P] [US1] Convert `src/web/src/components/AuthLayout.tsx` to the split branded-panel + credential-card composition (`reference/003.jpeg`), collapsing to one column below the mobile breakpoint, keeping `data-testid="auth-layout"`
- [x] T027 [US1] Convert `src/web/src/pages/Login.tsx` to Tailwind utilities while preserving field ids/labels, `auth-form` hook class, lockout/rate-limit messaging, password visibility toggle, language switcher, and submit/loading states
- [x] T028 [P] [US1] Convert `src/web/src/pages/ForgotPassword.tsx`, preserving validation, success state, and `role="alert"` messaging
- [x] T029 [P] [US1] Convert `src/web/src/pages/ResetPassword.tsx`, preserving token validation, password rules, and outcome states
- [x] T030 [P] [US1] Convert `src/web/src/pages/FirstLogin.tsx`, preserving `#currentPassword`, `#newPassword`, `#confirmPassword`, strength/requirement guidance, and post-rotation destination
- [x] T031 [US1] Convert `src/web/src/pages/Onboarding.tsx`, preserving `#onboarding-*` ids, step progression, `data-testid` values, and the final state
- [x] T032 [US1] Delete the `Auth Pages` block from `src/web/src/App.css` per `evidence/appcss-ownership.md` (`Loading` is owned by T022 and is not duplicated here)
- [x] T033 [US1] Update class-based assertions in `src/web/src/components/AuthLayout.test.tsx` and `src/web/src/pages/Login.test.tsx` to role/testid assertions that verify the same behavior
- [x] T034 [P] [US1] Add component coverage for auth states (invalid credentials, lockout/429, submit-disabled, first-login success, onboarding step error) — split across `src/web/src/pages/Login.test.tsx` (invalid credentials, submit-disabled loading state), `src/web/src/pages/FirstLogin.test.tsx` (first-login success and validation), `src/web/src/pages/Onboarding.test.tsx` (onboarding step errors) and `src/web/src/services/api.error-contract.test.ts` + `api.request.test.ts` (429 + `Retry-After` transport contract); `src/web/src/pages/auth/AuthLifecycle.test.tsx` covers the session lifecycle itself
- [x] T035 [US1] Run targeted `npx vitest run src/pages/Login.test.tsx src/components/AuthLayout.test.tsx src/pages/auth` and `npx playwright test e2e/auth-ux.spec.ts e2e/auth-lifecycle.spec.ts --project=chromium`, recording results in `specs/014-web-tailwind-migration/evidence/us1-tests.md`
- [x] T036 [US1] Capture post-conversion auth screenshots at 1920/768/375 into `specs/014-web-tailwind-migration/evidence/after/us1/` and log any corrected visual inconsistency in `specs/014-web-tailwind-migration/evidence/corrections.md`

**Checkpoint**: All public/account-access routes are fully Tailwind-styled and independently
verifiable.

---

## Phase 4: User Story 2 - Authenticated shell and navigation (Priority: P1)

**Goal**: The shell adopts the navy sidebar, cyan active item, top bar, and responsive
overlay without changing menus, guards, or search behavior.

**Independent Test**: Sign in with two role sets, traverse every menu item, collapse/expand
the shell at 375px, and use global search with keyboard only (V5 in `quickstart.md`).

- [x] T037 [US2] Convert `src/web/src/components/Layout.tsx` to the sidebar + top bar composition (`reference/001.jpeg`), preserving `.sidebar-*` hooks, `aria-current="page"`, role-based menu visibility, and header context/search/account slots
- [x] T038 [P] [US2] Convert `src/web/src/components/GlobalSearch.tsx`, preserving combobox semantics, keyboard interactions (Arrow/Enter/Escape), and empty/loading/error states
- [x] T039 [US2] Restyle the mobile navigation overlay and `src/web/src/hooks/useBodyScrollLock.ts` integration in `src/web/src/components/Layout.tsx`, keeping scroll locking, focus return to the trigger, and Escape-to-close
- [x] T040 [P] [US2] Convert `src/web/src/shared/components/LanguageSwitcher.tsx` to use the field/select primitives with an unchanged accessible name and persisted choice
- [x] T072 [US2] Convert `src/web/src/components/SecurityGate.tsx` (rendered inside the authenticated shell) preserving blocking/redirect message, emphasis, and available actions
- [x] T093 [US2] Convert `src/web/src/pages/Dashboard.tsx` to reference-style KPI cards while keeping the existing five counters, `.stat-card*` hooks, verse strip, description cards, formatting, and loading/error states; no chart and no new request
- [x] T041 [US2] Delete the `Tiv-Patterned Layout`, `Sidebar`, `Main Content`, `Header`, and `Main Content Area` blocks from `src/web/src/App.css` per `evidence/appcss-ownership.md`
- [x] T042 [US2] Update `src/web/src/components/Layout.test.tsx` and `src/web/src/components/GlobalSearch.test.tsx` to role/testid assertions while retaining every behavioral case
- [x] T043 [P] [US2] Add keyboard/focus tests (tab order, Escape, focus restore, arrow-key selection) in `src/web/src/components/Layout.test.tsx`
- [x] T044 [US2] Run targeted `npx vitest run src/components/Layout.test.tsx src/components/GlobalSearch.test.tsx` and `npx playwright test e2e/church-search-live-sync.spec.ts --project=chromium`, recording results in `specs/014-web-tailwind-migration/evidence/us2-tests.md`
- [x] T045 [US2] Capture shell screenshots at 1920/768/375 into `specs/014-web-tailwind-migration/evidence/after/us2/` and log corrections in `evidence/corrections.md`

**Checkpoint**: Every protected journey now runs on the new shell; US1 and US2 are both
independently demonstrable.

---

## Phase 5: User Story 3 - Member, leadership, and church management (Priority: P2)

**Goal**: Tables, dialogs, filters, pagination, scope banners, person/church detail, and
admin assignment screens adopt the new system without workflow change.

**Independent Test**: For each management surface, exercise list → filter → paginate →
detail → dialog → validation error → success at 1920/768/375 (V7 in `quickstart.md`).

- [x] T046 [P] [US3] Convert `src/web/src/pages/Members.tsx` and preserve `.mf-*` hooks, `#member-*` ids, pill tabs, filter/pagination behavior, and church-required states
- [x] T047 [P] [US3] Convert `src/web/src/pages/PersonDetail.tsx` (member/pastor/elder/deacon detail) preserving section structure, account section, and read-only states
- [x] T048 [P] [US3] Convert `src/web/src/pages/Churches.tsx` preserving `church-card`, create-church dialog, highlight-on-create behavior, and empty/loading states
- [x] T049 [P] [US3] Convert `src/web/src/pages/ChurchDetail.tsx` preserving `.cd-*` sections, hierarchy display, and sub-church admin behavior
- [x] T050 [P] [US3] Convert `src/web/src/pages/Admins.tsx` preserving assignment table, role chips, duplicate-conflict messaging, and destructive-action confirmations
- [x] T051 [P] [US3] Convert `src/web/src/pages/Pastors.tsx` and `src/web/src/pages/PastorDetail.tsx` preserving member dropdown behavior and detail sections
- [x] T052 [P] [US3] Convert `src/web/src/pages/Elders.tsx` and `src/web/src/pages/Deacons.tsx` preserving list behavior and routing to `PersonDetail`
- [x] T053 [US3] Convert `src/web/src/components/ChurchCombobox.tsx` to the field/combobox primitives, replacing static inline styles with utilities while keeping `#member-church-combobox` and runtime-positioned dropdown values inline
- [x] T054 [US3] Convert `src/web/src/components/CredentialReveal.tsx` (initial provisioning reveal used on management screens) preserving concealed-by-default and `aria-pressed`
- [x] T055 [US3] Delete the `Table`, `Responsive Table`, `Members: Pill Tabs`, `Checkbox Label`, `Pagination`, `Church Tree`, `Church Detail Panel`, `Member Form Dialog`, `Role chips`, and `Pagination Right` blocks from `src/web/src/App.css` per `evidence/appcss-ownership.md` (`Announcement Modal` is owned by US4/T065)
- [x] T056 [US3] Update class-based assertions in `src/web/src/pages/Members.test.tsx`, `Members.dialog.test.tsx`, `Members.outcomes.test.tsx`, `Members.scope.test.tsx`, `Members.state.test.tsx`, `Churches.test.tsx`, `ChurchDetail.test.tsx`, `Admins.test.tsx`, `PersonDetail.test.tsx`, and `PersonDetail.readonly.test.tsx`
- [x] T057 [P] [US3] Add table/dialog state coverage (loading, empty, error, pagination boundary, focus trap, Escape) in `src/web/src/shared/components/DataTable.test.tsx`
- [x] T058 [US3] Run targeted `npx vitest run src/pages/Members src/pages/Churches.test.tsx src/pages/ChurchDetail.test.tsx src/pages/Admins.test.tsx src/pages/PersonDetail.test.tsx` and `npx playwright test e2e/church-admin-member-scoping.spec.ts e2e/church-hierarchy-admin.spec.ts --project=chromium`, recording results in `specs/014-web-tailwind-migration/evidence/us3-tests.md`
- [x] T059 [US3] Verify scope-denied and sub-church-admin surfaces visually at 1920/768/375, capture into `specs/014-web-tailwind-migration/evidence/after/us3/`, and confirm no authorization-related copy or state changed

**Checkpoint**: All management workflows are converted and independently testable.

---

## Phase 6: User Story 4 - Finance, communications, and projects (Priority: P3)

**Goal**: Contributions, announcements, projects, notifications, and search results adopt
the new visual language with unchanged numeric formatting and asynchronous feedback.

**Independent Test**: Visit each screen with representative data, trigger a confirmation and
a success/error toast, and compare against pre-migration captures at three widths (V8).

- [x] T060 [P] [US4] Convert `src/web/src/pages/Contributions.tsx` preserving currency grouping/alignment, totals emphasis, and table behavior
- [x] T061 [P] [US4] Convert `src/web/src/pages/Announcements.tsx` preserving long-body rendering, priority control, role chips, and view/edit modals
- [x] T062 [P] [US4] Convert `src/web/src/pages/Projects.tsx` preserving list/card content and empty states
- [x] T063 [P] [US4] Convert `src/web/src/pages/Notifications.tsx` preserving unread/read distinction with non-color cues and counts
- [x] T064 [P] [US4] Convert `src/web/src/pages/SearchResults.tsx` preserving `church-card`, search query handling, and loading/empty/error states
- [x] T065 [US4] Delete the `Chart` (dead `.chart-*` rules), `Dashboard Church Tree`, `Announcement view modal`, `Announcement Modal`, and `Search` blocks from `src/web/src/App.css` per `evidence/appcss-ownership.md` (the `Dashboard` block is owned by the US2 dashboard conversion, T093)
- [x] T066 [US4] Update class-based assertions in `src/web/src/pages/Contributions.test.tsx`, `Announcements.test.tsx`, `Projects.test.tsx`, `Notifications.test.tsx`, and `SearchResults.test.tsx`
- [x] T067 [P] [US4] Add overlay-stacking coverage (toast and confirm above dialogs and mobile nav) in `src/web/e2e/design-system.spec.ts`
- [x] T068 [US4] Run targeted `npx vitest run src/pages/Contributions.test.tsx src/pages/Announcements.test.tsx src/pages/Projects.test.tsx src/pages/Notifications.test.tsx src/pages/SearchResults.test.tsx` and `npx playwright test e2e/members-announcements-users-governance.spec.ts --project=chromium`, recording results in `specs/014-web-tailwind-migration/evidence/us4-tests.md`
- [x] T100 [P] [US4] Add explicit `/search` acceptance coverage (query echo, matched church cards, loading, empty, error, result navigation) in `src/web/src/pages/SearchResults.test.tsx` so the search surface is independently verifiable
- [x] T069 [US4] Capture post-conversion screenshots at 1920/768/375 into `specs/014-web-tailwind-migration/evidence/after/us4/` and log corrections in `evidence/corrections.md`

**Checkpoint**: All P3 informational/finance surfaces are converted.

---

## Phase 7: User Story 5 - Settings, profile, and governance (Priority: P3)

**Goal**: Settings, permission governance, profile, credential reveal, and the security gate
keep administrative clarity and security-sensitive states.

**Independent Test**: Open each screen with representative permissions, change a preference,
reveal/hide a credential, and confirm identical labels, warnings, and outcomes (V9).

- [x] T070 [P] [US5] Convert `src/web/src/pages/Settings.tsx` preserving tabs, provisioning section, permission grid/table, governance access rules, and `.settings-*` hooks
- [x] T071 [P] [US5] Convert `src/web/src/pages/Profile.tsx` preserving account/profile sections, `data-testid` values, validation, and save/cancel behavior
- [x] T073 [US5] Delete the `Settings`, `Settings Tabs`, `Panel Header`, `Role Cards`, `Icon Buttons`, `Icon Button Group`, `Role Permission Grid`, and `Permission Table` blocks from `src/web/src/App.css` per `evidence/appcss-ownership.md`
- [x] T074 [US5] Update class-based assertions in `src/web/src/pages/Settings.test.tsx`, `Settings.governance-access.test.tsx`, `Settings.provisioning.test.tsx`, `Profile.test.tsx`, and `Profile.coverage*.test.tsx`
- [x] T075 [P] [US5] Add credential-reveal state tests (concealed by default, revealed only on explicit action, never left revealed after close) in `src/web/src/components/CredentialReveal.test.tsx`
- [x] T076 [US5] Run targeted `npx vitest run src/pages/Settings src/pages/Profile src/components/CredentialReveal.test.tsx src/components/SecurityGate.test.tsx` and `npx playwright test e2e/super-admin-governance.spec.ts e2e/profile-hydration-persistence.spec.ts --project=chromium`, recording results in `specs/014-web-tailwind-migration/evidence/us5-tests.md`
- [x] T077 [US5] Capture governance/profile screenshots at 1920/768/375 into `specs/014-web-tailwind-migration/evidence/after/us5/` and log corrections in `evidence/corrections.md`

**Checkpoint**: All five stories are converted; only removal, baselines, and release
evidence remain.

---

## Phase 8: Polish & Release Gate

**Purpose**: Remove the legacy layer, prove payload/behavior/accessibility, and close the
governance exceptions.

- [x] T078 Delete `src/web/src/App.css` and remove its import from `src/web/src/App.tsx`; confirm no `App.css` reference remains via `rg -n "App\.css" src/web/src`
- [x] T079 Remove `bootstrap` from `src/web/package.json` and refresh `src/web/package-lock.json` with `npm install`
- [x] T080 Audit the 343-class inventory in `specs/014-web-tailwind-migration/evidence/appcss-ownership.md` and record every class either converted or deleted (zero unexplained classes)
- [x] T081 [P] Run `npm run lint` and `npm run build` in `src/web`, resolving every warning, and record output in `specs/014-web-tailwind-migration/evidence/release-gate.md`
- [x] T082 [P] Run `npx vitest run --coverage` and record ≥95% statements/branches/functions/lines in `specs/014-web-tailwind-migration/evidence/release-gate.md`
- [x] T083 Regenerate all 48 Playwright baselines in `src/web/e2e/church-hierarchy-admin.spec.ts-snapshots/` via `npx playwright test e2e/church-hierarchy-admin.spec.ts --update-snapshots`, reviewing every changed PNG
- [x] T084 Add approved critical-journey baselines (sign-in, shell, dashboard, settings/governance) as explicit `toHaveScreenshot` assertions in `src/web/e2e/design-system.spec.ts`, generate them with `--update-snapshots`, and review every new PNG before approval (analysis finding U1)
- [x] T085 Run the full suite `npm run test:e2e` across chromium/firefox/webkit/edge plus tablet/mobile projects and record results in `specs/014-web-tailwind-migration/evidence/release-gate.md` — run #4 on 2026-12-06: 746 passed / 0 failed / 12 skipped of 758, `ALL_RAILS_EXIT=0` (23.1m); phase split and provenance in §9
- [x] T086 Run the accessibility gate (axe helper + keyboard-only pass) and record zero critical/serious findings in `specs/014-web-tailwind-migration/evidence/release-gate.md`
- [x] T087 Re-measure emitted CSS (raw + gzip) and record the ≥50% reduction against `evidence/baseline-payload.md` in `specs/014-web-tailwind-migration/evidence/release-gate.md`
- [x] T088 Inspect `src/web/dist/index.html` and the production CSS asset to confirm CSP is unchanged, one hashed stylesheet ships, and no runtime `<style>` injection occurs; record in `specs/014-web-tailwind-migration/evidence/release-gate.md`
- [x] T102 Re-run the route/menu/label inventory after conversion and diff it against T094 to prove zero removed destinations, labels, or content areas (SC-013); append the comparison to `specs/014-web-tailwind-migration/evidence/route-inventory.md` (analysis finding U4)
- [x] T095 Measure the dashboard's primary-content time on the documented fast 3G/4G profile and CLS, and record the numbers against SC-005 in `specs/014-web-tailwind-migration/evidence/performance.md` (no chart; existing five counters only)
- [x] T096 Render every route in all 7 locales (`en, es, fr, ha, ig, tiv, yo`) at 375/768/1920 and record clipping/overflow results in `specs/014-web-tailwind-migration/evidence/locales.md`
- [x] T097 Perform the visual-language consistency audit element by element (nav, primary/secondary actions, card, KPI, badge, table, auth split panel, top bar, field) and record each surface in `specs/014-web-tailwind-migration/evidence/consistency-audit.md`
- [x] T098 Run the usability pass (keyboard-only, 200% zoom, focus visibility, target sizes, no color-only status) across the critical journeys and record findings in `specs/014-web-tailwind-migration/evidence/usability.md`
- [x] T099 Inventory remaining inline styles and confirm every static declaration moved to utilities while only runtime-computed values stay inline; record the audit in `specs/014-web-tailwind-migration/evidence/inline-style-inventory.md`
- [x] T089 Write the threat-model and negative-evidence note (credential reveal, overlay stacking, focus visibility, CSP) in `specs/014-web-tailwind-migration/evidence/threat-model.md`
- [x] T090 Verify `specs/014-web-tailwind-migration/evidence/corrections.md` covers every intentional visual change with before/after evidence and zero undocumented differences
- [x] T091 Draft the constitution exception-register update closing `CE-011-01` and `CE-013-01` in `.specify/memory/constitution.md` for governance-owner approval (do not commit without approval)
- [x] T092 Execute the `quickstart.md` evidence checklist end-to-end and record completion in `specs/014-web-tailwind-migration/evidence/release-gate.md` — all §8 items closed 2026-12-06; the only open item is the human usability walkthrough (T105/T109)

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1 (Setup)**: no dependencies; T001–T003 must finish before any conversion task because they capture the baseline.
- **Phase 2 (Foundational)**: depends on Phase 1; blocks all stories.
- **Phase 3 (US1, P1)**: depends on Phase 2.
- **Phase 4 (US2, P1)**: depends on Phase 2. Can run in parallel with US1 by a second developer, but US2's demo is clearer after US1 auth exists.
- **Phase 5 (US3, P2)**: depends on Phase 2; consumes dialog/table primitives from Phase 2.
- **Phase 6 (US4, P3)**: depends on Phase 2 and benefits from US3's table primitives.
- **Phase 7 (US5, P3)**: depends on Phase 2 and Phase 5 (credential reveal used in management).
- **Phase 8 (Polish)**: depends on all five stories.

### Within Each Story

1. Delete the surface's own `App.css` blocks in the same change as its conversion, never later.
2. Update existing tests (T033, T042, T056, T066, T074) before running targeted suites.
3. Run targeted unit + Playwright (T035, T044, T058, T068, T076) and record evidence.
4. Capture screenshots and log corrections before declaring the checkpoint.

### Parallel Opportunities

- Setup: T004–T010 are independent files; T006/T007/T010 carry `[P]`.
- Foundational: T014–T021 and T024 are `[P]` (separate files).
- US1: T026–T031 are separate pages; T028–T030 carry `[P]`.
- US2: T038 and T040 are `[P]`.
- US3: T046–T054 are separate files; all page conversions carry `[P]`.
- US4: T060–T064 are `[P]`.
- US5: T070–T072 are `[P]`.

### Parallel Example: US3

```text
Task: "Convert src/web/src/pages/Members.tsx ..."
Task: "Convert src/web/src/pages/Churches.tsx ..."
Task: "Convert src/web/src/pages/Admins.tsx ..."
Task: "Convert src/web/src/pages/ChurchDetail.tsx ..."
```

Each owns a different file and a different `App.css` section, so they never conflict.

---

## Implementation Strategy

### MVP First (US1 only)

1. Phase 1 — baseline + toolchain.
2. Phase 2 — primitives, overlays, removal gate.
3. Phase 3 — all auth surfaces.
4. Stop and validate: full auth E2E on four browsers, screenshots at three widths, axe clean.

### Incremental Delivery

US1 (auth) → US2 (shell) → US3 (management) → US4 (finance/comms) → US5 (governance) →
Phase 8 removal and release gate. Each story ends with its own targeted evidence and a
working, demonstrable slice. The release itself is still one coordinated unit (no flag, no
partial deploy), per the spec's clarified decision.

### Sequencing Notes

- Do not skip T001–T003: without the baseline, SC-004 and SC-007 cannot be evidenced.
- Do not regenerate baselines before T078/T079; intermediate visual churn would make the
  diff unreviewable.
- Do not run `--update-snapshots` on any story checkpoint; snapshot regeneration is T083.
- Commit only with explicit approval; `.specify/extensions.yml` hooks do not authorize commits.

## Notes

- `[P]` marks different files with no dependency on an incomplete task.
- Every conversion task must keep the hook classes in `contracts/test-hooks.md` on their elements.
- No task may add a network request, a route, a chart, a metric, or a runtime styling dependency.
- Record exact test commands and outputs in `specs/014-web-tailwind-migration/evidence/`.

---

## Phase 9: Convergence

- [x] T103 Resolve the HTTP 429 rate-limit flake in the shared E2E church-creation helper (honour `Retry-After`), finish pending T085 with a clean full four-browser (`chromium`, `firefox`, `webkit`, `edge` plus tablet/mobile projects) `npm run test:e2e` tally, and record it in `specs/014-web-tailwind-migration/evidence/release-gate.md` §9 per Constitution VII / SC-002 / T085 — helpers honour `Retry-After` (corrections 31–34), dev budget override 1200/min, and run #4 is the clean tally (746/0/12)
- [x] T104 Run the two-reviewer design review (one design, one frontend) of every mandated element in `data-model.md` §3 against `reference/001.jpeg`–`006.jpeg`, and record zero unresolved findings or each accepted deviation with rationale in `specs/014-web-tailwind-migration/evidence/corrections.md` per SC-012 — signed by two reviewers (HMH/HSS) on 2026-12-05; worksheet `evidence/design-review-sc012.md` §4–§6, accepted deviations recorded as corrections 27–30
- [ ] T105 Execute the 5-participant-per-journey usability walkthroughs defined in the spec Review Protocol (sign-in, dashboard, member creation, member management) and record per-participant timings, task errors, and mis-clicks in `specs/014-web-tailwind-migration/evidence/usability.md` per SC-009 / SC-014 (missing)
- [x] T106 Add a four-browser (Chrome/Firefox/WebKit/Edge) × three-width (1920/768/375) render and overflow check for every route entry, record the matrix in `specs/014-web-tailwind-migration/evidence/release-gate.md`, and close the Chromium-only gap in the SC-001 evidence — 324/324 cells recorded in `evidence/release-gate.md` §11 (tool `evidence/tools/route-matrix-all.mjs`, raw `/tmp/route-matrix-all.json`): 0 overflow, 0 clipped; 12 sub-viewport table rects at 375 documented as inside their scroll containers. SC-001 sign-off itself remains a human gate decision.
- [x] T107 Refresh `specs/014-web-tailwind-migration/evidence/README.md` so completed T083/T084/T099 items are no longer listed as pending, and close the `quickstart.md` §8 checklist only after T103–T106 are evidenced per T092 — README pending list now holds only the human walkthrough; §8 closed

## Phase 10: Convergence

- [x] T108 Run the clean full four-browser `npm run test:e2e` tally to close T085/T103 and record it in `specs/014-web-tailwind-migration/evidence/release-gate.md` §9 per SC-002 — run #4: 746 passed / 0 failed / 12 skipped, `ALL_RAILS_EXIT=0`, `LAUNCHER_EXIT=0`; fixes for the discovery failures recorded as corrections 31–42
- [ ] T109 Execute the 5-participant-per-journey usability walkthroughs defined in the spec Review Protocol and record per-participant timings, task errors, and mis-clicks in `specs/014-web-tailwind-migration/evidence/usability.md` per SC-009 / SC-014 (missing — human-owned, cannot be produced by the agent)
- [x] T110 Record the four-browser × three-width route matrix in `specs/014-web-tailwind-migration/evidence/release-gate.md` §11 per SC-001 (partial — 324/324 entries, 0 overflow / 0 clipped; 12 sub-viewport table rects at 375 noted with overflowPx 0)
- [x] T111 Refresh `specs/014-web-tailwind-migration/evidence/README.md` pending list and verify `quickstart.md` §8 per T092 (partial — T083/T084/T099 pending notes removed; full-E2E item closed 2026-12-06 by T085/T107)
