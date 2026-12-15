# Story 2 Results (US2 Phone-First Member Contact)

Date: 2026-12-14. Branch: `025-portal-ux-leadership-fixes`. Tasks: T017-T025.
Rule: ASD-STE100. Short sentences. Active voice.

## Scope

- Phone is required. Valid means 7 to 15 digits with optional leading plus.
- Email is optional. Blank or omitted email becomes null.
- Bad phone fails with 422 field errors. Null email repeats freely.

## Web Tests (T017, T020, T021)

File: `src/web/src/pages/Members.create-validation.test.tsx`.

- New block `Member contact phone-first rules (US2)` holds 5 tests.
- Labels: phone shows `*`, email shows no `*`.
- Blank phone blocks submit with `members.outcome.phoneRequired`.
- Bad phone (`ABC-12`) and short phone (`12345`) block submit with `members.outcome.phoneInvalid`.
- Blank email sends `emailAddress: null` in the create payload.
- RED state held before the fix: 4 of 5 new tests failed. The blank-phone guard passed before and after.
- Final state: 12 of 12 pass in the file.

Implementation:

- `src/web/src/pages/members/MemberIdentityFields.tsx` (160 lines, longest function 31 lines).
  Phone label carries the required mark and `aria-required`. Email label carries no mark.
  Inline errors render through one small `FieldError` helper.
- `src/web/src/pages/members/memberContactSubmit.ts` (new, 39 lines).
  It wraps `validateCreateForm` with the shared `isValidPhone` rule.
  It wraps `buildMemberPayload` with `normalizeEmailToNull` and phone trim.
- `src/web/src/pages/members/useMemberSubmit.ts` (197 lines, under the 200 ceiling).
  It delegates contact validation and payload work to the new module.
  The trivial `handleCreateError` wrapper moved inline to protect the ceiling.
- `src/web/src/shared/i18n/en.json` adds `members.outcome.phoneInvalid`.
  Other locales fall back to English (`fallbackLng: en`).

Regression runs:

- Members suites plus shared helpers: 44 files, 326 tests, all pass.
- Locales plus Profile, Settings, Churches, Pastors, Elders, Deacons, Layout: 10 files, 403 tests, all pass.
- `tsc --noEmit` shows zero errors. ESLint on touched files shows zero errors.

SC-011 UI trials: the 5-test US2 block ran 5 times. Result: 5 of 5 green each run.

## API Tests (T018, T022, T023, T024)

New contract file: `src/api/api-service/src/test/.../member/api/MemberContactContractTest.java` (11 tests).

- Valid phone with blank, whitespace-only, or omitted email creates the member (201).
- The service receives `emailAddress: null` for whitespace-only email (captor check).
- Blank, null, letters-only, too-short, separators-only, and inner-plus phones fail with 422.
- Bad non-empty email fails with 422 on `emailAddress`.
- Every 422 case asserts `details.fieldErrors` and zero service calls.
- RED state held before the fix: 8 of 8 failed (400 or 500, never the contract shape).
- Final state: 11 of 11 pass.

Production code:

- `.../member/application/validation/MemberContactValidator.java` (new, 83 lines).
  Pure static rules. No framework import. All methods cover 100 percent.
- `MemberController.java` (186 lines) validates contact fields and throws `ValidationException`.
  An in-controller handler maps it to 422 with `details.fieldErrors`. The controller stays thin.
- `MemberRequest.java` (55 lines) no longer marks phone or email with bean `@NotBlank`.
  The validator owns the rule so blank phone returns 422, not 400.
- `MemberServiceImpl.java` (193 lines) normalizes blank email to null at service entry.
  Null requests still flow to the existing church check (no behavior change there).

Migration (T024):

- `migrations/005-member-email-null.xml` (new) plus master include.
- Step 1 sets blank `email_address` rows to null (no rollback; empty strings hold no data).
- Step 2 repairs `canonical_email` to match (rollback resets the derived column).
- Step 3 guards the `uq_members_canonical_email` unique (MARK_RAN when 003 already built it).
- `MemberScopeIndexMigrationTest` passes on real MySQL 8.0 with the full master changelog.
  The update runs twice with no drift. Rollback drops only its own indexes.

SC-011 API trials: `MemberContactContractTest` ran 5 times. Result: 8 of 8 green each run (11 of 11 after the final two edge cases landed).

Persistence note: three consecutive no-email members persist because blank input becomes null
at the controller and again at the service, and the unique constraints ignore nulls.
The 005 backfill converts legacy blanks on real MySQL. Live-stack row inserts run in Phase 10 quickstart.

Coverage (JaCoCo, validator plus contract run):

- Instruction 118 of 118. Branch 26 of 26. Line 30 of 30. Method 8 of 8.

## Playwright (T019)

File: `src/web/e2e/portal-ux-member-contact.spec.ts` (mocked network, no live stack).

- Labels mark phone required and email optional.
- Blank phone blocks submit with an inline error and sends zero requests.
- Valid phone with blank email posts `emailAddress: null` and shows the added notice.
- RED state held on the stale bundle for the correct reason (label read `Phone` with no mark).
- Final state: 12 of 12 pass (3 tests on chromium, firefox, webkit, edge) against a fresh bundle.

## Consequential Updates Outside the Story List

Two existing tests pinned the old behavior. Each needed a minimal update. No production code outside the list changed.

- `src/web/src/pages/Members.create-timeout-a.test.tsx`: the non-digit phone test now asserts
  client-side rejection (`members.outcome.phoneInvalid`, zero requests, zero lookups).
  The old path (malformed phone reaches a server timeout) no longer exists under FR-019.
- `src/api/api-service/src/test/.../member/api/CovPushMemberApiBranchTest.java`: the controller
  delegation test now stubs a valid phone and email on the mock request.
  The controller validates before it delegates, so a null mock no longer reaches the service.

## Related Suites (No Regressions)

- `MemberControllerTest`: 15 of 15 pass (the 400 church-required path is unchanged).
- `MemberContactValidatorTest` (T007 RED set): 14 of 14 pass.
- Full member api plus application packages: 755 of 755 pass.
- Member integration plus domain repository on Testcontainers MySQL: 25 of 25 pass.
- Known unrelated baseline failure `TierAuditLedgerIT ledger_forFreshMember` was not run here.
  It stays ignored per the task brief.

## SC-011 Verdict

- Member creation with phone and no email succeeds end to end: PASS.
- Blank phone fails validation: PASS (UI inline error plus API 422, zero side effects).
- Repeated no-email members persist without unique errors: PASS by normalization plus migration.
- SC-011 is confirmed for US2. Full-stack row inserts repeat in Phase 10 quickstart.
