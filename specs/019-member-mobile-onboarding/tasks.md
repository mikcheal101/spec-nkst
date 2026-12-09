# Tasks: Member Mobile Onboarding

**Input**: Design documents from `specs/019-member-mobile-onboarding/`

**Prerequisites**: plan.md (required), spec.md (required for user stories), research.md, data-model.md, contracts/

**Tests**: SC-012 requires ≥95% coverage across unit, integration, contract, and mobile E2E-component suites, so test tasks are included. Write each story's tests FIRST and confirm they FAIL before implementation.

**Organization**: Tasks are grouped by user story. US1 (P1) is the MVP. US2 and US3 are P2 and depend only on the Foundational phase, not on each other.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (e.g., US1, US2, US3)

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Project initialization, dependencies, and local validation fixtures

- [X] T001 Confirm clean starting state on branch `019-member-mobile-onboarding`: `git status`, Java 25 LTS, Node 26, Docker stack healthy per `specs/019-member-mobile-onboarding/quickstart.md` section 2
- [X] T002 [P] Add pinned `expo-secure-store` dependency in `src/mobile/package.json` (R-03; FR-010)
- [X] T003 [P] Add Jest plus React Native Testing Library configuration in `src/mobile/jest.config.js` (new file; R-08)
- [X] T004 [P] Add Detox mobile E2E harness configuration in `src/mobile/.detoxrc.js` (new file; iOS simulator plus Android emulator targets; R-08)
- [X] T005 [P] Add pinned Tailwind/NativeWind dependency in `src/mobile/package.json` with config file `src/mobile/tailwind.config.js` (new file) and a style-gate check (no unstyled screens, config loads; Polish style-gate T060 verifies)
- [X] T006 [P] Set `auth.credentials.temporary-ttl-days=7` in `src/api/auth/src/main/resources/application.yml` (R-02; 7-day expiry, distinct from 011 30-day value)
- [X] T007 [P] Add photo validation fixtures in `src/mobile/e2e/fixtures/` (one valid JPG, one `.txt` file, one JPG larger than 5 MB, one JPG smaller than 10 KB; quickstart prerequisites)

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared persistence, security, and audit infrastructure every user story needs

**⚠️ CRITICAL**: No user story work can begin until this phase is complete

- [X] T008 [P] Add auth migration `017-member-temporary-credential-lifecycle.xml` in `src/api/auth/src/main/resources/db/changelog/v2/` (precheck first: verify existing columns, JPA mappings, repository contracts, and migration history before writing; then `temporary_password_expires_at` = issuance + 7 days, `temporary_credential_consumed_at`, credential epoch/version bump columns; R-02)
- [X] T009 [P] Add api-service migration `003-member-onboarding.xml` in `src/api/api-service/src/main/resources/db/changelog/migrations/` (precheck first: verify existing columns, JPA mappings, repository contracts, and migration history before writing; then MemberProfile, VerificationStatus with enum `onboarding_incomplete`/`pending_verification`/`verified`/`rejected`, MediaAsset, AuditEvent tables with `churchId` tenant keys; data-model.md)
- [X] T010 Enforce 12-character complexity (minimum 12 with upper-case, lower-case, digit, and special character) in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/PasswordPolicyService.java` (FR-007; change requires Hirekaan Micheal Hemen approval)
- [X] T011 [P] Rate-limiter unit plus integration test (fail-closed 429 plus Retry-After, no state change on denial, Redis-down fail-closed) in `src/api/auth/src/test/java/com/mikkytrionze/auth/integration/RateLimitServiceIT.java` (new file; R-04; FR-012 through FR-015; write FIRST, confirm FAIL before T014)
- [X] T012 [P] Mobile unit tests for `CredentialStore` (no plaintext password passes through, `clearSession` removes every key) in `src/mobile/src/security/__tests__/CredentialStore.test.ts` (new file; FR-010, FR-011; write FIRST, confirm FAIL before T015)
- [X] T013 [P] Mobile API-client test (limited session handling, `403 ROTATION_REQUIRED` redirect to rotation) in `src/mobile/src/api/__tests__/client.test.ts` (new file; R-01, authoritative denial code; write FIRST, confirm FAIL before T016)
- [X] T014 [P] Implement per-principal plus per-source Redis rate limiter with fail-closed 429 plus Retry-After and no state change in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/RateLimitService.java` (new file; R-04; FR-012 through FR-015)
- [X] T015 [P] Implement `CredentialStore` module (`saveSession`, `readSession`, `clearSession`) backed only by `expo-secure-store`, never storing plaintext passwords, in `src/mobile/src/security/CredentialStore.ts` (new file; R-03; FR-010, FR-011)
- [X] T016 [P] Implement mobile API client with limited-session handling and rotation-gate redirect on authoritative `403 ROTATION_REQUIRED` in `src/mobile/src/api/client.ts` (new file; R-01; contracts win over research R-01)
- [X] T017 [P] Define shared mobile API types (error envelope `status`/`error`/`message`/`requestId`, `securityState`, status object, church scope) in `src/mobile/src/api/types.ts` (new file; contracts sections 2.x)
- [X] T018 [P] Unit test for `CredentialAuditService` Jackson `ObjectMapper` serialization of audit events plus secret-absence assertions (no plaintext passwords, tokens, or secrets) in `src/api/auth/src/test/java/com/mikkytrionze/auth/security/CredentialAuditSerializationTest.java` (new file; R-07; FR-016 through FR-020; write FIRST, confirm FAIL before T019)
- [X] T019 Harden `CredentialAuditService` to serialize with Jackson `ObjectMapper` only and assert zero plaintext passwords, tokens, or secrets in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/CredentialAuditService.java` (R-07; FR-016 through FR-020)

**Checkpoint**: Foundation ready — migration prechecks pass, rate limiter denies fail-closed, `CredentialStore` holds no plaintext. User story implementation can now begin in parallel.

**Phase 2 gate**: Phase 2 is complete only when the foundation tests T011, T012, T013 are written, fail for the right reason before T014/T015/T016, and later pass after implementation, and T018 fails for the right reason before T019 and later passes after implementation.

---

## Phase 3: User Story 1 — First login and forced rotation (Priority: P1) 🎯 MVP

**Goal**: A provisioned member signs in with username plus temporary password, is gated to rotation on every route and every backend endpoint, and unlocks onboarding only after one valid rotation.

**Independent Test**: Provision one member. Log in with the temporary password. Confirm the app blocks all routes except rotation. Complete rotation. Confirm onboarding opens. (spec.md US1; quickstart scenarios 1–2)

### Tests for User Story 1 (write FIRST, confirm FAIL before implementation) ⚠️

- [X] T020 [P] [US1] Integration test for 7-day member credential lifecycle (provision → TTL window honors `auth.credentials.temporary-ttl-days=7` → expiry denial → admin-only reprovision → success) in `src/api/auth/src/test/java/com/mikkytrionze/auth/integration/MemberTemporaryCredentialLifecycleIT.java` (new file; R-02; FR-001, FR-009; write FIRST, confirm FAIL before T026)
- [X] T021 [P] [US1] Filter-level test for the rotation gate (direct bypass denial fail-closed with audit and no state change, refresh-keeps-gate: refresh re-evaluates rotation state and the new token keeps the `403 ROTATION_REQUIRED` gate) in `src/api/auth/src/test/java/com/mikkytrionze/auth/integration/RotationGateFilterIT.java` (new file; FR-004 through FR-006; write FIRST, confirm FAIL before T027)
- [X] T022 [P] [US1] Contract tests for A1 first login, A2 forced rotation, A3 standard login (success, `INVALID_CREDENTIALS`, `TEMPORARY_PASSWORD_EXPIRED`, authoritative `403 ROTATION_REQUIRED`, `ROTATION_ALREADY_COMPLETED`, 422 list, 429 plus Retry-After) in `src/api/auth/src/test/java/com/mikkytrionze/auth/contract/MemberAuthContractTest.java` (new file; `contracts/auth-contract.md`)
- [X] T023 [P] [US1] Integration test for the rotation gate: direct onboarding/authenticated API call with a non-rotated session is denied fail-closed with authoritative `403 ROTATION_REQUIRED`, audit, and no state change in `src/api/auth/src/test/java/com/mikkytrionze/auth/integration/MemberRotationGateIT.java` (new file; FR-004 through FR-006)
- [X] T024 [P] [US1] Mobile unit tests for the rotation guard hook (redirects every non-rotation route while `mustChangePassword` is true) in `src/mobile/src/hooks/__tests__/useRotationGuard.test.ts` (new file; FR-002, FR-003)
- [X] T025 [P] [US1] Mobile test for sign-out and expiry (every `CredentialStore` key is gone after sign-out and after session expiry) in `src/mobile/src/hooks/__tests__/useSignOut.test.ts` (new file; FR-010, FR-011; write FIRST, confirm FAIL before T035)

### Implementation for User Story 1

- [X] T026 [US1] Verify and extend `InternalCredentialController.provision` plus `UserGovernanceService.resetCredential` for 7-day member credentials (TTL honors `auth.credentials.temporary-ttl-days=7`, single-reveal, admin-only reprovisioning bumps credential version plus writes audit) in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/InternalCredentialController.java` and `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/UserGovernanceService.java` (provisioning already exists per H2 — verify/extend, do NOT rebuild; R-02; FR-001, FR-009)
- [X] T027 [US1] Extend and verify rotation-gate filters with authoritative-DB check, exact-path allow-list, and fail-closed denial on authoritative `403 ROTATION_REQUIRED` in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/infrastructure/security/AuthTokenFilter.java` and `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/JwtAuthFilter.java` (FR-004 through FR-006)
- [X] T028 [US1] Implement 7-day expiry check, single-use invalidation, and reprovisioning-only recovery in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/TemporaryCredentialService.java` (A1/A2 lifecycle; R-02; FR-001, FR-009)
- [X] T029 [US1] Implement single-winner concurrent rotation with session cut-off and credential epoch bump in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/CredentialLifecycleService.java` (depends on T028; R-02; FR-006)
- [X] T030 [US1] Wire A1/A2 endpoints with non-disclosing errors, `429` plus `Retry-After`, and per-outcome audit in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/FirstLoginController.java` (depends on T028, T029; auth-contract.md sections 3–4)
- [X] T031 [US1] Implement A3 standard login returning full session plus `rotationRequired: false` and still enforcing authoritative `403 ROTATION_REQUIRED` for non-rotated accounts in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/AuthServiceImpl.java` (auth-contract.md section 5)
- [X] T032 [P] [US1] Build sign-in screen (username plus temporary password, non-disclosing error display, rate-limit retry guidance) in `src/mobile/src/screens/SignInScreen.tsx` (new file; FR-001, FR-013, FR-015)
- [X] T033 [P] [US1] Build forced-rotation screen (12-character upper/lower/digit/special validation, temporary-password reuse rejection, confirm match) in `src/mobile/src/screens/ForcedRotationScreen.tsx` (new file; FR-007, FR-008)
- [X] T034 [US1] Implement route guard redirecting every non-rotation route to rotation while `mustChangePassword` is true in `src/mobile/src/hooks/useRotationGuard.ts` (new file; depends on T016; R-01; FR-002, FR-003)
- [X] T035 [US1] Implement sign-out invoking `CredentialStore.clearSession` in `src/mobile/src/hooks/useSignOut.ts` (new file; depends on T015; FR-010, FR-011)
- [X] T036 [P] [US1] Detox E2E for first login plus forced rotation on iOS and Android targets in `src/mobile/e2e/rotation.e2e.js` (new file; quickstart scenarios 1–2)

**Checkpoint**: US1 fully functional and independently testable — expired/replaced credentials denied, bypass attempts fail closed with authoritative `403 ROTATION_REQUIRED`, one rotation unlocks onboarding, sign-out clears every key, zero secrets leak.

---

## Phase 4: User Story 2 — Profile onboarding and photo upload (Priority: P2)

**Goal**: A rotated member saves partial drafts, resumes with values intact, uploads one valid passport photo, and submits a complete profile that deterministically moves to `pending_verification`.

**Independent Test**: Log in with rotated credentials. Save a partial draft. Resume and confirm values persist. Submit a complete valid profile. Confirm status becomes `pending_verification`. (spec.md US2; quickstart scenarios 3–5)

### Tests for User Story 2 (write FIRST, confirm FAIL before implementation) ⚠️

- [X] T037 [P] [US2] Contract tests for P1 save draft, P2 resume, P3 photo upload, P4 idempotent submit (409 `PHONE_CONFLICT`/`EMAIL_CONFLICT` naming the conflicting field with message "already exists" for duplicates in the same AND a different church, `403 STATUS_LOCKED` on edit/resubmit while pending with no state change, consent-false rejected per FR-123, 413/415/422 with field lists, 429 plus Retry-After) in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/contract/MemberProfileContractTest.java` (new file; `contracts/profile-contract.md`; FR-123)
- [X] T038 [P] [US2] Integration test for idempotent submit retry after network drop (same `idempotencyKey` creates no duplicate profile and no duplicate media object) in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/integration/MemberSubmitIdempotencyIT.java` (new file; FR-116)
- [X] T039 [P] [US2] Mobile component tests for the onboarding form and photo picker including consent checkbox (loading, empty, validation-error, consent-false-rejected, denial states at 375 px) in `src/mobile/src/screens/__tests__/OnboardingScreen.test.tsx` (new file; FR-122, FR-123)

### Implementation for User Story 2

- [X] T040 [US2] Implement profile entity with draft-nullable versus submit-required nullability (`displayName` Text ≤255, address, baptism/communicant conditionals, `photoAssetId`, `idempotencyKey` unique ≤128) in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/domain/model/MemberProfile.java` (new file; data-model.md MemberProfile)
- [X] T041 [US2] Implement media entity with `fileType` JPG/JPEG/PNG/WEBP, `fileSizeBytes` 10 KB minimum 5 MB maximum, tenant key `(churchId, memberId, assetId)`, `uploadState` staged/attached in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/domain/model/MediaAsset.java` (new file; data-model.md MediaAsset)
- [X] T042 [US2] Implement P1/P2 draft save and resume plus server-authoritative P4 submit validation with GLOBAL canonical phone/email uniqueness (one phone/email may exist only once across ALL churches after digit canonicalization for phone and trim plus lower-case for email; duplicate anywhere returns 409 naming the conflicting field with message "already exists", never "in this church"; cross-church reuse is rejected, not allowed) in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberProfileService.java` (new file; depends on T040; FR-111 through FR-118 plus FR-121)
- [X] T043 [US2] Implement P3 photo upload with MIME plus raw-byte size checks, tenant-scoped storage keys from server claims, ownership checks on every read and write, idempotent `photoId` replay, and explicit member consent for church use of the passport photo per FR-123 (consent=true required) in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberMediaService.java` (new file; depends on T041; R-05; FR-105 through FR-110, FR-123)
- [X] T044 [US2] Expose P1–P4 endpoints with exact status codes and locked-while-pending denial in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberProfileController.java` (new file; depends on T042, T043; `contracts/profile-contract.md` sections 3–6)
- [X] T045 [P] [US2] Build onboarding screen (address, baptism with date/place when `baptized`, communicant with date/place when `communicant`, missing-field list, 375 px layout) in `src/mobile/src/screens/OnboardingScreen.tsx` (new file; FR-102 through FR-104, FR-122)
- [X] T046 [P] [US2] Build photo upload component with consent checkbox (type/size pre-checks, preview, retry-safe replay, consent=true required before upload per FR-123) in `src/mobile/src/components/PhotoUpload.tsx` (new file; FR-105 through FR-107, FR-123)
- [X] T047 [US2] Implement draft persistence hook (autosave plus manual save, resume restore with photo preview, idempotency key per intent) in `src/mobile/src/hooks/useDraft.ts` (new file; depends on T016; FR-113, FR-114, FR-116)
- [X] T048 [P] [US2] Detox E2E for draft save plus resume, photo rejection matrix, and submit to pending on iOS and Android in `src/mobile/e2e/onboarding.e2e.js` (new file; quickstart scenarios 3–5)

**Checkpoint**: US1 AND US2 both work independently — drafts survive app restart, invalid/oversized/undersized photos rejected server-side, consent-false rejected, idempotent submit yields exactly one profile, global uniqueness enforced.

---

## Phase 5: User Story 3 — Verification gating and status screens (Priority: P2)

**Goal**: Each status shows the correct screen, only `verified` opens restricted features in navigation and backend, admin approve/reject transitions validate before mutation, and rejected members correct plus resubmit back to pending.

**Independent Test**: Set each status in turn. Confirm the app shows the correct screen. Attempt restricted navigation and direct API access for each non-verified status. Confirm denial. Approve and reject through admin transition. Confirm audit events. (spec.md US3; quickstart scenarios 6–9)

### Tests for User Story 3 (write FIRST, confirm FAIL before implementation) ⚠️

- [X] T049 [P] [US3] Contract tests for V1 status read, V2 restricted access (`STATUS_GATED` for `onboarding_incomplete`/`pending_verification`/`rejected`/missing/unknown, `CROSS_CHURCH_DENIED`), V3 approve, V4 reject (reasonless rejection fails), V5 resubmit with exact-count audit assertions (one event per transition) in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/contract/MemberVerificationContractTest.java` (new file; `contracts/verification-contract.md`)
- [X] T050 [P] [US3] Negative security tests for cross-church denial and invalid-transition rejection (`verified` to `pending_verification` rejected, current status unchanged, zero side effects) plus duplicate phone/email from another church rejected with 409 naming the conflicting field with message "already exists" in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/integration/MemberVerificationGateIT.java` (new file; FR-022, FR-316, FR-317)
- [X] T051 [P] [US3] Mobile component tests for status screens (`pending_verification` wait guidance, `rejected` reasons plus correction steps plus resubmit, 375 px readability) in `src/mobile/src/screens/__tests__/StatusScreen.test.tsx` (new file; FR-303 through FR-305)

### Implementation for User Story 3

- [X] T052 [US3] Implement the four-value state machine with the admin-only transition table (approve `pending_verification` to `verified`, reject to `rejected` with at least one reason, member resubmit `rejected` to `pending_verification`, invalid moves rejected with status unchanged, one audit event per change) in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberVerificationService.java` (new file; data-model.md state transitions; FR-311 through FR-317. Assumption: status change and its audit event commit in the same local transaction; crash-window audit loss is accepted for 019 (no outbox). Revisit with an outbox task if audit must survive process crash.)
- [X] T053 [US3] Guard restricted endpoints (church-scoped contributions, restricted member directory, restricted workflows) with `verified`-only plus church-scope checks before business logic in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberRestrictedController.java` (new file; depends on T052; FR-306 through FR-310)
- [X] T054 [US3] Expose V1/V3/V4/V5 endpoints with `INVALID_TRANSITION` semantics and double-tap-safe idempotency in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberVerificationController.java` (new file; depends on T052; `contracts/verification-contract.md` sections 3, 5–7)
- [X] T055 [P] [US3] Build status screen (wait guidance, rejection reasons plus correction steps plus resubmit action, WCAG 2.1 AA text contrast/focus order/touch targets) in `src/mobile/src/screens/StatusScreen.tsx` (new file; FR-303 through FR-305, SC-011)
- [X] T056 [US3] Implement verification-status hook and navigation gate enabling restricted routes only for `verified` in `src/mobile/src/hooks/useVerificationStatus.ts` (new file; depends on T016; FR-306, FR-307)
- [X] T057 [P] [US3] Detox E2E for pending denial, approve-to-verified access, reject-with-reason plus resubmit-to-pending, and cross-church denial on iOS and Android in `src/mobile/e2e/verification.e2e.js` (new file; quickstart scenarios 6–9)

**Checkpoint**: All user stories independently functional — 100% of non-verified restricted attempts fail closed in app and backend, 100% of rejections carry a reason, 100% of resubmits return to pending, zero cross-church disclosures.

---

## Phase 6: Polish & Cross-Cutting Concerns

**Purpose**: Conformance gates, accessibility, coverage evidence, and end-to-end validation

- [X] T058 [P] Verify all onboarding and status screens at 375 px width (no horizontal overflow, no clipped controls, accessible-size touch targets) and fix violations in `src/mobile/src/screens/` plus `src/mobile/src/components/` (FR-122, SC-008)
- [X] T059 [P] Run WCAG 2.1 AA checks (text contrast, focus order, touch target size) on `src/mobile/src/screens/StatusScreen.tsx` and `src/mobile/src/screens/OnboardingScreen.tsx` and fix findings (SC-011)
- [X] T060 [P] Verify Tailwind/NativeWind style gate (pinned dependency in `src/mobile/package.json`, config `src/mobile/tailwind.config.js` loads, no unstyled-screen or inline-style regressions) in `src/mobile/` (Phase 1 T005)
- [ ] T061 Verify ≥95% line plus branch coverage per required layer (mobile unit/component, backend unit/integration, contract, mobile E2E-component, cross-stack E2E) with retained reports, evidence retained under `specs/019-member-mobile-onboarding/` and CI artifacts; close gaps without scope exclusions (SC-012, constitution IV)
- [ ] T062 [P] Pass zero-unaccepted-findings gates: ESLint plus `tsc --noEmit` in `src/mobile/`, Checkstyle plus SpotBugs plus Semgrep SAST plus SCA plus secret scans in `src/api/` (SC-013); confirm the repo CI Wiz job passes (`.github/workflows/security.yml`, Wiz container and IaC scan, reports uploaded as CI artifacts)
- [X] T063 [P] Run secret-leak scan proving no plaintext passwords, tokens, or secrets in responses, URLs, audit rows, or logs across `src/mobile/src/` and `src/api/*/src/main/` (R-07; FR-018 through FR-020)
- [X] T064 [P] Record the deployed-TLS deferral to reserved follow-up TBD-K8S-DEPLOY in the release notes and capture existing TLS 1.2+ configuration as evidence under `specs/019-member-mobile-onboarding/`; full deployed verification happens in the follow-up, not here (TLS follow-up)
- [ ] T065 Execute all nine `specs/019-member-mobile-onboarding/quickstart.md` validation scenarios end to end (rotation, draft resume, photo rejection, submit, pending denial, approve, reject plus resubmit, cross-church denial) and retain JUnit, coverage, E2E, audit-row, and log-scan evidence under `specs/019-member-mobile-onboarding/` (quickstart.md sections 3–12); assert SC-001 10-minute completion on the reference device profile (one iOS simulator iPhone + one Android emulator Pixel per quickstart prerequisites) and record the measured duration with the evidence

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies — can start immediately
- **Foundational (Phase 2)**: Depends on Setup completion — BLOCKS all user stories
- **User Stories (Phases 3–5)**: All depend on Foundational phase completion
  - User stories can then proceed in parallel (if staffed)
  - Or sequentially in priority order (US1 → US2 → US3)
- **Polish (Phase 6)**: Depends on all desired user stories being complete

### User Story Dependencies

- **User Story 1 (P1)**: Can start after Foundational (Phase 2) — no dependencies on other stories
- **User Story 2 (P2)**: Can start after Foundational (Phase 2) — uses rotated sessions from US1 at runtime but is independently testable with fixture sessions
- **User Story 3 (P2)**: Can start after Foundational (Phase 2) — reads statuses US2 produces at runtime but transition logic is independently testable with fixture states

### Within Each User Story

- Tests MUST be written and FAIL before implementation
- Models before services
- Services before endpoints
- Core implementation before integration
- Story complete before moving to next priority

### Parallel Opportunities

- All Setup tasks marked [P] can run in parallel (T002–T007 touch disjoint files)
- All Foundational tasks marked [P] can run in parallel (T008, T009, T011–T018 touch disjoint files)
- Once Foundational completes, US1/US2/US3 can start in parallel with separate workers on disjoint files
- All test tasks within a story marked [P] can run in parallel (backend contract vs integration vs mobile tests: T020–T025, T037–T039, T049–T051)
- Mobile screen tasks marked [P] can run in parallel (SignInScreen T032 vs ForcedRotationScreen T033 vs OnboardingScreen T045 vs StatusScreen T055 vs PhotoUpload T046 are disjoint files)

---

## Parallel Example: User Story 1

```bash
# Launch all tests for User Story 1 together (tests FIRST, confirm FAIL):
Task: "Lifecycle integration test provision/TTL/expiry/reprovision in src/api/auth/.../integration/MemberTemporaryCredentialLifecycleIT.java" (T020)
Task: "Filter-level rotation-gate test bypass + refresh-keeps-gate in src/api/auth/.../integration/RotationGateFilterIT.java" (T021)
Task: "Contract tests A1/A2/A3 in src/api/auth/.../contract/MemberAuthContractTest.java" (T022)
Task: "Integration test rotation gate in src/api/auth/.../integration/MemberRotationGateIT.java" (T023)
Task: "Mobile rotation-guard hook tests in src/mobile/src/hooks/__tests__/useRotationGuard.test.ts" (T024)
Task: "Mobile sign-out/expiry tests in src/mobile/src/hooks/__tests__/useSignOut.test.ts" (T025)

# Launch all mobile screens for User Story 1 together (disjoint files):
Task: "Sign-in screen in src/mobile/src/screens/SignInScreen.tsx" (T032)
Task: "Forced-rotation screen in src/mobile/src/screens/ForcedRotationScreen.tsx" (T033)
```

## Parallel Example: User Story 2

```bash
# Launch all tests for User Story 2 together (tests FIRST, confirm FAIL):
Task: "Contract tests P1-P4 in .../contract/MemberProfileContractTest.java" (T037)
Task: "Idempotency integration test in .../integration/MemberSubmitIdempotencyIT.java" (T038)
Task: "Component tests in src/mobile/src/screens/__tests__/OnboardingScreen.test.tsx" (T039)

# Launch disjoint implementation files together:
Task: "MemberProfile entity in .../member/domain/model/MemberProfile.java" (T040)
Task: "MediaAsset entity in .../member/domain/model/MediaAsset.java" (T041)
Task: "Onboarding screen in src/mobile/src/screens/OnboardingScreen.tsx" (T045)
Task: "Photo upload component in src/mobile/src/components/PhotoUpload.tsx" (T046)
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup (T001–T007)
2. Complete Phase 2: Foundational (T008–T019; CRITICAL — blocks all stories; gate: T011–T013 fail-first then pass)
3. Complete Phase 3: User Story 1 (T020–T036)
4. **STOP and VALIDATE**: Provision one member, verify rotation gate blocks every route and endpoint with authoritative `403 ROTATION_REQUIRED`, rotate, confirm onboarding opens, confirm sign-out clears every key, confirm audit has no secrets
5. Deploy/demo if ready

### Incremental Delivery

1. Complete Setup + Foundational → Foundation ready
2. Add User Story 1 → Test independently → Deploy/Demo (MVP!)
3. Add User Story 2 → Test independently → Deploy/Demo
4. Add User Story 3 → Test independently → Deploy/Demo
5. Each story adds value without breaking previous stories

### Parallel Team Strategy

With multiple developers (up to 10 parallel workers on disjoint files):

1. Team completes Setup + Foundational together
2. Once Foundational is done:
    - Developer A: User Story 1 (auth + rotation screens + gate + sign-out)
    - Developer B: User Story 2 (profile + media + consent + onboarding screens)
    - Developer C: User Story 3 (verification + status screens + gating)
3. Stories complete and integrate independently; Polish phase merges and validates cross-cutting gates (style gate T060, deployed-TLS evidence T064)

---

## Notes

- [P] tasks = different files, no dependencies
- [Story] label maps task to specific user story for traceability
- Each user story is independently completable and testable
- Verify tests fail before implementing
- Commit after each task or logical group (requires explicit user approval per repo rules — never auto-commit)
- Stop at any checkpoint to validate story independently
- Avoid: vague tasks, same-file conflicts, cross-story dependencies that break independence
- Field constraints are quoted verbatim from data-model.md in each task — never loosen them at implementation time
- Status values stay exactly four (`onboarding_incomplete`, `pending_verification`, `verified`, `rejected`); `unverified` is a general term only
- Denial codes: `403 ROTATION_REQUIRED` is authoritative everywhere (contracts win over research R-01)
- Identity uniqueness is GLOBAL: one phone/email may exist only once across ALL churches; duplicate anywhere returns 409 naming the conflicting field with message "already exists"
- Member photo consent FR-123: explicit consent required for church use of the passport photo (consent=true required; consent-false rejected)
- TLS follow-up ID: `TBD-K8S-DEPLOY` (reserved follow-up spec for deployed-TLS verification)

---

## Phase 8: Convergence

- [X] T089 Align `RefreshTokenServiceImpl.java` refresh denials to the non-disclosing `401 INVALID_CREDENTIALS` shape and switch its limiter to the fail-closed per-principal plus per-source member limiter per FR-015 plus FR-012 (contradicts)
- [X] T090 Align `OnboardingController.currentUser` denial to the non-disclosing `401 INVALID_CREDENTIALS` shape per FR-015 (partial)

---

## Phase 7: Convergence

- [X] T066 Retarget mobile A1 path to `POST /api/v1/auth/first-login`, A2 path to `POST /api/v1/auth/first-login/change-password`, and the limited-session allowlist to the two contract routes plus the status read per US1/AC1 (contradicts)
- [X] T067 Match the rotation gate on `code === 'ROTATION_REQUIRED'` with `status === 403` and accept `correlationId` as the request id in `src/mobile/src/api/client.ts` plus `src/mobile/src/api/types.ts`, keeping fail-closed behavior per US1/AC4 (contradicts)
- [X] T068 Remove `PUT /api/v1/auth/onboarding/profile` from the rotation-gated allowlist in `SecurityStateFilter.java`, or amend auth-contract section 2.3 with rationale and migration note if the write must stay, per US1/AC5 plus FR-004 plus FR-005 (contradicts)
- [X] T069 Update `GatedTokenContractTest.java` stale `$.mustChangePassword` assertion to the `rotationRequired` plus `credentialState` shape without touching production code per TEST-GATED-001 (contradicts)
- [X] T084 Keep exactly one audit row per rotation outcome between `FirstLoginController.java` and `CredentialLifecycleService.java` with exact-count assertions per FR-016 plus FR-017 (contradicts)
- [X] T070 Disposition the `approve-intent-001` gitleaks dummy via fixed sentinel or documented allowlist and record acceptance for the 31 pre-existing `016-*` log hits to close the gate per SC-013 (partial)
- [X] T071 Point quickstart sections 8 and 11 curls at the enforced V2 decision endpoint `POST /api/v1/members/me/verification/access` per quickstart sections 8 and 11 (partial)
- [ ] T072 Decide P3 idempotent replay as `409 UPLOAD_ALREADY_COMPLETED` or `201` plus first `photoId`, then align the losing side plus the stale `MemberMediaService` javadoc and the `PhotoUpload` replay branch, with Hirekaan approval per verification-contract section 5.4 (contradicts)
- [X] T075 Review the unwired `useDraft.ts` hook against the screen-inline P1/P2/P4 fetch and either wire the screen to the hook or remove the hook per plan structure (unrequested)
- [X] T076 Wire 401 plus session-expiry to `useSignOut.handleSessionExpiry` and add a status-screen session-expired branch that requires sign-in without exposing restricted data per Edge/session-expiry (partial)
- [X] T077 Land the `nav-contributions`, `nav-directory-restricted`, and `nav-workflows-restricted` testIDs in the T056 shell so the scenario-6 nav loop can execute per US3/AC3 plus FR-306 (partial)
- [X] T078 Replace best-effort `try/catch` denial blocks in `onboarding.e2e.js` with strict assertions on exact denial codes plus zero side effects per Constitution X (partial)
- [X] T080 Make P3 idempotency durable across process restart via persisted key ledger, or narrow the FR-116 text to same-process replay with rationale, per FR-116 (partial)
- [X] T081 Surface the exact 429 wait by plumbing the `Retry-After` header plus nested `details.retryAfterSeconds` into the sign-in and rotation messages per FR-013 (partial)
- [X] T082 Call `POST /api/v1/auth/sign-out` from mobile sign-out and session-expiry paths while keeping idempotent local clear per US1 (partial)
- [X] T083 Align A3 disabled-account and unknown-account responses to one non-disclosing shape across endpoints per FR-015 (partial)
- [X] T086 Make the A3 plus refresh rate limiter fail closed per-principal plus per-source with no state change, or record a time-bound risk acceptance with owner plus rationale plus expiry per FR-012 (partial)
- [X] T073 Collapse verification-contract section 7.4 to the single implemented `403 STATUS_GATED` code for not-`rejected` resubmit per verification-contract section 7.4 (partial)
- [X] T074 Add the implemented P1 draft `409 PHONE_CONFLICT` plus `EMAIL_CONFLICT` row to profile-contract section 3.4 per FR-117 plus FR-118 (partial)
- [X] T079 Enforce conditional postal-code requiredness when the selected country uses postal codes, or amend FR-102 wording with approval per FR-102 (partial)
- [X] T085 Render server 422 `violations` code-plus-message list in the rotation screen instead of only the `fields` map per Constitution X (partial)
- [X] T087 Add an old-app-version gate or a version-agnostic fail-closed test proving non-verified builds still block restricted features per Edge/old-app-version (missing)
- [X] T088 Remove the stale `RegistrationScreen` comment mentions in the two screen tests and sync the `tailwind.config` error token comment with `tokens.ts` `#B00020` per Constitution X (unrequested)

---

## Phase 9: Convergence

- [X] T091 Switch `isVerificationGatedError` to `errorCodeOf(record) === 'STATUS_GATED'` with correlationId tolerance plus mirror negative tests per T067 plus verification-contract section 4 (contradicts)
- [X] T092 Wire 401 plus UNAUTHENTICATED to `handleSessionExpiry` plus `sessionExpired` state or document deliberate manual-only trigger with no-leak proof per T076 plus Edge session-expiry (partial)
- [X] T093 Emit one STATUS_CHANGE audit row on P4 first-commit to pending_verification or record an FR-315 exemption with approval plus contract wording per FR-115 plus FR-315 (missing)
- [X] T094 Extend bare `INVALID_CREDENTIALS` to all refresh-token lookup failures or amend auth-contract with a justified refresh section plus test updates per FR-015 plus T089 (partial)
- [X] T095 Resolve the rate-limit audit conflict by adding catch-record in AuthServiceImpl plus RefreshTokenServiceImpl or amending auth-contract sections 2.2 plus 3.6 plus 5.6 to no-audit per auth-contract sections 2.2 plus 3.6 plus 5.6 (contradicts)
- [X] T096 Implement country-aware postalCode requiredness in `OnboardingScreen.computeMissing` or record an FR-102 amendment with approval per FR-102 plus T079 (partial)
- [X] T097 Add canonical phone plus email columns with DB unique constraints or serialized submit plus concurrent-duplicate test per FR-117 plus FR-118 (partial)
- [X] T098 Align `OnboardingController` null-session branch to the contract UNAUTHENTICATED versus INVALID_CREDENTIALS choice with rationale per FR-015 plus T090 (partial)
- [X] T099 Remove the legacy `mustChangePassword` mirror or document it permanent plus sweep residual `AUTH_*` emitters and stale test assertions per T069 (partial)
- [X] T100 Amend auth-contract section 4.6 to list `AUTH_SESSION_CUTOFF` or suppress it on rotation success plus pin exact-count assertions per FR-016 plus FR-017 (partial)
- [X] T101 Sync `tailwind.config` error literal to `#B00020` and re-run the style gate per T088 (unrequested)
- [X] T102 Replace remaining best-effort `try/catch` blocks in `verification.e2e.js` plus `onboarding.e2e.js` with strict status plus code plus zero-side-effect assertions per T078 plus Constitution X (partial)
- [X] T103 Backfill pre-ledger keyed P3 rows to `idem-` tokens or document acceptance for that cohort per FR-116 plus T080 (partial)
- [X] T104 Migrate remaining non-019 controllers off the fail-open common limiter or record a time-bound risk acceptance with owner plus rationale plus expiry per FR-012 plus T086 (unrequested)

---

## Phase 10: Convergence

- [X] T105 Wire App shell with a shared ApiClient onSessionExpired to handleSessionExpiry plus sessionExpired into StatusScreen per FR-303 (missing)
- [X] T106 Route P1 plus P2 plus P4 plus P3 through the rotation-gated ApiClient plus persist session on success per FR-113 (partial)
- [X] T107 Add the A3 rotation-pending 403 ROTATION_REQUIRED branch or amend auth-contract section 5.4 to gated-success plus filter enforcement per auth-contract section 5.4 (contradicts)
- [X] T108 Map A3 plus refresh lifecycle AUTH codes to 401 INVALID_CREDENTIALS keeping audit reason codes plus tests per FR-015 (partial)
- [X] T109 Move the StatusScreen sessionExpired branch above the status-null loading branch per FR-303 (contradicts)
- [X] T110 Switch the PhotoUpload replay matcher to errorCodeOf for UPLOAD_ALREADY_COMPLETED per FR-116 (partial)
- [X] T111 Assert json dot code for denial codes in verification e2e specs per verification-contract section 4 (partial)
- [X] T112 Align the FR-123 consent strings between PhotoUpload and onboarding e2e per FR-123 (contradicts)
- [X] T113 Wire requireOwnership guards plus attachOwnedPhoto into all media read plus write paths per FR-109 (partial)
- [X] T114 Add owner plus church predicates to the attachPhoto UPDATE per FR-110 (partial)
- [X] T115 Persist server-side key to photoId for the service layer or document controller-only ledger usage per FR-116 (partial)
- [X] T116 Backfill or normalize tab plus NBSP canonicals or record acceptance per FR-117 (partial)
- [X] T117 Align soft-delete filtering with DB uniques via partial index or pre-check change per FR-117 (contradicts)
- [X] T118 Route ProfileServiceImpl contact changes through canonical pre-check plus conflict attribution per FR-121 (partial)
- [X] T119 Add canonical email pre-check plus exact conflict signal on the admin-create path per FR-121 (partial)
- [X] T120 Add church-scope predicates or prove caller-side scope for unscoped member reads per SC-004 (partial)
- [X] T121 Clarify whether correctionSteps must be non-empty and validate if so per SC-005 (partial)
- [X] T122 Skip the redundant status write in the V5 resubmit path per FR-311 (partial)
- [X] T123 Fix the 003 migration header claiming no data is migrated per FR-117 (partial)
- [X] T124 Unify residual AUTH codes or amend the contract scoping pre-019 surfaces plus collapse the StepUp message split per FR-015 (partial)
- [X] T125 Null out presented usernames on denial plus validation audit rows keeping IP plus source per auth-contract section 5.6 (partial)
- [X] T126 Reconcile AUTH_SIGN_IN plus AUTH_REFRESH action names with contract tables or amend the tables per auth-contract section 5.6 (contradicts)
- [X] T127 Document the auth self-only versus api-service church-scope enforcement split per FR-021 (missing)
- [X] T128 Record time-bound risk acceptance for the common-limiter fail-open flag plus single-key use or complete migration per FR-012 (partial)
- [X] T129 Add a one-sentence R-01 versus section 2.3 allowlist erratum per plan research R-01 (partial)
- [X] T130 Copy the limiter-no-row plus endpoint-single-row rule into profile plus verification contracts per auth-contract section 2.2 (partial)
- [X] T131 Record the T052 same-transaction crash-window acceptance with owner plus expiry or file an outbox follow-up per Constitution IX (partial)

---

## Phase 11: Convergence

- [X] T132 Render STATUS_ROUTE content or wire currentRoute to real screens so verified enables features per FR-303 (partial)
- [X] T133 Persist A1 plus A2 AuthSession tokens via saveSession on success per FR-010 (missing)
- [X] T134 Persist plus restore rotationRequired plus credentialState or default hydration to fail-closed limited per FR-010 (partial)
- [X] T135 Mirror the deleted-inclusive canonical lookup in ProfileServiceImpl or clear canonicals on delete per FR-121 (contradicts)
- [X] T136 Add a details-carrying Conflict mapping with conflictingField for profile exact signals per FR-121 (missing)
- [X] T137 Reconcile A1 plus A2 denial identity fields with the T125 rationale by extending nulling plus amending sections 3.6 plus 4.6 or scoping T125 per auth-contract section 5.6 (contradicts)
- [X] T138 Audit a null-principal row on StepUp unknown or record trusted-surface acceptance per FR-015 (partial)
- [X] T139 Pin cross-service SC-002 plus SC-003 plus SC-004 plus SC-007 evidence with status plus scope plus audit assertions per SC-002 (partial)
- [X] T140 Reset stub rate-limiter counters in test setup and rerun the two failing classes to green per Constitution X (partial)
- [X] T141 Amend FR-004 plus FR-015 plus FR-021 with login-ops plus token-integrity plus api-service scoping and owner approval per FR-004 (partial)
- [X] T142 Record owner plus expiry for the T107 plus T126 plus T128 plus T131 acceptances in specs plus supersede T022 plus T031 by reference per Constitution IX (partial)
- [X] T143 Route sign-out revocation through the injectable fetcher plus baseUrl and fix the stale comment per US1 (partial)
- [X] T144 Forward rotation plus expiry callbacks for injected clients and default onSignIn to the sign-in route per FR-002 (partial)
- [X] T145 Record product sign-off that deleted contacts never free plus document new-contact re-registration and align the admin pre-check per FR-117 (partial)
- [X] T146 Confirm verbatim versus canonical echo for profile reads or store raw plus canonical or document canonical echo per profile-contract section 3 (partial)
- [X] T147 Document the JWT-owner-self lookup scope in GrpcChurchService per FR-021 (missing)
- [X] T148 Obtain spec-owner ratification of the correctionSteps-optional reading per SC-005 (partial)
- [X] T149 Amend data-model AuditEvent nullability for denial nulls and clarify action versus eventType per FR-015 (partial)
- [X] T150 Obtain sign-off on the AUTH versus dotted action-name amendment and note a future alias table per auth-contract section 5.6 (contradicts)

---

## Phase 12: Convergence

- [X] T151 Wire the shell rotation route to ForcedRotationScreen with the gated client per FR-002 (partial)
- [X] T152 Add a details-carrying Conflict mapping with conflictingField for the legacy profile surface per FR-121 (missing)
- [X] T153 Sync stale sign-off-pending markers to GRANTED plus expiry and extend the supersession note with the correct P3 replay location per Constitution IX (partial)
- [X] T154 Add the T137 A3-plus-refresh-only qualifier to the data-model denial nullability per FR-015 (partial)
- [X] T155 Reconcile data-model plus SC-005 plus FR-305 plus quickstart correctionSteps text to the ratified optional reading per SC-005 (partial)
- [X] T156 Render the real SignInScreen with shared client plus onSuccess on the shell sign-in route per US1 (partial)
- [X] T157 Pass the shell fetcher plus baseUrl into useSignOut per US1 (partial)
- [X] T158 Update the OnboardingScreen header comment to the gated ApiClient canonical per FR-113 (partial)
- [X] T159 Collapse sign-out unknown-token to the non-disclosing shape or scope-note it as pre-019 per FR-015 (partial)
- [X] T160 Add a manual blank-body 422 check for refresh or scope-note the framework validation surface per FR-112 (partial)
- [X] T161 Note the gated-true session shape in auth-contract section 5.3 per auth-contract section 5.4 (partial)

---

## Phase 13: Convergence

- [X] T162 Render OnboardingScreen on an onboarding route and wire StatusScreen entry plus post-rotation navigation per FR-002 (missing)
- [X] T163 Add client session clearing on expiry plus sign-out and use a fresh unauthenticated client for first login per FR-006 (missing)
- [X] T164 Inject the real API origin for sign-out revocation per FR-010 (partial)
- [X] T165 Require the shared shell client in OnboardingScreen plus PhotoUpload instead of per-mount defaults per FR-113 (partial)
- [X] T166 Wire V5 resubmit plus onboarding entry callbacks into the shell StatusScreen per FR-303 (partial)
- [X] T167 Keep session-expiry precedence over the sign-in route shell per Edge plus session-expiry (partial)
- [X] T168 Update the ProfileServiceImpl stale handler comment to reference conflictDetails per FR-121 (partial)
- [X] T169 Remove the dead profile-contact-conflict handler plus class or pin it legacy-unreachable per Constitution X (unrequested)
- [X] T170 Pin the email-variant legacy conflict details assertion per FR-121 (partial)

---

## Phase 14: Convergence

- [X] T171 Refresh the two sign-off pending comments to the GRANTED 2026-12-07 record per T138 plus T128 (partial)

---

## Phase 15: Odin remediation (PR #17 review findings)

- [X] T172 Add caller church-scope check to verification approve plus reject per Odin C1 (contradicts)
- [X] T173 Re-check the current password on the locked rotation row per Odin H1 (partial)
- [X] T174 Serialize concurrent refreshes with a pessimistic write lock per Odin H2 (partial)
- [X] T175 Check current status before returning idempotency replays per Odin H3 (partial)
- [X] T176 Add audit idempotency unique key plus violation-to-replay mapping per Odin H4 (partial)
- [X] T177 Make expiry cleanup always run even when the keystore delete throws per Odin H5 (partial)
- [X] T178 Set rate-limiter count plus TTL atomically per Odin M1 (partial)
- [X] T179 Split member plus governance credential TTL properties per Odin M2 (partial)
- [X] T180 Make logout all-or-nothing when blacklist write fails per Odin M3 (partial)
- [X] T181 Fail step-up closed when the token store write fails per Odin M4 (partial)
- [X] T182 Ensure anonymous approve plus reject callers get 401 per Odin M5 (partial)
- [X] T183 Return uniform 422 for missing plus foreign photo IDs per Odin M6 (partial)
- [X] T184 Treat explicit nulls uniformly across draft fields per Odin M7 (partial)
- [X] T185 Guard the photo idempotency token at the database level per Odin M8 (partial)
- [X] T186 Force rotationRequired when credentialState is not ACTIVE per Odin M9 (partial)
- [X] T187 Sync the client gate from auth-operation bodies only per Odin M10 (partial)
- [X] T188 Lowercase the first-login rate-limit principal key per Odin L1 (partial)
- [X] T189 Document the expired-password oracle plus pin response parity per Odin L2 (partial)
- [X] T190 Map concurrent profile-duplicate violations to 409 per Odin L3 (partial)
- [X] T191 Match the gate allow-list on servlet path with slash normalization per Odin L4 (partial)
- [X] T192 Normalize unknown stored status to onboarding_incomplete per Odin L5 (partial)
- [X] T193 Hash the full scoped photo token instead of trimming per Odin L6 (partial)
- [X] T194 Re-check profile lock after acquiring the stripe lock per Odin L7 (partial)
- [X] T195 Require MIME plus extension agreement in photo validation per Odin L8 (partial)
- [X] T196 Strip hash fragments in route-guard matchers per Odin L9 (partial)
- [X] T197 Reject empty-string tokens at session persist per Odin L10 (partial)

---

## Phase 16: CI backend-verify remediation (run 47933881425, job 147029220613)

- [X] T198 Raise auth branch coverage from 0.88 to >=0.95 per backend-verify JaCoCo gate (contradicts)
- [X] T199 Keep api-service plus announcement branch coverage >=0.95 and backend verify green per T102/T103 (partial)
- [X] T200 Re-run backend verify (checkstyle plus spotbugs plus jacoco) green before merge per CI gate (partial)
