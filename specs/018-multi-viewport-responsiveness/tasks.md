# Tasks: Multi-Viewport Responsiveness

**Input**: Design documents from `specs/018-multi-viewport-responsiveness/`
**Branch**: `018-multi-viewport-responsiveness`
**Governance**: Hirekaan Micheal Hemen is sole human decision-maker. Text uses ASD-STE100.

**Tests**: Tests are explicitly requested in FR-020 and FR-022. Test tasks are included.

**Organization**: Tasks group by user story. Each story stays independently testable.

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Inventory baseline and test readiness.

**Mapping**: T001 to T004 support Dependencies and feed preservation evidence for FR-016 and FR-017.

- [X] T001 Record route inventory from `src/web/src/App.tsx` in `specs/018-multi-viewport-responsiveness/audit/routes.md`
- [X] T002 Record test hook inventory from `src/web/src` in `specs/018-multi-viewport-responsiveness/audit/hooks.md`
- [X] T003 [P] Record icon catalog baseline from `src/web/src/components/icons/` in `specs/018-multi-viewport-responsiveness/audit/icons.md`
- [X] T004 [P] Run baseline viewport matrix in `src/web/e2e/helpers/viewport-matrix.ts` and record gaps in `specs/018-multi-viewport-responsiveness/audit/baseline.md`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared tokens and helpers. No story work starts before this phase ends.

- [X] T005 Define tier tokens and breakpoint utilities in `src/web/src/styles/theme.css`
- [X] T006 [P] Define grid and container utilities in `src/web/src/styles/utilities.css`
- [X] T007 [P] Extend viewport helpers for 320, 1280, 1440, and 3840 widths in `src/web/e2e/helpers/viewport-matrix.ts`
- [X] T008 [P] Extend overflow, focus, and contrast helpers in `src/web/e2e/helpers/axe.ts`
- [X] T009 Verify no route, API, or hook change in `src/web/src/App.tsx` and record result in `specs/018-multi-viewport-responsiveness/audit/preservation.md`
- [X] T010 Run targeted Vitest suites for touched style modules in `src/web/src/styles/` and require pass

---

## Phase 3: US1 Phone User at Narrow Width (P1)

**Story goal**: Phone user completes core work at 320 to 599 px with zero page overflow.
**Independent test**: Load each routed screen at 375 px. Complete one form workflow. Confirm zero horizontal overflow and usable controls.

- [X] T011 [P] [US1] Implement stacked-card default for wide tables in `src/web/src/shared/components/DataTable.tsx`
- [X] T012 [P] [US1] Convert inline tables to stacked cards below 600 px in `src/web/src/pages/Members.tsx`
- [X] T013 [P] [US1] Convert inline tables to stacked cards below 600 px in `src/web/src/pages/Admins.tsx`
- [X] T014 [US1] Implement bottom bar navigation for phones in `src/web/src/components/Layout.tsx`
- [X] T015 [P] [US1] Add wrap-first overflow rules for labels and buttons in `src/web/src/shared/ui/primitives.ts`
- [X] T016 [P] [US1] Add Playwright phone regression suite at 320 and 375 px in `src/web/e2e/responsive-phone.spec.ts`
- [X] T017 [US1] Add Vitest component tests for stacked cards and bottom bar in `src/web/src/shared/components/DataTable.test.tsx`
- [X] T018 [US1] Run phone matrix plus targeted Vitest suites and require pass with zero overflow

---

## Phase 4: US2 Tablet Orientation and Split-Screen (P1)

**Story goal**: Tablet user rotates and uses split-screen without state loss.
**Independent test**: Rotate portrait to landscape with open form. Resize to 50% split width. Confirm state retention and readability.

- [X] T019 [P] [US2] Unify 768 px JS hooks to tier-driven CSS behavior in `src/web/src/pages/Members.tsx`
- [X] T020 [P] [US2] Unify 768 px JS hooks to tier-driven CSS behavior in `src/web/src/pages/Admins.tsx`
- [X] T021 [US2] Verify form state retention across orientation change in `src/web/src/pages/Churches.tsx`
- [X] T022 [P] [US2] Add Playwright rotation and split-screen suite in `src/web/e2e/responsive-tablet.spec.ts`
- [X] T023 [US2] Run tablet matrix at 600 to 1023 px and require pass with state intact

---

## Phase 5: US5 Long Text and 200% Zoom (P1)

**Story goal**: Long translated strings and 200% zoom never break controls.
**Independent test**: Load long-string locale at 375 px and 200% zoom. Open navigation, forms, tables, dialogs. Confirm wrap and disclosure.

- [X] T024 [P] [US5] Apply wrap-first rules to navigation and table headers in `src/web/src/components/Layout.tsx`
- [X] T025 [P] [US5] Apply wrap-first rules to dialog buttons and form labels in `src/web/src/shared/components/ConfirmDialog.tsx`
- [X] T026 [P] [US5] Extend locale matrix with 40% expansion strings in `src/web/e2e/helpers/locale-scan.ts`
- [X] T027 [US5] Add Playwright locale plus 200% zoom suite in `src/web/e2e/responsive-locale-zoom.spec.ts`
- [X] T028 [US5] Run locale and zoom suites and require pass with zero clipping

---

## Phase 6: US3 Laptop and Desktop Density plus Keyboard (P2)

**Story goal**: Pointer and keyboard users work fast on dense grids with visible focus.
**Independent test**: Complete sort, filter, and row actions with keyboard only at 1280 px. Confirm logical focus order.

- [X] T029 [P] [US3] Verify dense multi-column grids without page overflow in `src/web/src/pages/ChurchDetail.tsx`
- [X] T030 [P] [US3] Verify focus order and visible focus across toolbars in `src/web/src/pages/Settings.tsx`
- [X] T031 [US3] Add Playwright keyboard-only suite for laptop and desktop in `src/web/e2e/responsive-keyboard.spec.ts`
- [X] T032 [US3] Run laptop and desktop matrix at 1024 to 1919 px and require pass

---

## Phase 7: US4 Large and TV Screens (P2)

**Story goal**: TV viewer reads content at distance with capped width and safe margins.
**Independent test**: Measure line length and safe-area margins at 1920, 2560, and 3840 px. Operate with directional navigation.

- [X] T033 [US4] Apply 1280 px content cap and centering in `src/web/src/components/Layout.tsx`
- [X] T034 [P] [US4] Apply 5% safe-area margins and distance type scale in `src/web/src/styles/theme.css`
- [X] T035 [P] [US4] Add Playwright large and TV suite with safe-area asserts in `src/web/e2e/responsive-tv.spec.ts`
- [X] T036 [US4] Run 1920, 2560, and 3840 px checks and require pass

---

## Phase 8: Mobile Limited Scope

**Purpose**: Safe-area, keyboard, touch, and token use in the mobile app. No new navigator. No new route.

- [X] T037 Enable SafeArea support in `src/mobile/App.tsx`
- [X] T038 [P] Add keyboard-safe layout to `src/mobile/src/screens/RegistrationScreen.tsx`
- [X] T039 [P] Raise touch targets to 44 px minimum in `src/mobile/src/screens/RegistrationScreen.tsx`
- [X] T040 Replace literals with theme tokens in `src/mobile/src/screens/RegistrationScreen.tsx`
- [X] T041 Run mobile lint and regression tests in `src/mobile` and require pass
- [X] T050 Update FlatList assertion to ScrollView plus map rendering in `src/mobile/src/screens/__tests__/RegistrationScreen.regression.test.ts` (T038 removed the nested FlatList anti-pattern; test still asserts FlatList presence; then re-run T041)

---

## Phase 9: Polish and Cross-Cutting Gates

**Purpose**: Release-gate verification and evidence.

- [X] T042 [P] Run full Vitest suite with coverage in `src/web` and require 95% or higher on touched layers
- [X] T043 [P] Run ESLint with zero warnings in `src/web` and TypeScript build with zero errors
- [X] T044 [P] Run Semgrep SAST, SCA scans, and secret scan and record results in `specs/018-multi-viewport-responsiveness/audit/security.md`
- [ ] T045 Run full multi-viewport Playwright matrix across four browsers and retain HTML plus JUnit reports
- [X] T046 Record threat review and denial regression evidence in `specs/018-multi-viewport-responsiveness/audit/threat-review.md`
- [X] T047 Verify icon catalog with zero raw emoji in `src/web/src` and record result in `specs/018-multi-viewport-responsiveness/audit/icons.md`
- [ ] T048 Record 27-role persona domain-check sign-off and parallel-discipline evidence for FR-023, FR-024, and FR-025 in `specs/018-multi-viewport-responsiveness/audit/squad-signoff.md`
- [X] T049 Replace raw emoji InputWrap props with catalog icons in `src/web/src/pages/Profile.tsx` (runs before T047; baseline audit found 10 raw emoji props)

## Dependencies

- Phase 2 blocks all story phases.
- US1 completes before US2 (shared card and navigation patterns).
- US5 runs after US1 (wrap rules build on phone patterns).
- US3 and US4 run after US1 and US2 (shared tokens and helpers).
- Phase 8 runs after Phase 2 (tokens only, independent of web stories).
- Phase 9 runs last and needs all prior phases.

**Suggested MVP scope**: Phase 1 plus Phase 2 plus Phase 3 (US1 phone). This delivers stacked cards, bottom bar, and zero overflow at 375 px as one testable increment.

## Parallel Execution Examples

- Phase 1: T003 and T004 run in parallel (different audit files).
- Phase 2: T006, T007, T008 run in parallel (different files, no shared edits).
- US1: T011, T012, T013 run in parallel (different component files). T015 and T016 run in parallel (source versus new spec file).
- US2: T019 and T020 run in parallel (different page files).
- US5: T024, T025, T026 run in parallel (different files).
- US3: T029 and T030 run in parallel (different page files).
- US4: T034 and T035 run in parallel (theme versus new spec file).
- Mobile: T038 and T039 share one file and MUST run in sequence, not in parallel.
- Polish: T042, T043, T044 run in parallel (different tools and outputs).

## Implementation Strategy

- Deliver MVP first (US1 phone). Test each story alone before the next starts.
- Keep all edits on disjoint files when workers run in parallel. Max 10 workers at one time.
- Preserve routes, APIs, and test hooks. Any gate failure blocks merge until fixed or covered by an owner-approved time-bound exception.
