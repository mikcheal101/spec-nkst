# Tasks: Member Classification Tiers

**Input**: Design documents from `specs/020-member-classification-tiers/`
**Branch**: `020-member-classification-tiers`
**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/, quickstart.md

**Tests**: Tests are REQUIRED. The spec mandates TDD with tests before implementation and 95% or higher coverage per required layer (FR-029, constitution principle IV). Each story phase leads with test tasks.

**Organization**: Tasks group by user story. Each story delivers an independently testable increment.

**Decision authority**: Hirekaan Micheal Hemen is the sole human decision-maker. Workers use at most 10 parallel workers on disjoint files only.

**Language rule**: Task text uses ASD-STE100. Each sentence is short. Each sentence uses active voice.

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Confirm branch, toolchains, gates, and harnesses before work starts.

- [x] T001 Confirm branch `020-member-classification-tiers` and feature docs in `specs/020-member-classification-tiers/`
- [x] T002 [P] Verify Java 25 LTS and active Node.js LTS pins in `.nvmrc`, engines, Dockerfiles, CI in `src/api/`, `src/web/`, `src/mobile/`
- [x] T003 [P] Verify ESLint, Checkstyle, SpotBugs gates pass on baseline for touched modules in `src/api/`, `src/web/`, `src/mobile/`
- [x] T004 [P] Verify backend, web, and mobile test harnesses run (backend compiles, `npm ci` passes) in `/`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared tier infrastructure that MUST complete before ANY user story starts.

**⚠️ CRITICAL**: No user story work starts until this phase completes.

- [x] T005 Add `MemberTier` enum with values `GUEST`, `STANDARD_MEMBER`, `VERIFIED_COMMUNICANT`, required and stored as string, in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/domain/enums/MemberTier.java`
- [x] T006 Add additive reversible Liquibase changeset with prechecks, safe backfill defaults (`tier` defaults to `GUEST`, `version` defaults to 0, `suspended` defaults to false, `audience` defaults to `ALL`, eligibility flags default to false), and indexes on `(church_id, tier)`, `(church_id, audience)`, `(church_id, eligible_standard)`, in `src/api/api-service/src/main/resources/db/changelog/v2/020-member-classification-tiers.xml`
- [x] T007 Add uncached `MemberTierGuard` that re-checks tier from authoritative server-side data on every protected request with zero staleness in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/MemberTierGuard.java`
- [x] T008 Add principal-scope derivation helper that derives scope only from verified server-side principal claims and validates each client-supplied church ID before lookup in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/TierScopeResolver.java`
- [x] T009 [P] Add standardized identical-403 error contract returning no data and no existence signal for denied and nonexistent IDs in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/exception/TierDenialProblem.java`
- [x] T010 [P] Add correlation-ID filter that propagates the required `correlationId` on every tier denial and audit event in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/web/CorrelationIdFilter.java`
- [x] T011 Add Jackson-based audit payload helper that never builds JSON by string concatenation and emits actor role and scope plus before-tier and after-tier in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/audit/MemberTierAuditPayload.java`
- [x] T012 Add shared backend fixture harness building tier principals per tier with suspension markers set only when `suspended` is true and version seeds starting at 0 in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/support/MemberTierFixtures.java`
- [x] T013 [P] Add headless web tier-state container hook holding tier state with no fetch logic; refresh lifecycle lives in `useTierSession.ts`; grant no stale privilege in `src/web/src/hooks/useMemberTier.ts`
- [x] T014 [P] Add mobile pure tier guard check binding scope to the assigned church with fail-closed denial and no lifecycle logic in `src/mobile/src/security/tierGuard.ts`

---

## Phase 3: User Story 1 — Guest Views Only General Announcements (Priority: P1)

**Story goal**: A Guest invited by an admin or clerk sees only audience `all` announcements in the assigned church on web and mobile. All other reads return deterministic denial.

**Independent test**: Create one Guest through an admin invite. Sign in on web and on mobile. Confirm only audience `all` rows show and all other reads return deterministic denial.

- [x] T015 [P] [US1] Add backend contract test proving a Guest sees only audience `all` in the assigned church in `src/api/announcement/src/test/java/com/mikkytrionze/announcement/api/AnnouncementTierContractTest.java`
- [x] T016 [US1] Implement `POST /api/v1/members/guests` for admin and clerk-only Guest creation with zero public registration in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberController.java`
- [x] T017 [US1] Add church-plus-audience paged query enforcing `ALL`, `TARGETED`, `COMMUNICANT_ONLY` filtering in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/domain/repository/AnnouncementRepository.java`
- [x] T018 [US1] Enforce scope-plus-audience filter in the database query before pagination in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/application/service/AnnouncementServiceImpl.java`
- [x] T019 [US1] Harden denial to the identical `403 Forbidden` body where message always equals `Access denied` in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/shared/exception/GlobalExceptionHandler.java`
- [x] T020 [P] [US1] Add web Guest contract test asserting only audience `all` renders plus denial states in `src/web/src/pages/Announcements.guest.test.tsx`
- [x] T021 [US1] Gate web routes so Guest reaches announcements but not sermons, contributions, or communicant screens in `src/web/src/App.tsx`
- [x] T022 [US1] Render Guest-only audience-`all` list with upgrade guidance and denial states at 375px in `src/web/src/pages/Announcements.tsx`
- [x] T023 [P] [US1] Add mobile Guest contract test for audience-`all` gating and deep-link denial in `src/mobile/src/screens/__tests__/AnnouncementsGuest.test.tsx`
- [x] T024 [US1] Add Guest announcements screen with denial view and deep-link guard in `src/mobile/src/screens/AnnouncementsScreen.tsx`
- [x] T025 [US1] Add security regression covering self-registration bypass, direct-ID identical 403, and cross-church denial in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/GuestBoundaryRegressionTest.java`
- [x] T026 [US1] Add web E2E proving quickstart Scenario 1, N1, N2, N5 denial and scoped totals in `src/web/e2e/member-classification-tiers-guest.spec.ts`
- [x] T027 [US1] Add mobile E2E proving quickstart Scenario 1 denial and scoped totals on iOS and Android in `src/mobile/e2e/member-classification-guest.e2e.js`

---

## Phase 4: User Story 2 — Member Completes Onboarding and Becomes Standard Member (Priority: P1)

**Story goal**: A Guest with complete onboarding upgrades to Standard Member and gains flag-eligible sermons and contributions while communicant-only content stays denied.

**Independent test**: Move one Guest to Standard Member after complete onboarding and confirm general announcements and eligible contributions open while communicant-only resources return `403 Forbidden`.

- [x] T028 [P] [US2] Add contract test asserting upgrade to Standard requires `onboardingComplete: true` in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/contract/MemberTierUpgradeContractTest.java`
- [x] T029 [US2] Implement onboarding prerequisite validator permitting upgrade only after complete member onboarding validation in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberTierUpgradeValidator.java`
- [x] T030 [US2] Implement upgrade transition service where version starts at 0 and a version mismatch rejects the update with `409 Conflict` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberTierTransitionService.java`
- [x] T031 [P] [US2] Add contract test asserting `eligibleStandard` is required, default false, staff-set only in `src/api/announcement/src/test/java/com/mikkytrionze/announcement/api/TierEligibilityContractTest.java`
- [x] T032 [US2] Implement eligibility-flag query filters granting Standard Member access only when `eligibleStandard` is true in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/security/TierAudienceFilter.java`
- [x] T033 [P] [US2] Add security regression test asserting a Standard Member never sees communicant-only items and receives `403 Forbidden` without data in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/contract/MemberTierDenialContractTest.java`
- [x] T034 [US2] Implement communicant-only access guard returning `403 Forbidden` without data for Standard Member in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/domain/service/TierAccessGuard.java`
- [x] T035 [P] [US2] Add web component test for the onboarding upgrade flow, tier refresh, and guidance UI in `src/web/src/components/TierUpgradeGuidance.test.tsx`
- [x] T036 [US2] Implement web upgrade guidance component that refreshes tier state and shows verification guidance in `src/web/src/components/TierUpgradeGuidance.tsx`
- [x] T037 [P] [US2] Add mobile test for the onboarding upgrade screen and session refresh in `src/mobile/src/screens/__tests__/TierUpgradeScreen.test.tsx`
- [x] T038 [US2] Implement mobile upgrade screen completing onboarding and refreshing the session in `src/mobile/src/screens/TierUpgradeScreen.tsx`
- [x] T039 [US2] Add race test proving concurrent upgrades yield one winner, one `409`, and exactly one audit event per completed transition in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/integration/MemberTierTransitionRaceIT.java`
- [x] T040 [US2] Add web E2E proving the Guest-to-Standard upgrade journey with session refresh in `src/web/e2e/member-tier-upgrade.spec.ts`
- [x] T041 [US2] Add mobile E2E proving the Guest-to-Standard upgrade journey on iOS and Android in `src/mobile/e2e/tier-upgrade.e2e.js`

---

## Phase 5: User Story 3 — Clerk Approves Verified Communicant (Priority: P1)

**Story goal**: A Standard Member with approved baptism and communicant details upgrades to Verified Communicant through same-church clerk or admin approval only.

**Independent test**: Submit communicant details as a Standard Member, approve as a clerk of the same church, confirm tier becomes Verified Communicant and communicant-only content opens on web and on mobile.

- [x] T042 [P] [US3] Add contract test that approval to Verified requires approved baptism and communicant evidence with `expectedVersion` conflict returning 409 in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/contract/MemberTierTransitionContractTest.java`
- [x] T043 [US3] Implement validator that passes only when baptism details pass approval and communicant details pass approval in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/request/CommunicantEvidenceValidator.java`
- [x] T044 [US3] Implement approval service where approver is clerk or admin of the same church, approver differs from target, version matches, and failed audit write rolls back the mutation in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberTierApprovalService.java`
- [x] T045 [US3] Implement guard that shows audience `COMMUNICANT_ONLY` items only to Verified Communicants after per-request server-side tier re-check in `src/api/announcement/src/main/java/com/mikkytrionze/announcement/security/CommunicantAudienceGuard.java`
- [x] T046 [P] [US3] Add web test for clerk approval queue and member status guidance at 375px with approved icons in `src/web/src/pages/CommunicantApprovals.test.tsx`
- [x] T047 [US3] Implement clerk approval queue page that approves `STANDARD_MEMBER` to `VERIFIED_COMMUNICANT` with `expectedVersion` in `src/web/src/pages/CommunicantApprovals.tsx`
- [x] T048 [US3] Implement member status banner that shows current tier and verification guidance with zero raw Unicode emojis in `src/web/src/components/TierStatusBanner.tsx`
- [x] T049 [P] [US3] Add mobile test for clerk approval and member verification status with offline guidance in `src/mobile/src/screens/__tests__/CommunicantApproval.test.tsx`
- [x] T050 [US3] Implement mobile approval screen and status view that refresh tier state in `src/mobile/src/screens/CommunicantApprovalScreen.tsx`
- [x] T051 [US3] Add negative tests where self-approval fails closed, cross-church clerk fails, and incomplete evidence keeps `STANDARD_MEMBER` in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberTierNegativeContractTest.java`
- [x] T052 [US3] Add web E2E that submits details, approves as same-church clerk, and opens communicant-only content in `src/web/e2e/member-classification-tiers-communicant-approval.spec.ts`
- [x] T053 [US3] Add mobile E2E that approves on iOS and Android and confirms communicant-only access plus guidance in `src/mobile/e2e/communicant-approval.e2e.js`

---

## Phase 6: User Story 4 — Admin Suspends, Downgrades, or Revokes a Tier (Priority: P2)

**Story goal**: Suspension, downgrade, and revocation apply immediately on web and mobile with session refresh, cache purge, and clear tier guidance.

**Independent test**: Downgrade one Verified Communicant to Standard Member during an active web session and an active mobile session, then confirm restricted screens close, cached restricted data is purged, and new requests receive denial.

- [x] T054 [P] [US4] Write contract test where a version mismatch returns `409 Conflict` for suspend, downgrade, revoke with `TIER_VERSION_CONFLICT` in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/TierTransitionContractTest.java`
- [x] T055 [US4] Implement suspend, downgrade, revoke edges where the writer supplies the expected version and downgrade applies immediately in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberTierTransitionService.java`
- [x] T056 [US4] Implement suspension-lift edge restoring the prior tier where the writer supplies the expected version, the system treats a suspended member as Guest-level access until lift, and the test asserts the version check plus exit in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberTierTransitionService.java`
- [x] T057 [US4] Implement re-invite edge from `REVOKED` to `GUEST` where the writer supplies the expected version and the test asserts the version check in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberTierTransitionService.java`
- [x] T058 [P] [US4] Write web session-refresh hook test asserting the system never honors a stale token tier in `src/web/src/hooks/useTierSession.test.tsx`
- [x] T059 [US4] Implement web session-refresh lifecycle hook where the system re-checks the current tier from authoritative server-side data and pushes state into `useMemberTier.ts` in `src/web/src/hooks/useTierSession.ts`
- [x] T060 [P] [US4] Write web admin-action test asserting the effect that member keeps Guest-level access only and the system treats a suspended member as Guest-level access in `src/web/src/pages/Members.tier.test.tsx`
- [x] T061 [US4] Implement TierBadge indicator where tier indicators render at 375px width with approved icon primitives and zero raw Unicode emojis in `src/web/src/components/TierBadge.tsx`
- [x] T062 [P] [US4] Write mobile keystore session test asserting the system never grants stale privilege after downgrade in `src/mobile/src/security/__tests__/TierSession.test.ts`
- [x] T063 [US4] Implement mobile purge where downgrade or revocation triggers purge of cached restricted data in `src/mobile/src/api/tierPurge.ts`
- [x] T064 [US4] Implement mobile deep-link lifecycle re-guard calling the pure check in `tierGuard.ts` where the system revokes access to restricted screens immediately on downgrade or revocation in `src/mobile/src/hooks/useTierGuard.ts`
- [x] T065 [US4] Write stale-token regression test where reuse of old token after downgrade still denies excess privilege in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/StaleTierTokenRegressionTest.java`
- [x] T066 [US4] Write offline purge test where offline open shows guidance and no restricted data stays readable in `src/mobile/src/api/__tests__/tierPurge.offline.test.ts`
- [x] T067 [US4] Write 375px responsive and accessibility test where contrast meets WCAG 2.1 AA with zero horizontal overflow in `src/web/e2e/member-tier-375.spec.ts`
- [x] T068 [US4] Write web E2E downgrade journey where the effect is member loses all access including audience `ALL` on revoke in `src/web/e2e/member-tier-downgrade.spec.ts`
- [x] T069 [US4] Write mobile E2E downgrade journey covering session refresh, purge, and offline guidance in `src/mobile/e2e/tier-downgrade.e2e.js`

---

## Phase 7: User Story 5 — Audit Ledger Records Tier Events and Blocked Attempts (Priority: P2)

**Story goal**: Each Guest creation, tier change, and blocked attempt writes exactly one secret-free audit event, and audit failure rolls back the mutation.

**Independent test**: Create a Guest, upgrade the Guest twice, downgrade the Guest once, and attempt one unauthorized escalation, then read the ledger and confirm one exact secret-free audit event per action with complete fields.

- [x] T070 [P] [US5] Write contract test asserting Jackson-serialized shape with required fields event ID, event type, actor ID, actor role, actor scope, church ID, target member ID, before-tier, after-tier, correlation ID, timestamp and permitted types `GUEST_CREATED, TIER_UPGRADED, TIER_APPROVED, TIER_SUSPENDED, TIER_DOWNGRADED, TIER_REVOKED, TIER_REINSTATED, ESCALATION_BLOCKED` in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/tier/TierAuditEventContractTest.java`
- [x] T071 [US5] Implement secret-free audit event builder where the system serializes payloads with Jackson and never builds JSON by string concatenation in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/tier/TierAuditEventBuilder.java`
- [x] T072 [US5] Write failing emission test asserting each Guest creation writes exactly one audit event with `resourceType` fixed `MEMBER_TIER` and action `GUEST_CREATED` in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/tier/TierGuestCreateAuditTest.java`
- [x] T073 [US5] Emit one audit event on the Guest-creation path including actor ID, role and scope, church ID, target, before-tier `NONE`, after-tier, and correlation ID in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java`
- [x] T074 [US5] Write failing per-edge test asserting the system records exactly one audit event per completed edge with before-tier and after-tier as enum strings `GUEST`, `STANDARD_MEMBER`, `VERIFIED_COMMUNICANT`, plus outcome in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/tier/TierTransitionAuditTest.java`
- [x] T075 [US5] Emit one audit event per transition edge and one per blocked attempt with action in `GUEST_CREATED, TIER_UPGRADED, TIER_APPROVED, TIER_SUSPENDED, TIER_DOWNGRADED, TIER_REVOKED, TIER_REINSTATED, ESCALATION_BLOCKED`, outcome `DENIED`, and reason code in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/tier/TierAuditEmitter.java`
- [x] T076 [US5] Write failing rollback test asserting if the audit write fails the system rolls back the tier mutation with zero new ledger rows in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/tier/TierAuditRollbackTest.java`
- [x] T077 [US5] Wire audit write into the same transaction as the mutation and publish side effects only after commit reusing the `MemberEventOutbox` plus `dispatchAfterCommit` pattern in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberTierTransitionService.java`
- [x] T078 [US5] Write failing concurrency test asserting one winner, `409` loser, and exactly one audit event for the completed transition in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/tier/TierAuditRaceTest.java`
- [x] T079 [P] [US5] Write secret-scan test asserting no audit event carries secrets, tokens, passwords, or raw credential data in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/tier/TierAuditSecretScanTest.java`
- [x] T080 [US5] Verify ledger end to end per quickstart Scenario 5 for one fresh member filtered by targetMemberId asserting exactly 5 rows with complete fields via `AuditLogRepository.search` in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/tier/TierAuditLedgerIT.java`

---

## Final Phase: Polish & Cross-Cutting Concerns

**Purpose**: Release-gate verification across all layers. No story label. All gates pass or a time-bound exception approved by Hirekaan Micheal Hemen is recorded.

- [x] T081 Aggregate coverage and confirm 95% or higher per required layer with retained reports in `specs/020-member-classification-tiers/`
- [x] T082 [P] Run Semgrep SAST with zero unresolved critical or high findings in `src/api/`, `src/web/`, `src/mobile/`
- [x] T083 [P] Run SCA dependency scans with zero unresolved critical or high CVEs in `src/api/`, `src/web/`, `src/mobile/`
- [x] T084 [P] Run zero-secret scans across properties, YAML, compose, and scripts in `/`
- [x] T085 Run full critical-journey Playwright suite on Chrome, Firefox, Safari, Edge plus 375px viewports in `src/web/e2e/`
- [x] T086 Run mobile E2E matrix on iOS and Android targets with cross-stack API coverage in `src/mobile/e2e/`
- [x] T087 Record threat-model notes with exact denial codes and zero side-effect evidence in `specs/020-member-classification-tiers/`
- [x] T088 Re-check constitution compliance and file-size ceilings with no violation unrecorded in `specs/020-member-classification-tiers/`

---

## Dependencies

Completion order: Setup (T001–T004) → Foundational (T005–T014) → US1 (T015–T027) → US2 (T028–T041) → US3 (T042–T053) → US4 (T054–T069) → US5 (T070–T080) → Polish (T081–T088).

- US1 is the MVP. It delivers Guest invite plus general-only announcements with denial.
- US2 extends US1 with the upgrade path and eligibility flags. T030 creates the shared transition service. T055 and T077 extend that same service in later phases.
- US3 extends US2 with communicant approval. T044 reuses the version-check pattern from T030.
- US4 extends US1–US3 with control paths. T055 adds edges to the T030 service. T059, T063, T064 consume the T013, T014 harnesses.
- US5 closes the loop. T071 consumes the T011 payload helper. T073 attaches to the T016 creation path. T077 wires audit into the T030 service. T080 runs last among story tests.
- No story starts before Foundational completes. Stories run in priority order. Tests run before implementation inside each story.

## Parallel Execution Examples

Workers take disjoint files only. Two workers never edit the same file at one time.

- Foundational wave 1: T005 alone (all others derive from the enum).
- Foundational wave 2: T006, T007, T008, T009, T010, T011, T013, T014 run in parallel on disjoint files.
- Foundational wave 3: T012 runs after T005 and T007 complete.
- US1 wave 1: T015, T020, T023 contract tests run in parallel.
- US1 wave 2: T016, T017, T018, T019 run in sequence on the backend chain, while T021 with T022 and T024 run in parallel on web and mobile files.
- US1 wave 3: T025 regression and T026 plus T027 E2E run after the story implementation completes.
- US2 wave 1: T028, T031, T033, T035, T037 test tasks run in parallel.
- US2 wave 2: T029, T030, T032, T034, T036, T038, T039 run per dependency, each after its test.
- US2 wave 3: T040, T041 E2E run after implementation completes.
- US3 wave 1: T042, T046, T049 test tasks run in parallel.
- US3 wave 2: T043, T044, T045, T047, T048, T050, T051 run per dependency, each after its test.
- US3 wave 3: T052, T053 E2E run after implementation completes.
- US4 wave 1: T054, T058, T060, T062 test tasks run in parallel.
- US4 wave 2: T055, T059, T061, T063, T064, T065, T066, T067 run per dependency, each after its test.
- US4 wave 3: T068, T069 E2E run after implementation completes.
- US5 wave 1: T070, T072, T074, T076, T078, T079 test tasks run in parallel.
- US5 wave 2: T071, T073, T075, T077 run after their tests.
- US5 wave 3: T080 ledger verification runs after all emission tasks complete.
- Polish wave: T082, T083, T084 scans run in parallel. T081, T085, T086, T087, T088 run per dependency.

## Implementation Strategy

- MVP scope is US1 only (T001–T027). It proves Guest invite, general-only announcements, deterministic denial, and cross-church isolation on all three surfaces.
- Each story adds one independently testable increment on top of the last verified increment.
- TDD applies to every story. Each test task fails first for the intended reason. Each implementation task turns its test green. Refactor keeps tests green.
- Single-responsibility files apply to every task. Workers split files before ceilings break. No worker appends to a monolithic test file.
- Merge rule: each phase merges only with its tests green, coverage at 95% or higher, lint and SAST clean, and threat evidence recorded.

## Phase 8: Convergence

- [x] T089 Wire TierResourceController reads through TierAccessGuard so Guest `all`, Standard eligible, and Verified reads can succeed per FR-006, FR-008 (contradicts)
- [x] T090 Enforce blank-reason VALIDATION_ERROR on direct suspend, downgrade, revoke edges per tier-transitions.md reason rule (partial)
- [x] T091 Seed church and member rows plus per-test tier versions so positive, 409, race, and ledger tests reach logic per FR-011, FR-012, FR-015 (missing)
- [x] T092 Give each test principal a distinct uid and seed a distinct clerk row so self-denial executes per FR-013 (partial)
- [x] T093 Search the ledger IT by stored numeric member ID so the exact-5 proof returns rows per FR-024, FR-025 (partial)
- [x] T094 Decide and guard the downgrade-under-suspension edge on stored tier per FR-014 (partial)
- [x] T095 Make scrollable announcement regions keyboard-focusable with accessible names per SC-007 (partial)
- [x] T096 Populate required actor, church, target, before-tier, and after-tier fields on unauthenticated blocked rows per FR-025 (partial)
- [x] T097 Align the re-invite operation vocabulary with the six-operation transition contract per plan (partial)
- [x] T098 Replace mocked audit-count assertions in web E2E with ledger-backed exact-count proof per SC-006 (partial)
- [x] T099 Persist the tier mutation on transition commit so upgrade, approve, downgrade, reinstate, and re-invite change the stored tier per FR-014 (contradicts)
- [x] T100 Mount the tier session refresh at app root so tier state loads on sign-in instead of only inside gated guidance per US1 acceptance (partial)
- [x] T101 Add a sign-in affordance to the null-status branch so users can reach sign-in on fresh launch per US1 acceptance (missing)
- [x] T102 Fix mobile spec request bodies, approval paths, and narrow denial expectations and re-run mobile jest after the safe-area-context v5 bump per SC-001 (partial)

## Phase 9: Convergence

- [x] T103 Enable the 8 skipped mobile device-journey tests or record a time-bound exception with owner and expiry per Constitution IV (contradicts)
- [x] T104 Bring the 9 over-ceiling files and 8 over-length functions within Article VIII ceilings or record a formal exception with owner, rationale, risk, ISO expiry, and plan per Constitution XII (contradicts)
- [x] T105 Remove task-ID diary headers and condense the contract recap to invariants per Constitution XII (contradicts)
- [x] T106 Enforce server-side onboarding validation on every upgrade path even when evidence is supplied per FR-011 (contradicts)
- [x] T107 Mount the tier guard on each tier-gated mobile screen and render the denial route per FR-018 (partial)
- [x] T108 Invoke restricted-cache purge on privilege loss and filter offline reads per FR-022 (partial)
- [x] T109 Tier the single-item contribution and announcement reads per the privilege matrix per FR-008 (contradicts)
- [x] T110 Re-run tier Semgrep and backend SCA to green and retain the logs per FR-029 (partial)

## Phase 10: Odin review findings (PR 18, CLEARED with 2 MEDIUM + 1 LOW)

- [x] T111 Remove dead JWT `churchId` claim trust: `TierScopeResolver` returns DB scopes only, `isTierActor` drops the claim shortcut, `JwtAuthFilter` stops parsing the claim; claim-only tests deny (MEDIUM 1)
- [x] T112 Purge restricted query caches + content cache on any `TierDenied` in `refreshTierState`; 403 tests seed and assert empty caches (MEDIUM 2)
- [x] T113 Give `MemberTier` an explicit `rank()` and compare ranks in `requireMinimum` (+ downgrade guard); rank-order test added (LOW)
