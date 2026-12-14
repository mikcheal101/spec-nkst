# Tasks: Portal UX Leadership Fixes

**Input**: Design documents from `specs/025-portal-ux-leadership-fixes/`
**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/
**Branch**: `025-portal-ux-leadership-fixes`
**Decision Owner**: Hirekaan Micheal Hemen approves all commits. Do not commit or push without approval.
**Language**: ASD-STE100. Short sentences. Active voice.

**Tests**: Required. Spec FR-027 mandates TDD and 95 percent per layer. Write tests first. Confirm FAIL before fix.

**Organization**: Tasks group by user story. Each story stays independently testable.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Runs in parallel (different files, no dependencies).
- **[Story]**: Maps task to user story (US1..US7).
- Include exact file paths in descriptions.

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Baseline, inventory, and guardrails before any fix.

- [X] T001 Verify branch `025-portal-ux-leadership-fixes` and list touched files in `specs/025-portal-ux-leadership-fixes/evidence/inventory.md`
- [X] T002 [P] Record baseline Vitest run for touched web modules in `specs/025-portal-ux-leadership-fixes/evidence/baseline-web.md`
- [X] T003 [P] Record baseline backend test run for member/pastor/elder/deacon/user modules in `specs/025-portal-ux-leadership-fixes/evidence/baseline-api.md`
- [X] T004 [P] Confirm ESLint size gates (`max-lines`, `max-lines-per-function`) pass on touched files and record in `specs/025-portal-ux-leadership-fixes/evidence/size-conformance.md`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared validation, icon, and test helpers that all stories reuse.

**CRITICAL**: No user story work starts until this phase completes.

- [X] T005 Create shared phone rule `isValidPhone` (7 to 15 digits, optional leading plus, strip spaces/dashes/parentheses) in `src/web/src/shared/phoneValidation.ts`
- [X] T006 [P] Create shared email-null normalizer `normalizeEmailToNull` (blank/whitespace-only becomes null) in `src/web/src/shared/emailNormalize.ts`
- [X] T007 [P] Create shared backend phone validator and email normalizer unit tests first in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/application/validation/MemberContactValidatorTest.java`
- [X] T008 Verify shared helpers meet 95 percent coverage before story work in `src/web/src/shared/phoneValidation.test.ts`

**Checkpoint**: Foundation ready. Story work can start.

---

## Phase 3: User Story 1 - Correct profile access and stable loading (Priority: P1) 🎯 MVP

**Goal**: SUPER_ADMIN opens `/profile` with zero false denial and zero stuck loaders. Fail-closed stays for real denial.

**Independent Test**: Sign in as SUPER_ADMIN, open `/profile` Personal Info and Security, force secondary 403/404, confirm main form stays usable with settled loaders. Cross-tenant attempt still denies.

### Tests for User Story 1

- [X] T009 [P] [US1] Write failing Vitest for isolated secondary failure in `src/web/src/pages/Profile.accessDenied.test.tsx`
- [X] T010 [P] [US1] Write failing Vitest for loader settle states in `src/web/src/pages/Profile.coverage.test.tsx`
- [X] T011 [P] [US1] Write failing Playwright journey for profile access in `src/web/e2e/portal-ux-profile-access.spec.ts`

### Implementation for User Story 1

- [X] T012 [US1] Isolate main account load from secondary section requests in `src/web/src/pages/Profile.tsx`
- [X] T013 [US1] Render neutral/not-applicable fallback for missing member record in `src/web/src/pages/Profile.accountSection.tsx`
- [X] T014 [US1] Bind each loader to one request with settled states in `src/web/src/pages/Profile.personalForm.tsx`
- [X] T015 [US1] Keep server-side fail-closed denial and exact error copy in `src/web/src/pages/Profile.accessDenied.tsx`
- [X] T016 [US1] Run targeted Vitest + Playwright for US1 and confirm SC-001 in `specs/025-portal-ux-leadership-fixes/evidence/story-1-results.md`

**Checkpoint**: US1 fully functional and testable independently.

---

## Phase 4: User Story 2 - Phone-first member contact handling (Priority: P1)

**Goal**: Member create/edit requires phone, accepts blank email as null, rejects bad phone, allows repeats of null email.

**Independent Test**: Create two members with valid phone and blank email, confirm persistence with null email. Blank phone fails. Mobile self-service unaffected.

### Tests for User Story 2

- [X] T017 [P] [US2] Write failing Vitest for phone-required and email-optional labels in `src/web/src/pages/Members.create-validation.test.tsx`
- [X] T018 [P] [US2] Write failing backend contract tests for member-contact contract in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberContactContractTest.java`
- [X] T019 [P] [US2] Write failing Playwright journey for phone-first create in `src/web/e2e/portal-ux-member-contact.spec.ts`

### Implementation for User Story 2

- [X] T020 [US2] Apply phone-required and email-optional labels and inline errors in `src/web/src/pages/members/MemberIdentityFields.tsx`
- [X] T021 [US2] Wire shared phone and email normalizers into submit payload in `src/web/src/pages/members/useMemberSubmit.ts`
- [X] T022 [US2] Normalize blank email to null before validation and uniqueness in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java`
- [X] T023 [US2] Enforce phone rule (7 to 15 digits, optional plus, strip separators) with 422 field errors in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberController.java`
- [X] T024 [US2] Add deterministic Liquibase migration with fail-closed preconditions for email-null uniqueness in `src/api/api-service/src/main/resources/db/changelog/migrations/005-member-email-null.xml` and register the include in `src/api/api-service/src/main/resources/db/changelog/db.changelog-master.xml`
- [X] T025 [US2] Run targeted web + API + Playwright for US2 and confirm SC-011 in `specs/025-portal-ux-leadership-fixes/evidence/story-2-results.md`

**Checkpoint**: US1 and US2 both work independently.

---

## Phase 5: User Story 3 - Session-safe temporary password flow (Priority: P1)

**Goal**: Temporary password modal is high-contrast with clean copy gap. Copy and close never log out the creator.

**Independent Test**: Create member, copy password, close with "I have saved it", confirm admin session stays active 10 of 10 times.

### Tests for User Story 3

- [X] T026 [P] [US3] Write failing Vitest for session preservation on copy/close in `src/web/src/pages/Members.create-outcomes-a.test.tsx`
- [X] T027 [P] [US3] Write failing Playwright journey for temp-password session in `src/web/e2e/portal-ux-temp-password.spec.ts`

### Implementation for User Story 3

- [X] T028 [US3] Isolate creator session from new member credentials in `src/web/src/hooks/useAuth.ts`
- [X] T029 [US3] Use clipboard-only copy with fallback instruction in `src/web/src/components/CredentialReveal.tsx`
- [X] T030 [US3] Apply light high-contrast surface and 12-16px password-to-button gap in `src/web/src/pages/members/MemberConfirmDialogs.tsx`
- [X] T031 [US3] Run targeted tests for US3 and confirm SC-010 in `specs/025-portal-ux-leadership-fixes/evidence/story-3-results.md`

**Checkpoint**: US1-US3 all work independently.

---

## Phase 6: User Story 4 - Leadership management for pastors, elders, deacons (Priority: P2)

**Goal**: Authorized users assign, view, update, and remove titles on existing members only. Removal keeps member and marks title inactive.

**Independent Test**: Assign, view, update, remove pastor/elder/deacon on existing member. Member and church views reflect each change. No dead links.

### Tests for User Story 4

- [X] T032 [P] [US4] Write failing Vitest for assignment-only flow in `src/web/src/pages/Pastors.test.tsx`
- [X] T033 [P] [US4] Write failing backend contract tests for leadership-assignment contract in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/pastor/api/PastorAssignmentContractTest.java`
- [X] T034 [P] [US4] Write failing Playwright journey for leadership assign/remove in `src/web/e2e/portal-ux-leadership.spec.ts`

### Implementation for User Story 4

- [X] T035 [US4] Expose assignment-only entry points with no dead links in `src/web/src/components/LayoutNav.tsx`
- [X] T036 [US4] Implement title assign/update/remove on existing members in `src/web/src/pages/Pastors.tsx`
- [X] T037 [US4] Mirror elder and deacon flows on existing members in `src/web/src/pages/Elders.tsx`
- [X] T038 [US4] Mirror deacon flow and reflect titles in member views in `src/web/src/pages/Deacons.tsx`
- [X] T039 [US4] Enforce assign authority and title-inactive removal server-side in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/pastor/application/service/PastorServiceImpl.java`
- [X] T040 [US4] Run targeted tests for US4 and confirm SC-014 in `specs/025-portal-ux-leadership-fixes/evidence/story-4-results.md`

**Checkpoint**: US1-US4 all work independently.

---

## Phase 7: User Story 5 - Usable Settings Manage Users page (Priority: P2)

**Goal**: Manage Users explains purpose, role dropdowns work, Disable/Enable and Reset Credentials work with feedback, Direct Permissions control removed.

**Independent Test**: Assign role, disable/enable, reset credentials with feedback. Zero Direct Permissions controls show.

### Tests for User Story 5

- [X] T041 [P] [US5] Write failing Vitest for role dropdown and row actions in `src/web/src/pages/Settings.test.tsx`
- [X] T042 [P] [US5] Write failing backend contract tests for manage-users contract in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/ManageUsersContractTest.java`
- [X] T043 [P] [US5] Write failing Playwright journey for Manage Users in `src/web/e2e/portal-ux-manage-users.spec.ts`

### Implementation for User Story 5

- [X] T044 [US5] Add STE100 helper text and fix role dropdown open/save in `src/web/src/pages/Settings.tsx`
- [X] T045 [US5] Fix Disable/Enable and Reset Credentials confirm and feedback in `src/web/src/pages/Settings.tsx` (plus one-line auth CORS PATCH allow in `src/api/auth/.../config/WebSecurityConfig.java`, documented in story-5 evidence)
- [X] T046 [US5] Remove Direct Permissions control from row in `src/web/src/pages/Settings.tsx`
- [X] T047 [US5] Run targeted tests for US5 and confirm SC-015 in `specs/025-portal-ux-leadership-fixes/evidence/story-5-results.md`

**Checkpoint**: US1-US5 all work independently.

---

## Phase 8: User Story 6 - Clean portal layout and control polish (Priority: P2)

**Goal**: Cards, spacing, inputs, icons, dropdowns, breadcrumbs, search, modals, tables, sidebar all meet layout contract on desktop and 375px.

**Independent Test**: Walk all affected screens on desktop and 375px. Confirm SC-002 through SC-009, SC-012, SC-013.

### Tests for User Story 6

- [X] T048 [P] [US6] Write failing Vitest for card focus and clear-button rules in `src/web/src/components/Layout.test.tsx`
- [X] T049 [P] [US6] Write failing Playwright layout sweep in `src/web/e2e/portal-ux-layout-polish.spec.ts`

### Implementation for User Story 6

- [X] T050 [US6] Remove card outer focus rings and set 24px tab gap in `src/web/src/styles/utilities.css`
- [X] T051 [US6] Replace centered Clear links with inline trailing clear buttons in `src/web/src/pages/Profile.fields.tsx`
- [X] T052 [US6] Replace Facebook icon with Church/Building2 inline header in `src/web/src/pages/Churches.tsx`
- [X] T053 [US6] Fix opaque Parent Church menu above footer in `src/web/src/components/ChurchCombobox.tsx`
- [X] T054 [US6] Fix one-line breadcrumb row in `src/web/src/pages/ChurchDetail.tsx`
- [X] T055 [US6] Fix inside-input search icon in `src/web/src/pages/ChurchDetail.tsx` (landed at real host `ChurchDetailAdminTable.tsx` `SearchField`, documented in story-6 evidence)
- [X] T056 [US6] Widen Assign Sub-Church Administrator modal in `src/web/src/pages/ChurchDetailAssignModal.tsx`
- [X] T057 [US6] Align ACTIONS header and row buttons in `src/web/src/pages/ChurchDetailAdminTable.tsx`
- [X] T058 [US6] Remove Admins entry and redirect legacy routes in `src/web/src/components/LayoutSidebar.tsx`
- [X] T059 [US6] Run targeted tests for US6 and confirm SC-002 to SC-009 plus SC-012 and SC-013 in `specs/025-portal-ux-leadership-fixes/evidence/story-6-results.md`

**Checkpoint**: US1-US6 all work independently.

---

## Phase 9: User Story 7 - Removal of unrequested governance and dead code (Priority: P3)

**Goal**: Zero unrequested governance labels remain. Zero dead code in touched modules. Zero regressions.

**Independent Test**: Search touched files for removed labels and dead symbols. Lint, build, tests pass.

- [X] T060 [US7] Remove unrequested governance copy and placeholder controls in `src/web/src/pages/Settings.tsx`
- [X] T061 [US7] Remove dead imports, routes, branches, and commented blocks across touched web files listed in `specs/025-portal-ux-leadership-fixes/evidence/inventory.md`
- [X] T062 [US7] Remove dead backend branches and unused helpers in touched member/pastor/user services under `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/`
- [X] T063 [US7] Confirm zero regressions and record SC-016 in `specs/025-portal-ux-leadership-fixes/evidence/story-7-results.md`

**Checkpoint**: All user stories independently functional.

---

## Phase 10: Polish & Cross-Cutting Concerns

**Purpose**: Full gates and release evidence.

- [X] T064 Run full quickstart validation per `specs/025-portal-ux-leadership-fixes/quickstart.md` and record in `specs/025-portal-ux-leadership-fixes/evidence/quickstart-results.md`
- [X] T065 [P] Run ESLint + Checkstyle + type checks with size gates on all touched files and record in `specs/025-portal-ux-leadership-fixes/evidence/static-analysis.md`
- [X] T066 [P] Run Semgrep + SCA + secret scan and record in `specs/025-portal-ux-leadership-fixes/evidence/security-scans.md`
- [X] T067 [P] Run full in-scope Vitest + backend + Playwright suites with 95 percent coverage evidence in `specs/025-portal-ux-leadership-fixes/evidence/coverage.md`
- [X] T068 Run threat-model review with exact denial codes and zero side-effect proof in `specs/025-portal-ux-leadership-fixes/evidence/threat-model.md`

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies. Starts immediately.
- **Foundational (Phase 2)**: Depends on Setup. BLOCKS all user stories.
- **User Stories (Phase 3-9)**: All depend on Foundational completion. US1-US3 are P1 and lead. US4-US6 are P2. US7 is P3.
- **Polish (Phase 10)**: Depends on all desired stories.

### User Story Dependencies

- **US1 (P1)**: Starts after Foundational. No dependencies on other stories.
- **US2 (P1)**: Starts after Foundational. Uses shared phone/email helpers from Phase 2. Independently testable.
- **US3 (P1)**: Starts after Foundational. Uses US2 member create for session proof but testable on its own.
- **US4 (P2)**: Starts after Foundational. Uses existing member records. Independently testable.
- **US5 (P2)**: Starts after Foundational. Independently testable.
- **US6 (P2)**: Starts after Foundational. Touches distinct files from US1-US5 except shared styles. Independently testable.
- **US7 (P3)**: Starts after US1-US6 file changes land. Cleans only touched modules.

### Within Each User Story

- Tests FIRST and FAIL before implementation.
- Validators and normalizers before controllers and UI wiring.
- Core fix before integration with other stories.
- Story evidence file before next story.

### Parallel Opportunities

- T002, T003, T004 run in parallel (different evidence files).
- T006, T007 run in parallel (web helper vs backend test).
- T009, T010, T011 run in parallel (different test files).
- T017, T018, T019 run in parallel (web test, backend test, E2E).
- T026, T027 run in parallel. T032, T033, T034 run in parallel. T041, T042, T043 run in parallel. T048, T049 run in parallel.
- T065, T066, T067 run in parallel (static, security, coverage evidence).
- US phases can run in parallel once Foundational completes if workers use disjoint files. Never assign overlapping files to two workers at once.

---

## Parallel Example: User Story 1

```bash
# Launch all tests for User Story 1 together:
Task: "Write failing Vitest for isolated secondary failure in src/web/src/pages/Profile.accessDenied.test.tsx"
Task: "Write failing Vitest for loader settle states in src/web/src/pages/Profile.coverage.test.tsx"
Task: "Write failing Playwright journey for profile access in src/web/e2e/portal-ux-profile-access.spec.ts"
```

## Parallel Example: User Story 2

```bash
# Launch all tests for User Story 2 together:
Task: "Write failing Vitest for phone-required and email-optional labels in src/web/src/pages/Members.create-validation.test.tsx"
Task: "Write failing backend contract tests for member-contact contract in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberContactContractTest.java"
Task: "Write failing Playwright journey for phone-first create in src/web/e2e/portal-ux-member-contact.spec.ts"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup.
2. Complete Phase 2: Foundational.
3. Complete Phase 3: US1.
4. STOP and VALIDATE per quickstart Step 1.
5. Demo if ready.

### Incremental Delivery

1. Setup + Foundational. Foundation ready.
2. Add US1. Test. Demo (MVP).
3. Add US2. Test. Demo.
4. Add US3. Test. Demo.
5. Add US4. Test. Demo.
6. Add US5. Test. Demo.
7. Add US6. Test. Demo.
8. Add US7 + Polish. Full gates. Release evidence.

### Parallel Team Strategy

With multiple workers (max 10, disjoint files only):

1. Workers complete Setup + Foundational together.
2. Once Foundational done:
   - Worker A: US1 + US3 (profile + session).
   - Worker B: US2 (member contact web + API).
   - Worker C: US4 (leadership web + API).
   - Worker D: US5 (Manage Users).
   - Worker E: US6 (layout polish).
3. Parent merges evidence files and runs Polish gates.

---

## Notes

- [P] tasks use different files with no dependencies.
- [Story] label maps each story task for traceability.
- Each user story stays independently completable and testable.
- Verify tests fail before fix.
- Stop at each checkpoint and validate the story on its own.
- Respect size ceilings: 180 lines per `*.tsx`, 200 lines per `*.ts`/`*.java`, 35 lines per function.
- Avoid vague tasks, same-file conflicts, and cross-story coupling.

---

## Phase 11: Convergence

- [X] T069 Record a time-bound size-ceiling exception or split over-ceiling files per Constitution XII (contradicts)
- [X] T070 Reorder createPastor null guard before log dereference per FR-022 (partial)
- [X] T071 Run OWASP Dependency-Check or record risk acceptance per Constitution VI (missing)
- [X] T072 Run full four-browser Playwright matrix per Constitution VII (partial)
- [X] T073 Fix order-dependent auth test and TierAuditLedgerIT failure or record exception per Constitution IV (partial)
- [X] T074 Raise churchAdmin.application.service branch cover to 95 percent or record exception per Constitution IV (partial)

---

## Phase 12: Odin Review Fixes (PR 23)

- [X] T075 Fix CI breaker: revert mandatory `before_specify` hook and verify `GitAutomationSafetyTest` green
- [X] T076 Fix web privilege widening: per-action role/account gates in Manage Users
- [X] T077 Fix member edit bypass: share create trim/phone/email-null rules
- [X] T078 Fix web smalls: revoke confirm, legacy routes, dead client, trim lookup, search keyboard access
- [X] T079 Fix pastor null-church write and refuse silent member move
- [X] T080 Fix service phone backstop, guest phone rule, unified 422 shape
- [X] T081 Fix migration 005 precheck/rollback and CORS review comment
- [X] T082 Fix contract method mismatch, honesty notes, traceability pointers
- [X] T083 File odin report in `specs/025-portal-ux-leadership-fixes/evidence/odin-review.md`

---

## Phase 13: Odin Round-2 Fixes

- [X] T084 Fix Add-User gate bypass: button, picker, handler, step-up re-checks, audit gate
- [X] T085 Rewrite contract guard to real shapes and add DELETE revoke route
- [X] T086 Reconcile evidence arithmetic and leave F3 honestly open
- [X] T087 Fix hook comment, security summary, migration rollback, null-branch comment
- [X] T088 Record round-2 verdict in `specs/025-portal-ux-leadership-fixes/evidence/odin-review.md`

---

## Phase 14: Odin Deferred Fixes (no owner call needed)

- [X] T089 Inject church-scope check in pastor create/update with denial test in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/pastor/application/service/PastorServiceImpl.java`
- [X] T090 Unify guest phone errors to 422 field shape in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberGuestCredentialSupport.java`
- [X] T091 Canonicalize phone before guest duplicate pre-check in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberGuestCredentialSupport.java`
- [X] T092 Move new hardcoded user strings to `src/web/src/shared/i18n/en.json` with `t()` references and key tests
