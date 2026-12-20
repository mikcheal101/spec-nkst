# Tasks: Platform Stabilization, Member-Only Mobile Scope, Contributions, and Immutable Audit Ledger

**Input**: Design documents from `/specs/028-platform-stabilization/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/

**Tests**: Included. Article IV mandates TDD and at least 95% coverage per layer. Write each test first and confirm it fails for the intended reason.

**Organization**: Tasks are grouped by user story. Each story is independently testable. Parallel tasks touch disjoint files.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel with other [P] tasks in the same phase (different files, no incomplete dependency).
- **[Story]**: The user story label (US1 to US5). Setup, Foundational, and Polish phases have no story label.
- Every task names its exact file path.

## Path Conventions

This is a multi-stack monorepo. Paths are repository-relative: `src/api/` for backend services, `src/web/` for the web portal, `src/mobile/` for the mobile app, `deploy/helm/` for infrastructure, and `specs/028-platform-stabilization/` for feature artifacts.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Create the folders and tooling that every later phase uses.

- [X] T001 Create the web feature and UI primitive folders `src/web/src/features/.gitkeep` and `src/web/src/components/ui/.gitkeep`
- [X] T002 [P] Create the mobile feature folder `src/mobile/src/features/.gitkeep`
- [X] T003 [P] Add the `knip` dev dependency and dead-code config `src/web/knip.json`
- [X] T004 [P] Add the `knip` dev dependency and dead-code config `src/mobile/knip.json`
- [X] T005 [P] Add the ledger privilege test profile for Testcontainers MySQL `src/api/audit-ledger-service/pom.xml`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared primitives, lint boundaries, size gates, permission seed, and fixtures. Every story uses them.

**CRITICAL**: Complete this phase before any user story.

- [X] T006 [P] Build shared web primitives with predictable props: form field, clear action, dropdown, modal, table, action bar, badge, icon, and status/error state `src/web/src/components/ui/index.ts`
- [X] T007 [P] Build shared mobile primitives with predictable props: form field, clear action, action bar, badge, icon, and status/error state `src/mobile/src/components/ui/index.ts`
- [X] T008 [P] Add feature-boundary and one-way import rules to `src/web/eslint.config.js`
- [X] T009 [P] Add feature-boundary, one-way import, `max-lines` (180 view, 200 logic, 300 test), `max-lines-per-function` (35), and `complexity` (10) rules to `src/mobile/eslint.config.js`, and clear reported violations
- [X] T010 [P] Add the `AUDIT_READ` permission constant and seed changeset `src/api/auth/src/main/java/com/mikkytrionze/auth/roles/domain/model/Permission.java` and `src/api/auth/src/main/resources/db/changelog/v2/023-audit-read-permission.xml`, and register the include in `src/api/auth/src/main/resources/db/changelog/db.changelog-master.xml` (superseded: the 023 changeset was deleted and AUDIT:READ is now seeded by `src/api/auth/src/main/resources/seed/canonical-baseline.json` through the `Seeder`; a repair changeset resyncs the sequence)
- [X] T011 [P] Add member-role and contribution test data builders `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/MemberTestData.java`
- [X] T012 [P] Add `FileLength` (200), `MethodLength` (35), and `CyclomaticComplexity` (10) to `config/checkstyle/checkstyle.xml`, `src/api/audit-ledger-service/checkstyle.xml`, and `src/api/contributions-service/checkstyle.xml`, extend the api-service Checkstyle includes to the touched member packages in `src/api/api-service/pom.xml`, and clear or justify reported violations

**Checkpoint**: Foundation ready. Stories can start.

---

## Phase 3: User Story 1 - Member uses a focused mobile app (Priority: P1) MVP

**Goal**: Member-only mobile app with exactly 3 tabs, password change, profile update with photo, and live announcements. Leadership screens and sermons references are removed. Clerk approval moves to web.

**Independent Test**: Sign in as a member and check the 3 tabs. Change the password. Edit phone, email, address, and photo. Read announcements. Sign in as a leader and confirm the block.

### Tests for User Story 1

- [X] T013 [P] [US1] Guard test for leadership block and member pass `src/mobile/src/security/__tests__/memberGuard.test.ts`
- [X] T014 [P] [US1] Tab config test for exactly 3 destinations `src/mobile/src/navigation/__tests__/memberTabs.test.ts`
- [X] T015 [P] [US1] Profile validation test for mandatory phone, blank email to null, address limit, and photo type and size `src/mobile/src/features/profile/validation/__tests__/profileValidation.test.ts`
- [X] T016 [P] [US1] Session-retention hook test for password change, profile update, and announcement read `src/mobile/src/features/profile/hooks/__tests__/useChangePassword.test.ts`
- [X] T017 [P] [US1] Announcements state test for loading, empty, error, and data `src/mobile/src/features/announcements/__tests__/AnnouncementsView.test.tsx`
- [X] T018 [P] [US1] Backend contract test for PATCH profile and admin-field rejection `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberProfileSelfUpdateTest.java`
- [X] T019 [P] [US1] Backend contract test for photo upload validation and storage `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberProfilePhotoTest.java`
- [X] T020 [P] [US1] Web test for the clerk approval page `src/web/src/pages/members/__tests__/CommunicantApprovalPage.test.tsx`
- [X] T021 [P] [US1] Mobile E2E with Detox for sign-in, 3 tabs, password change, profile update, and announcements on iOS and Android `src/mobile/e2e/member-core.e2e.js`
- [X] T022 [P] [US1] Mobile-to-API E2E with Detox for profile update and password change `src/mobile/e2e/member-profile-api.e2e.js`

### Implementation for User Story 1

- [X] T023 [P] [US1] Remove the tier upgrade, approval, and notifications entries from `src/mobile/App.tsx`
- [X] T024 [P] [US1] Delete the removed screens `src/mobile/src/screens/TierUpgradeScreen.tsx`, `src/mobile/src/screens/TierUpgradeScreenViews.tsx`, and `src/mobile/src/screens/CommunicantApprovalScreen.tsx`
- [X] T025 [P] [US1] Remove the sermons guard entries and helpers from `src/mobile/src/security/tierGuard.ts` and `src/mobile/src/security/tierGuardRoutes.ts`, and update their tests
- [X] T026 [P] [US1] Remove the sermons cache purge key, copy, and fixtures from `src/mobile/src/api/tierPurge.ts` and its tests
- [X] T027 [P] [US1] Add the clerk approval route to the web portal `src/web/src/pages/members/CommunicantApprovalPage.tsx`
- [X] T028 [P] [US1] Add the member guard with the leadership blocklist (ELDER, ADMIN, SUPER_ADMIN, PASTOR, DEACON, CHURCH_ADMIN, leadership titles) `src/mobile/src/security/memberGuard.ts`
- [X] T029 [P] [US1] Add the 3-tab config (Status/Profile, Announcements, Contributions) `src/mobile/src/navigation/memberTabs.ts`
- [X] T030 [P] [US1] Add profile validation and normalization: phone mandatory, blank email to null, address at most 500 characters, photo type and size limits `src/mobile/src/features/profile/validation/profileValidation.ts`
- [X] T031 [P] [US1] Add the profile API adapter for GET and PATCH `src/mobile/src/features/profile/api/profileApi.ts`
- [X] T032 [P] [US1] Add the profile photo upload adapter for `POST /api/v1/members/me/profile/photo` `src/mobile/src/features/profile/api/profilePhotoApi.ts`
- [X] T033 [P] [US1] Add the password API adapter for `POST /api/v1/profile/change-password` `src/mobile/src/features/profile/api/passwordApi.ts`
- [X] T034 [P] [US1] Add the change-password hook that keeps tokens on success `src/mobile/src/features/profile/hooks/useChangePassword.ts`
- [X] T035 [P] [US1] Add the profile edit view with the photo control and status feedback `src/mobile/src/features/profile/components/ProfileView.tsx`
- [X] T036 [P] [US1] Add the announcements API adapter with church and tier scope `src/mobile/src/features/announcements/api/announcementsApi.ts`
- [X] T037 [P] [US1] Add the announcements view with loading, empty, and error states `src/mobile/src/features/announcements/components/AnnouncementsView.tsx`
- [X] T038 [P] [US1] Clean the sign-in screen of guest and biometric placeholders `src/mobile/src/screens/SignInScreen.tsx`
- [X] T039 [US1] Compose the 3-tab member navigator with 44x44 touch targets `src/mobile/src/navigation/MemberNavigator.tsx`
- [X] T040 [US1] Implement `PATCH /api/v1/members/me/profile` and `POST /api/v1/members/me/profile/photo` `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberProfileController.java`
- [X] T041 [US1] Implement self-update validation, admin-field rejection, and photo type and size checks `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberProfileService.java`
- [X] T042 [US1] Run the US1 gates (mobile tests, api-service profile tests, 375px and WCAG 2.1 AA check, zero sermons references), and record evidence with threat notes in `specs/028-platform-stabilization/evidence/us1.md`

**Checkpoint**: US1 is fully usable and testable alone. It is the MVP.

---

## Phase 4: User Story 2 - Member gives and gets a receipt (Priority: P1)

**Goal**: Eligible members discover categories, pay in NGN, USD, or GBP by checkout or dedicated account, track status, and read or share receipts. Guests are excluded.

**Independent Test**: List categories as a member. Submit twice with one key. Settle a transfer. Read history with mixed currencies. Share a receipt. Repeat as a Guest, as an onboarding-incomplete member, and on a foreign id.

### Tests for User Story 2

- [X] T043 [P] [US2] Contract test for categories, submit, history, receipt, DVA, and absence of a manual proof upload endpoint `src/api/contributions-service/src/test/java/contrib/contract/MemberContributionContractTest.java`
- [X] T044 [P] [US2] Access test for Guest 403, onboarding-incomplete 403, cross-member denial, and cross-tenant denial with zero state change `src/api/contributions-service/src/test/java/contrib/integration/MemberContributionAccessTest.java`
- [X] T045 [P] [US2] Idempotency test for double-tap, retry, and retention until final state plus 24 hours `src/api/contributions-service/src/test/java/contrib/integration/ContributionIdempotencyTest.java`
- [X] T046 [P] [US2] Currency-separated totals test `src/api/contributions-service/src/test/java/contrib/unit/CurrencyTotalsTest.java`
- [X] T047 [P] [US2] Webhook settlement test for pending to settled `src/api/contributions-service/src/test/java/contrib/integration/PaystackWebhookSettlementTest.java`
- [X] T048 [P] [US2] Mobile submit hook test for double-tap protection `src/mobile/src/features/contributions/__tests__/useSubmitContribution.test.ts`
- [X] T049 [P] [US2] Mobile history filter test `src/mobile/src/features/contributions/__tests__/historyFilters.test.ts`
- [X] T050 [P] [US2] Mobile receipt share test `src/mobile/src/features/contributions/__tests__/ReceiptDetail.test.tsx`
- [X] T051 [P] [US2] Mobile secret-storage test asserting zero Paystack and webhook secrets in code and device storage `src/mobile/src/features/contributions/__tests__/secretStorage.test.ts`
- [X] T052 [P] [US2] Mobile E2E with Detox for category, submit, history, and receipt on iOS and Android `src/mobile/e2e/contributions.e2e.js`
- [X] T053 [P] [US2] Mobile-to-API E2E with Detox for contribution submit and history `src/mobile/e2e/contributions-api.e2e.js`

### Implementation for User Story 2

- [X] T054 [P] [US2] Add the eligible-member guard for Standard Member and Verified Communicant accounts with onboarding and verification gating `src/api/contributions-service/src/main/java/contrib/security/MemberEligibilityGuard.java`
- [X] T055 [US2] Apply Guest 403 and ownership checks in the member endpoints `src/api/contributions-service/src/main/java/contrib/controller/ContributionController.java`
- [X] T056 [P] [US2] Add the idempotency service with final-state plus 24-hour retention `src/api/contributions-service/src/main/java/contrib/service/ContributionIdempotencyService.java`
- [X] T057 [P] [US2] Add the history query with category, status, currency, and date filters plus per-currency totals `src/api/contributions-service/src/main/java/contrib/repository/ContributionHistoryQuery.java`
- [X] T058 [P] [US2] Add the receipt projection and share text `src/api/contributions-service/src/main/java/contrib/service/ReceiptService.java`
- [X] T059 [P] [US2] Add the Paystack checkout adapter with server-held secrets `src/api/contributions-service/src/main/java/contrib/gateway/PaystackCheckoutAdapter.java`
- [X] T060 [P] [US2] Add the Dedicated Virtual Account adapter `src/api/contributions-service/src/main/java/contrib/gateway/PaystackVirtualAccountAdapter.java`
- [X] T061 [P] [US2] Add the signed webhook handler that settles or fails one intent `src/api/contributions-service/src/main/java/contrib/webhook/PaystackWebhookController.java`
- [X] T062 [P] [US2] Add mobile amount and currency validation for NGN, USD, and GBP `src/mobile/src/features/contributions/validation/contributionValidation.ts`
- [X] T063 [P] [US2] Add the mobile contributions API adapter `src/mobile/src/features/contributions/api/contributionsApi.ts`
- [X] T064 [P] [US2] Add the category discovery component `src/mobile/src/features/contributions/components/CategoryList.tsx`
- [X] T065 [P] [US2] Add the payment form with checkout and dedicated-account paths `src/mobile/src/features/contributions/components/ContributionForm.tsx`
- [X] T066 [P] [US2] Add the paginated history list with filters, badges, references, timestamps, and per-currency totals `src/mobile/src/features/contributions/components/HistoryList.tsx`
- [X] T067 [P] [US2] Add the receipt detail and share sheet `src/mobile/src/features/contributions/components/ReceiptDetail.tsx`
- [X] T068 [US2] Compose the Contributions tab and hide it for Guest accounts `src/mobile/src/features/contributions/ContributionsScreen.tsx`
- [X] T069 [US2] Run the US2 gates, measure the median contribution time for SC-003, and record evidence with threat notes in `specs/028-platform-stabilization/evidence/us2.md`

**Checkpoint**: US1 and US2 both work. Each is an MVP slice.

---

## Phase 5: User Story 3 - Auditor trusts the ledger (Priority: P2)

**Goal**: Wire the ledger into compose, Nginx, and Helm. Prove append-only behavior with privileges and triggers. Keep read scope and hash chain sound. Keep producers non-blocking.

**Independent Test**: Start the stack from clean volumes. Read a record. Try API mutations, runtime-user mutations, and direct SQL. Run the integrity check. Render Helm.

### Tests for User Story 3

- [X] T070 [P] [US3] Contract test for PUT, PATCH, and DELETE returning 405 `src/api/audit-ledger-service/src/test/java/ledger/contract/MethodNotAllowedContractTest.java`
- [X] T071 [P] [US3] Repository surface test for no update and no delete method `src/api/audit-ledger-service/src/test/java/ledger/unit/RepositorySurfaceTest.java`
- [X] T072 [P] [US3] Runtime privilege denial test for UPDATE, DELETE, and TRUNCATE `src/api/audit-ledger-service/src/test/java/ledger/integration/RuntimePrivilegeDenialTest.java`
- [X] T073 [P] [US3] Trigger denial test for elevated sessions `src/api/audit-ledger-service/src/test/java/ledger/integration/ImmutabilityTriggerTest.java`
- [X] T074 [P] [US3] Hash-chain tamper detection test through the integrity endpoint `src/api/audit-ledger-service/src/test/java/ledger/integration/ChainTamperDetectionTest.java`
- [X] T075 [P] [US3] AUDIT_READ scope, holder, and denial test `src/api/audit-ledger-service/src/test/java/ledger/integration/AuditPermissionScopeTest.java`
- [X] T076 [P] [US3] Event id dedup test `src/api/audit-ledger-service/src/test/java/ledger/integration/EventDedupTest.java`
- [X] T077 [P] [US3] Post-commit non-blocking forwarding test `src/api/announcement/src/test/java/com/mikkytrionze/announcement/infrastructure/audit/AuditOutboxAfterCommitTest.java`
- [X] T078 [P] [US3] Playwright test for the portal audit view through the gateway, including WCAG 2.1 AA checks `src/web/e2e/audit-ledger.spec.ts`
- [X] T079 [P] [US3] Regression test asserting the auth-local `/api/v1/audit-logs` endpoint still serves auth operations `src/api/auth/src/test/java/com/mikkytrionze/auth/common/api/AuditLogControllerTest.java`
- [X] T080 [P] [US3] Ledger page query performance test (p95 under 1 second at page size 50) `src/api/audit-ledger-service/src/test/java/ledger/integration/LedgerQueryPerformanceTest.java`

### Implementation for User Story 3

- [X] T081 [P] [US3] Remove update and delete endpoints `src/api/audit-ledger-service/src/main/java/ledger/controller/AuditReadController.java`
- [X] T082 [P] [US3] Remove update and delete repository methods `src/api/audit-ledger-service/src/main/java/ledger/repository/AuditEventRepository.java`
- [X] T083 [P] [US3] Add 405 method mappings `src/api/audit-ledger-service/src/main/java/ledger/config/ErrorHandler.java`
- [X] T084 [P] [US3] Set the datasource port to 3311 and the server port default to 86 `src/api/audit-ledger-service/src/main/resources/application.yaml`
- [X] T085 [P] [US3] Add BEFORE UPDATE and BEFORE DELETE triggers `src/api/audit-ledger-service/src/main/resources/db/migration/V6__immutability_triggers.sql`
- [X] T086 [P] [US3] Revoke UPDATE, DELETE, and TRUNCATE from the runtime user `src/api/audit-ledger-service/src/main/resources/db/migration/V7__runtime_least_privilege.sql`
- [X] T087 [P] [US3] Add rollback SQL and a rollback rehearsal note for V6 and V7 `src/api/audit-ledger-service/src/main/resources/db/rollback/R6-R7-rollback.sql`
- [X] T088 [P] [US3] Create the multi-stage non-root Dockerfile with JVM flags and healthcheck `src/api/audit-ledger-service/Dockerfile`
- [X] T089 [US3] Add audit-db with a migration user and a runtime user, initialize `church_audit_ledger_db`, add the persistent volume, and add the `127.0.0.1:3311:3306` binding to `docker-compose.yaml`
- [X] T090 [US3] Add the ledger service, Kafka, datasource wiring, `SERVER_PORT=86`, and the `127.0.0.1:8086:86` binding to `docker-compose.yaml`
- [X] T091 [US3] Add audit-db with `church_audit_ledger_db`, the volume, and the loopback port binding to `docker-compose.e2e.yaml`
- [X] T092 [US3] Add the ledger service, Kafka, and datasource wiring to `docker-compose.e2e.yaml`
- [X] T093 [P] [US3] Scope ledger reads by church subtree in the SQL predicate `src/api/audit-ledger-service/src/main/java/ledger/repository/ScopedAuditQuery.java`
- [X] T094 [P] [US3] Deduplicate read results by event id `src/api/audit-ledger-service/src/main/java/ledger/service/AuditReadService.java`
- [X] T095 [P] [US3] Switch the portal audit API to the ledger canonical path `src/web/src/services/api.ts`
- [X] T096 [P] [US3] Add the ledger upstream and location route `src/web/nginx.conf`
- [X] T097 [P] [US3] Add the Helm ledger deployment with probes and resource limits `deploy/helm/church-platform/templates/audit-ledger-deployment.yaml`
- [X] T098 [P] [US3] Add the Helm ledger service `deploy/helm/church-platform/templates/audit-ledger-service.yaml`
- [X] T099 [P] [US3] Add ledger config entries and external secret references `deploy/helm/church-platform/templates/configmap-app.yaml` and `deploy/helm/church-platform/templates/externalsecret-audit.yaml`
- [X] T100 [P] [US3] Add the least-privilege NetworkPolicy (ingress gateway, egress audit-db and Kafka) `deploy/helm/church-platform/templates/networkpolicy-audit-ledger.yaml`
- [X] T101 [US3] Record the compatibility and impact analysis for ledger endpoint removal in `specs/028-platform-stabilization/evidence/us3.md`
- [X] T102 [US3] Validate `helm lint` and `helm template` `deploy/helm/church-platform/`
- [X] T103 [US3] Start the stack from clean volumes, verify audit-db on 3311, ledger health, and a clean Flyway V1-V5 run, and record evidence with threat notes in `specs/028-platform-stabilization/evidence/us3.md`

**Checkpoint**: US3 works alone. The ledger is deployed, immutable, and readable.

---

## Phase 6: User Story 4 - Developer builds in a standard structure (Priority: P2)

**Goal**: Standardize the web and mobile trees into feature modules, consolidate primitives, remove dead code, and meet every size ceiling.

**Independent Test**: Inspect one feature. Confirm layer files and one-way imports. Confirm zero dead exports. Confirm zero size violations.

### Tests for User Story 4

- [X] T104 [P] [US4] Web file-ceiling test `src/web/src/test/fileCeilings.test.ts`
- [X] T105 [P] [US4] Web import-boundary test `src/web/src/test/importBoundaries.test.ts`
- [X] T106 [P] [US4] Mobile import-boundary test `src/mobile/src/__tests__/importBoundaries.test.ts`
- [X] T107 [P] [US4] Shared web primitive accessibility test `src/web/src/components/ui/__tests__/primitives.test.tsx`
- [X] T108 [P] [US4] Shared mobile primitive test `src/mobile/src/components/ui/__tests__/primitives.test.tsx`

### Implementation for User Story 4

- [X] T109 [P] [US4] Move web member pages into feature folders with layer split `src/web/src/features/members/`
- [X] T110 [P] [US4] Move web audit pages into feature folders `src/web/src/features/audit/`
- [X] T111 [P] [US4] Move web contribution pages into feature folders `src/web/src/features/contributions/`
- [X] T112 [P] [US4] Move mobile screens, hooks, and adapters into feature folders with layer split `src/mobile/src/features/`
- [X] T113 [P] [US4] Replace repeated web UI patterns with the shared primitives `src/web/src/pages/`
- [X] T114 [P] [US4] Replace repeated mobile UI patterns with the shared primitives `src/mobile/src/screens/`
- [X] T115 [US4] Remove dead web exports, files, hooks, styles, routes, and fixtures `src/web/src/`
- [X] T116 [US4] Remove dead mobile exports, files, hooks, styles, routes, and fixtures `src/mobile/src/`
- [X] T117 [US4] Split over-ceiling files, run the web and mobile structural gates, and check view files for raw payload handling and complex validation `src/web/src/` and `src/mobile/src/`
- [X] T118 [US4] Record the US4 evidence with size, dead-code, and threat results in `specs/028-platform-stabilization/evidence/us4.md`

**Checkpoint**: The tree is standardized. Later features inherit it.

---

## Phase 7: User Story 5 - Owner controls delivery (Priority: P3)

**Goal**: Prove that no commit and no push occurs without approval from Hirekaan Micheal Hemen.

**Independent Test**: Read the tree and the remote log. Confirm zero feature commits and zero pushes.

- [X] T119 [P] [US5] Write the approval record format `specs/028-platform-stabilization/evidence/approval.md`
- [X] T120 [US5] Verify zero commits and zero pushes for this feature with `git log origin/028-platform-stabilization..HEAD`
- [X] T121 [US5] Record the owner decision (APPROVED or HOLD) and the approved scope in `specs/028-platform-stabilization/evidence/approval.md`

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Final release-gate proof across all parts.

- [X] T122 [P] Run the full backend verify for `src/api/api-service/`
- [X] T123 [P] Run the full backend verify for `src/api/contributions-service/`
- [X] T124 [P] Run the full backend verify for `src/api/audit-ledger-service/`
- [X] T125 [P] Run web lint, TypeScript check, and coverage `src/web/`
- [X] T126 [P] Run mobile lint, TypeScript check, and coverage `src/mobile/`
- [X] T127 [P] Run `helm lint` and `helm template` `deploy/helm/church-platform/`
- [X] T128 [P] Run Semgrep, SCA, and secret scans `src/`
- [X] T129 [P] Run the E2E CI shape `npm run test:e2e:ci` in `src/web/`
- [X] T130 [P] Run the STE100 and emoji check on all written outputs and shared component copy `specs/028-platform-stabilization/`, `src/web/src/components/ui/`, and `src/mobile/src/components/ui/`
- [X] T131 [P] Write the coverage and gate evidence `specs/028-platform-stabilization/evidence/coverage.md`
- [X] T132 Run the final approval-hold audit and confirm the T117 size results `specs/028-platform-stabilization/`

---

## Dependencies & Execution Order

### Phase Dependencies

- Setup (Phase 1) has no dependency.
- Foundational (Phase 2) depends on Setup. It blocks all stories.
- US1 (Phase 3) depends on Foundational.
- US2 (Phase 4) depends on Foundational and on the member guard and tab shell from US1 (T028, T029, T039).
- US3 (Phase 5) depends on Foundational only. It can run beside US1 and US2.
- US4 (Phase 6) depends on US1, US2, and US3. It migrates their settled files.
- US5 (Phase 7) depends on all stories. It records the approval state.
- Polish (Phase 8) depends on every phase.

### User Story Dependencies

- US1: independent after Foundational. MVP.
- US2: uses the US1 member shell. Its own backend and screens are independent.
- US3: fully independent of US1 and US2.
- US4: structural pass over the files from US1, US2, and US3.
- US5: governance gate after the work.

### Parallel Opportunities

- Setup: T002, T003, T004, and T005 run in parallel after T001.
- Foundational: T006 to T012 all run in parallel.
- US1: test tasks T013 to T022 run in parallel. Implementation tasks T023 to T038 are mostly disjoint files. T039 composes them. T040 and T041 are serial by service file. T042 validates.
- US2: tests T043 to T053 run in parallel. Backend T054 to T061 touch separate files. Mobile T062 to T067 touch separate files. T068 composes them. T069 validates.
- US3: tests T070 to T080 run in parallel. Implementation T081 to T100 are mostly disjoint files. Compose tasks T089 to T092 are serial by file. T101 to T103 are serial.
- US4: T104 to T108 run in parallel. Feature migrations T109 to T112 run in parallel. Primitive swaps T113 and T114 run in parallel. Dead-code sweeps T115 and T116 run after the migrations.
- Polish: T122 to T131 run in parallel on separate components.

### Parallel Example: User Story 1

```text
# Tests first (all disjoint files):
T013 member guard test
T014 tab config test
T015 profile validation test
T016 session-retention hook test
T017 announcements state test
T018 backend PATCH contract test
T019 backend photo contract test
T020 web approval page test
T021 mobile E2E core flows
T022 mobile-to-API E2E

# Then implementation in disjoint files:
T023 navigation cleanup   T028 member guard     T030 profile validation
T024 screen deletion      T029 tab config       T031 profile API
T025 sermons guard        T035 profile view     T032 photo API
T026 sermons purge        T036 announcements API T033 password API
T027 web approval route   T037 announcements view T034 password hook
T038 sign-in cleanup

# Then compose and verify:
T039 member navigator
T040 backend controller
T041 backend service
T042 US1 gates and evidence
```

---

## Implementation Strategy

### MVP First

1. Complete Setup and Foundational.
2. Complete US1. Stop and validate it alone.
3. Deploy or demo the member-only app.

### Incremental Delivery

1. US1 gives the focused member app.
2. US2 adds giving and receipts.
3. US3 adds the deployed, immutable ledger.
4. US4 standardizes the tree.
5. US5 records owner approval.
6. Polish proves every gate.

### Squad Execution

The 27 review personas advise only. Each implementation task gets one owning stack principal. Auth, scope, and ledger tasks get one red-team and one defensive reviewer. Up to 10 workers run on disjoint files. The parent merges and verifies. Hirekaan Micheal Hemen decides.

### No Commit Hold

No task includes a commit or a push. The tree stays uncommitted until Hirekaan Micheal Hemen approves.

## Phase 9: Convergence

- [X] T133 [US1] Wire live member profile hydration into the member status tab: read the signed-in member profile, save it with feedback and field errors, and add the E2E photo-picker stub per US1/AC profile update (partial)
- [X] T134 [US3] Qualify the rollback SQL grantees to the provisioned runtime identity and rehearse the R6-R7 rollback on the compose database per T087 rollback intent (partial)
- [X] T135 [US3] Extend the Helm values schema and the production image-digest gate to cover the auditLedger image per T099 and T127 Helm ledger supply chain (partial)
- [X] T136 [US1] Record the owner decision on whether TREASURER joins the mobile leadership blocklist, and apply it if approved, per T028 member guard (partial - no owner ruling is recorded; TREASURER stays blocked by the fail-closed default until the owner decides)
