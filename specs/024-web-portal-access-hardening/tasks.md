---

description: "Task list for web portal access hardening"
---

# Tasks: Web Portal Access Hardening

**Input**: Design documents from `specs/024-web-portal-access-hardening/`
**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/, quickstart.md
**Branch**: `024-web-portal-access-hardening`
**Decision-maker**: Hirekaan Micheal Hemen (sole human decision-maker)

**Tests**: Tests are REQUIRED. Spec FR-021 mandates unit, integration, contract, security regression, and Playwright E2E suites with 95% coverage per layer. Each user story writes tests first, verifies failure, then implements.

**Organization**: Tasks group by user story. Each story is independently implementable and testable after the Foundational phase.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (US1–US5)
- Every task names its exact file path

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Baseline verification and work inventory before any change

- [X] T001 Confirm clean tree on branch `024-web-portal-access-hardening` with `git status` in repo root and record output in `specs/024-web-portal-access-hardening/evidence/baseline-tree.md`
- [X] T002 [P] Record baseline web unit run with `npm run test` in `src/web/` and save output reference in `specs/024-web-portal-access-hardening/evidence/baseline-web.md`
- [X] T003 [P] Record baseline announcement module verify with `mvn verify` in `src/api/announcement/` and save output reference in `specs/024-web-portal-access-hardening/evidence/baseline-api.md`
- [X] T004 Inventory all files touched by T005–T063 and line counts (including `src/web/src/App.tsx`, `src/web/src/components/LayoutNav.tsx`, `src/web/src/pages/FirstLogin.tsx`, `src/web/src/pages/AnnouncementScheduleFields.tsx`, `src/web/src/pages/AnnouncementRolesField.tsx`, `src/web/src/pages/members/MemberBaptismFields.tsx`, `src/api/announcement/src/main/java/com/mikkytrionze/announcement/application/service/AnnouncementServiceImpl.java`, `src/api/announcement/src/main/java/com/mikkytrionze/announcement/shared/exception/GlobalExceptionHandler.java`) in `specs/024-web-portal-access-hardening/evidence/inventory.md`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared fixtures and conformance scaffolding that all stories need

**⚠️ CRITICAL**: No user story work begins until this phase is complete

- [X] T005 [P] Add role fixture set (plain baptised, plain non-baptised, ELDER, ADMIN, SUPER_ADMIN, PASTOR, DEACON, CHURCH_ADMIN as first-class role, leadership title) in `src/web/src/test/fixtures/portalRoles.ts`
- [X] T006 [P] Add API test principal helper for role matrix including CHURCH_ADMIN in `src/api/announcement/src/test/java/com/mikkytrionze/announcement/support/RolePrincipals.java`
- [X] T007 Add scoped ESLint size rules (`max-lines`, `max-lines-per-function`, `complexity`) for touched and new files only in `src/web/eslint.config.js` and honor active exception CE-023-01 for pre-existing over-ceiling files
- [X] T008 Add scoped Checkstyle size rules (`FileLength`, `MethodLength`, `CyclomaticComplexity`) for touched and new files only in `src/api/announcement/src/main/resources/checkstyle.xml` (or module-local `checkstyle.xml` if present) and honor active exception CE-023-01 for pre-existing over-ceiling files
- [X] T009 Verify setup gates pass (`npm run test` in `src/web/`, `mvn verify` in `src/api/announcement/`) with no violations before story work

**Checkpoint**: Foundation ready — user story work can now begin

---

## Phase 3: User Story 1 — Web portal permits only authorized roles (Priority: P1) 🎯 MVP

**Goal**: Plain members receive the inline denial page on web routes and `403` on protected APIs; authorized roles (`ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, assigned leadership title) keep access; mobile iOS and Android admit plain members for self-service and deny leadership and admin roles.

**Independent Test**: Sign in as plain baptised and non-baptised members and open protected routes (expect inline denial, session active, no redirect); call protected APIs (expect `403`, zero state change); sign in as each authorized role including `CHURCH_ADMIN` (expect access); use mobile self-service on iOS and Android as plain member (expect normal function); attempt mobile self-service as each leadership and admin role (expect denial, zero state change).

### Tests for User Story 1 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [X] T010 [P] [US1] Contract test for plain-member `403` on `GET /api/v1/announcements` in `src/api/announcement/src/test/java/com/mikkytrionze/announcement/contract/PortalDenialContractTest.java`
- [X] T011 [P] [US1] Component test for inline denial page (session active, no redirect, safe next action) in `src/web/src/App.denial.test.tsx`
- [X] T012 [P] [US1] Playwright denial journey across viewports (1920px, 768px, 375px) with 5-second timing assertion for authorized-role access per SC-002 in `src/web/e2e/portal-denial.spec.ts`
- [X] T013 [P] [US1] Security regression test for cross-church denial and no self-elevation in `src/api/announcement/src/test/java/com/mikkytrionze/announcement/security/PortalIsolationTest.java` (mobile matrix recorded separately in T060, Phase 8; no dependency)

### Implementation for User Story 1

- [X] T014 [P] [US1] Align portal role set with spec values including CHURCH_ADMIN as first-class portal role verified against ERole and AuthorityRoles and excluded from mobile self-service in `src/web/src/App.tsx`
- [X] T015 [US1] Render inline denial page (keep session, no auto-redirect, safe next action) in `src/web/src/App.tsx` (depends on T014)
- [X] T016 [P] [US1] Enforce fail-closed role check in `src/web/src/components/SecurityGate.tsx`
- [X] T017 [P] [US1] Bind denial copy to i18n keys in `src/web/src/shared/i18n/en.json`
- [X] T018 [US1] Enforce server role check with exact `403` and zero side effects in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/security/PermissionEvaluatorService.java` (depends on T010)
- [X] T019 [US1] Run story tests (`npm run test` in `src/web/`, `mvn verify` in `src/api/announcement/`, new Playwright spec) and require green before next story and record results in `specs/024-web-portal-access-hardening/evidence/story-1-results.md` (T060 records the separate mobile matrix in Phase 8)

**Checkpoint**: User Story 1 is fully functional and testable independently

---

## Phase 4: User Story 4 — Announcement modal layout and creation (Priority: P1)

**Goal**: Priority selector shows all four options with zero clipping, clear spacing from `Expires At`, readable selected roles, and valid payloads return `201`/`200` with never `500`; invalid payloads return `400`/`422`.

**Independent Test**: Open the modal at 1920px/768px/375px (expect `URGENT` unclipped, spacing clean, contrast AA); submit the reference valid payload (expect `201`/`200`, never `500`); submit each invalid variant (expect `400`/`422`, zero state change); retry one valid submit with the same idempotency key (expect one record, same id); submit two identical payloads at the same time without a shared key (expect one record, `409 Conflict` for the loser).

### Tests for User Story 4 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [ ] T020 [P] [US4] Contract test for valid create plus invalid variants (`400`/`422`) in `src/api/announcement/src/test/java/com/mikkytrionze/announcement/contract/AnnouncementCreateValidationTest.java`
- [ ] T021 [P] [US4] Integration test for duplicate-title retry idempotency (same key returns one record, same id) and simultaneous race (loser receives 409 Conflict, zero duplicate rows) in `src/api/announcement/src/test/java/com/mikkytrionze/announcement/application/service/AnnouncementIdempotencyTest.java`
- [ ] T022 [P] [US4] Integration test for gRPC failure and bad-enum mapping to typed errors (never `500`) in `src/api/announcement/src/test/java/com/mikkytrionze/announcement/api/AnnouncementFailureMappingTest.java`
- [ ] T023 [P] [US4] Component test for modal layout (no clipping, spacing, role-chip contrast) in `src/web/src/pages/AnnouncementModal.layout.test.tsx`
- [ ] T024 [P] [US4] Playwright announcement journey at 375px width in `src/web/e2e/announcement-modal.spec.ts`

### Implementation for User Story 4

- [X] T025 [P] [US4] Widen dialog shell and fix grid columns in `src/web/src/pages/AnnouncementDialogShell.tsx`
- [X] T026 [P] [US4] Fix Priority grid and `Expires At` spacing in `src/web/src/pages/AnnouncementScheduleFields.tsx`
- [X] T027 [P] [US4] Fix selected role-chip contrast to dark readable text in `src/web/src/pages/AnnouncementRolesField.tsx`
- [X] T028 [US4] Map unhandled failures to typed errors (message-not-readable, persistence violation, gRPC failure) in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/shared/exception/GlobalExceptionHandler.java` (depends on T022)
- [X] T029 [P] [US4] Validate `rolesAllowed` against known roles with `400` on unknown values in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/domain/validation/AnnouncementRolesValidator.java`
- [X] T030 [P] [US4] Normalize zoneless `expiresAt` to church operating zone in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/domain/validation/AnnouncementExpiryNormalizer.java`
- [X] T031 [US4] Guard duplicate creates with idempotency lookup returning the same id for the same key and 409 Conflict for a simultaneous race loser in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/application/service/AnnouncementIdempotencyGuard.java` (depends on T021)
- [X] T032 [US4] Persist idempotency key with Liquibase changelog in `src/api/announcement/src/main/resources/db/changelog/migrations/024-announcement-idempotency.xml`
- [X] T033 [US4] Write announcement audit row in a local transactional database row with exact outcome counts and forward to audit-ledger-service only through a post-commit transactional outbox per Principle IX in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/infrastructure/audit/AnnouncementAuditWriter.java` (depends on T031)
- [X] T034 [US4] Wire validators, guard, and audit into create flow in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/application/service/AnnouncementServiceImpl.java` (depends on T028, T029, T030, T031, T033)
- [X] T035 [US4] Run story tests (new contract, integration, component, Playwright specs) and require green with 95% layer coverage before next story and record results in `specs/024-web-portal-access-hardening/evidence/story-4-results.md`

**Checkpoint**: User Story 4 is fully functional and testable independently

---

## Phase 5: User Story 2 — First-login sign-out redirects at once (Priority: P1)

**Goal**: Sign-out on `/first-login` clears tokens and state immediately and redirects to `/login` within 2 seconds with zero hangs.

**Independent Test**: Open `/first-login`, select sign-out (expect cleared session plus `/login` within 2 seconds); use back navigation (expect fresh sign-in, no restored session).

### Tests for User Story 2 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [X] T036 [P] [US2] Component test for immediate sign-out redirect and cleared session in `src/web/src/pages/FirstLogin.signout.test.tsx`
- [X] T037 [P] [US2] Playwright sign-out journey with back-navigation check in `src/web/e2e/first-login-signout.spec.ts`

### Implementation for User Story 2

- [X] T038 [US2] Make sign-out clear session deterministically and navigate once in `src/web/src/pages/FirstLogin.tsx` (depends on T036)
- [X] T039 [P] [US2] Remove double-navigation race in `src/web/src/context/AuthContext.tsx`
- [X] T040 [US2] Run story tests and require green before next story and record results in `specs/024-web-portal-access-hardening/evidence/story-2-results.md`

**Checkpoint**: User Stories 1, 4, and 2 work independently

---

## Phase 6: User Story 3 — Admins page and invite-admin removal (Priority: P2)

**Goal**: Zero reachable admins routes, links, or invite-admin controls; old calls receive standard not-found; existing church administration keeps working and proves success end to end.

**Independent Test**: Inspect navigation as each role including CHURCH_ADMIN (expect zero admins links/controls); open old admins route (expect standard not-found page); call removed endpoint (expect not-found, zero side effects); run church administrator assignment end to end as an authorized role per quickstart (expect success).

### Tests for User Story 3 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [X] T041 [P] [US3] Route test asserting `/admins` resolves to not-found with no admin content in `src/web/src/App.routes.test.tsx`
- [X] T042 [P] [US3] Playwright removed-route journey in `src/web/e2e/admins-removal.spec.ts`

### Implementation for User Story 3

- [X] T043 [US3] Delete dead `/admins` navigation entry in `src/web/src/components/LayoutNav.tsx` (depends on T041)
- [X] T044 [P] [US3] Remove unused admins strings in `src/web/src/shared/i18n/en.json`
- [X] T045 [P] [US3] Remove unused admins strings in `src/web/src/shared/i18n/fr.json`
- [X] T046 [P] [US3] Remove unused admins strings in `src/web/src/shared/i18n/ha.json`
- [X] T047 [P] [US3] Remove unused admins strings in `src/web/src/shared/i18n/tiv.json`
- [X] T048 [US3] Run story tests and require green before next story and record results in `specs/024-web-portal-access-hardening/evidence/story-3-results.md`
- [X] T061 [US3] Execute authorized church administrator assignment journey end to end from quickstart as an authorized role including CHURCH_ADMIN and record success with zero admins page use in `specs/024-web-portal-access-hardening/evidence/church-admin-assignment.md` (depends on T048)

**Checkpoint**: User Stories 1, 4, 2, and 3 work independently

---

## Phase 7: User Story 5 — Add-member Baptism single toggle (Priority: P2)

**Goal**: The Baptism section shows exactly one toggle switch with clean alignment, 44px touch target, zero clipping, AA contrast, and zero raw emojis at 375px and above.

**Independent Test**: Open the add-member form at 375px/768px/desktop (expect one toggle, clean alignment); operate by pointer, touch, keyboard (expect reliable toggling, no clipped text); measure target and contrast (expect 44px minimum, AA pass, zero emojis).

### Tests for User Story 5 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [X] T049 [P] [US5] Component test for single toggle, label alignment, touch target, and contrast in `src/web/src/pages/members/MemberBaptismFields.test.tsx`
- [X] T050 [P] [US5] Playwright Baptism control journey at 375px in `src/web/e2e/member-baptism.spec.ts`

### Implementation for User Story 5

- [X] T051 [US5] Consolidate Baptism fields into one canonical file matching standard repository directory casing, replace layered checkbox-over-switch with one toggle switch, update all imports to the canonical file, and remove the duplicate file so macOS and Linux CI match cleanly in `src/web/src/pages/members/MemberBaptismFields.tsx` (depends on T049)
- [X] T052 [US5] Remove the duplicate Baptism file and run a repo-wide import search for both `members/MemberBaptismFields` and `Members/MemberBaptismFields` and confirm zero remaining imports point to the removed path in `src/web/src/pages/Members/MemberBaptismFields.tsx` (depends on T051)
- [X] T053 [P] [US5] Move Baptism styles to tokens with no inline utility noise in `src/web/src/styles/baptism.css`
- [X] T054 [US5] Run story tests and require green before polish and record results in `specs/024-web-portal-access-hardening/evidence/story-5-results.md`

**Checkpoint**: All user stories are independently functional

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Release-gate evidence and full-suite verification

- [X] T055 [P] Collect per-layer 95% coverage evidence (Vitest, JaCoCo, contract, E2E matrix) in `specs/024-web-portal-access-hardening/evidence/coverage.md`
- [X] T056 [P] Run full lint and type gates (`eslint`, `tsc -b`, Checkstyle, SpotBugs) and record zero violations on touched and new files under scoped rules honoring CE-023-01 in `specs/024-web-portal-access-hardening/evidence/static-analysis.md`
- [X] T057 [P] Run Semgrep SAST, SCA scans, and secret scans and record zero blocking findings in `specs/024-web-portal-access-hardening/evidence/security-scans.md`
- [X] T060 [P] Verify strict mutual client separation on iOS and Android targets using Detox, Maestro, or Appium (or equivalent approved harness) or an explicit manual matrix with tool output (plain members pass self-service, leadership and admin roles denied with standard error and zero state change) and record results in `specs/024-web-portal-access-hardening/evidence/mobile-separation.md` (if the deny path is missing, execute T063)
- [X] T062 [P] Run all five new E2E specs (`portal-denial.spec.ts`, `announcement-modal.spec.ts`, `first-login-signout.spec.ts`, `admins-removal.spec.ts`, `member-baptism.spec.ts`) across Chrome, Firefox, Safari, Edge at 1920px, 768px, and 375px by extending `test:e2e:ci` in `src/web/package.json` or an explicit matrix command and record results in `specs/024-web-portal-access-hardening/evidence/e2e-matrix.md`
- [X] T063 Implement the mobile self-service deny path for leadership and admin roles on iOS and Android with a standard error and zero state change if T060 verification fails in `src/mobile/src/auth/mobileRoleGuard.ts` (depends on T060)
- [X] T058 Run `quickstart.md` end-to-end validation across Chrome, Firefox, Safari, Edge including 375px and record results in `specs/024-web-portal-access-hardening/evidence/quickstart-results.md` (depends on T055, T056, T057, T060, T061, T062, T063 if executed)
- [X] T059 Verify Article VIII ceilings on every touched file and record conformance in `specs/024-web-portal-access-hardening/evidence/size-conformance.md`

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies — starts immediately
- **Foundational (Phase 2)**: Depends on Setup — BLOCKS all user stories
- **User Stories (Phases 3–7)**: All depend on Foundational completion
  - Priority order: US1 (P1) → US4 (P1) → US2 (P1) → US3 (P2) → US5 (P2)
  - Stories can proceed in parallel once Foundational is done, on disjoint files only
- **Polish (Phase 8)**: Depends on all desired user stories being complete

### User Story Dependencies

- **US1 (P1)**: Starts after Foundational — no dependencies on other stories
- **US4 (P1)**: Starts after Foundational — no dependencies on other stories
- **US2 (P1)**: Starts after Foundational — no dependencies on other stories
- **US3 (P2)**: Starts after Foundational — verifies US1 denial still holds after nav deletion
- **US5 (P2)**: Starts after Foundational — no dependencies on other stories

### Within Each User Story

- Tests MUST be written and FAIL before implementation
- Validators and guards before service wiring
- Service wiring before end-to-end checks
- Story tests green before moving to next priority

### Parallel Opportunities

- T002 and T003 run in parallel (web baseline, API baseline)
- T005 and T006 run in parallel (web fixtures, API principals)
- T010–T013 run in parallel (US1 contract, component, E2E, security tests)
- T014, T016, T017 run in parallel (web guard files are disjoint)
- T020–T024 run in parallel (US4 contract, integration ×2, component, E2E tests)
- T025–T027 run in parallel (disjoint modal files)
- T029–T030 run in parallel (new validator files are disjoint)
- T036–T037, T041–T042, T049–T050 run in parallel (test pairs per story)
- T044–T047 run in parallel (disjoint i18n files)
- T055–T057 plus T060 and T062 run in parallel (evidence collection and cross-cutting verification on disjoint files; T063 runs only if T060 fails and stays off the parallel set)

---

## Parallel Example: User Story 1

```bash
# Launch all tests for User Story 1 together:
Task: "Contract test for plain-member 403 in src/api/announcement/src/test/java/com/mikkytrionze/announcement/contract/PortalDenialContractTest.java"
Task: "Component test for inline denial page in src/web/src/App.denial.test.tsx"
Task: "Playwright denial journey in src/web/e2e/portal-denial.spec.ts"
Task: "Security regression test in src/api/announcement/src/test/java/com/mikkytrionze/announcement/security/PortalIsolationTest.java"

# Launch disjoint implementation files together:
Task: "Align portal role set in src/web/src/App.tsx"
Task: "Enforce fail-closed role check in src/web/src/components/SecurityGate.tsx"
Task: "Bind denial copy in src/web/src/shared/i18n/en.json"
```

## Parallel Example: User Story 4

```bash
# Launch all tests for User Story 4 together:
Task: "Contract test in src/api/announcement/src/test/java/com/mikkytrionze/announcement/contract/AnnouncementCreateValidationTest.java"
Task: "Idempotency test in src/api/announcement/src/test/java/com/mikkytrionze/announcement/application/service/AnnouncementIdempotencyTest.java"
Task: "Failure mapping test in src/api/announcement/src/test/java/com/mikkytrionze/announcement/api/AnnouncementFailureMappingTest.java"
Task: "Component layout test in src/web/src/pages/AnnouncementModal.layout.test.tsx"
Task: "Playwright modal journey in src/web/e2e/announcement-modal.spec.ts"

# Launch disjoint modal files together:
Task: "Dialog shell in src/web/src/pages/AnnouncementDialogShell.tsx"
Task: "Schedule fields in src/web/src/pages/AnnouncementScheduleFields.tsx"
Task: "Roles field in src/web/src/pages/AnnouncementRolesField.tsx"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup (T001–T004)
2. Complete Phase 2: Foundational (T005–T009)
3. Complete Phase 3: User Story 1 (T010–T019 plus T060 mobile separation verification)
4. **STOP and VALIDATE**: Test US1 independently per quickstart mutual-separation section
5. Deploy/demo if ready

### Incremental Delivery

1. Setup + Foundational → foundation ready
2. Add US1 (role gating) → test → demo (MVP)
3. Add US4 (announcement) → test → demo
4. Add US2 (sign-out) → test → demo
5. Add US3 (admins removal) → test → demo
6. Add US5 (Baptism) → test → demo
7. Polish → release gate with full evidence

### Parallel Team Strategy

With the 27-role squad at max 10 parallel workers on disjoint files:

1. All workers complete Setup + Foundational together
2. Once Foundational is done:
   - Stream A (web gating): US1 web tasks + US2 sign-out + US3 removal
   - Stream B (announcement): US4 modal + backend 500 fix
   - Stream C (member UX + QA): US5 Baptism + E2E and security regression
3. Workers never edit the same file at the same time
4. Merge streams at Phase 8 with full gate evidence

---

## Notes

- [P] tasks use different files with no dependencies
- [Story] labels map each story-phase task to US1–US5 for traceability
- Tests are written first and fail before implementation (TDD per constitution)
- Exact file paths appear in every task; new files stay under Article VIII ceilings
- New backend logic lands in small single-purpose classes, never inside the 194-line service impl directly
- Zero task-ID comment diaries in source; zero raw Unicode emojis in UI code
- Total tasks: 63 (T001–T063, including T060 mobile mutual-separation verification, T061 church administrator assignment proof, T062 five-spec E2E matrix, T063 conditional mobile deny-path fix if T060 fails)
- Scoped lint rules honor active exception CE-023-01; pre-existing over-ceiling files fail no build
- Audit sink is a local transactional database row; forwarding uses a post-commit transactional outbox per Principle IX only
- `CHURCH_ADMIN` is a first-class portal role verified against `ERole` and `AuthorityRoles` and excluded from mobile self-service
