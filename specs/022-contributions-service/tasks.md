# Tasks: Contributions Service

**Input**: Design documents from `/specs/022-contributions-service/`
**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/, quickstart.md
**Tests**: Test tasks are included. The constitution mandates test-first development for new behavior and 95% coverage gates on every layer. That mandate is the test request.
**Organization**: Tasks group by user story. Each story stays independently testable.
**Language rule**: This file uses ASD-STE100. Each sentence carries one instruction.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Runs in parallel (different files, no dependencies)
- **[Story]**: Maps the task to one user story (US1, US2, US3, US4)
- Exact file paths appear in every task

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Module skeleton and quality gates

- [X] T001 Create Maven module skeleton with Spring Boot 4 parent, Java 25, JaCoCo 95% gates in `src/api/contributions-service/pom.xml`
- [X] T002 [P] Create Checkstyle gates with FileLength 200 and MethodLength 35 in `src/api/contributions-service/checkstyle.xml`
- [X] T003 [P] Create SpotBugs exclusion file in `src/api/contributions-service/spotbugs-exclude.xml`
- [X] T004 [P] Create externalized runtime config with secret placeholders in `src/api/contributions-service/src/main/resources/application.yaml`
- [X] T005 [P] Create blank test secret overrides in `src/api/contributions-service/src/test/resources/application.yaml`
- [X] T006 [P] Create application bootstrap in `src/api/contributions-service/src/main/java/contrib/ContributionsApplication.java`
- [X] T007 [P] Create error envelope, exception scrubber, and Jackson config in `src/api/contributions-service/src/main/java/contrib/config/` (ErrorHandler.java, ExceptionScrubber.java, JacksonConfig.java)

**Checkpoint**: Skeleton builds. Gates run. No business logic exists yet.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared domain, persistence, security, and audit rails. No story work starts until this phase ends.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete

- [X] T008 [P] Create ContributionCategory entity with church, name, type, currency NGN/USD, active flag in `src/api/contributions-service/src/main/java/contrib/domain/ContributionCategory.java`
- [X] T009 [P] Create Contribution entity with church, category, member, minor-unit amount, currency, per-church idempotency key, status pending/settled/reversed/failed in `src/api/contributions-service/src/main/java/contrib/domain/Contribution.java`
- [X] T010 [P] Create PaymentReconciliation entity with gateway reference, event id, match result in `src/api/contributions-service/src/main/java/contrib/domain/PaymentReconciliation.java`
- [X] T011 [P] Create immutable ContributionAuditEvent entity with actor, action, church scope, reason code, zero secret fields in `src/api/contributions-service/src/main/java/contrib/domain/ContributionAuditEvent.java`
- [X] T012 Create Flyway V1 migration with tables, per-church idempotency unique key, webhook dedupe unique key, church-first indexes in `src/api/contributions-service/src/main/resources/db/migration/V1__contributions.sql` (depends on T008-T011 field lists)
- [X] T013 [P] Create category and contribution repositories with church-scoped queries in `src/api/contributions-service/src/main/java/contrib/repository/` (ContributionCategoryRepository.java, ContributionRepository.java)
- [X] T014 [P] Create reconciliation and audit repositories in `src/api/contributions-service/src/main/java/contrib/repository/` (PaymentReconciliationRepository.java, ContributionAuditEventRepository.java)
- [X] T015 [P] Create server-side scope resolver with fail-closed denial in `src/api/contributions-service/src/main/java/contrib/security/ScopeResolver.java`
- [X] T016 [P] Create mTLS filter with trust-store check and 90-day issuance cap in `src/api/contributions-service/src/main/java/contrib/security/MtlsAuthFilter.java`
- [X] T017 [P] Create super-admin grant store with issuer enforcement and revoke in `src/api/contributions-service/src/main/java/contrib/security/SuperAdminGrantStore.java`
- [X] T018 [P] Create contribution validator with NGN/USD enum, amount limits, state machine in `src/api/contributions-service/src/main/java/contrib/domain/ContributionValidator.java`
- [X] T019 [P] Create idempotency service with per-church key scope and 409 collision rule in `src/api/contributions-service/src/main/java/contrib/service/IdempotencyService.java`
- [X] T020 Create transactional outbox relay with after-commit publish and ordered replay in `src/api/contributions-service/src/main/java/contrib/messaging/OutboxRelay.java` (depends on T011, T014)

**Checkpoint**: Foundation ready. Stories can now start in parallel with disjoint files.

---

## Phase 3: User Story 1 - Member Gives Through Gateway Checkout (Priority: P1) 🎯 MVP

**Goal**: Member discovers categories, submits a contribution, pays through Paystack, and receives a settled receipt.

**Independent Test**: One test member completes checkout for one category and receives a settled receipt with no admin flow present.

### Tests for User Story 1 (write first, fail before implementation)

- [X] T021 [P] [US1] Write contract test for submit, discovery, receipt, webhook endpoints in `src/api/contributions-service/src/test/java/contrib/contract/CheckoutContractTest.java`
- [X] T022 [P] [US1] Write unit tests for validator, idempotency scope, state machine in `src/api/contributions-service/src/test/java/contrib/unit/CheckoutRulesTest.java`
- [X] T023 [P] [US1] Write integration test for checkout plus webhook to settled in `src/api/contributions-service/src/test/java/contrib/integration/CheckoutFlowTest.java`

### Implementation for User Story 1

- [X] T024 [P] [US1] Implement Paystack initialize and verify client with amount and currency match in `src/api/contributions-service/src/main/java/contrib/service/PaystackClient.java`
- [X] T025 [US1] Implement submit and settle service with idempotency and forward-only transitions in `src/api/contributions-service/src/main/java/contrib/service/ContributionService.java` (depends on T018, T019)
- [X] T026 [P] [US1] Implement webhook consumer with HMAC-SHA512 verify, fast 200, async settle, dedupe in `src/api/contributions-service/src/main/java/contrib/messaging/ContributionWebhookConsumer.java`
- [X] T027 [P] [US1] Implement member discovery, submit, receipt controller in `src/api/contributions-service/src/main/java/contrib/controller/ContributionController.java`
- [X] T028 [P] [US1] Extend member discovery and checkout UI in `src/web/src/pages/Contributions.tsx` and `src/web/src/hooks/useContributions.ts`
- [X] T029 [P] [US1] Wire checkout flow into member sheet in `src/mobile/src/screens/ContributionsScreen.tsx` and `src/mobile/src/hooks/useContributionSubmit.ts`
- [X] T030 [P] [US1] Write Playwright journey for discover, pay, receipt states in `src/web/e2e/contributions.spec.ts`

**Checkpoint**: Story 1 works end to end. Member pays and sees a settled receipt.

---

## Phase 4: User Story 2 - Admin Governs Contribution Categories (Priority: P1)

**Goal**: Authorized admins create, activate, and deactivate categories with full audit cover.

**Independent Test**: One admin creates, activates, and deactivates one category, and each change appears in the audit trail.

### Tests for User Story 2 (write first, fail before implementation)

- [X] T031 [P] [US2] Write contract test for admin category endpoints and 403 denial in `src/api/contributions-service/src/test/java/contrib/contract/CategoryContractTest.java`
- [X] T032 [P] [US2] Write unit tests for role guard and deactivation rules in `src/api/contributions-service/src/test/java/contrib/unit/CategoryGuardTest.java`

### Implementation for User Story 2

- [X] T033 [P] [US2] Implement category service with church-admin and super-admin roles, no new roles in `src/api/contributions-service/src/main/java/contrib/service/CategoryService.java`
- [X] T034 [US2] Implement admin category controller with audit emission per change in `src/api/contributions-service/src/main/java/contrib/controller/AdminCategoryController.java` (depends on T033)
- [X] T035 [P] [US2] Write integration test for govern plus audit plus denial in `src/api/contributions-service/src/test/java/contrib/integration/CategoryGovernanceTest.java`
- [X] T036 [P] [US2] Build admin category page in `src/web/src/pages/ContributionsAdmin.tsx`

**Checkpoint**: Stories 1 and 2 both work. Members give. Admins govern.

---

## Phase 5: User Story 3 - Admin Views Records, Totals, Audit Trail (Priority: P2)

**Goal**: Admins filter church-scoped records, view per-currency settled totals, and read secret-free audit trails.

**Independent Test**: One admin filters records and views totals that equal the exact settled sums with no member flow present.

### Tests for User Story 3 (write first, fail before implementation)

- [X] T037 [P] [US3] Write contract test for records, totals, 403 isolation in `src/api/contributions-service/src/test/java/contrib/contract/ReportingContractTest.java`
- [X] T038 [P] [US3] Write unit tests for per-currency totals and zero-conversion rule in `src/api/contributions-service/src/test/java/contrib/unit/TotalsPresenterTest.java`

### Implementation for User Story 3

- [X] T039 [P] [US3] Implement scoped records and per-currency settled totals service in `src/api/contributions-service/src/main/java/contrib/service/ReportingService.java`
- [X] T040 [US3] Implement admin records and totals controller with query-first scope in `src/api/contributions-service/src/main/java/contrib/controller/AdminReportingController.java` (depends on T039)
- [X] T041 [P] [US3] Write integration test for filters, totals, cross-church denial with zero side effects in `src/api/contributions-service/src/test/java/contrib/integration/ReportingIsolationTest.java`
- [X] T042 [P] [US3] Build admin records and totals view in `src/web/src/pages/ContributionsAdmin.tsx`

**Checkpoint**: Stories 1, 2, and 3 all work. Visibility matches settled truth exactly.

---

## Phase 6: User Story 4 - Bank Transfer Settles Without Proof Upload (Priority: P2)

**Goal**: Members pay by bank transfer into gateway-issued virtual accounts. Webhooks settle matches. Failures and refunds resolve deterministically.

**Independent Test**: One test transfer settles the matching pending contribution with no manual step. One duplicate webhook changes zero records. One refund moves settled to reversed.

### Tests for User Story 4 (write first, fail before implementation)

- [X] T043 [P] [US4] Write contract test for virtual-account issuance and transfer webhook in `src/api/contributions-service/src/test/java/contrib/contract/BankTransferContractTest.java`
- [X] T044 [P] [US4] Write unit tests for matcher, timeout rule, reversal rule in `src/api/contributions-service/src/test/java/contrib/unit/ReconciliationRulesTest.java`

### Implementation for User Story 4

- [X] T045 [P] [US4] Implement dedicated virtual-account issuance per contribution in `src/api/contributions-service/src/main/java/contrib/service/VirtualAccountService.java`
- [X] T046 [US4] Extend webhook consumer with reference match, mismatch hold, duplicate ignore in `src/api/contributions-service/src/main/java/contrib/messaging/ContributionWebhookConsumer.java` (depends on T026, T045)
- [X] T047 [P] [US4] Implement pending timeout to failed with retryable new attempt in `src/api/contributions-service/src/main/java/contrib/service/SettlementTimeoutService.java`
- [X] T048 [US4] Implement refund and chargeback move to reversed with totals drop in `src/api/contributions-service/src/main/java/contrib/service/ReversalService.java` (depends on T025). Confirm the exact refund event name from Paystack docs before reversal work.
- [X] T049 [P] [US4] Write integration test for transfer settle, duplicate, timeout, reversal in `src/api/contributions-service/src/test/java/contrib/integration/BankTransferFlowTest.java`
- [X] T050 [P] [US4] Add bank-transfer channel and virtual-account display to `src/web/src/pages/Contributions.tsx`
- [X] T051 [P] [US4] Add bank-transfer option to `src/mobile/src/screens/ContributionsScreen.tsx`

**Checkpoint**: All four stories work. No proof uploads. No duplicates. No leaks.

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Release-gate evidence across all stories

- [X] T052 Run full module gate with coverage and static analysis in `src/api/contributions-service/` via `./mvnw -B verify` and require exit 0
- [X] T053 [P] Record red-team threat model with IDOR, escalation, replay cases in `specs/022-contributions-service/threat-model.md`
- [X] T054 [P] Run quickstart validation end to end per `specs/022-contributions-service/quickstart.md` and fix all gaps
- [X] T055 [P] Run cross-stack web-to-API E2E for giving, denial, totals in `src/web/e2e/contributions.spec.ts`
- [ ] T056 [P] Run mobile E2E for giving flow on iOS and Android targets per `src/mobile/e2e/` conventions — iOS DONE 2026-12-11 (`e2e/contributions-giving.e2e.js` PASS, see T063); Android pending: no booted emulator
- [X] T057 Verify 95% coverage on every layer and file ceilings on every touched file, then close the gate
- [X] T058 [P] Review Semgrep, SCA scan, and secret scan reports and record clean results or time-bound risk acceptance in `specs/022-contributions-service/release-evidence.md`

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies. Starts immediately.
- **Foundational (Phase 2)**: Depends on Setup. BLOCKS all stories.
- **User Stories (Phases 3-6)**: Depend on Foundational only. Run in parallel with disjoint files or in priority order P1 to P2.
- **Polish (Phase 7)**: Depends on all shipped stories.

### User Story Dependencies

- **US1 (P1)**: Starts after Foundational. No story dependencies. This is the MVP.
- **US2 (P1)**: Starts after Foundational. No story dependencies. Uses shared category entity.
- **US3 (P2)**: Starts after Foundational. Reads US1 and US2 data. Needs zero code from them.
- **US4 (P2)**: Starts after Foundational. Extends the US1 consumer file. Coordinate the shared file or sequence T046 after T026.

### Within Each User Story

- Tests fail before implementation starts.
- Models precede services.
- Services precede endpoints.
- Contract tests precede implementation in the same phase.
- One story completes before the next starts when one worker runs alone.

### Parallel Opportunities

- All [P] Setup tasks run in parallel (T002-T007 touch disjoint files).
- All [P] Foundational tasks run in parallel (entities, repositories, security filters).
- Phases 3-6 run in parallel once Foundational ends, except T046 which extends the US1 consumer.
- Test tasks within one story run in parallel (contract, unit, integration touch disjoint files).
- Web and mobile UI tasks run in parallel (disjoint trees).

---

## Parallel Example: User Story 1

```bash
# Launch all US1 tests together (disjoint files):
Task: "T021 contract test in src/api/contributions-service/src/test/java/contrib/contract/CheckoutContractTest.java"
Task: "T022 unit tests in src/api/contributions-service/src/test/java/contrib/unit/CheckoutRulesTest.java"
Task: "T023 integration test in src/api/contributions-service/src/test/java/contrib/integration/CheckoutFlowTest.java"

# Launch all US1 builders together after tests fail (disjoint files):
Task: "T024 Paystack client in src/api/contributions-service/src/main/java/contrib/service/PaystackClient.java"
Task: "T026 webhook consumer in src/api/contributions-service/src/main/java/contrib/messaging/ContributionWebhookConsumer.java"
Task: "T027 member controller in src/api/contributions-service/src/main/java/contrib/controller/ContributionController.java"
Task: "T028 web UI in src/web/src/pages/Contributions.tsx"
Task: "T029 mobile UI in src/mobile/src/screens/ContributionsScreen.tsx"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup.
2. Complete Phase 2: Foundational.
3. Complete Phase 3: User Story 1.
4. STOP and VALIDATE: one test member completes checkout to settled receipt.
5. Demo the MVP. Ship nothing until the gate in T052 passes.

### Incremental Delivery

1. Setup plus Foundational gives the base.
2. Add US1. Test alone. Demo the MVP.
3. Add US2. Test alone. Demo governance.
4. Add US3. Test alone. Demo reporting.
5. Add US4. Test alone. Demo bank transfer.
6. Each story adds value and breaks zero prior stories.

### Parallel Team Strategy

1. The squad completes Setup plus Foundational together.
2. After Foundational ends, at most 10 workers take disjoint files:
   - Workers A-B: US1 backend and tests.
   - Workers C-D: US2 backend and admin UI.
   - Workers E-F: US3 reporting and tests.
   - Workers G-H: US4 transfer and reversal.
   - Worker I: web flows. Worker J: mobile flows.
3. Zero concurrent edits to one file occur. T046 waits for T026.

---

## Notes

- [P] tasks use disjoint files with no open dependencies.
- [Story] labels map every story task to US1, US2, US3, or US4.
- Each story ships an independent increment with its own test proof.
- Tests fail first. Implementation follows. Gates close last.
- The constitution file ceilings bind every new file: 200 lines backend, 35 lines per method, 300 lines per test.
- The sole human decision-maker is Hirekaan Micheal Hemen.

## Phase 8: Convergence

- [X] T059 Add a church-scoped audit trail read endpoint and an admin audit section in `src/api/contributions-service/src/main/java/contrib/controller/` and `src/web/src/pages/ContributionsAdmin.tsx`, with tests, per US3/AC3 and FR-015 (missing)
- [X] T060 Add an admin review queue for MISMATCHED and UNMATCHED reconciliations with an endpoint and a web section, and test it, per FR-012 (partial)
- [X] T061 Call `VirtualAccountService.deactivate` after settlement, failure, and 24-hour expiry in `src/api/contributions-service/src/main/java/contrib/service/` and test each path, per the virtual-account expiry edge case and FR-008 (partial)
- [ ] T062 Wire the real Paystack dedicated virtual account assign call in place of the deterministic adapter and verify it against the sandbox, per FR-008 and RA-05 (partial)
- [X] T063 Add contributions-service with a Paystack stub and a Standard Member fixture to the E2E stack, then write and run the Detox giving spec on iOS and Android, per plan.md Testing and T056 (missing) — iOS DONE 2026-12-11 (`e2e/contributions-giving.e2e.js` PASS); Android not run: no booted emulator, owner approved iOS only

## Phase 9: Odin remediation (blocks PR #20 merge)

- [X] T064 Harden auth seam: profile-gate test tokens, fail-closed mTLS headers, scrub correlation IDs
- [X] T065 Fix data layer: drop unscoped finders, fix memberId type, per-church dedupe V2, paging, composite indexes, CHECKs/FKs, version column, gateway-ref attach
- [X] T066 Fix services: Paystack URI encoding, idempotency race, category merge, refund verify, sweep default, issuance persistence, reversal poison loop
- [X] T067 Fix webhook consumer plus admin reads: gateway verify on refund, role guard, exact deny codes, paged reads, lock handling
- [X] T068 Harden config plus E2E rig: loopback binds, bridge auth, stub fidelity, proof negatives, scanner config
- [X] T069 Fix web UI: minor-unit submit, shared money format, paging, session church, parse guards, accessibility
- [X] T070 Fix mobile: authenticated transport, poll denial, encoding, dates, history errors, E2E seam gate
- [X] T071 Prove negatives: contract plus integration tests for settle, dedupe, forgery, isolation, collisions, conflicts
- [X] T072 Correct docs: threat-model scope, quickstart vars, runbook tokens, evidence numbers
