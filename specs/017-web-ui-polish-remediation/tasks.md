# Tasks: Web UI Polish Remediation

**Input**: Design documents from `/specs/017-web-ui-polish-remediation/`

**Prerequisites**: plan.md (required), spec.md (required), research.md, data-model.md, contracts/, quickstart.md

**Tests**: INCLUDED — required by spec FR-016, Constitution IV (95% coverage, TDD) and VII (Playwright scoped coverage, WCAG 2.1 AA). Test tasks are written FIRST and MUST fail before implementation.

**Organization**: Tasks grouped by user story for independent implementation and testing. Disjoint file ownership per worker (no two workers edit the same file at the same time).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (e.g., US1, US2)
- Exact file paths included in every task description

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Baseline inventory and verification readiness before any remediation work

- [X] T001 Inventory all primary/blue button usages and token paths in src/web/src (primitives, pages, dialogs, pagination) into specs/017-web-ui-polish-remediation/inventory-buttons.md
- [X] T002 [P] Inventory data-testid and layout hooks per in-scope screen in src/web/src/pages (Profile, ChurchDetail, Members, Admins, Churches) into specs/017-web-ui-polish-remediation/inventory-testids.md
- [X] T003 [P] Inventory locale keys referenced by touched pages against bundles in src/web/src/shared/i18n/en.json (plus es/fr/ha/ig/tiv/yo.json) into specs/017-web-ui-polish-remediation/inventory-locale.md
- [X] T004 Verify E2E readiness in src/web (npm ci, npm run build, npm run prepare:e2e, playwright browsers verify) and record baseline in specs/017-web-ui-polish-remediation/baseline.md

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared token contract and reusable verification harness that all stories depend on

**⚠️ CRITICAL**: No user story work can begin until this phase is complete

- [X] T005 Define primary-button token acceptance helper asserting white foreground on solid fill across default/hover/focus/disabled in src/web/e2e/helpers/button-contrast.ts
- [X] T006 [P] Define locale key-leak DOM-scan helper (dotted-key pattern assertion) in src/web/e2e/helpers/locale-scan.ts
- [X] T007 [P] Define responsive viewport matrix helper (1920/768/375 + overflow/clipping assertions) in src/web/e2e/helpers/viewport-matrix.ts
- [X] T008 Extend locale bundle tests for missing-key fallback (translated English, never raw key) in src/web/src/shared/i18n/locales.test.ts
- [X] T009 Run baseline verification (Vitest touched suites + helpers smoke) and record results in specs/017-web-ui-polish-remediation/baseline-verification.md (depends on T005, T006, T007, T008)

**Checkpoint**: Foundation ready — user story implementation can now begin in parallel (disjoint files only)

---

## Phase 3: User Story 1 — Readable primary actions everywhere (Priority: P1) 🎯 MVP

**Goal**: All primary/blue buttons render white text/icons on solid brand fills in default, hover, focus-visible, and disabled (reduced-opacity) states

**Independent Test**: Open login, members filter, announcements dialog, and pagination; confirm readable labels/icons in all four states per contracts/button-surface.md

### Tests for User Story 1 (write FIRST, ensure FAIL before implementation)

- [X] T010 [P] [US1] Add button-contrast component tests for primary/disabled/focus variants in src/web/src/shared/ui/primitives.test.tsx
- [X] T011 [P] [US1] Add Playwright button-contrast spec across viewports incl. forced-colors/high-contrast mode and 200%-zoom spot checks in src/web/e2e/ui-polish-buttons.spec.ts

### Implementation for User Story 1

- [X] T012 [P] [US1] Enforce white-foreground primary token (default/hover/active/focus/disabled-opacity) in src/web/src/shared/ui/primitives.ts
- [X] T013 [P] [US1] Align legacy .btn-primary pagination path to accent token in src/web/src/pages/Churches.tsx
- [X] T014 [US4-worker] [US1] Align legacy .btn-primary pagination path to accent token in src/web/src/pages/Members.tsx (executed by the US4 worker as part of its Members.tsx overhaul — single file owner; evidence checked in T019 and T031)
- [X] T015 [P] [US1] Verify accent-token pagination buttons already correct in src/web/src/pages/Pastors.tsx
- [X] T016 [P] [US1] Verify accent-token pagination buttons already correct in src/web/src/pages/Elders.tsx
- [X] T017 [P] [US1] Verify accent-token pagination buttons already correct in src/web/src/pages/Deacons.tsx
- [X] T018 [US1] Verify dialog/disclosure primary actions meet token in src/web/src/shared/components/ConfirmDialog.tsx and src/web/src/components/CredentialReveal.tsx (depends on T012; single owner, sequential edits — no parallel edits to these files)
- [X] T019 [US1] Run US1 tests (Vitest primitives + Playwright buttons spec, 4 browsers × 3 viewports) and record evidence; confirm data-testid inventory diff is empty (depends on T010–T018)

---

## Phase 4: User Story 2 — Clean profile page with usable password form (Priority: P1)

**Goal**: /profile shows translated content only; password/security section is a structured 2-per-row (≥768px) / 1-per-row (<768px) grid with aligned icons

**Independent Test**: Visit /profile in every bundled locale; confirm zero raw keys and the four-field grid behavior at 1920/768/375px per contracts/screen-layout.md

### Tests for User Story 2 (write FIRST, ensure FAIL before implementation)

- [X] T020 [P] [US2] Update Profile tests to assert translated headings and zero raw keys (profile.account.*, onboarding.fields.*) in src/web/src/pages/Profile.test.tsx
- [X] T021 [P] [US2] Add password-grid responsive/layout tests (2-per-row ≥768px, 1-per-row <768px, error-state stability) in src/web/src/pages/Profile.password-grid.test.tsx
- [X] T022 [P] [US2] Add Playwright profile locale+grid spec in src/web/e2e/ui-polish-profile.spec.ts

### Implementation for User Story 2

- [X] T023 [US2] Remove raw i18n-key leaks and onboarding-only fields from account section in src/web/src/pages/Profile.tsx (depends on T020; locale keys from src/web/src/shared/i18n/en.json)
- [X] T024 [US2] Rebuild password/security section as structured grid group with aligned lock/shield icons in src/web/src/pages/Profile.tsx (depends on T023 — same file, strictly sequential)
- [X] T025 [US2] Add missing translated strings for profile/password copy in src/web/src/shared/i18n/en.json (plus es/fr/ha/ig/tiv/yo.json as needed) (depends on T003 inventory; coordinate final copy with T023)
- [X] T026 [US2] Run US2 tests (Vitest Profile suites + Playwright profile spec, all locales × 3 viewports) and record evidence (depends on T020–T025)

---

## Phase 5: User Story 4 — Scannable members directory (Priority: P1)

**Goal**: /members is calm and scannable with generous padding, clear hierarchy, structured toolbar, balanced columns; table on ≥768px, stacked cards below

**Independent Test**: Open /members with 0/few/many rows at 375/768/1920px; confirm spacing, hierarchy, toolbar, and card/table adaptation per contracts/screen-layout.md

### Tests for User Story 4 (write FIRST, ensure FAIL before implementation)

- [X] T027 [P] [US4] Add Members layout/hierarchy tests (padding, toolbar groups, column balance) in src/web/src/pages/Members.layout.test.tsx
- [X] T028 [P] [US4] Add Playwright members responsive spec (table ≥768px, cards <768px, zero overflow) in src/web/e2e/ui-polish-members.spec.ts

### Implementation for User Story 4

- [X] T029 [US4] Overhaul /members row spacing, typographic hierarchy, and filter/action toolbar in src/web/src/pages/Members.tsx (depends on T027)
- [X] T030 [US4] Implement stacked-card adaptation below 768px preserving table on tablet/desktop in src/web/src/pages/Members.tsx (depends on T029 — same file, strictly sequential)
- [X] T031 [US4] Run US4 tests (Vitest Members suites + Playwright members spec, 0/few/many rows × 3 viewports), define the locate-member spot-check script, conduct timed trials, and record timing results as evidence (depends on T027–T030)

---

## Phase 6: User Story 3 — Readable church detail header and full-width tables (Priority: P2)

**Goal**: /churches/:id shows separated parent/identity metadata and full-width balanced tables with clean empty/loading states

**Independent Test**: Open church detail pages with/without parents and empty/populated tables; confirm separation and full-width behavior per contracts/screen-layout.md

### Tests for User Story 3 (write FIRST, ensure FAIL before implementation)

- [X] T032 [P] [US3] Add ChurchDetail metadata-separation and full-width table tests in src/web/src/pages/ChurchDetail.layout.test.tsx
- [X] T033 [P] [US3] Add Playwright church-detail spec (metadata gaps, table width, empty/loading frames) in src/web/e2e/ui-polish-church-detail.spec.ts

### Implementation for User Story 3

- [X] T034 [US3] Restructure parent/identity metadata into distinct label-value units with gap separation in src/web/src/pages/ChurchDetail.tsx (depends on T032)
- [X] T035 [US3] Expand detail tables to full container width with balanced columns and in-frame empty/loading states in src/web/src/pages/ChurchDetail.tsx (depends on T034 — same file, strictly sequential)
- [X] T036 [US3] Run US3 tests (Vitest ChurchDetail suites + Playwright church-detail spec) and record evidence (depends on T032–T035)

---

## Phase 7: User Story 5 — Clear admins management and inviting action (Priority: P2)

**Goal**: /admins matches /members rhythm; create/invite admin is a clearly placed CTA opening a dedicated modal dialog

**Independent Test**: Open /admins, locate the CTA without guidance, complete/cancel the modal, and confirm directory parity per contracts/screen-layout.md

### Tests for User Story 5 (write FIRST, ensure FAIL before implementation)

- [X] T037 [P] [US5] Add Admins parity + CTA/modal tests in src/web/src/pages/Admins.layout.test.tsx
- [X] T038 [P] [US5] Add Playwright admins modal spec in src/web/e2e/ui-polish-admins.spec.ts

### Implementation for User Story 5

- [X] T039 [US5] Align /admins spacing, hierarchy, toolbar, and responsive behavior to /members standard in src/web/src/pages/Admins.tsx (depends on T037)
- [X] T040 [US5] Implement dedicated create/invite modal dialog (title + subtitle + body + explicit safe cancel, focus-trapped) in src/web/src/pages/Admins.tsx (depends on T039 — same file, strictly sequential; reuses existing provisioning API path only)
- [X] T041 [US5] Run US5 tests (Vitest Admins suites + Playwright admins spec), define the CTA-identification spot-check script, conduct trials with test administrators, and record identification results as evidence (depends on T037–T040)

---

## Phase 8: User Story 6 — No leftover polish defects on any routed page (Priority: P2)

**Goal**: Every routed page meets the shared bar (zero key leaks, WCAG 2.1 AA, separated pairs, full-width tables, breathable lists, zero overflow), proven by scans

**Independent Test**: Walk the full route inventory (dashboard, churches, church detail, members, person detail, pastors/elders/deacons, admins, contributions, announcements, projects, notifications, search, settings, onboarding, auth pages, profile) × 3 viewports × all locales per contracts/verification.md

### Tests for User Story 6 (write FIRST, ensure FAIL before implementation)

- [X] T042 [P] [US6] Add full-route locale key-leak scan spec in src/web/e2e/ui-polish-locale-audit.spec.ts
- [X] T043 [P] [US6] Add full-route contrast + responsive audit spec incl. forced-colors mode and 200%-zoom spot checks in src/web/e2e/ui-polish-contrast-responsive-audit.spec.ts

### Implementation for User Story 6

- [X] T044 [US6] Remediate audit findings on remaining routed pages (illustrative: dashboard, churches list, members/person/pastor/elder/deacon pages and details, contributions, announcements, projects, notifications, search, settings, onboarding, auth pages) preserving routes/workflows/API/RBAC/data-testid hooks (depends on T042, T043; disjoint files per worker, one screen per worker)
- [X] T045 [US6] Run full audit specs (all pages × 3 viewports × all locales × 4 browsers) and record zero-defect evidence (depends on T044)

---

## Phase 9: Polish & Cross-Cutting Concerns

**Purpose**: Release-gate verification and evidence packaging (no new behavior)

- [X] T046 Run full in-scope release gate in src/web (npm run build, npm run lint, npm test, npm run test:e2e:ci) and retain HTML/JUnit reports as CI artifacts
- [X] T047 [P] Verify data-testid/layout-hook inventory diff is empty against specs/017-web-ui-polish-remediation/inventory-testids.md and record result
- [X] T048 [P] Verify Semgrep/SCA/lint gates clean and coverage ≥95% on touched surfaces; record UX/QA summary (journeys, key states, negative auth/RBAC journeys) in specs/017-web-ui-polish-remediation/verification-summary.md
- [X] T049 Confirm zero-regression sign-off (existing journey suites green, routes/workflows/API/RBAC unchanged) in specs/017-web-ui-polish-remediation/verification-summary.md (depends on T046, T047, T048)

---

## Dependencies & Story Completion Order

```text
Phase 1 (Setup: T001–T004)
  → Phase 2 (Foundational: T005–T009) ⚠️ BLOCKING GATE
    → Phase 3 (US1 buttons: T010–T019) 🎯 MVP — independently testable, shippable alone
    → Phase 4 (US2 profile: T020–T026) — depends on Foundational only (parallel with US1/US4/US3/US5 by disjoint files)
    → Phase 5 (US4 members: T027–T031) — depends on Foundational only (parallel-safe vs other stories)
    → Phase 6 (US3 church detail: T032–T036) — depends on Foundational only
    → Phase 7 (US5 admins: T037–T041) — depends on Foundational only (modal copy references US4 rhythm)
    → Phase 8 (US6 audit: T042–T045) — SHOULD run after US1–US5 fixes land (re-scans fixed screens)
      → Phase 9 (Release gate: T046–T049)
```

Within-story ordering: Tests FIRST (must fail) → implementation → story evidence run. Same-file tasks are strictly sequential (e.g., T023→T024, T029→T030, T034→T035, T039→T040).

## Parallel Execution Examples per Story

- **Setup**: T002 + T003 in parallel (different inventory files); T001 and T004 sequential (shared baseline context).
- **Foundational**: T006 + T007 in parallel after T005 exists (independent helpers); T008 parallel with all (different file).
- **US1**: T010 + T011 parallel (test files); T013–T017 parallel (different page files, read-only verify for T015–T017); T012 sequential before T018 (token before dialog); T019 last.
- **US2**: T020 + T021 + T022 parallel (different test/spec files); T023→T024 strictly sequential (same file `Profile.tsx`); T025 parallel with T024 (different file).
- **US4**: T027 + T028 parallel; T029→T030 sequential (same file `Members.tsx`).
- **US3**: T032 + T033 parallel; T034→T035 sequential (same file `ChurchDetail.tsx`).
- **US5**: T037 + T038 parallel; T039→T040 sequential (same file `Admins.tsx`).
- **US6**: T042 + T043 parallel; T044 fans out to ≤10 workers by screen file (disjoint pages only); T045 last.
- **Release gate**: T047 + T048 parallel; T049 after both.

Worker cap: max 10 concurrent subagents per constitution (hard rule: one editor per file at a time; the 27-role squad defines personas, not concurrency).

## Implementation Strategy

- **MVP scope**: Phase 3 (US1 buttons, T010–T019) alone is the MVP increment — it unblocks readability on every screen and is independently testable per contracts/button-surface.md.
- **Incremental delivery**: MVP → US2 (P1) → US4 (P1) → US3 (P2) + US5 (P2) in parallel → US6 audit → release gate. Each story phase ends with its own evidence run before the next begins.
- **Risk control**: Same-file edits serialized; shared token (`primitives.ts`) owned by US1 only; locale JSON edits batched per story; audit phase re-verifies earlier stories to catch cross-screen regressions.

## Format Validation

- [x] ALL 49 tasks use `- [ ] T### ...` checkbox + ID format
- [x] [P] markers only on parallelizable tasks (different files, no unmet dependencies)
- [x] [US1]–[US6] labels on ALL story-phase tasks (T010–T045); NO story labels on Setup (T001–T004), Foundational (T005–T009), or Polish (T046–T049) phases
- [x] Every task names its exact file path (source, test, spec, or report file)
