# Tasks: Member Verification Review

**Input**: Design documents from `/specs/026-member-verification-review/`

**Prerequisites**: plan.md (required), spec.md (required for user stories), research.md, data-model.md, contracts/

**Tests**: Tests are included. The feature specification requires >=95% coverage on unit, integration, contract, and E2E layers with TDD. Write each test first and confirm FAIL before the matching implementation.

**Organization**: Tasks group by user story. Each story stays independently testable. Workers run in groups of up to 10 on disjoint files. Hirekaan Micheal Hemen is the sole human decision-maker.

**Remediation note**: Pre-implementation analysis fixes applied (no code tasks executed). Round 1: T007 migration (G2), T024/T025 supersede test + implement per FR-011A (G1), T029 sequenced for same-file order (I3), T035 revoke IT split file (I3), T037 resubmit test (G5), T038 stale-cache test (U2), T044 queue-view audit split file (I1), T045 audit-failure test (G3), T046 append-only test (G4). Round 2: T020 bulk-approval negative test (G1), T053 path scope (U1). Same-file `[P]` collisions removed throughout.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (e.g., US1, US2, US3)
- Include exact file paths in descriptions

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Seed data, scaffolding, and tool checks

- [ ] T001 Create review queue seed script for churches A and B with pending submissions per quickstart.md prerequisites in scripts/seed-verification-review.sh
- [ ] T002 [P] Run the web lint gate (ESLint strict per src/web/eslint.config.js) on touched trees and confirm zero violations
- [ ] T003 [P] Run the backend gates (Checkstyle and SpotBugs per src/api/api-service/pom.xml) on touched modules and confirm zero violations

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared contracts and guards that MUST complete before ANY user story

**⚠️ CRITICAL**: No user story work can begin until this phase is complete

- [ ] T004 Extend MemberVerificationStatus with version token field in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/domain/model/MemberVerificationStatus.java
- [ ] T005 Add church-scoped queue query with WHERE church_id before pagination in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/domain/repository/MemberVerificationStatusRepository.java
- [ ] T006 Add idempotency key store with unique key per review action in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberVerificationService.java
- [ ] T007 Add additive Liquibase changelog (next v2 sequence registered in db.changelog-master.xml) for the version-token column and idempotency-key store with preconditions and tested rollback in src/api/api-service/src/main/resources/db/changelog/v2/
- [ ] T008 [P] Add contract test for queue scope isolation in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewContractTest.java

**Checkpoint**: Foundation ready - user story implementation can now begin in parallel

---

## Phase 3: User Story 1 - Review pending submissions in church queue (Priority: P1) 🎯 MVP

**Goal**: Clerks see only own-church submissions with filter and paging

**Independent Test**: Open the queue as a clerk of Church A. Confirm only Church A rows appear. Filter by each state. Move through pages. Totals match the scoped set.

### Tests for User Story 1 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [ ] T009 [P] [US1] Contract test for GET verifications with scoped totals in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewQueueContractTest.java
- [ ] T010 [P] [US1] Integration test for cross-church queue denial with zero data leak in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewIsolationIT.java
- [ ] T011 [P] [US1] Web unit test for queue filter and paging controls in src/web/src/pages/members/VerificationReviewQueue.test.tsx

### Implementation for User Story 1

- [ ] T012 [US1] Implement GET queue endpoint with state, from, to, page, size (at most 100 rows) in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberVerificationController.java
- [ ] T013 [US1] Implement GET single submission endpoint with scope check in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberVerificationController.java
- [ ] T014 [US1] Build VerificationReviewQueue screen with filter and paging in src/web/src/pages/members/VerificationReviewQueue.tsx (depends on T012)
- [ ] T015 [US1] Add queue empty, loading, and error states in src/web/src/pages/members/VerificationReviewQueue.tsx
- [ ] T016 [US1] Add Playwright journey for clerk queue filter and paging in src/web/e2e/member-verification-review.spec.ts

**Checkpoint**: At this point, User Story 1 should be fully functional and testable independently

---

## Phase 4: User Story 2 - Approve or reject with mandatory reason (Priority: P1)

**Goal**: Clerks decide single submissions with validated reasons and conflict safety

**Independent Test**: Approve one submission. Reject a second with a valid reason. Attempt empty, whitespace-only, 9-char, and 501-char reasons. Attempt concurrent double decision. Confirm one outcome plus one conflict. Edit details mid-review and confirm a new pending version supersedes the open review. Confirm no bulk approval path exists.

### Tests for User Story 2 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [ ] T017 [P] [US2] Contract test for approve and reject with version and Idempotency-Key in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewDecisionContractTest.java
- [ ] T018 [P] [US2] Integration test for concurrent approve-reject conflict with no silent overwrite in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewConflictIT.java
- [ ] T019 [P] [US2] Unit test for reason rule "10 to 500 characters after trim" in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/application/service/MemberVerificationServiceTest.java
- [ ] T020 [P] [US2] Negative test asserting no bulk approval path exists and bulk requests are rejected per FR-006 in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewBulkGuardIT.java

### Implementation for User Story 2

- [ ] T021 [US2] Implement POST approve with version check and client idempotency key in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberVerificationService.java
- [ ] T022 [US2] Implement POST reject with reason rule "10 to 500 characters after trim" in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberVerificationService.java
- [ ] T023 [US2] Implement POST resubmit creating a new pending version preserving history in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberVerificationService.java
- [ ] T024 [P] [US2] Integration test for mid-review edit superseding the open review with newest-version-only visibility per FR-011A in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewSupersedeIT.java
- [ ] T025 [US2] Implement mid-review edit supersede creating a new pending version per FR-011A in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberVerificationService.java
- [ ] T026 [P] [US2] Build approve and reject dialogs with reason input in src/web/src/pages/members/VerificationReviewDialogs.tsx
- [ ] T027 [US2] Extend Playwright journey with approve, reject, and conflict cases in src/web/e2e/member-verification-review.spec.ts (depends on T026)

**Checkpoint**: At this point, User Stories 1 AND 2 should both work independently

---

## Phase 5: User Story 3 - Block unauthorized and self-review decisions (Priority: P1)

**Goal**: Only authorized own-church reviewers decide, never on own submissions

**Independent Test**: Attempt self-approval, cross-church decision, and unauthenticated access. Confirm fail-closed with exact denial codes and zero state change.

### Tests for User Story 3 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [ ] T028 [P] [US3] Negative test for self-approval denial with zero side effects in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewSecurityIT.java
- [ ] T029 [US3] Negative test for cross-church IDOR denial with zero data leak in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewSecurityIT.java
- [ ] T030 [P] [US3] Web route guard test for review routes without authority in src/web/src/pages/members/VerificationReviewGuards.test.tsx

### Implementation for User Story 3

- [ ] T031 [US3] Enforce reviewer authority and self-approval block in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberVerificationService.java
- [ ] T032 [P] [US3] Guard web review routes by verification authority in src/web/src/pages/members/VerificationReviewGuards.tsx
- [ ] T033 [US3] Extend Playwright journey with denial and IDOR cases in src/web/e2e/member-verification-review.spec.ts (depends on T032)

**Checkpoint**: All P1 stories should now be independently functional

---

## Phase 6: User Story 4 - Unlock member capabilities upon approval (Priority: P2)

**Goal**: Server-side gating reflects the newest verification state at once

**Independent Test**: Approve a member and call a restricted capability. Confirm access. Reject a second member and call the same capability. Confirm denial with clear status. Resubmit corrected details and confirm a new pending version with preserved history. Revoke via admin and confirm re-block.

### Tests for User Story 4 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [ ] T034 [P] [US4] Integration test for gating permit on verified and deny on pending in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationGatingIT.java
- [ ] T035 [P] [US4] Integration test for admin-only revoke returning verified to pending in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationRevocationIT.java
- [ ] T036 [P] [US4] Mobile unit test for member status display with rejected reason in src/mobile/src/screens/MemberVerificationStatus.test.tsx
- [ ] T037 [P] [US4] Integration test for resubmit creating a new pending version with preserved history per FR-011 in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewResubmitIT.java
- [ ] T038 [P] [US4] Integration test for post-decision restricted request reflecting the newest state with no stale-cache permit in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationGatingFreshnessIT.java

### Implementation for User Story 4

- [ ] T039 [US4] Wire atomic gating update on approve, reject, revoke, resubmit in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberVerificationService.java
- [ ] T040 [US4] Implement POST revoke restricted to church admin in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberVerificationController.java
- [ ] T041 [P] [US4] Build member status screen with pending and rejected reason views in src/mobile/src/screens/MemberVerificationStatus.tsx
- [ ] T042 [P] [US4] Add restricted-capability denial copy with status in src/web/src/pages/members/MemberRestrictedNotice.tsx

**Checkpoint**: User Stories 1 through 4 should all work independently

---

## Phase 7: User Story 5 - Trace every review in the audit ledger (Priority: P2)

**Goal**: Every queue view, decision, conflict, and gating change emits a complete secret-free event

**Independent Test**: Perform one queue view, one approval, one rejection, one conflict. Read the ledger. Confirm one event per action with all required fields and no secrets.

### Tests for User Story 5 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [ ] T043 [P] [US5] Audit test asserting exact event counts and reason codes in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewAuditIT.java
- [ ] T044 [P] [US5] Audit test for queue view events with full field set in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewQueueViewAuditIT.java
- [ ] T045 [P] [US5] Integration test for decision rollback with no partial state when the audit write fails in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationAuditFailureIT.java
- [ ] T046 [P] [US5] Negative test for ledger append-only protection against modification and deletion per FR-020 in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationLedgerImmutabilityIT.java

### Implementation for User Story 5

- [ ] T047 [US5] Emit audit event on queue view with actor, role, church, and correlation ID in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberVerificationController.java
- [ ] T048 [US5] Emit audit events on approve, reject, conflict, and gating transition in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberVerificationService.java

**Checkpoint**: All user stories should now be independently functional

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Coverage, scans, accessibility, and validation

- [ ] T049 [P] Run quickstart.md validation scenarios 1 through 10 and record results in specs/026-member-verification-review/evidence/quickstart-results.md
- [ ] T050 [P] Verify >=95% coverage per layer and record evidence in specs/026-member-verification-review/evidence/coverage.md
- [ ] T051 [P] Run Semgrep, SCA, and secret scans and record results in specs/026-member-verification-review/evidence/security-scans.md
- [ ] T052 Verify WCAG 2.1 AA and 375 px width on queue and dialogs with evidence in specs/026-member-verification-review/evidence/a11y-checks.md
- [ ] T053 Enforce file ceilings (180/200/35/300) across src/api, src/web, and src/mobile and split over-ceiling files before merge

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies - can start immediately
- **Foundational (Phase 2)**: Depends on Setup completion - BLOCKS all user stories
- **User Stories (Phase 3+)**: All depend on Foundational phase completion
  - User stories can then proceed in parallel (if staffed)
  - Or sequentially in priority order (P1 → P2 → P3)
- **Polish (Final Phase)**: Depends on all desired user stories being complete

### User Story Dependencies

- **User Story 1 (P1)**: Can start after Foundational (Phase 2) - No dependencies on other stories
- **User Story 2 (P1)**: Can start after Foundational (Phase 2) - Integrates with US1 queue but independently testable via direct identifiers
- **User Story 3 (P1)**: Can start after Foundational (Phase 2) - Guards US1 and US2 paths but independently testable
- **User Story 4 (P2)**: Can start after Foundational (Phase 2) - Consumes US2 decisions but testable with seeded states
- **User Story 5 (P2)**: Can start after Foundational (Phase 2) - Observes all stories but testable per event

### Within Each User Story

- Tests (if included) MUST be written and FAIL before implementation
- Models before services
- Services before endpoints
- Core implementation before integration
- Story complete before moving to next priority

### Parallel Opportunities

- All Setup tasks marked [P] can run in parallel
- All Foundational tasks marked [P] can run in parallel (within Phase 2)
- Once Foundational phase completes, all user stories can start in parallel (if team capacity allows)
- All tests for a user story marked [P] can run in parallel
- Dialogs, guards, notices, and mobile screens marked [P] can run in parallel on disjoint files
- Different user stories can be worked on in parallel by different team members

---

## Parallel Example: User Story 1

```bash
# Launch all tests for User Story 1 together:
Task: "Contract test for GET verifications with scoped totals in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewQueueContractTest.java"
Task: "Integration test for cross-church queue denial with zero data leak in src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/VerificationReviewIsolationIT.java"
Task: "Web unit test for queue filter and paging controls in src/web/src/pages/members/VerificationReviewQueue.test.tsx"

# Implement endpoints for User Story 1 sequentially (same file):
Task: "Implement GET queue endpoint with state, from, to, page, size (at most 100 rows) in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberVerificationController.java"
Task: "Implement GET single submission endpoint with scope check in src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberVerificationController.java"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup
2. Complete Phase 2: Foundational (CRITICAL - blocks all stories)
3. Complete Phase 3: User Story 1
4. **STOP and VALIDATE**: Test User Story 1 independently
5. Deploy/demo if ready

### Incremental Delivery

1. Complete Setup + Foundational → Foundation ready
2. Add User Story 1 → Test independently → Deploy/Demo (MVP!)
3. Add User Story 2 → Test independently → Deploy/Demo
4. Add User Story 3 → Test independently → Deploy/Demo
5. Each story adds value without breaking previous stories

### Parallel Team Strategy

With the 27-agent squad in groups of up to 10:

1. Team completes Setup + Foundational together
2. Once Foundational is done:
   - Backend pair: User Stories 1 and 2 endpoints plus service
   - Web team: Queue screen, dialogs, guards, notices on disjoint files
   - Mobile team: Status screen on disjoint files
   - QA team: Contract, integration, security, audit, and Playwright suites
   - Security team: IDOR, self-approval, and leak checks per story
3. Stories complete and integrate independently

---

## Notes

- [P] tasks = different files, no dependencies
- [Story] label maps task to specific user story for traceability
- Each user story should be independently completable and testable
- Verify tests fail before implementing
- Commit after each task or logical group
- Stop at any checkpoint to validate story independently
- Avoid: vague tasks, same file conflicts, cross-story dependencies that break independence
