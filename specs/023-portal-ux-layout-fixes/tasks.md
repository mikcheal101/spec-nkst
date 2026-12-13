# Tasks: Portal UX and Layout Fixes

**Input**: Design documents from `/specs/023-portal-ux-layout-fixes/`
**Branch**: `023-portal-ux-layout-fixes`
**Language rule**: ASD-STE100 for all task text.

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/

**Tests**: Required. Spec VG-001–VG-005 and SC-008 demand >=95% unit, integration, contract, security regression, and Playwright E2E coverage. Write tests first. Confirm tests fail before implementation.

**Organization**: Tasks group by user story. Each story stays independently testable. Squad lanes: WS-A owns auth/onboarding plus locales. WS-B owns dashboard/profile/tier plus `api.ts` plus backend checks. WS-C owns sidebar/church-detail plus styles. No two tasks edit one file at the same time.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Runs in parallel (different files, no dependencies).
- **[Story]**: Maps task to user story (US1–US5).
- Exact file paths appear in each description.

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Publish contracts and squad lanes before code work.

- [x] T001 Confirm contract files in specs/023-portal-ux-layout-fixes/contracts/ with WS-A, WS-B, WS-C leads.
- [x] T002 [P] Record squad lane file ownership in specs/023-portal-ux-layout-fixes/plan.md review with WS-A lead.
- [x] T003 [P] Record Playwright viewport and browser matrix (1920/768/375 px, Chrome/Firefox/Safari/Edge) in specs/023-portal-ux-layout-fixes/quickstart.md review with QA lead.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Splits for Article VIII ceilings plus shared locale keys. No story work starts until this phase completes.

**CRITICAL**: All user story phases wait for this phase.

- [x] T004 [P] Split src/web/src/context/AuthContext.tsx (259 lines) into context plus session helpers, each file max 180/200 lines, in src/web/src/context/.
- [x] T005 [P] Split src/web/src/pages/FirstLogin.tsx (186 lines) into view plus banner action part, each `*.tsx` max 180 lines.
- [x] T006 [P] Split src/web/src/pages/Onboarding.tsx (244 lines) into view plus form sections, each `*.tsx` max 180 lines.
- [x] T007 [P] Split src/web/src/pages/Profile.tsx (408 lines) into view plus account and security sections, each `*.tsx` max 180 lines.
- [x] T008 [P] Split src/web/src/components/Layout.tsx (294 lines) into shell plus sidebar navigation part, each `*.tsx` max 180 lines.
- [x] T009 [P] Split src/web/src/pages/ChurchDetail.tsx (902 lines) into summary card, admin table, assign modal, and hooks parts, each file within ceilings.
- [x] T010 [P] Split src/web/src/pages/ChurchDetail.test.tsx (1710 lines) by story and failure domain, each test file max 300 lines.
- [x] T011 [P] Split src/web/src/pages/Onboarding.test.tsx (302 lines) and src/web/src/pages/FirstLogin.test.tsx (301 lines) by story, each max 300 lines.
- [x] T012 Add the 5 new locale keys from specs/023-portal-ux-layout-fixes/contracts/i18n-keys.md to src/web/src/shared/i18n/*.json (en, es, fr, ha, ig, tiv, yo).
- [x] T013 Update per-file coverage gates in src/web/vite.config.ts after splits and renames.
- [x] T014 Run npx eslint src --max-warnings=0 and npx tsc -b in src/web to confirm clean splits.

**Checkpoint**: All files within ceilings. Locales carry new keys. Gates reference correct files.

---

## Phase 3: User Story 1 - Sign in again after password change (Priority: P1) 🎯 MVP

**Goal**: Refresh-failure banner shows an accessible button that clears tokens and navigates to `/login`.

**Independent Test**: Force refresh failure. Confirm button shows. Activate button. Confirm tokens cleared and `/login` shows.

### Tests for User Story 1

> Write tests first. Confirm tests fail before implementation.

- [x] T015 [P] [US1] Unit test for banner button (shows, clears tokens, navigates, empty-token safe, double-activation safe) in FirstLogin banner test file.
- [x] T016 [P] [US1] Contract test for token-clear plus `/login` navigation behavior in src/web/e2e/ or component contract test.
- [x] T017 [P] [US1] Playwright journey for refresh-failure to `/login` at 1920/768/375 px in src/web/e2e/.

### Implementation for User Story 1

- [x] T018 [P] [US1] Add banner action part with `onSignInAgain` in FirstLogin view part per specs/023-portal-ux-layout-fixes/contracts/component-props.md.
- [x] T019 [US1] Wire button to token clear plus `navigate('/login')` in FirstLogin view part (depends on T018).
- [x] T020 [US1] Confirm WCAG 2.1 AA contrast and visible focus on button in FirstLogin style scope.

**Checkpoint**: Story 1 works alone. Banner button clears tokens and reaches `/login` on all viewports.

---

## Phase 4: User Story 2 - Visual onboarding progress (Priority: P1)

**Goal**: `/onboarding` shows a visual stepper with bar and completed/active/pending states at all viewports.

**Independent Test**: Open `/onboarding` at 1920/768/375 px. Confirm bar and states. Confirm zero overflow at 375 px.

### Tests for User Story 2

- [x] T021 [P] [US2] Unit test for OnboardingStepper states, ARIA, and extensible steps array in src/web/src/components/OnboardingStepper.test.tsx.
- [x] T022 [P] [US2] Playwright journey for stepper at 1920/768/375 px with screen-reader announcements in src/web/e2e/.

### Implementation for User Story 2

- [x] T023 [P] [US2] Create src/web/src/components/OnboardingStepper.tsx per specs/023-portal-ux-layout-fixes/contracts/component-props.md (steps array with `password`, `profile`).
- [x] T024 [US2] Replace plain text step list with OnboardingStepper in Onboarding view part (depends on T023).
- [x] T025 [US2] Remove raw text step copy from Onboarding view part, keep locale step labels.

**Checkpoint**: Story 2 works alone. Stepper shows correct states with no overflow.

---

## Phase 5: User Story 4 - Profile and tier load without false errors (Priority: P1)

**Goal**: Authorized users load profile plus tier cleanly. True denial shows the access-denied panel. Fail-closed codes stay exact.

**Independent Test**: Open `/profile` as authorized user. Confirm no banner. Request cross-tenant data. Confirm exact denial code and panel.

### Tests for User Story 4

- [x] T026 [P] [US4] Contract test for GET /api/v1/members/me/tier behavior matrix in backend tier contract test.
- [x] T027 [P] [US4] Contract test for GET /api/v1/profile behavior matrix in backend profile contract test.
- [x] T028 [P] [US4] Security regression test for cross-tenant denial with exact codes and zero side effects.
- [x] T029 [P] [US4] Component test for AccessDeniedPanel (title, body, no Retry, no data) in Profile test files.
- [x] T030 [P] [US4] Playwright journey for clean load plus true-denial panel at 3 viewports in src/web/e2e/.

### Implementation for User Story 4

- [x] T031 [P] [US4] Verify backend checks per test evidence in MemberTierController.java and MemberTierTransitionService.java, fix only what evidence shows.
- [x] T032 [P] [US4] Verify backend checks per test evidence in ProfileController.java and ProfileService.java, fix only what evidence shows.
- [x] T033 [P] [US4] Align frontend hooks in src/web/src/hooks/useAuth.ts, useMemberTier.ts, useTierSession.ts, and src/web/src/services/memberTierApi.ts per evidence (WS-B owns api.ts edits).
- [x] T034 [US4] Add AccessDeniedPanel to Profile view part for true 403/404, keep Retry for network/5xx faults only (depends on T033).
- [x] T035 [US4] Narrow edits in SecurityUtils.java only if evidence requires, keep fail-closed behavior (depends on T031, T032).

**Checkpoint**: Story 4 works alone. In-scope loads clean. Denials exact with panel.

---

## Phase 6: User Story 3 - Clean dashboard cards and fallback copy (Priority: P2)

**Goal**: Widgets show "Unable to load" plus guidance. Cards show hierarchy, borders, hover, and badges.

**Independent Test**: Remove one provider. Confirm fallback copy. Confirm diagnostics stay in telemetry. Confirm card style and contrast.

### Tests for User Story 3

- [x] T036 [P] [US3] Unit test for DashboardFallback copy (exact strings, no reason leak) in Dashboard test files.
- [x] T037 [P] [US3] Contrast test for card badges against WCAG 2.1 AA.
- [x] T038 [P] [US3] Playwright journey for all-providers-failed layout stability at 3 viewports in src/web/e2e/.

### Implementation for User Story 3

- [x] T039 [P] [US3] Create DashboardFallback part using dashboard.fallbackUnavailable plus guidance keys in Dashboard view scope.
- [x] T040 [US3] Replace technical reason strings with DashboardFallback in src/web/src/pages/Dashboard.tsx (depends on T039).
- [x] T041 [US3] Style four module cards with cardBase, shadow, hover, and icon badges in src/web/src/pages/Dashboard.tsx.
- [x] T042 [US3] Route full diagnostics to structured telemetry only, remove UI leaks.

**Checkpoint**: Story 3 works alone. Fallback exact. Cards styled. Telemetry complete.

---

## Phase 7: User Story 5 - Sidebar glow, clean church view, wide admin table (Priority: P2)

**Goal**: Sidebar links glow on hover/active with no underline. Church workspace has no container border. Admin card spans full content width with scroll at 375 px.

**Independent Test**: Hover sidebar links. Open church detail. Measure admin width. Check 375 px scroll.

### Tests for User Story 5

- [x] T043 [P] [US5] Unit test for sidebar glow classes and no-underline rule in Layout test files.
- [x] T044 [P] [US5] Layout test for admin card width match and table scroll at 375 px in ChurchDetail layout test files.
- [x] T045 [P] [US5] Playwright journey for sidebar plus church detail at 3 viewports in src/web/e2e/ (extends ui-polish-church-detail.spec.ts).

### Implementation for User Story 5

- [x] T046 [P] [US5] Add accent text-glow token to src/web/src/styles/theme.css.
- [x] T047 [US5] Add scoped sidebar hover/active glow rule with no underline in src/web/src/styles/base.css (depends on T046).
- [x] T048 [US5] Remove thick container border from church workspace in ChurchDetail view parts, keep :focus-visible on controls only.
- [x] T049 [US5] Widen admin card to summary content width with responsive scroll wrapper in ChurchDetail admin table part.

**Checkpoint**: Story 5 works alone. Glow clean. Border gone. Table wide with scroll.

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Full gates and release evidence across all stories.

- [x] T050 Run quickstart.md validation scenarios 1–5 in specs/023-portal-ux-layout-fixes/quickstart.md.
- [x] T051 [P] Run web unit suite with coverage in src/web, confirm >=95% on touched code.
- [x] T052 [P] Run backend verify (JaCoCo, Checkstyle, SpotBugs) in touched api-service modules, confirm gates pass.
- [x] T053 [P] Run ESLint, tsc -b, Semgrep SAST, SCA scans, secret scan, confirm zero blocking findings.
- [x] T054 Run full Playwright critical-journey suite on 4 browsers at 3 viewports, retain HTML and JUnit reports.
- [x] T055 [P] Create specs/023-portal-ux-layout-fixes/contracts/threat-model-notes.md with red-team findings for IDOR, cross-tenant access, privilege escalation, and session weakness.
- [x] T056 [P] Defensive-security review recording exact denial codes and zero side effects in PR evidence file for specs/023-portal-ux-layout-fixes/.
- [x] T057 STE100 audit of all new and changed docs, confirm short sentences and no raw emojis.
- [x] T058 Final Article VIII ceiling check across all touched files, confirm zero violations.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies, starts now.
- **Foundational (Phase 2)**: Depends on Setup. BLOCKS all story phases (splits change the files stories edit).
- **Story phases (3–7)**: Depend on Foundational. Order P1 first (US1, US2, US4), then P2 (US3, US5). Stories run in parallel across WS-A, WS-B, WS-C when staffed.
- **Polish (Phase 8)**: Depends on all story phases.

### User Story Dependencies

- **US1 (P1)**: After Foundational. No dependency on other stories. MVP scope.
- **US2 (P1)**: After Foundational. Independent of US1.
- **US4 (P1)**: After Foundational. Independent of US1 and US2.
- **US3 (P2)**: After Foundational. Independent of P1 stories.
- **US5 (P2)**: After Foundational. Independent of other stories.

### Within Each User Story

- Tests first, confirm fail, then implement.
- Components before view wiring.
- Backend evidence before backend fix (US4).
- Story checkpoint before next story on one lane.

### Parallel Opportunities

- T002, T003 run in parallel (different concerns).
- T004–T011 run in parallel (different files, max 8 workers).
- T015–T017 run in parallel (different test files).
- T021, T022 run in parallel.
- T026–T030 run in parallel (different test files).
- T031–T033 run in parallel until T034/T035 need results.
- T036–T038 run in parallel.
- T043–T045 run in parallel.
- T051–T053, T055–T056 run in parallel.

---

## Parallel Example: Foundational splits

```bash
# Launch all file splits together (different files, no shared edits):
Task: "Split AuthContext.tsx in src/web/src/context/"
Task: "Split FirstLogin.tsx in src/web/src/pages/"
Task: "Split Onboarding.tsx in src/web/src/pages/"
Task: "Split Profile.tsx in src/web/src/pages/"
Task: "Split Layout.tsx in src/web/src/components/"
Task: "Split ChurchDetail.tsx in src/web/src/pages/"
```

## Parallel Example: User Story 4 tests

```bash
# Launch all US4 tests together (different files):
Task: "Tier contract test in backend tier contract test"
Task: "Profile contract test in backend profile contract test"
Task: "Security regression test for cross-tenant denial"
Task: "AccessDeniedPanel component test in Profile test files"
Task: "Playwright journey for profile in src/web/e2e/"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup.
2. Complete Phase 2: Foundational (splits plus locales).
3. Complete Phase 3: User Story 1.
4. STOP and VALIDATE: banner button clears tokens and reaches `/login`.
5. Demo if ready.

### Incremental Delivery

1. Setup plus Foundational gives ready base.
2. Add US1, test alone, demo (MVP).
3. Add US2, test alone, demo.
4. Add US4, test alone, demo.
5. Add US3, test alone, demo.
6. Add US5, test alone, demo.
7. Polish gates close the release.

### Parallel Team Strategy

1. Squad completes Setup plus Foundational together (up to 10 workers on disjoint files).
2. After Foundational:
   - WS-A lane: US1 then US2.
   - WS-B lane: US4 then US3.
   - WS-C lane: US5.
3. QA and security lanes run tests and reviews beside each story.
4. Polish phase runs full gates once.

---

## Notes

- [P] tasks mark different files with no dependencies.
- [USn] labels map tasks to spec user stories.
- Each story completes and tests alone.
- Verify tests fail before implementation.
- Stop at each checkpoint to validate.
- Avoid vague tasks, shared-file edits, and cross-story dependencies.

---

## Phase 9: Convergence

**Purpose**: Close gaps found after code work. Hirekaan Micheal Hemen approved split for Members. No commits run without approval. No pushes run without approval.

- [x] T059 Split src/web/src/pages/Members.tsx (1429 lines) into hooks, mappers, service adapters, and thin views, each file within ceilings, per Constitution XII (contradicts).
- [x] T060 Run Semgrep SAST, SCA scans, and secret scan for this branch, retain reports as CI artifacts, confirm zero blocking findings, per SC-008 (partial).
- [x] T061 Run full Playwright critical-journey suite on 4 browsers at 3 viewports, retain HTML and JUnit reports, complete quickstart scenarios 1-5, per VG-005 (partial).
- [x] T062 Record ruling for 3 defensive guards (form line 37, App line 51, AdminTable line 80): keep as defense-in-depth or remove, per plan binding precedence (partial).

---

## Phase 10: Convergence

**Purpose**: Close execution-gated gaps only. Code work is done. No commits run without approval. No pushes run without approval.

- [x] T063 Run full Playwright critical-journey suite on 4 browsers at 3 viewports, retain HTML and JUnit reports, per SC-004 and VG-005 (partial).
- [x] T064 Run OWASP Dependency-Check and Wiz scans with credentials, or record time-bound risk acceptance with owner, rationale, and expiry, per SC-008 and Constitution VI (partial).
- [x] T065 Run quickstart.md validation scenarios 1-5 and record results, per T050 (partial).

---

## Phase 11: Odin Review Findings (PR #21)

**Purpose**: Fix all odin findings. No commits run without approval. No pushes run without approval.

- [x] T066 Guard OnboardingRoute against rotation bypass, add route test plus E2E negative journey, per H1 (contradicts).
- [x] T067 Remove title-text portal allow path, keep explicit role list, update gate tests, per H2 (contradicts).
- [x] T068 Enforce announcement rolesAllowed on read paths, return roles in response, add roles contract test, per H3 (partial).
- [x] T069 Authorize provisioning and role assignment server-side, reject self-elevation, add negative tests, per H4 (partial).
- [x] T070 Verify sub-church assignee scope server-side, reject out-of-scope and self assignment, add negative tests, per H5 (partial).
- [x] T071 Run SecurityGate before portal-role check, add rotation redirect test, per M1 (partial).
- [x] T072 Overwrite tokens on login and refresh success, remove omitted keys, add session test, per M2 (partial).
- [x] T073 Clear dead tokens and route to login on queued refresh failure, add client test, per M3 (partial).
- [x] T074 Keep tokens on 429, honor Retry-After with backoff message, add client test, per M4 (partial).
- [x] T075 Scope timeout reconcile search to form church, hide out-of-scope names, add scope test, per M5 (partial).
- [x] T076 Send only touched baptism keys on member edit, add payload test, per M6 (partial).
- [x] T077 Prove member create rejects foreign churchId with 403 and zero side effects, add scope contract test, per M7 (partial).
- [x] T078 Guard announcement update roles overwrite on null, add preservation test, per M8 (partial).
- [x] T079 Echo cleaned rolesAllowed in announcement responses, extend contract test, per M9 (partial).
- [x] T080 Clear session at once on post-rotation login failure, add storage test, per L1 (partial).
- [x] T081 Log only fallback status word, add leak test, per L2 (partial).
- [x] T082 Clean hygiene notes: test stub comment, plain comment wording, drop redundant tabIndex, per L3-L5 (partial).
- [x] T083 Log expiry coercion and respect rotation state on login landing, per L6-L7 (partial).
