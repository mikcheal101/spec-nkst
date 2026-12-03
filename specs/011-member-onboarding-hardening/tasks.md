---
description: "Task list for Member Onboarding & First-Login Credential Hardening"
---

# Tasks: Member Onboarding & First-Login Credential Hardening

**Input**: Design documents from `/specs/011-member-onboarding-hardening/`

**Prerequisites**: `plan.md`, `spec.md`, `research.md`, `data-model.md`, `contracts/`, `quickstart.md`

**Tests**: Included by requirement, not by preference. `plan.md` (Constitution Gate IV),
`.specify/memory/constitution.md` (95% coverage, contract/backfill/negative-security tests), and
`quickstart.md` mandate unit, integration, contract, web, and cross-stack tests. Write each test
task first, confirm it fails, then implement the matching task.

**Organization**: Tasks are grouped by user story so each story can be implemented, tested, and
demoed independently after the shared foundation.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different file, no dependency on an incomplete task)
- **[Story]**: `[US1]`–`[US5]` for user-story phases only; setup, foundational, and polish tasks
  carry no story label
- Every description names the exact file to create or change

## Path Conventions

- Auth service: `src/api/auth/src/main/java/com/mikkytrionze/auth/`
- Member/church service: `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/`
- Web app: `src/web/src/`
- Tests live beside the language convention already used, not in a separate top-level `tests/`

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Wire the configuration and resources the feature needs before any behavior changes.

- [X] T001 Add `INTERNAL_AUTH_TOKEN`, `AUTH_SERVICE_URL`, and `AUTH_BACKFILL_CREDENTIALS_ENABLED` to the `auth` and `api-service` environment blocks in `docker-compose.yaml`, with the same secret source for both services and no default secret.
- [X] T002 [P] Document `INTERNAL_AUTH_TOKEN`, `AUTH_SERVICE_URL`, and `AUTH_BACKFILL_CREDENTIALS_ENABLED` in `.env.example` with placeholder values and a note that the token must be at least 32 random characters.
- [X] T003 [P] Add `auth.internal.service-token: ${INTERNAL_AUTH_TOKEN:}`, `auth.backfill.credentials.enabled: ${AUTH_BACKFILL_CREDENTIALS_ENABLED:false}`, and `auth.credentials.temporary-ttl-days: 30` to `src/api/auth/src/main/resources/application.yml`.
- [X] T004 [P] Add `services.auth.url: ${AUTH_SERVICE_URL:http://localhost:81}`, `services.auth.internal-token: ${INTERNAL_AUTH_TOKEN:}`, and provisioning timeouts to `src/api/api-service/src/main/resources/application.yml`.
- [X] T005 [P] Create `src/api/auth/src/main/resources/security/common-passwords.txt` as a lowercase, newline-delimited denylist of at least 500 common passwords (one entry per line, no comments); it must be loadable from the classpath.
- [X] T006 [P] Add the feature's web translation keys to every locale file in `src/web/src/shared/i18n/` (`en.json`, `es.json`, `fr.json`, `ha.json`, `ig.json`, `tiv.json`, `yo.json`) so the existing locale-parity test passes; keep the English values authoritative.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Additive schema, entity mapping, policy/canonicalization primitives, and shared UI
that multiple stories depend on.

**⚠️ CRITICAL**: No user-story phase can start until this phase compiles and its tests pass.

- [X] T007 Create `src/api/auth/src/main/resources/db/changelog/v2/015-alter-users-credential-onboarding-fields.xml` with one changeSet per column and per index. Columns must match `data-model.md` exactly: `full_name VARCHAR(255) NULL`, `email VARCHAR(320) NULL`, `phone_number VARCHAR(32) NULL`, `must_change_password BOOLEAN NOT NULL DEFAULT false`, `temporary_password_expires_at TIMESTAMP NULL`, `password_issued_at TIMESTAMP NULL`, `password_issued_by BIGINT NULL`, `temporary_credential_consumed_at TIMESTAMP NULL`, `profile_completed_at TIMESTAMP NULL`, `profile_required BOOLEAN NOT NULL DEFAULT false`, `credential_state_version BIGINT NOT NULL DEFAULT 0`. Add `ux_users_email` unique (`email`), `ux_users_phone_number` unique (`phone_number`), `ix_users_must_change_password`, and `ix_users_temporary_password_expires_at`. Every changeSet needs `columnExists`/`indexExists`/`tableExists` preconditions and a rollback; the `profile_required` changeSet MUST declare `defaultValueBoolean="false"` explicitly so no existing account is gated. Create the consumer-dedup table in its own file, `src/api/auth/src/main/resources/db/changelog/v2/016-create-member-processed-events.xml`: one changeSet creating `member_processed_events` (`event_id VARCHAR(128)` primary key, `processed_at TIMESTAMP NOT NULL`) with a `tableExists` precondition and a rollback that drops only that table. Do not add unrelated tables to the `015-alter-users...` column migration.
- [X] T008 Register `v2/015-alter-users-credential-onboarding-fields.xml`, `v2/016-create-member-processed-events.xml`, and `v2/017-create-credential-backfill-state.xml` after `v2/014-create-church-admin-processed-events.xml`, in that order, in `src/api/auth/src/main/resources/db/changelog/db.changelog-master.xml`.
- [X] T009 Add the eleven additive fields to `src/api/auth/src/main/java/com/mikkytrionze/auth/user/domain/model/User.java` with the JPA mappings from `data-model.md` §7, `@Builder.Default` values `mustChangePassword = false`, `profileRequired = false`, and `credentialStateVersion = 0L`, and a `toString()`/Lombok exclusion that never prints `password` or a one-time value.
- [X] T010 Add repository lookups to `src/api/auth/src/main/java/com/mikkytrionze/auth/user/domain/repository/UserRepository.java`: `Optional<User> findByEmailIgnoreCase(String email)`, `Optional<User> findByPhoneNumber(String phoneNumber)`, `boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id)`, `boolean existsByPhoneNumberAndIdNot(String phoneNumber, Long id)`, and `List<User> findPageAfter(@Param("cursor") long cursor, Pageable pageable)` ordered by `id ASC`.
- [X] T011 [P] Write `src/api/auth/src/test/java/com/mikkytrionze/auth/service/PasswordPolicyServiceTest.java` covering every rule code from `data-model.md` §4: `TOO_SHORT` (<12 Unicode code points), `MISSING_UPPER`, `MISSING_LOWER`, `MISSING_NUMBER`, `MISSING_SYMBOL`, `COMMON_PASSWORD`, `SAME_AS_CURRENT`, `CONTAINS_IDENTITY` (username, phone, email local part, name tokens), and `MISMATCH`; assert multiple violations are returned together.
- [X] T012 Implement `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/PasswordPolicyService.java` with a `validate(newPassword, confirmation, currentPassword, identity)` contract returning ordered violation codes and a `generateTemporaryPassword(identity)` method whose output always satisfies the policy and contains no identity substring.
- [X] T013 [P] Write `src/api/auth/src/test/java/com/mikkytrionze/auth/service/PhoneNumberNormalizerTest.java` with shared vectors: `" +233 24-123.4567 "` → `"233241234567"`, `"(024) 000 0001"` → `"0240000001"`, `"024.000.0001"` → `"0240000001"`, `"+0240000001"` → `"0240000001"`, empty/whitespace → empty, and non-digit-only input rejected.
- [X] T014 Implement `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/PhoneNumberNormalizer.java` using exactly `trim()` → remove `[ \t\u00A0\-\.\(\)\[\]]` → remove one leading `+` → require at least one digit, preserving the leading zero.
- [X] T015 [P] Write `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/shared/util/PhoneNumberNormalizerTest.java` with the identical vectors from T013 so the duplicated normalizers cannot drift.
- [X] T016 Implement `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/util/PhoneNumberNormalizer.java` with the same formatting-only algorithm.
- [X] T017 [P] Write `src/api/auth/src/test/java/com/mikkytrionze/auth/service/TemporaryCredentialServiceTest.java` asserting generated passwords satisfy the policy, are unique across 1,000 generations, never contain the username/phone/name, set `temporary_password_expires_at = password_issued_at + 30 days` exactly, and are absent from `toString()` and audit payloads.
- [X] T018 Implement `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/TemporaryCredentialService.java` to generate, hash with the existing `PasswordEncoder`, and return a write-once record containing plaintext, `expiresAt`, and hashed form; the plaintext must not be stored on `User`.
- [X] T019 [P] Write `src/api/auth/src/test/java/com/mikkytrionze/auth/service/CredentialLifecycleServiceTest.java` covering: issuance sets rotation-required; successful rotation clears it, increments `credentialStateVersion`, sets `temporaryCredentialConsumedAt`, revokes other sessions, and writes one `CREDENTIAL_ROTATED` audit row; expiry produces `EXPIRED`; reset re-enters rotation-required with a new 30-day expiry; disabled/suspended accounts cannot rotate.
- [X] T020 Implement `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/CredentialLifecycleService.java` as the single state machine from `data-model.md` §3: `issue`, `rotate`, `reset`, `evaluate(user, now)`, and `assertCanAuthenticate`, with fail-closed behavior when state is unknown.
- [X] T021 [P] Create `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/response/SecurityState.java` plus claim-name constants for `must_change_password`, `onboarding_required`, `onboarding_missing`, `cred_state`, `cred_epoch`, and `sec_state_v`, using exactly the canonical mapping table in `data-model.md` §5 (no ad-hoc aliases).
- [X] T022 [P] Create `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/SecurityStateReader.java` that reads the same canonical claims from `data-model.md` §5 defensively, returns `ABSENT`/`PRESENT` explicitly, and never invents a permissive default.
- [X] T023 [P] Create `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/CredentialAuditService.java` wrapping `AuditLogService` for `CREDENTIAL_ISSUED`, `CREDENTIAL_ISSUE_FAILED`, `CREDENTIAL_ROTATED`, `CREDENTIAL_ROTATION_DENIED`, `CREDENTIAL_RESET`, `CREDENTIAL_EXPIRED_DENIED`, `ONBOARDING_PROFILE_COMPLETED`, `ONBOARDING_PROFILE_INCOMPLETE`, `CREDENTIAL_BACKFILL_SUMMARY`, and `SECURITY_STATE_DENIED`, with actor, target, outcome, reason, and no secret fields.
- [X] T024 [P] Create `src/api/auth/src/test/java/com/mikkytrionze/auth/integration/CredentialSchemaMigrationTest.java` using Testcontainers MySQL to apply the full changelog, assert every column/index/table from T007/T148 (including `member_processed_events` from `v2/016-create-member-processed-events.xml` and `credential_backfill_state` from `v2/017-create-credential-backfill-state.xml`), assert `profile_required` defaults to `false` for pre-existing rows, run the changelog twice (idempotency), and assert rollback drops only the additive objects per file.
- [X] T025 [P] Create `src/web/src/components/CredentialReveal.tsx` and `src/web/src/components/CredentialReveal.test.tsx`: a one-time credential panel that shows username, temporary password, expiry, copy control, "shown only once" warning, and renders nothing after dismissal; it must never persist the value to storage or logs.
- [X] T026 [P] Create `src/web/src/shared/utils/securityState.ts` and `src/web/src/shared/utils/securityState.test.ts` to parse the additive claims from a decoded access token or sign-in response into the `SecurityState` type in `data-model.md` §5, treating missing/unsupported `sec_state_v` or malformed state as gated (route to sign-in) so the UI never routes ahead of the server's B1 denial; server responses remain authoritative and follow the B1 unknown-state matrix.
- [X] T144 [P] (pulled forward from Phase 10; ID order is not execution order) Create `src/web/e2e/helpers/timing.ts` with `performance.now()` marks for **notification latency** (from the client receiving the final `POST /api/v1/members` response to the outcome notification becoming visible), **onboarding duration** (from the gated sign-in response to the first successful administrative route render, including one validation recovery), and **sign-in/first-login rotation** (sign-in response to protected-route render, and rotation submit to the first protected action), plus `assertP95`/`assertMax` helpers and `src/web/test-results/timing.json` output. `T128` and `T143` consume it for quantitative assertions; `T101`/`T085` must not assert timing thresholds.
- [X] T148 [P] Create `src/api/auth/src/main/resources/db/changelog/v2/017-create-credential-backfill-state.xml` with one changeSet creating `credential_backfill_state` (`job_name VARCHAR(64)` primary key, `last_processed_user_id BIGINT`, `scanned_count BIGINT NOT NULL DEFAULT 0`, `matched_count BIGINT NOT NULL DEFAULT 0`, `completed_at TIMESTAMP`, `updated_at TIMESTAMP NOT NULL`), a `tableExists` precondition, and a rollback that drops only that table. It is registered by T008 after `016` and must not be folded into the `015` column migration.

### Contract Tests (D2 — every contract path and status code)

- [X] T027 [P] Create `src/api/auth/src/test/java/com/mikkytrionze/auth/contract/IdentityCredentialsContractTest.java` exercising every operation and documented status code in `contracts/identity-credentials.openapi.yaml`: `POST /api/v1/auth/sign-in` `200`/`401`/`429`, `POST /api/v1/auth/refresh` `200`/`401`/`429`, `POST /api/v1/auth/first-login/change-password` `200`/`400`/`401`/`403`/`429`, `GET /api/v1/auth/onboarding/status` `200`/`401`, `PUT /api/v1/auth/onboarding/profile` `200`/`400`/`401`/`409`, `POST /api/v1/users` `200`/`400`/`401`/`403`/`409`, `POST /api/v1/users/{id}/credential/reset` `200`/`401`/`403`/`404`/`429`, and `POST /internal/v1/credentials/provision` `200`/`400`/`401`/`409`/`503`, and `POST /internal/v1/credentials/relink` `200`/`400`/`401`/`404`/`503`; assert the shared `ErrorResponse` shape, the `Retry-After` header on every `429`, and the exact stable error code for every denial.
- [X] T028 Extend `IdentityCredentialsContractTest.java` with the negative internal-token matrix for `POST /internal/v1/credentials/provision` and `POST /internal/v1/credentials/relink`: missing header, wrong token, blank configured token, and a browser-shaped request through nginx all fail with `401` (or `404` on the nginx path) and leave zero user, credential, and audit writes; a valid token returns `temporaryPassword` exactly once with `replayed = false`; an existing account with **no active credential** is completed with `replayed = false` and plaintext exactly once; a repeat with the same canonical username and an active credential returns the same `userId`/`credentialStatus`/`expiresAt` with `temporaryPassword = null` and `replayed = true`; a different member colliding on the username returns `409 IDENTITY_CONFLICT` with no writes; relink returns `404 IDENTITY_NOT_FOUND` until the account exists, then publishes the link idempotently (`replayed = true` on the same `(memberId, userId)` pair) without creating an account or credential.
- [X] T029 [P] Create `src/api/auth/src/test/java/com/mikkytrionze/auth/contract/GatedTokenContractTest.java` proving the B1 unknown-state matrix from `data-model.md` §5 on every protected `auth` route: no token → `401 AUTH_UNAUTHORIZED`; invalid/expired/revoked token → `401 AUTH_TOKEN_REVOKED`; stale `cred_epoch` → `401 AUTH_TOKEN_STALE`; missing/unsupported `sec_state_v` or any missing/malformed security claim → `401 AUTH_TOKEN_STALE`; unknown `cred_state` → `401 AUTH_TOKEN_STALE`; a known gate (`must_change_password`/`onboarding_required`) → `403 AUTH_SECURITY_STATE_REQUIRED`; undeterminable DB state → `403 AUTH_SECURITY_STATE_REQUIRED`; disabled/suspended → `401 AUTH_ACCOUNT_NOT_ELIGIBLE`; and only the exact allow-listed sign-in, refresh, first-login, onboarding status/profile, and sign-out routes remain reachable while gated.
- [X] T030 [P] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/contract/MemberOnboardingContractTest.java` covering `POST /api/v1/members` `201`/`400`/`403`/`409` for `ISSUED`/`PENDING`/`FAILED`, including `409 MEMBER_PHONE_CONFLICT` for a duplicate canonical phone and `409 USERNAME_ALREADY_EXISTS` for a canonical-username collision; `POST /api/v1/members/{id}/credentials/retry` `200`/`403`/`404`/`409` with no plaintext on retry; `GET /api/v1/churches` `200`/`400`/`403`; and `GET /api/v1/churches/{id}` `200`/`403`/`404`; include the api-service gated-token denials (`403 AUTH_SECURITY_STATE_REQUIRED`, `401 AUTH_TOKEN_STALE`) on each protected route.
- [X] T031 [P] Add `src/api/auth/src/test/java/com/mikkytrionze/auth/contract/OpenApiContractDriftTest.java` and the equivalent under `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/contract/` to parse both OpenAPI documents, fail when an implemented path/status code is undocumented or a documented code has no test, and validate representative success/error bodies against the declared schemas.
- [X] T032 Wire the contract suite into the release gate: add the `contract` Maven profile/surefire include in `src/api/auth/pom.xml` and `src/api/api-service/pom.xml`, make the `T131` verification task run it, and extend the coverage check so every documented contract path/status code is exercised before `verify` can pass.

**Checkpoint**: `./mvnw -q -pl auth,api-service -am -DskipTests compile` plus the foundational and contract tests pass; the schema, policy, canonicalization, credential state machine, shared credential panel, and every documented contract path/status code are covered.

---

## Phase 3: User Story 1 — Find and Select Any Authorized Church (Priority: P1) 🎯

**Goal**: Replace the capped church `<select>` with an accessible, server-scoped search/pagination
combobox and make church selection mandatory for member creation.

**Independent Test**: With more churches than one result batch, open **Members → Add Member**, search
for a church that the old 200-item lookup could not reach, select it, submit, and verify the member
is saved with that church. Separately submit with no church and verify no request creates a member.

### Tests for User Story 1

- [X] T033 [P] [US1] Extend `src/web/src/hooks/useChurches.test.tsx` for the new paged search hook: debounced query, `page`/`size` forwarding, paging while `last === false`, no 200-item cap, query preserved across pages, empty results, and retryable error.
- [X] T034 [P] [US1] Create `src/web/src/components/ChurchCombobox.test.tsx` covering ARIA combobox/listbox semantics, keyboard open/type/arrow/enter/escape/clear, loading, scoped total display, empty state, error + retry, selected chip retained while the query changes, and visible focus.
- [X] T035 [P] [US1] Create `src/web/src/pages/Members.church-required.test.tsx` asserting that submitting without a church blocks the API call, marks the field required, moves focus to the selector, preserves every other value, and maps a server `MEMBER_CHURCH_REQUIRED` response to the same field error.
- [X] T036 [P] [US1] Add a scoped-search contract/integration test in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/api/ChurchControllerTest.java` proving `totalElements` counts only authorized churches across multiple pages, that a query matches name, address, and parent church name, and that a query longer than 100 characters after trimming returns `400` with no query execution or partial results while unsafe characters are handled safely.

### Implementation for User Story 1

- [X] T037 [US1] Replace `useAllChurches(200, enabled)` usage in `src/web/src/hooks/useChurches.ts` with `useChurchSearch({ query, enabled })` using the existing `churchApi.list(page, size, search, sort)` paged endpoint, page size 20, `keepPreviousData`, a 300 ms debounce, a 100-character trimmed query cap, and an `allPages`/`fetchNextPage` capability with no fixed cap.
- [X] T038 [US1] Create `src/web/src/components/ChurchCombobox.tsx` as a controlled ARIA 1.2 combobox: `role="combobox"`, `aria-expanded`, `aria-controls`, `aria-activedescendant`, `role="listbox"`/`option`, label, loading status, scoped total, empty state, error + retry, selected chip with accessible name, and name/address/parent context per result.
- [X] T039 [US1] Replace the church `<select>` around `src/web/src/pages/Members.tsx:625` with `ChurchCombobox`, keeping `form.churchId` as the canonical value and clearing dependent admin actions when the selection is cleared.
- [X] T040 [US1] Add the required-church guard in the `Members.tsx` `handleSubmit` path: when `form.churchId` is empty, set a field error, focus the combobox, and return before any API call; preserve all other values.
- [X] T041 [US1] Implement edit-mode initialization in `src/web/src/pages/Members.tsx`: when editing and the member's church is not in the current batch/query, resolve `GET /api/v1/churches/{id}` and show it as the named selected value before the user searches.
- [X] T042 [US1] Extend `churchApi.list` and `churchApi.get` in `src/web/src/services/api.ts` with typed search params (`search`, `page`, `size`, `sort`) and a `Church` return shape usable by the selector.
- [X] T043 [US1] Add `@NotNull(message = "MEMBER_CHURCH_REQUIRED")` (or the project's equivalent validation) to `churchId` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/request/MemberRequest.java`.
- [X] T044 [US1] Enforce the same rule authoritatively in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java`: reject a null church with `MEMBER_CHURCH_REQUIRED`, reject an inactive church with an actionable message, and do not publish `member-created` or provision credentials when rejected.
- [X] T045 [US1] Add the church-required and search failure copy to `src/web/src/shared/i18n/en.json`, `es.json`, `fr.json`, `ha.json`, `ig.json`, `tiv.json`, and `yo.json` so `src/web/src/shared/i18n/locales.test.ts` stays green.
- [X] T046 [US1] Map the new backend church errors to the selector field in `src/web/src/services/api.ts` and `src/web/src/pages/Members.tsx`, keeping the raw cause out of the user-visible message.

**Checkpoint**: US1 is independently demoable with 25+ churches; no member can be created without a church through either the UI or a direct API call.

---

## Phase 4: User Story 2 — Replace a Generated Initial Password Before Accessing Anything (Priority: P1)

**Goal**: Issue unique temporary credentials for every new/provisioned account, display them once,
gate every protected path until rotation, expire them after 30 days, and make rotation work without
step-up.

**Independent Test**: Create a member, capture the one-time credential, sign in with it, verify a
403 on `api-service` and `auth` protected routes, rotate through `/api/v1/auth/first-login/change-password`
without step-up, then verify the old credential fails, other sessions are revoked, and the audit row
contains no secret.

### Tests for User Story 2

- [X] T047 [P] [US2] Extend `src/api/auth/src/test/java/com/mikkytrionze/auth/service/AuthServiceImplTest.java` for sign-in `securityState`: rotation-required, profile-incomplete, expired (`401 AUTH_TEMPORARY_CREDENTIAL_EXPIRED`), disabled/suspended denial (`401 AUTH_ACCOUNT_NOT_ELIGIBLE`), canonical phone lookup, additive legacy fields, and the rule that a gated account is not denied at sign-in but receives a gated `securityState` consumed by the protected-route B1 matrix.
- [X] T048 [P] [US2] Create `src/api/auth/src/test/java/com/mikkytrionze/auth/security/SecurityStateFilterTest.java` asserting the authoritative DB-state rows for `auth`: `403 AUTH_SECURITY_STATE_REQUIRED` for a known `must_change_password`/onboarding gate on a non-allow-listed route or an undeterminable DB state, `401 AUTH_ACCOUNT_NOT_ELIGIBLE` for disabled/suspended/deleted accounts, the exact allow-listed rotation/onboarding/refresh/sign-out routes, and that the filter makes no signature/expiry/epoch/claim-shape decisions (those belong to `AuthTokenFilter`).
- [X] T049 [P] [US2] Create `src/api/auth/src/test/java/com/mikkytrionze/auth/controller/FirstLoginControllerTest.java` for: valid rotation without step-up, weak/short/identity/mismatch rejection with specific codes and zero writes, expired credential denial, and `401 AUTH_ACCOUNT_NOT_ELIGIBLE` for disabled/suspended accounts, matching the shared B1 matrix.
- [X] T050 [P] [US2] Extend `src/api/auth/src/test/java/com/mikkytrionze/auth/service/UserGovernanceServiceTest.java` for generated one-time credentials on provision, credential reset, the one-time field being absent from list/get responses, the active-root invariant, and a rate-limited reset returning `429` with `Retry-After` and issuing no credential.
- [X] T051 [P] [US2] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/infrastructure/credentials/CredentialProvisioningClientTest.java` for success (`replayed = false`, plaintext present), completion of an existing credential-less account (`replayed = false`, plaintext once), timeout → `PENDING`, 4xx/5xx → `FAILED`, wrong/missing service token → no call result, and a repeat (`replayed = true`, `temporaryPassword = null`, same `credentialStatus`/`expiresAt`) using the canonical names from `data-model.md` §5.
- [X] T052 [P] [US2] Extend `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImplTest.java` and add `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/integration/MemberProvisioningTransactionTest.java` (real transaction manager/Testcontainers) to assert: the member insert and the `member_outbox_events` row commit atomically inside the explicit `TransactionTemplate` boundary and before provisioning; a broker failure leaves the outbox row `PENDING`; the `claimed_at`/`claimed_by` lease prevents two concurrent dispatchers from publishing the same row; a retry after the lease expires publishes once; a member rollback leaves no member, no outbox row, zero provisioning calls, and no orphan identity; provisioning failure after commit leaves the member saved with `PENDING`/`FAILED`; retry discriminates repeats by canonical username; the outbox row's `event_id` is a UUID generated inside the member transaction, appears unchanged in the published payload, and is the same value used as the `member_processed_events` primary key on consumption; retry discriminates repeats by canonical username (`memberId` is audit correlation only) and does not create a second identity; and duplicate canonical phone returns a conflict with no credential.
- [X] T053 [P] [US2] Extend `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberControllerTest.java` for the additive `MemberCreateResponse` (`id`, `userId`, `credentialStatus`, `credential` only when `ISSUED`) and the retry endpoint contract: a repeat/retry for an already-provisioned member never returns plaintext (`credential = null`), reports the same `credentialStatus`, and writes no second member/identity.
- [X] T054 [P] [US2] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/shared/security/JwtAuthFilterTest.java` asserting every B1 row for `api-service`: `401 AUTH_UNAUTHORIZED` without authentication, `401 AUTH_TOKEN_REVOKED` for invalid/revoked, `401 AUTH_TOKEN_STALE` for stale epoch and absent/malformed/unknown claims, `403 AUTH_SECURITY_STATE_REQUIRED` for a known gate or undeterminable DB state, `401 AUTH_ACCOUNT_NOT_ELIGIBLE` for disabled accounts, and no side effects on any denial.
- [X] T055 [P] [US2] Extend `src/api/auth/src/test/java/com/mikkytrionze/auth/service/RefreshTokenServiceImplTest.java` proving refresh re-derives state from the database, keeps the gate while gated, returns clean claims after rotation, and returns `429` with `Retry-After` and no new token when the refresh endpoint is rate limited.
- [X] T056 [P] [US2] Add `src/web/src/pages/Settings.provisioning.test.tsx` asserting an admin provisioned account receives a one-time credential panel and that reopening the user afterward never re-shows it.

### Implementation for User Story 2 — `auth`

- [X] T057 [US2] Add `securityState` and the legacy `mustChangePassword` mirror to `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/response/SignInResponse.java` and `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/response/RefreshTokenResponse.java`; `securityState` contains `mustChangePassword`, `onboardingRequired`, `onboardingMissing`, `credentialState`, `credentialEpoch` using exactly the canonical JSON/Java names in the `data-model.md` §5 mapping table.
- [X] T058 [US2] Update `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/AuthServiceImpl.java` to canonicalize the sign-in username, call the T020 `CredentialLifecycleService.evaluate` primitive before issuing a token (do not restate state rules), add the six claims from T021 using the canonical mapping table, populate `securityState`, and return `AUTH_TEMPORARY_CREDENTIAL_EXPIRED` without disclosing account details.
- [X] T059 [US2] Update `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/RefreshTokenServiceImpl.java` to reload the user, re-evaluate credential/profile state, mint a fresh `securityState`, and never let a refresh clear an unsatisfied gate.
- [X] T060 [US2] Create `src/api/auth/src/main/java/com/mikkytrionze/auth/user/infrastructure/security/SecurityStateFilter.java` as the authoritative **DB-state gate** that runs after `AuthTokenFilter` has authenticated the token: deny `403 AUTH_SECURITY_STATE_REQUIRED` when `must_change_password`/onboarding is required and the route is not allow-listed, or when the DB state cannot be determined; deny `401 AUTH_ACCOUNT_NOT_ELIGIBLE` for disabled/suspended/deleted accounts; allow-list only the exact first-login/onboarding/refresh/sign-out paths; emit `SECURITY_STATE_DENIED`; fail closed. It must not re-validate signatures, expiry, `cred_epoch`, or claim shape.
- [X] T061 [US2] Register `AuthTokenFilter` then `SecurityStateFilter` in that order (documented in a comment) in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/infrastructure/config/WebSecurityConfig.java`, and expose `/api/v1/auth/first-login/**` and `/api/v1/auth/onboarding/**`, keeping sign-in/refresh/public routes unchanged.
- [X] T062 [US2] Create `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/request/FirstLoginChangePasswordRequest.java` (`currentPassword`, `newPassword`, `confirmPassword`, all `@NotBlank`) and `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/FirstLoginController.java` at `POST /api/v1/auth/first-login/change-password`.
- [X] T063 [US2] Wire `POST /api/v1/auth/first-login/change-password` in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/FirstLoginController.java` to the T020 primitives explicitly instead of restating state/policy rules: call `CredentialLifecycleService.evaluate`/`assertCanAuthenticate` for gate and expiry, `PasswordPolicyService.validate(newPassword, confirmation, currentPassword, identity)` for policy, and `CredentialLifecycleService.rotate(...)` for invalidation, session revocation, epoch increment, audit, and the post-rotation state. Keep all rule ownership in those services; propagate the canonical names from `data-model.md` §5. No step-up is permitted or required.
- [X] T064 [US2] Update `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/UserGovernanceService.java` so `provisionUser` ignores any caller-supplied password, generates a temporary credential, returns `oneTimePassword` only on creation, sets `must_change_password = true` and a 30-day expiry, and never returns the plaintext from list/get.
- [X] T065 [US2] Add `POST /api/v1/users/{id}/credential/reset` to `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/UserGovernanceController.java`; it returns a fresh one-time temporary credential, invalidates the previous temporary credential, re-enters rotation-required, and requires the existing administrative permission + step-up.
- [X] T066 [US2] Create `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/InternalCredentialController.java` at `POST /internal/v1/credentials/provision`: resolve the canonical `username` against `auth.users` as the source of truth and apply three cases — absent account: create the account and credential (`replayed = false`, plaintext once); existing account with **no active credential**: issue the credential and complete the account (`replayed = false`, plaintext once); existing account with an active credential: return the existing account with `replayed = true` and no plaintext. A different intended member colliding on the username returns `409 IDENTITY_CONFLICT`; `memberId` is audit correlation only. The controller is the only account/credential creation path; `MemberCreatedStrategy` must not create accounts. The same controller also exposes `POST /internal/v1/credentials/relink` (`{memberId, username}`) as the single `user-updated` publisher for an existing account: it resolves the canonical username, publishes the link idempotently per `(memberId, userId)`, returns `404 IDENTITY_NOT_FOUND` when the account does not exist yet, and never creates an account, issues/modifies a credential, or accepts a password. Credential retry (T075) and reconciliation (T147) call this endpoint instead of publishing events themselves.
- [X] T067 [US2] Create `src/api/auth/src/main/java/com/mikkytrionze/auth/user/infrastructure/security/InternalServiceTokenFilter.java` for `/internal/**`: constant-time comparison of `X-Internal-Service-Token` to `auth.internal.service-token`, `401` on missing/wrong/blank configuration, and no route through nginx.
- [X] T068 [US2] Update `src/api/auth/src/main/java/com/mikkytrionze/auth/common/application/strategy/impl/MemberCreatedStrategy.java` to be **link-only**: remove account creation and password encoding entirely, resolve the canonical username created by `InternalCredentialController`, and apply the `user-updated` link through `auth`'s single publisher (the T066 relink path) after the account exists. If the account is not present yet (event arrived before provisioning), do not create it — defer with bounded retry and exponential backoff, and route an event that exhausts its attempts to a dead-letter queue (DLQ) with the failure reason and original payload for operator replay; never issue or modify a credential. Record the consumed `event_id` in `member_processed_events` in its own local transaction only after the link operation succeeds; the dedup insert must never share a transaction with the cross-service call. The link is idempotent per `(memberId, userId)`, so a redelivery between a successful link and the dedup insert yields one effective link, and a duplicate delivery of an already-recorded event is ignored. Add tests proving: the consumer creates zero accounts/credentials; a duplicate `event_id` is ignored; the link is applied once even when the event is redelivered after a successful link; an event delivered before provisioning is retried and succeeds after the account exists; and a link failure leaves no processed row and recovers through DLQ replay.
- [X] T069 [US2] Update `src/api/auth/src/main/java/com/mikkytrionze/auth/user/infrastructure/security/AuthTokenFilter.java` to own token authenticity and B1 claim validation only: reject a missing/invalid/expired/revoked token with `401 AUTH_UNAUTHORIZED`/`401 AUTH_TOKEN_REVOKED`; reject stale `cred_epoch` and absent/malformed/unsupported security claims with `401 AUTH_TOKEN_STALE`; use the canonical claim names from the `data-model.md` §5 mapping table. It must not decide gates (`403 AUTH_SECURITY_STATE_REQUIRED`) or account eligibility; `SecurityStateFilter` runs after it.

### Implementation for User Story 2 — `api-service`

- [X] T070 [US2] Create `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/infrastructure/credentials/CredentialProvisioningClient.java` calling the internal endpoint with the service token and a timeout; map success to `ISSUED`, timeout to `PENDING`, and rejection to `FAILED` with a reason code that contains no credential; surface `replayed` and treat `temporaryPassword = null` on a replay as success without re-display.
- [X] T071 [US2] Create `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/response/MemberCreateResponse.java` wrapping every existing `MemberResponse` field unchanged plus `credentialStatus` and a nullable `OneTimeCredential(username, temporaryPassword, expiresAt)`; exclude the credential from `toString()`.
- [X] T072 [US2] Refactor `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java` so `saveMember` canonicalizes the phone before duplicate checks, executes the member insert in an explicit `TransactionTemplate` (or equivalent programmatic boundary) that commits before provisioning, then calls the credential client only after commit; map duplicate canonical phone/username to `409` with an actionable non-disclosing message and create no second identity.
- [X] T073 [US2] Replace the inline `member-created` publish with the durable-outbox pattern: create `src/api/api-service/src/main/resources/db/changelog/v2/016-member-event-outbox.xml` (`member_outbox_events` with `id`, `event_id VARCHAR(128) NOT NULL`, `event_type`, `member_id`, `payload`, `status` default `PENDING`, `attempts`, `claimed_at`, `claimed_by`, `created_at`, `sent_at`, `last_error`, unique `ux_member_outbox_event_id(event_id)`, and index `idx_member_outbox_status_claim(status, claimed_at)`) with `tableExists`/`indexExists` preconditions (index checks use `COUNT(DISTINCT index_name)`) and a rollback, mirroring `v2/013-church-admin-event-outbox.xml`/`v2/014-church-admin-outbox-claim-state.xml`, and register it in `src/api/api-service/src/main/resources/db/changelog/db.changelog-master.xml`; add the repository/entities and scheduled dispatcher under `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/infrastructure/messaging/outbox/` that claims rows with a short `claimed_at`/`claimed_by` lease, publishes after commit with broker-ack checks, retries bounded attempts to `FAILED`, and carries `event_id` in the payload for consumer dedup; the `event_id` is a UUID generated at outbox-row insert time inside the member transaction, never regenerated on retry or republish, appears unchanged in the published payload, and is the exact value inserted as the `member_processed_events` primary key on consumption; write the outbox row inside the member transaction so a rollback leaves no row, a committed member publishes `member-created` at least once, and a provisioning failure emits no credential-issued success event and cannot roll back the member. The auth-owned `member_processed_events` table from T007/T148 (`v2/016-create-member-processed-events.xml`) dedupes consumption; T073 must not modify the auth changelog or re-create that table.
- [X] T074 [US2] Change `MemberController` in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberController.java` to return `MemberCreateResponse` from `POST /api/v1/members`, preserving all existing fields.
- [X] T075 [US2] Add `POST /api/v1/members/{id}/credentials/retry` to `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberController.java` and an idempotent retry method in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java` that uses the canonical username as the repeat discriminator, returns the same authoritative `credentialStatus`, never returns plaintext (`credential = null`) on a repeat, moves `PENDING`/`FAILED` to `ISSUED` at most once, never creates a second member/identity, and, on a retry that reaches `ISSUED`, calls `POST /internal/v1/credentials/relink` (the single `user-updated` publisher) so the previously unlinked member is attached to its now-existing account without issuing a new credential or publishing `user-updated` from `api-service`.
- [X] T076 [US2] Update `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/JwtAuthFilter.java` to apply the B1 matrix exactly using `SecurityStateReader`: `401 AUTH_TOKEN_STALE` for stale/malformed/absent claims, `403 AUTH_SECURITY_STATE_REQUIRED` for a known gate or undeterminable state, `401 AUTH_ACCOUNT_NOT_ELIGIBLE` for disabled accounts, and no side effects on any denial.
- [X] T077 [US2] Wire `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/util/PhoneNumberNormalizer.java` into member create/update and canonical-phone uniqueness in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java`, and `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/PhoneNumberNormalizer.java` into `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/AuthServiceImpl.java` and `UserLookupServiceImpl.java`; ensure the same canonical value is used for storage, display username, and comparison.
- [X] T078 [US2] Reuse the existing rate limiting for sign-in, credential verification at sign-in, credential reset, token refresh, and first-login rotation in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/AuthServiceImpl.java`, `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/UserGovernanceService.java`, `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/RefreshTokenServiceImpl.java`, and `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/FirstLoginController.java` per principal and per source, returning a standardized non-disclosing `429` with `Retry-After` and changing no state when limited.

### Implementation for User Story 2 — web

- [X] T079 [US2] Update `src/web/src/pages/Settings.tsx` so administrator provisioning shows the returned `oneTimePassword` with `CredentialReveal`, warns that it is shown once, and clears it on close; never re-fetch or cache it.
- [X] T080 [US2] Add `src/web/src/hooks/useSecurityState.ts` with the first-login mutation (`/api/v1/auth/first-login/change-password`), credential-reset mutation, and typed security-state parsing from `securityState.ts`.
- [X] T081 [US2] Add `src/web/src/pages/FirstLogin.tsx`: current/new/confirm fields, policy guidance, specific violation mapping, expired-credential recovery guidance, and a successful-rotation hand-off to the requested route. It must render without step-up.
- [X] T082 [US2] Add the `/first-login` route in `src/web/src/App.tsx`, guarded so a `mustChangePassword` session can reach only that route (and sign-out), and so a non-gated session is redirected away.

**Checkpoint**: US2 is independently testable with a created member or provisioned admin: sign-in is gated, rotation works without step-up, the old credential dies, expired credentials are denied, and no plaintext is retrievable.

---

## Phase 5: User Story 3 — Complete Mandatory Super-Admin Onboarding (Priority: P1)

**Goal**: Force the seeded super-admin through both password rotation and full-name/email/phone
profile completion before any administrative capability, with a persistent, resumable gate.

**Independent Test**: On a fresh database, sign in as `super-admin`, verify administrative routes and
direct API calls are denied, complete only one requirement and verify the gate persists, complete the
profile, and verify access is granted, audited, and editable afterward.

### Tests for User Story 3

- [X] T083 [P] [US3] Create `src/api/auth/src/test/java/com/mikkytrionze/auth/controller/OnboardingControllerTest.java` for status, profile save, invalid name/email/phone, uniqueness conflict without disclosure, partial values preserved, explicit empty clear from a complete profile re-arming the gate, `400 PROFILE_CLEAR_NOT_ALLOWED` for an empty clear while already incomplete, and re-arming when a required field is cleared; add the negative test that members and non-super-admin accounts (`profile_required = false`) are never profile-gated and can never receive `PROFILE` in `onboardingMissing`.
- [X] T084 [P] [US3] Create `src/api/auth/src/test/java/com/mikkytrionze/auth/service/OnboardingServiceTest.java` proving both requirements are independent, either order completes, completion is audited once, no member/church is required, completeness is derived only for `profile_required` accounts, and the active-root invariant holds.
- [X] T085 [P] [US3] Create `src/web/src/pages/Onboarding.test.tsx` for the two-step gate, prefill after refresh, field-level validation, success confirmation, and inability to skip to an admin route; it asserts behavior only and no timing thresholds (SC-010 timing is measured in the integrated T128/T143 run).
- [X] T086 [P] [US3] Create `src/web/src/components/SecurityGate.test.tsx` proving gated users are redirected to `/first-login` or `/onboarding`, deep links cannot bypass the gate, and ungated users pass through.
- [X] T087 [P] [US3] Extend `src/api/auth/src/test/java/com/mikkytrionze/auth/user/infrastructure/database/SeederTest.java` and `SeederIntegrationTest.java` to assert the seeded root super-admin starts with `profile_required = true`, `must_change_password = true`, a 30-day expiry, and null `full_name`/`email`/`phone_number`; also assert every other seeded/member account defaults to `profile_required = false`, and that the one-time seed credential satisfies the password policy, is never written to logs or a tracked file, and exists only in the gitignored seed-output file.

### Implementation for User Story 3

- [X] T088 [US3] Create `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/request/OnboardingProfileRequest.java` with all three properties sent on every update: `fullName` (max 255; empty string = explicit clear, non-blank = set), `email` (max 320, canonical lower-case; empty string = clear, non-empty must be a valid email), and `phoneNumber` (empty string = clear, non-empty normalizes to a digit string, max 32); create `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/response/OnboardingStatusResponse.java` with `onboardingRequired`, `passwordChangeRequired`, `profileRequired`, `missing`, `fullName`, `email`, `phoneNumber`.
- [X] T089 [US3] Create `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/OnboardingService.java` to derive completeness only for accounts with `profile_required = true`, using the fields on every call, validate uniqueness without disclosing the other account, accept an empty value only as an explicit clear from a complete profile (reject with `PROFILE_CLEAR_NOT_ALLOWED` when already incomplete), set `profileCompletedAt` and clear `profileRequired` on first completion, re-arm `profileRequired` on an explicit clear, write `ONBOARDING_PROFILE_COMPLETED`/`ONBOARDING_PROFILE_INCOMPLETE`, and increment `credentialStateVersion` when the gate changes.
- [X] T090 [US3] Create `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/OnboardingController.java` at `GET /api/v1/auth/onboarding/status` and `PUT /api/v1/auth/onboarding/profile`, restricted to the caller's own identity, with `GET` always available while gated.
- [X] T091 [US3] Update `src/api/auth/src/main/java/com/mikkytrionze/auth/user/infrastructure/database/Seeder.java` (and `CanonicalBaseline.UserSeed` / `src/api/auth/src/main/resources/seed/canonical-baseline.json`) so the seeded root super-admin is created with a credential **generated by `TemporaryCredentialService`** (FR-028/FR-033; never a fixed, identity-derived, or sub-policy default), emitted exactly once to `auth.seed.credential-output` (default `/app/seed-output/super-admin-temporary-password.txt`, a gitignored host directory added to `.gitignore` and mounted in `docker-compose.yaml`; only the path is logged, never the value), `profile_required = true`, `must_change_password = true`, `temporary_password_expires_at = now + 30 days`, `password_issued_at = now`, and null `full_name`/`email`/`phone_number`; no other seeded account may set `profile_required = true`, and the emitted credential must never remain the final password after onboarding.
- [X] T092 [US3] Extend the allow-list in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/infrastructure/security/SecurityStateFilter.java` and `src/api/auth/src/main/java/com/mikkytrionze/auth/user/infrastructure/config/WebSecurityConfig.java` so a gated super-admin can call only `GET /api/v1/auth/onboarding/status`, `PUT /api/v1/auth/onboarding/profile`, first-login rotation, and sign-out; all other administrative verbs remain denied with no side effects.
- [X] T093 [US3] Add the active-root invariant to `UserGovernanceService` in `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/UserGovernanceService.java`: reject any role/status/delete change that would leave zero active root super-admins, and, only for accounts with `profile_required = true`, re-arm the gate by setting `profile_required = true` when a required profile field is cleared; reject an empty clear when the profile is already incomplete.
- [X] T094 [US3] Extend `src/web/src/hooks/useSecurityState.ts` with onboarding status/profile queries and mutations, including optimistic invalidation and typed `onboardingMissing`.
- [X] T095 [US3] Create `src/web/src/components/SecurityGate.tsx` reading the parsed security state: unauthenticated → `/login`; `mustChangePassword` → `/first-login`; `onboardingMissing` contains `PROFILE` → `/onboarding`; otherwise render children. It must also re-check after refresh.
- [X] T096 [US3] Create `src/web/src/pages/Onboarding.tsx` with the two independently completable steps, progress/missing indicators, prefilled partial values, field-level validation, conflict guidance, success confirmation, and persisted-profile display.
- [X] T097 [US3] Update `src/web/src/context/AuthContext.tsx` to parse and expose the additive `securityState` from sign-in and refresh, keep it in sync after rotation/onboarding, and treat malformed state as gated.
- [X] T098 [US3] Wrap protected routes in `src/web/src/App.tsx` with `SecurityGate`, add the `/onboarding` route, and ensure `/first-login` and `/onboarding` cannot render the administrative `Layout`.
- [X] T099 [US3] Update `src/web/src/pages/Profile.tsx` to display and edit `fullName`, `email`, and `phoneNumber` after onboarding, with changes audited; an explicit clear action sends an empty value, warns that it re-arms onboarding, is rejected with guidance when the profile is already incomplete, and required fields cannot be removed silently.
- [X] T100 [US3] Add onboarding copy/validation messages to `src/web/src/shared/i18n/en.json`, `es.json`, `fr.json`, `ha.json`, `ig.json`, `tiv.json`, and `yo.json` in `src/web/src/shared/i18n/`.

**Checkpoint**: US3 is independently testable on a fresh database: both gates persist across refresh/deep-link, only the allow-listed calls succeed while gated, and both requirements must clear before administration.

---

## Phase 6: User Story 4 — Trust the Outcome of Adding a Member (Priority: P2)

**Goal**: Produce exactly one truthful notification per creation attempt, show the temporary
credential once, distinguish pending/failed credential issuance, and preserve input on failure.

**Independent Test**: Submit a valid member, an invalid member, a duplicate phone, and a simulated
timeout; verify one outcome each, no duplicate member, retained input, one-time credential display,
and pending/failed retry behavior.

### Tests for User Story 4

- [X] T101 [P] [US4] Create `src/web/src/pages/Members.outcomes.test.tsx` covering success (single toast, name + credential status), validation (summary + field focus, no success), conflict (actionable, no success), pending/failed (retry offered, no sign-in claim), duplicate-click suppression, and list refresh/reveal; it asserts notification behavior without timing thresholds — the SC-004 200-sample measurement is collected by T143/T128 in the integrated browser.
- [X] T102 [P] [US4] Extend `src/web/src/hooks/usePeople.test.tsx` for the typed `MemberCreateResponse`, retry mutation, and cache invalidation without a manual refresh.
- [X] T103 [P] [US4] Create `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberConflictTest.java` proving two concurrent creates with the same canonical phone produce one member/identity and one `409 MEMBER_PHONE_CONFLICT` with no credential issuance.

### Implementation for User Story 4

- [X] T104 [US4] Update `src/web/src/hooks/usePeople.ts` so create returns the typed `MemberCreateResponse`, exposes `credentialStatus`, `credential`, and `userId`, and provides a retry mutation for `/api/v1/members/{id}/credentials/retry`.
- [X] T105 [US4] Update the `Members.tsx` submit flow to await the authoritative result before closing the dialog or showing success; keep a visible pending state and disable submit while in flight.
- [X] T106 [US4] Add exactly one success notification in `Members.tsx` via `react-hot-toast`/`aria-live`, naming the member and stating credential status; ensure it is announced, persistent until dismissed, and not duplicated by effects or retries.
- [X] T107 [US4] Render `CredentialReveal` in the `Members.tsx` success path only when `credentialStatus === 'ISSUED'`, with the one-time warning and no storage/persistence; clear it when the dialog closes.
- [X] T108 [US4] Implement the `PENDING`/`FAILED` outcome in `Members.tsx`: state that the member was saved but credentials were not issued, offer retry, and never claim sign-in readiness.
- [X] T109 [US4] After confirmed creation, refresh/invalidate the members query in `src/web/src/pages/Members.tsx`; if the new member is hidden by search/filter/sort/page, explain why and offer a one-click reveal.
- [X] T110 [US4] Implement validation and error rendering in `Members.tsx`: summary plus field-level messages, focus the first invalid field, preserve all values, and map `409`/`403`/unexpected errors to actionable non-disclosing copy.
- [X] T111 [US4] Add an idempotent submit guard in `Members.tsx` (disabled state + request key) so repeated clicks/timeouts never create a second member, and reconcile a timed-out response by looking up the member before retrying.
- [X] T112 [US4] Extend `src/web/src/services/api.ts` with the retry endpoint and the exact contract error-code union (`MEMBER_CHURCH_REQUIRED`, `MEMBER_PHONE_CONFLICT`, `USERNAME_ALREADY_EXISTS`, `AUTH_SECURITY_STATE_REQUIRED`, `CREDENTIAL_PROVISIONING_FAILED`); `PENDING`/`FAILED` are `credentialStatus` response values, not error codes.
- [X] T113 [US4] Add outcome/notification copy to `src/web/src/shared/i18n/en.json`, `es.json`, `fr.json`, `ha.json`, `ig.json`, `tiv.json`, and `yo.json`.

**Checkpoint**: US4 is independently demoable with mocked and real backends: every creation attempt resolves to one truthful outcome, and the credential is visible exactly once.

---

## Phase 7: User Story 5 — Use the Add-Member Form on Any Screen Size (Priority: P2)

**Goal**: Make the add-member dialog a bounded, scrollable, keyboard-safe surface at 375px, 768px,
and 1920px, with sticky identity/actions and unsaved-change protection.

**Independent Test**: At all three widths, with baptism enabled and validation messages shown, scroll
to every field and both actions with zero horizontal scrolling or clipped controls, move focus with
the on-screen keyboard, and verify Escape/outside-click discard confirmation and focus return.

### Tests for User Story 5

- [X] T114 [P] [US5] Create `src/web/src/pages/Members.dialog.test.tsx` covering contained scrolling, sticky title/actions, focus trap/return, Escape/outside-click discard confirmation, declined discard preserving data, reduced motion, and no horizontal overflow at 375/768/1920.
- [X] T115 [P] [US5] Add the responsive dialog cases to `src/web/e2e/member-onboarding-hardening.spec.ts`: 375/768/1920 widths, baptism expansion, validation growth, keyboard focus, and both actions reachable; run axe scans with the existing `src/web/e2e/helpers/axe.ts` helper on every state — selector closed/open, loading, results, empty, error, and the dialog at each width — asserting ARIA/label correctness, contrast >= WCAG AA, and visible focus, and failing on any new violation.

### Implementation for User Story 5

- [X] T116 [US5] Refactor the dialog markup in `src/web/src/pages/Members.tsx` into a three-part shell: sticky header, scrollable body (`.mf-body`), and sticky footer actions, with a single scroll container and no nested page scroll.
- [X] T117 [US5] Update `src/web/src/App.css` so `.mf-dialog` is a flex/grid column bounded by `max-height: 90vh` (and `calc(100vh - 2rem)` on small screens), `.mf-body` is `overflow-y: auto; min-height: 0; flex: 1`, and header/footer remain visible; add wrapping for long names/messages.
- [X] T118 [US5] Create `src/web/src/hooks/useBodyScrollLock.ts` and use it from `src/web/src/pages/Members.tsx` to lock/restore body scrolling around the dialog, preserving the prior scroll position and not leaking a locked body on unmount.
- [X] T119 [US5] Implement focus management in `Members.tsx`: focus the first control on open, trap Tab/Shift+Tab within the dialog, and return focus to the invoking button on close.
- [X] T120 [US5] Implement unsaved-change detection in `Members.tsx` for close button, outside click, and Escape: confirm discard, keep the dialog and data on decline, and close cleanly on accept.
- [X] T121 [US5] Add focus-driven `scrollIntoView({ block: 'nearest' })` for fields in `Members.tsx`, including after validation messages and when the on-screen keyboard reduces the viewport.
- [X] T122 [US5] Add `@media (prefers-reduced-motion: reduce)` rules in `src/web/src/App.css` to suppress non-essential dialog animation and transitions.
- [X] T123 [US5] Add responsive/discard copy to `src/web/src/shared/i18n/en.json`, `es.json`, `fr.json`, `ha.json`, `ig.json`, `tiv.json`, and `yo.json`.

**Checkpoint**: US5 is independently demoable at all three widths with no horizontal scroll, no clipped control, and correct focus/discard behavior.

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Rollout backfill, cross-stack E2E, release gates, and operational evidence.

- [X] T124 [P] Implement `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/ExistingCredentialBackfill.java` (ApplicationRunner) per `data-model.md` §9: gated by `auth.backfill.credentials.enabled`, resumable cursor in `credential_backfill_state`, bounded pages, per-page transactions, BCrypt comparison only, skip already-rotated/already-flagged accounts, and on a match set `must_change_password = true`, `password_issued_at = now`, `temporary_password_expires_at = password_issued_at + 30 days`, increment `credential_state_version`, audit summary, and idempotent reruns.
- [X] T125 Write `src/api/auth/src/test/java/com/mikkytrionze/auth/service/ExistingCredentialBackfillTest.java` (after T124) proving the predictable hash is flagged without a reset, the flagged account gets `password_issued_at` set and `temporary_password_expires_at = password_issued_at + 30 days`, a formatted-but-equivalent phone (`+233 24-123.4567` vs `233241234567`) is matched via the canonical username, an already-changed hash is skipped, disabled accounts are skipped, reruns are idempotent, and the cursor/counters persist.
- [X] T126 [P] Create `src/api/auth/src/main/java/com/mikkytrionze/auth/common/infrastructure/observability/CredentialMetrics.java` with counters for gated denials, provisioning latency/failures, expired credentials, and backfill scanned/matched; Micrometer registers it automatically through the existing actuator configuration.
- [X] T127 [P] Update `src/web/scripts/prepare-e2e-auth.mjs` to complete seeded super-admin onboarding using the generated seed credential from `SEED_ADMIN_PASSWORD` (populated from the gitignored seed-output file, never a fixed default) and to rotate generated fixture credentials through `/api/v1/auth/first-login/change-password` instead of the step-up-gated `/api/v1/profile/change-password`.
- [X] T128 Complete `src/web/e2e/member-onboarding-hardening.spec.ts` with the full cross-stack journey, building on T115: scoped search/paging, required church, responsive dialog, one truthful outcome + credential reveal, member first-login rotation, expired credential, super-admin onboarding (including direct URL/API denial), backfill visibility, negative security, axe accessibility scans (ARIA, contrast >= WCAG AA, visible focus) via `src/web/e2e/helpers/axe.ts` on the enumerated critical states (selector, add-member dialog, success/error notifications, `/first-login`, `/onboarding`), and the T143 quantitative assertions driven by the T144 helper in this integrated run (notification p95 ≤ 2 s; onboarding max < 2 min; sign-in/first-login rotation p95 < 2 s).
- [X] T145 Publish `specs/011-member-onboarding-hardening/e2e-coverage-matrix.md` (after T128/T132): map every in-scope acceptance criterion and key UI state — SC-003 responsive form, SC-004/SC-005 outcomes, SC-006/SC-007 gates and leakage, SC-008 rotation, SC-009/SC-010 onboarding, SC-011 regressions, SC-013 rotation latency, FR-057 accessibility surfaces — to its Playwright spec/test, browser coverage (chromium, firefox, webkit, edge), and pass evidence, satisfying the Constitution IV traceable E2E coverage-matrix requirement.
- [X] T129 [P] Create `src/api/auth/src/test/java/com/mikkytrionze/auth/security/CredentialLeakageTest.java` that scans sign-in/provision/create/reset responses, error bodies, URLs, and captured logs for the generated temporary password and fails on any occurrence.
- [X] T130 [P] Write `specs/011-member-onboarding-hardening/threat-model.md` covering credential interception/replay, expiry bypass, refresh-token gate escape, direct API calls, internal-endpoint spoofing, IDOR on member ids, provisioning races, and the exact negative tests that cover each.
- [X] T131 Run `mvn -q -f auth/pom.xml verify -Pcontract` and `mvn -q -f api-service/pom.xml verify -Pcontract` from `src/api` (there is no aggregator POM or `mvnw` in this repository), record JaCoCo summaries, and confirm the contract suite (T027–T032) passes with **>=95% line/statement and >=95% branch coverage** for the in-scope packages (plus >=95% coverage of the in-scope integration and contract surfaces) or document a time-bound exception. Evidence: `specs/011-member-onboarding-hardening/coverage-baseline.md` — auth 463 tests + 62 contract (99.13% instruction / 99.10% line / 96.15% branch), api-service 809 tests + 54 contract (configured gate 99.43% / 99.28% / 96.70%), both SpotBugs 0 and Checkstyle clean. The spec-011 api-service unit surface (92.63% / 91.86% / 82.00%) carries the documented time-bound exception because its remaining branches are fault-injection transport/lease paths; run with JDK 21/23 because SpotBugs 4.8.6.6 cannot parse JDK 25 class files.
- [X] T132 Run `npm run lint`, `npm run test -- --coverage` (confirming **>=95% line and branch coverage** for in-scope web modules), and `npm run build` from `src/web`, then `npm run prepare:e2e` and `npx playwright test e2e/church-selector-performance.spec.ts e2e/member-onboarding-hardening.spec.ts` across the configured browsers (chromium, firefox, webkit, edge), with the Playwright `html` and `junit` reporters writing retained artifacts under `src/web/test-results/` for review.
- [X] T133 Execute every scenario in `specs/011-member-onboarding-hardening/quickstart.md` against the compose stack, including the log scan (`docker compose logs auth api-service | grep -F '<temporary password>'`), and store the evidence under `specs/011-member-onboarding-hardening/`.
- [X] T134 Verify the `/internal/**` boundary using `docker-compose.yaml`, `src/api/auth/src/main/java/com/mikkytrionze/auth/user/infrastructure/security/InternalServiceTokenFilter.java`, and `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/JwtAuthFilter.java`: no nginx route, `401` for missing/wrong `X-Internal-Service-Token`, unreachable from outside `church-network`, and `403 AUTH_SECURITY_STATE_REQUIRED` for every gated route in both services. For TLS, scope this feature to the local Docker/container configuration and confirm that TLS/HTTPS for the public API and TLS/mTLS for the credential-bearing internal call is documented as a planned requirement for the reserved follow-up spec **`TBD-K8S-DEPLOY`**; actual deployed TLS enforcement is deferred to that spec, so do not fail this gate for the absence of a deployment manifest.
- [X] T135 Run the existing member list/search/scope/role regression suites in `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/`, `src/api/auth/src/test/java/com/mikkytrionze/auth/`, and `src/web/src/pages/Members.scope.test.tsx`, and confirm zero behavior change for unaffected users (SC-011).
- [X] T136 Update deployment documentation for `INTERNAL_AUTH_TOKEN`, `AUTH_SERVICE_URL`, `AUTH_BACKFILL_CREDENTIALS_ENABLED`, the ordered migration, the rollback, and the one-time-display/lost-response recovery procedure in `specs/011-member-onboarding-hardening/quickstart.md` and the repository README/deployment notes; document that local Docker Compose is a non-deployment dev/test stack using synthetic credentials only, that deployed TLS/HTTPS for the public API and TLS/mTLS for the internal credential hop is required and tracked by the later Kubernetes deployment specification (with actual enforcement verified there), and where that deferred verification is tracked (reserved follow-up spec **`TBD-K8S-DEPLOY`**).

---

## Phase 9: Cross-Cutting Credential-Policy Consolidation & Self-Registration Removal (C1, I1)

**Purpose**: Close the existing password-policy bypass by making every password-setting path use the
single `PasswordPolicyService`, and remove public self-registration so only administrator-provisioned
accounts exist.

- [X] T137 Migrate `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/ProfileSecurityController.java` so `changePassword` loads the caller's identity, calls `PasswordPolicyService.validate(newPassword, confirmation, currentPassword, identity)` before encoding, maps every violation to a `400` with the specific code, writes no state on rejection, and never calls `PasswordEncoder.encode` on a caller-supplied password directly.
- [X] T138 Migrate the reset and administrative-provisioning flows to the same policy: update `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/UserGovernanceService.java` (provision/reset) and `src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/AuthServiceImpl.java` (change) to reject any caller-supplied password through `PasswordPolicyService` and to issue generated credentials through `TemporaryCredentialService`; no flow may encode a raw password without policy validation.
- [X] T139 [P] Add the C1 negative tests: extend `src/api/auth/src/test/java/com/mikkytrionze/auth/controller/ProfileSecurityControllerTest.java` and `src/api/auth/src/test/java/com/mikkytrionze/auth/service/UserGovernanceServiceTest.java` (and `AuthServiceImplTest.java`) to prove a common password, an identity substring (username, phone, email local part, or name token), and a password shorter than 12 characters are rejected with the specific violation code and zero writes through the legacy profile/reset/provisioning paths.
- [X] T140 [P] Add `src/api/auth/src/test/java/com/mikkytrionze/auth/architecture/PasswordPolicyBypassGuardTest.java` (ArchUnit or a source scan) that fails when `PasswordEncoder.encode(` appears outside the approved policy/credential classes and asserts every password-setting controller and service delegates to `PasswordPolicyService`; wire it into the `T131` verification run.
- [X] T146 Retire public self-registration: add a test that `POST /api/v1/auth/sign-up` is absent (a `404`/`405`, or a security-filter denial that creates no account) and creates no account; remove the `sign-up` handler from `src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/AuthController.java`, the `registerUser` contract/implementation from `AuthService.java`/`AuthServiceImpl.java`, `SignupRequest.java`, and the public allow-list entry in `WebSecurityConfig.java`; migrate `src/web/src/services/api.ts`, `src/web/src/hooks/useAuth.ts`, and `src/web/src/pages/Settings.tsx` to the administrator `POST /api/v1/users` provisioning path and update `useAuth.test.tsx`/`Settings.test.tsx`.
- [X] T147 Add a bounded reconciliation job in `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/` (scheduled, feature-flagged, single-lease like the outbox dispatcher) that finds committed members with `members.user_id IS NULL` older than a threshold, calls the same idempotent `POST /internal/v1/credentials/relink` endpoint used by T075, retries with bounded attempts and backoff, records a metric/audit reason on exhaustion, and never creates accounts, issues credentials, publishes `user-updated` itself, or resurrects a rolled-back member. Add a test proving an unlinked member from a missed or DLQ'd event is linked exactly once, a linked member is a no-op, and reconciliation stops at its bound without creating identities.

**Checkpoint**: No auth flow can set a password that bypasses `PasswordPolicyService`; common, identity-derived, and sub-12-character passwords are rejected identically through self-service, reset, provisioning, and first-login rotation; the public sign-up route no longer exists.

---

## Phase 10: Scale, Performance & Timing Validation (C2, E1, B3)

**Purpose**: Prove the church selector at the declared 25-church scale and make the
notification/onboarding timing metrics measurable with explicit start and end events.

- [X] T141 [P] Create `src/api/api-service/src/test/resources/fixtures/churches-25.sql` and `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/performance/ChurchSelectorScaleTest.java`: load 25 deterministic authorized churches (nested parent hierarchy, names that exercise search), page with size 20 through the last page (`offset 20`), assert every fixture church is reachable and `totalElements` is never capped, and measure 200 search requests to assert server-side **p95 < 500 ms**.
- [X] T142 Create `src/web/scripts/seed-churches-25.mjs` (idempotent loader for the T141 fixture), register it as `npm run seed:churches:25` in `src/web/package.json`, and create `src/web/e2e/church-selector-performance.spec.ts` (after T141): seed the E2E environment, search for a church only reachable after paging, and assert selection takes **≤3 interactions after typing** — counting exactly one committed action each for opening the selector, selecting a result, or advancing a page, and not counting keystrokes — and **< 10 s**; write samples to `src/web/test-results/church-selector-timing.json`.
- [X] T143 Extend the `T144` helper and wire it into `T128` only: in the integrated Playwright run, collect the SC-004 sample of **40 attempts per outcome case (200 total)** and assert notification p95 ≤ 2 s; measure the super-admin onboarding accounts and assert **max < 2 min** via `assertMax` (SC-010 requires each measured account under 2 minutes); measure **40 sign-ins and 40 first-login rotations** from the auth response to the first protected-route render and assert p95 < 2 s (SC-013); write `src/web/test-results/timing.json`. `T101` and `T085` remain behavioral and assert no timing thresholds.

**Checkpoint**: The selector is demonstrated at 25 churches with paging and a p95 < 500 ms server assertion; notification and onboarding timings are collected from explicit start/end events rather than inferred.

---

## Requirement Coverage

Every functional requirement maps to at least one implementation task and, where behavior is
observable, a test task.

| Requirement range | Theme | Primary tasks |
|-------------------|-------|---------------|
| FR-001–FR-011 | Church selection, scoping, paging, accessibility, required church | T033–T046 |
| FR-012–FR-018 | Dialog scrolling, sticky actions, focus, discard, reduced motion | T114–T123 |
| FR-019–FR-027 | One truthful creation outcome, notifications, retry, discoverability, no-orphan commit ordering | T068, T075, T101–T113, T147 |
| FR-028–FR-043 | Credential issuance, one-time display, 30-day expiry, rotation, policy, audit, reset, backfill, canonical phone, conflict | T047–T082, T124–T125, T137–T140 |
| FR-044–FR-053 | Super-admin rotation + profile onboarding, persistence, invariant, audit | T083–T100 |
| FR-054–FR-058 | Fail-closed enforcement, no leakage, non-disclosing denials, accessibility, no regressions, no public self-registration | T060, T067, T076, T092, T115, T128, T129, T131–T135, T146 |
| FR-001–FR-058 (contract surface) | Every documented contract path/status code, including internal-token and gated-token denials | T027–T032 |
| SC-001, SC-002, SC-004, SC-010, SC-013 | 25-church fixture, paging, p95 latency, notification/onboarding/rotation timing | T141–T144 |
| SC-003–SC-011, SC-013 (evidence) | Traceable E2E/journey coverage matrix with browser evidence | T145 |

Success-criteria evidence: SC-001/SC-002 (T036, T037, T128, T141–T142), SC-003 (T114–T117, T128),
SC-004/SC-005 (T101–T111, T128, T143), SC-006/SC-007 (T048, T054, T129, T134), SC-008 (T124–T125),
SC-009/SC-010 (T083–T099, T027–T032, T143), SC-011 (T135), SC-013 (T128, T143, T144). SC-012 is a post-launch business KPI with no pre-merge verification task; it is not part of the implementation coverage claim. The SC-003–SC-011 and SC-013 evidence matrix is T145.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: no dependencies; can start immediately.
- **Foundational (Phase 2)**: depends on Setup; **blocks every user story**. It also delivers the
  contract suites (T027–T032) that the release gate runs.
- **US1 (Phase 3)**: depends on Foundational; no dependency on US2–US5.
- **US2 (Phase 4)**: depends on Foundational; independently testable; its web credential panel reuses T025.
- **US3 (Phase 5)**: depends on Foundational **and** on US2's security-state claims, `SecurityStateFilter`, and first-login rotation (T057–T063). It cannot be demoed before US2.
- **US4 (Phase 6)**: depends on Foundational, US1's form shell, and US2's `MemberCreateResponse`/retry (T071–T075). It is independently testable once those contracts exist.
- **US5 (Phase 7)**: depends on Foundational and US1's `Members.tsx` selector/T039–T041; it does not depend on US2–US4.
- **Polish (Phase 8)**: depends on all selected stories; T124–T125 (backfill) can run after Foundational; T145 needs T128/T132 evidence.
- **C1/I1 policy consolidation & self-registration removal (Phase 9)**: depends on Foundational's `PasswordPolicyService` (T012)
  and on the admin provisioning path (T064/T079); it hardens the existing `ProfileSecurityController`,
  reset, and provisioning flows and must land before the `T131` release gate. T146 removes the public
  sign-up route after the admin provisioning path exists. T147 adds bounded reconciliation for unlinked
  members after the idempotent link path (T068/T075) exists.
- **Scale, performance & timing (Phase 10)**: depends on US1's selector (T037/T038), the
  notification/onboarding flows (T101/T085), and the T144 timing helper; T141–T143 must pass before
  `T131`/`T132` sign-off, and T145 must be published before final sign-off.

### Story Completion Order

```text
Setup
  └─ Foundational
       ├─ US1 (P1) ─┬─ US5 (P2)
       │            └─ US4 (P2)  [also needs US2 contracts]
       ├─ US2 (P1) ── US3 (P1)
       └─ US4 (P2)
```

- **Hard dependency**: US3 → US2 (no way to gate onboarding without security state/rotation).
- **Contract dependency**: US4 → US2 (member-create response) and US1 (form shell).
- **File-conflict caution**: US1, US4, and US5 all touch `src/web/src/pages/Members.tsx`; serialize
  those edits or split by section. Do not run their `Members.tsx` tasks in parallel.
- **File-conflict caution**: US2 (`T079`) and the cross-cutting self-registration removal (`T146`)
  both touch `src/web/src/pages/Settings.tsx`; `T146` runs after `T079` (never in parallel). The same
  serialization applies to `src/web/src/services/api.ts` and `src/web/src/hooks/useAuth.ts`, which
  `T146` also rewrites.

### Within Each Story

1. Write the listed tests and confirm they fail.
2. Models/DTOs before services.
3. Services before controllers/endpoints.
4. Backend before the web consumer that calls it.
5. Story checkpoint before moving to the next priority.

---

## Parallel Opportunities

### Setup

```text
T002 .env.example
T003 auth application.yml
T004 api-service application.yml
T005 common-passwords.txt
T006 locale files
```

### Foundational

```text
T011/T013/T015/T017/T019 tests
T021 SecurityState + T022 SecurityStateReader + T023 CredentialAuditService
T024 migration test + T025 CredentialReveal + T026 securityState parser
T027 → T028 identity/internal-token contract suite (sequential, same file)
T029/T030/T031 other contract suites (gated token, member/church, OpenAPI drift)
T032 contract gate wiring (sequential, after T027–T031)
T144 timing helper (consumed by T128/T143; T101/T085 remain behavioral)
```

### US1

```text
T033 useChurches.test.tsx
T034 ChurchCombobox.test.tsx
T035 Members.church-required.test.tsx
T036 ChurchControllerTest.java
```

### US2

```text
T047 AuthServiceImplTest
T048 SecurityStateFilterTest
T049 FirstLoginControllerTest
T051 CredentialProvisioningClientTest
T053 MemberControllerTest
T054 JwtAuthFilterTest
T055 RefreshTokenServiceImplTest
```

### US3

```text
T083 OnboardingControllerTest
T084 OnboardingServiceTest
T085 Onboarding.test.tsx
T086 SecurityGate.test.tsx
T087 Seeder tests
```

### US4

```text
T101 Members.outcomes.test.tsx
T102 usePeople.test.tsx
T103 MemberConflictTest
```

### US5

```text
T114 Members.dialog.test.tsx
T115 Playwright responsive cases
```

### Polish + C1

```text
T124/T125 backfill implementation + test
T126 metrics + T127 prepare-e2e-auth + T129 leakage scan + T130 threat model
T137 ProfileSecurityController + T138 reset/provisioning migration (serialize on PasswordPolicyService)
T139 policy negative tests + T140 bypass guard (after T137/T138)
T146 remove public sign-up + migrate web provisioning (after T064/T079; sequential, many files)
T147 bounded unlinked-member reconciliation (after T068/T075; api-service, single lease)
T145 E2E coverage matrix (sequential, after T128/T132)
```

### Scale, performance & timing

```text
T141 25-church fixture + service-level p95 test
T142 E2E seed + church-selector interaction/latency assertions
T143 timing assertions (sequential, after T128; uses the T144 helper)
```

---

## Implementation Strategy

### Suggested MVP

A stand-alone US1 slice is a valid demo of the selector and required-church fix, but it is **not a
safe release**: it leaves the predictable-credential takeover path open. The recommended MVP is the
three P1 stories together:

1. Phase 1 + Phase 2 (foundation)
2. US1 (church selector and required church)
3. US2 (credential issuance, gate, first-login rotation, expiry)
4. US3 (seeded super-admin onboarding)

US4 and US5 then ship as the P2 usability increment. If only one story can ship, ship US2 first:
it closes the security hole with the least UI surface. Phase 9 (C1/I1) must also land before any
release, because it closes the existing profile/reset/provisioning policy bypass and removes public self-registration.

### Incremental Delivery

1. Setup + Foundational → compile and migration test green.
2. US1 → demo with 25+ churches; validate required-church blocking.
3. US2 → demo create → one-time credential → gated sign-in → rotation → old credential fails.
4. US3 → fresh database → super-admin gated → both requirements → access granted.
5. US4 → success/validation/conflict/timeout outcome matrix.
6. US5 → 375/768/1920 dialog matrix.
7. Polish → backfill, E2E, coverage, leakage scan, threat model, quickstart evidence, E2E coverage matrix.
8. C1 policy consolidation → legacy profile/reset/provisioning paths delegate to `PasswordPolicyService`; bypass guard green; public sign-up removed and web admin provisioning uses `POST /api/v1/users`.
9. Scale/performance/timing → 25-church paging and p95 assertion; notification/onboarding timings collected and asserted.

### Parallel Team Strategy

After Foundational:

- **Developer A**: US1 (selector, required church) then US5 (dialog).
- **Developer B**: US2 backend (`auth` claims/filter/rotation/internal endpoint) then C1 policy consolidation (T137–T140) and self-registration removal (T146).
- **Developer C**: US2 `api-service` provisioning + US4 outcome handling (coordinate on
  `MemberServiceImpl`/`Members.tsx`).
- **Developer D**: US3 onboarding endpoints/pages after US2's state claims land.

---

## Notes

- `[P]` means different files and no dependency on an incomplete task. It does **not** mean the task
  is optional.
- `[US#]` maps every story-phase task to its spec story for traceability.
- Every task names the file it changes; no task relies on an implicit path.
- Temporary passwords must never appear in `toString()`, logs, errors, exports, URLs, or a second
  response. Any task that touches credential output must preserve that invariant.
- Run the targeted test task before its implementation task, and rerun the story checkpoint before
  moving on.
- Commit only with explicit per-instance approval; this task list does not authorize a commit.
- Serialize edits to shared files. When two tasks touch the same file (for example `src/web/src/pages/Members.tsx`, `src/web/src/pages/Settings.tsx`, `src/web/src/services/api.ts`, `src/web/src/hooks/useAuth.ts`, `src/web/src/shared/i18n/*.json`, `src/web/src/App.css`, `src/web/src/hooks/useSecurityState.ts`, `src/web/src/hooks/usePeople.ts`, or `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java`), mark them non-`[P]` and order them so each file has a single writer at a time; `[P]` is only valid when the file sets are disjoint. Cross-story tasks that write the same file (`T045`/`T100`/`T113`/`T123` locales, `T042`/`T046`/`T112`/`T146` `api.ts`, `T044`/`T072`/`T075`/`T077`/`T147` `MemberServiceImpl.java`) must be serialized even across phases; batch locale copy into one task per locale set where possible.
- One concern per migration. Each Liquibase changeset file MUST contain a single schema concern (table creation, column alteration, index, or dedup table) registered as its own changeset in `db.changelog-master.xml`; never fold an unrelated table or column into an existing migration. Reference the exact new filename in every task, test, and rollback that depends on it.

---

## Phase 11: Convergence

- [X] T149 Execute every scenario in `specs/011-member-onboarding-hardening/quickstart.md` against the compose stack and store the captured evidence in `specs/011-member-onboarding-hardening/quickstart-evidence.md`, including the migration checks, gated sign-in/rotation, expiry and suspension denials, backfill recording and idempotency, internal-endpoint boundary, nginx `/internal/**` 404, and the `docker compose logs auth api-service | grep -F '<temporary password>'` scan per T133 / quickstart §11 (missing)
- [X] T150 Add an explicit end-of-results state to `src/web/src/components/ChurchCombobox.tsx` that is rendered when the final page is loaded and announced politely without losing the query or selection, add the copy to `src/web/src/shared/i18n/en.json`, `es.json`, `fr.json`, `ha.json`, `ig.json`, `tiv.json`, and `yo.json`, and assert it in `src/web/src/components/ChurchCombobox.test.tsx` per FR-003 / FR-009 (partial)

## Phase 12: Convergence

- [X] T151 Make the church selector's scoped total truthful in `src/web/src/components/ChurchCombobox.tsx` by withholding the total while the first page loads, while `keepPreviousData` placeholder results are shown, and while the search is in error (never render `0` or a stale total), and assert the loading, query-change, and error cases in `src/web/src/components/ChurchCombobox.test.tsx` per FR-003 / US1/AC1 / US1/AC9 (partial)
- [X] T152 Announce the empty and search-error states to assistive technology with polite `role="status"` semantics in `src/web/src/components/ChurchCombobox.tsx` without duplicating the visible text nodes, and assert both announcements (plus the existing loading and end-of-results announcements) in `src/web/src/components/ChurchCombobox.test.tsx` per FR-009 / US1/AC11 / WCAG 2.1 AA 4.1.3 (partial)
- [X] T153 Add a `members.churchSearch.noResultsHint` recovery-guidance key to `src/web/src/shared/i18n/en.json`, `es.json`, `fr.json`, `ha.json`, `ig.json`, `tiv.json`, and `yo.json`, render it beneath the existing no-results message in `src/web/src/components/ChurchCombobox.tsx`, register it in `src/web/src/shared/i18n/locales.test.ts`, and assert it renders in `src/web/src/components/ChurchCombobox.test.tsx` per FR-007 / US1/AC6 (partial)

## Phase 13: Review-Hardening Convergence

**Purpose**: Close the release-gate CI failure and every finding from the PR #8 `odin` review in
reviewed batches, without changing the feature's public contract.

### Batch 0 — CI release gate

- [X] T154 Fix `.github/workflows/security.yml` so every `docker compose` invocation (including the `if: always()` teardown) sees `INTERNAL_AUTH_TOKEN` and `AUTH_BACKFILL_LEGACY_ROOT_PASSWORD`: generate a throwaway CI-only service token and a non-matching backfill placeholder in the job's `.env`, then verify with `docker compose config --quiet`.

### Batch 1 — Critical credential-reset authorization

- [X] T155 Restrict `UserGovernanceService.resetCredential`: deny any root super-admin target via `assertNotRootSuperAdminMutation`, allow only super admins to reset another account (non-super-admins may reset only themselves), and require step-up for every super-admin target through `SuperAdminGovernanceService.assertStepUpRequiredForPrivilegedTarget`. Scope `listUsers`/`getUser` to self for non-super-admins and require a super admin for `provisionUser`. Add unit and contract tests for church-admin → root, church-admin → other user, church-admin self, super-admin → root, and super-admin → secondary super-admin without step-up.

### Batch 2 — High link integrity

- [X] T156 Enforce one-to-one member↔user links: add `src/api/auth/src/main/resources/db/changelog/v2/019-alter-member-user-link-uniqueness.xml` with independent unique constraints on `member_id` and `user_id` (halting on historical duplicates) and register it in `db.changelog-master.xml`. In `MemberLinkService`, reject a second pairing in either direction with `IDENTITY_CONFLICT`, and run the insert in a `REQUIRES_NEW` transaction so a concurrent duplicate is reported as `replayed = true` instead of surfacing `UnexpectedRollbackException`. Cover all branches in `MemberLinkServiceTest`.

### Batch 3 — Medium reliability and performance

- [X] T157 Normalize the timeout-reconciliation lookup in `src/web/src/pages/Members.tsx` to canonical digits before calling `/api/v1/members/search`, and make `MemberServiceImpl.searchMembers` super-admin-safe (use the all-church search instead of `getLoggedInUserChurch`). Add `searchAllByIsBaptised` to `MemberRepository` and unit tests for both scopes.
- [X] T158 Replace the full-table `findAll()` scans in `SessionCutoffService.cutoffUser` and `RefreshTokenServiceImpl.revokeFamily` with scoped repository finders (`findByUser_IdAndRevokedAtIsNull`, `findByFamilyIdAndRevokedAtIsNull`) and update the service tests.
- [X] T159 Write the seeded root one-time credential with owner-only (`rw-------`) permissions in `Seeder.emitSeedCredential`, preserving non-POSIX fallbacks, and assert the mode in `SeederTest`.

### Batch 4 — Low hardening and cleanup

- [X] T160 Remove the committed `ChangeMe!123` backfill fallback (fail fast when the backfill is enabled without `AUTH_BACKFILL_LEGACY_ROOT_PASSWORD`), normalize the `/internal/**` gate against encoded/duplicated path separators, move the credential HTTP call out of `retryCredential`'s transaction, extend `MemberCreatedStrategy`'s bounded backoff and enable `members.provisioning-reconciliation` by default, and delete the dead `registerMember` path.

### Batch 5 — Verification

- [X] T161 Re-run the affected auth/api-service unit and contract suites, `npx vitest run`, `npm run lint`, and `npm run build`; confirm the compose config parses with the CI `.env`; record any environment-limited gate (Playwright needs the compose stack) in the completion report.
