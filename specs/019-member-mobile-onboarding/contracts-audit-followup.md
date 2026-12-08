# Contracts-vs-Implementation Audit — Feature 019 (follow-up)

**Feature**: `019-member-mobile-onboarding` | **Branch**: `019-member-mobile-onboarding`
**Date (UTC)**: 2026-12-07 | **Type**: Read-only audit (no commits, no `src/**` changes, `tasks.md` untouched)
**Scope**: `contracts/auth-contract.md`, `profile-contract.md`, `verification-contract.md` (v1.0.0)
vs `spec.md` (60 FRs + FR-123 + FR-119/120 retirement note), `plan.md`, `tls-deferral.md`,
vs implemented controllers/services/screens (grep-verified, not modified).

**Method**: Read all six spec-side documents in full; grep-verified every authoritative
code, TTL, policy constant, size bound, consent gate, and status value in `src/api/**`
and `src/mobile/**`; cross-checked contract test expectations
(`MemberAuthContractTest`, `MemberProfileContractTest`, `MemberVerificationContractTest`,
`GatedTokenContractTest`, `RotationGateFilterIT`, `MemberRotationGateIT`,
`MemberTemporaryCredentialLifecycleIT`) as implementation evidence.

## Verdict summary

| # | Check | Result |
|---|---|---|
| 1 | `403 ROTATION_REQUIRED` authoritative gate, every backend op, refresh keeps gate | **PASS** |
| 2 | `401 INVALID_CREDENTIALS` generic non-disclosing; `401 TEMPORARY_PASSWORD_EXPIRED` (A1) | **PASS** |
| 3 | `422 VALIDATION_FAILED` with per-field list | **PASS** |
| 4 | `409 PHONE_CONFLICT` / `EMAIL_CONFLICT` + `conflictingField` + "already exists" | **PASS** (one scope note, §F3) |
| 5 | `403 STATUS_LOCKED` (pending lock) / `403 STATUS_GATED` (verification gate) | **PASS** (one overlap note, §F2) |
| 6 | 7-day temporary-password TTL (distinct from 011 30-day) | **PASS** |
| 7 | 12-char + upper/lower/digit/special, ≠ temporary, confirm match | **PASS** |
| 8 | Photo 10 KB–5 MB + JPG/JPEG/PNG/WEBP + `consent=true` (FR-123) | **PASS** |
| 9 | Exactly four status values; `unverified` never stored | **PASS** |
| 10 | FR-119/120 retirement (global phone/email uniqueness) | **PASS** |
| 11 | P3 idempotent-replay status code | **MISMATCH (moderate)** — §F1 |
| 12 | Rate-limit `429` + `Retry-After`, no state change | **PASS** |

## Evidence (passes)

- **Rotation gate**: `src/api/auth/.../infrastructure/security/SecurityStateFilter.java:118`
  denies `403 ROTATION_REQUIRED`; `src/api/api-service/.../shared/security/JwtAuthFilter.java:94`
  same denial for api-service; contract tests assert `403`/`ROTATION_REQUIRED`
  (`GatedTokenContractTest:242,342`, `RotationGateFilterIT:108,165`, `MemberRotationGateIT:112`).
  Mobile treats only exact `403`+`ROTATION_REQUIRED` as gate signal
  (`src/mobile/src/api/client.ts:73`, `types.ts:71`, `useRotationGuard.ts:6`).
- **Non-disclosing auth errors**: `AuthServiceImpl.java:103,143` and
  `TemporaryCredentialService.java:158` throw generic `401 INVALID_CREDENTIALS`;
  expired window → `401 TEMPORARY_PASSWORD_EXPIRED` (`TemporaryCredentialService.java:162`,
  mapped in `FirstLoginController.java:136`); A2-expired → generic `401 INVALID_CREDENTIALS`
  per contract (service line 200; `MemberAuthContractTest:260`).
- **Rotation concurrency/single-winner**: `CredentialLifecycleService.java:72-80,179`
  serializes under write lock, loser gets `409 ROTATION_ALREADY_COMPLETED`
  (`TemporaryCredentialService.java:189,196`); `403 ROTATION_NOT_REQUIRED` for
  already-rotated callers (service line 192).
- **7-day TTL**: `src/api/auth/src/main/resources/application.yml:22`
  (`temporary-ttl-days: 7`); applied at issuance
  (`TemporaryCredentialService.java:73` `issuedAt.plus(ttlDays, DAYS)`,
  `ExistingCredentialBackfill.java:187`); 011 default stays 30
  (`AuthPolicyConstants.java:26`); asserted by
  `MemberTemporaryCredentialLifecycleIT:114,130-131`.
- **12-char policy**: `PasswordPolicyService.java:28` (`MIN_LENGTH = 12`),
  violations `TOO_SHORT`/`MISSING_UPPER`/`MISSING_LOWER`/`MISSING_NUMBER`/`MISSING_SYMBOL`
  (lines 52-64), equals-current rejection (line 69), confirm `MISMATCH` (line 76);
  mobile mirrors client-side (`ForcedRotationScreen.tsx:72,84,181`).
- **Photo bounds/types/consent**: `MediaAsset.java:64,67,70`
  (`MIN 10*1024`, `MAX 5*1024*1024`, `ACCEPTED_FILE_TYPES JPG/JPEG/PNG/WEBP`);
  `MemberMediaService.java:165-166` consent gate (`422`, `fields.consent`),
  `:189` `413 FILE_TOO_LARGE`, `:334` `415 UNSUPPORTED_MEDIA_TYPE`;
  contract tests assert 413-states-5MB, 415-lists-types, 422-states-10KB, 422-consent
  (`MemberProfileContractTest:338-376`). Client consent checkbox defaults unchecked
  (`PhotoUpload.tsx:24,62`; `OnboardingScreen.test.tsx:441-463`); consent persisted
  (`MemberMediaService.java:301` `consentFlag(true)`).
- **Conflict signals**: `MemberProfileService.java:622,626`
  (`PHONE_CONFLICT`/`phone`/`"phone already exists"`,
  `EMAIL_CONFLICT`/`email`/`"email already exists"`); envelope carries
  `conflictingField` (`MemberProfileControllerAdvice.java:60`,
  `MemberProfileErrorEnvelope.java:40-41`); mobile asserts `/already exists/i`
  (`OnboardingScreen.test.tsx:581,595`; `onboarding.e2e.js:343,349`).
- **Locks/gates**: `STATUS_LOCKED` on draft/photo/submit while pending
  (advice line 60; `MemberProfileContractTest:258,384,472`);
  `STATUS_GATED` on restricted access and non-rejected resubmit
  (`MemberRestrictedController.java:124-128`, `MemberVerificationController.java:210-214`,
  `MemberVerificationService.java:269`; tests `:327-354,596`).
  `INVALID_TRANSITION` (422 + `currentStatus`/`requestedStatus`) on bad admin moves
  (service lines 146-147,201-202; controller lines 220-224; tests `:428,550`).
- **Four statuses**: `MemberVerificationStatus.java:42-45` defines exactly
  `onboarding_incomplete`/`pending_verification`/`verified`/`rejected`; mobile
  `types.ts:37-40` matches; no `unverified` stored value found in either codebase.
- **Global uniqueness / FR-119-120**: contracts P1 §3.2 / P4 §6.2 require
  cross-church global uniqueness; implementation canonicalizes then checks globally
  (`MemberProfileService.java:622,626`); matches spec retirement note.
- **Rate limiting**: `429` + `Retry-After` header with no state change in
  `RateLimitFilter.java:63` (api-service), `GlobalExceptionHandler.java:79`
  (auth) / `:116,:176` (api-service); per-principal+per-source limiter
  (`auth/.../RateLimitService.java:15`).
- **TLS deferral**: `tls-deferral.md` correctly records no live handshake evidence,
  reserves `TBD-K8S-DEPLOY`, and inventories existing 1.2+ configuration without
  modifying transport. Consistent with plan §Constraints and spec Assumptions.
  No implementation drift (docs-only note).

## Findings (mismatches / gaps)

### F1 (moderate) — P3 idempotent replay: contract says `409 UPLOAD_ALREADY_COMPLETED`, implementation returns `201` with first `photoId`

- Contract `profile-contract.md` §5.4: same-`idempotencyKey` replay →
  `409 UPLOAD_ALREADY_COMPLETED`, "Returns the first `photoId`".
- Implementation `MemberProfileController.java:142-150`: replay returns
  `201 Created` with the original asset body (no duplicate). `MemberMediaService.java:202-206`
  returns `replayed=true` + `profile.photo.replayed` audit; javadoc `:228-229` even
  describes the lookup as serving "`409 UPLOAD_ALREADY_COMPLETED` replays", but no
  `409` is ever thrown on this path.
- Contract test `MemberProfileContractTest:388-407`
  (`uploadPhoto_idempotentReplayReturnsFirstPhotoId`) asserts `201` + same `photoId`,
  i.e. tests lock in the `201` behavior against the contract text.
- Effect (no duplicate, same `photoId`) satisfies the idempotency intent; only the
  status code diverges. Note contract §5.3 already hedges success as
  "`200` or `201` per version minor choice, but one fixed code" — implementation
  fixed `201`, which is self-consistent.
- **Recommendation**: amend §5.4 (e.g. replay → `201` + first `photoId` + `profile.photo.replayed`;
  reserve `409 UPLOAD_ALREADY_COMPLETED` or drop the row) and fix the stale javadoc
  at `MemberMediaService.java:228-229`. Contract-test already matches the `201` behavior.

### F2 (minor) — V5 lists two codes for one condition (`403 STATUS_GATED` + `422 INVALID_TRANSITION` when status ≠ `rejected`)

- Contract `verification-contract.md` §7.4: non-`rejected` resubmit maps to both
  `403 STATUS_GATED` ("Current status is not `rejected`…") and `422 INVALID_TRANSITION`
  ("Current status does not permit resubmit").
- Implementation picks exactly one: `MemberVerificationService.java:269` throws
  `VerificationGatedException` → `403 STATUS_GATED`
  (`MemberVerificationController.java:210-214`); contract test `:596` asserts `403`.
  The `422` row is dead for this path (implementation reserves `INVALID_TRANSITION`
  for admin approve/reject on wrong status — service lines 146-147, 201-202).
- **Recommendation**: clarify §7.4 to a single code for wrong-status resubmit
  (implementation + test say `403 STATUS_GATED`; keep `422 INVALID_TRANSITION`
  for admin transitions only), so the contract is unambiguous.

### F3 (minor, additive-strictness note) — `409` on P1 draft save is implemented + tested but absent from contract §3.4

- Contract P1 §3.4 error list: `401`/`403`/`422`/`429` only — no `409` row.
- Implementation/tests: `MemberProfileContractTest:231,247` expect
  `409 PHONE_CONFLICT` / `409 EMAIL_CONFLICT` on `DRAFT_URL`.
  Early duplicate detection on draft save is stricter than the contract (contract is
  silent, not contradictory), and consistent with global-uniqueness FR-117/118.
- **Recommendation**: add a `409 PHONE_CONFLICT`/`EMAIL_CONFLICT` row to P1 §3.4
  (or state draft saves surface contact conflicts early). No behavior change needed.
- Coexistence note (not a mismatch): the admin/member-manage path uses a distinct
  `MEMBER_PHONE_CONFLICT` code (`MemberServiceImpl.java:174-175,224-225`,
  web `api.ts:942-949`) with "already exists" wording. The 019 onboarding path
  correctly uses contract codes `PHONE_CONFLICT`/`EMAIL_CONFLICT`; no rename needed,
  but keep the two namespaces documented to avoid future conflation.

## Out of scope / not verified here

- Live TLS handshake proof (explicitly deferred to `TBD-K8S-DEPLOY` per `tls-deferral.md`).
- Refresh-token TTL (`auth.refresh.ttl.days=7` changelog entry) is a refresh-session
  lifetime, unrelated to the 7-day temporary-password TTL — no conflation found.
- Audit-event emission strings were grep-verified in code comments/tests; full
  emit-path verification belongs to the test suites, all of which assert the
  contract codes above.

## Conclusion

Implementation matches the three v1.0.0 contracts on every authoritative code
(`ROTATION_REQUIRED`, `INVALID_CREDENTIALS`, `VALIDATION_FAILED`, `PHONE`/`EMAIL_CONFLICT`
with "already exists", `STATUS_GATED`/`STATUS_LOCKED`), the 7-day TTL, the 12-char
policy, photo 10 KB–5 MB + JPG/JPEG/PNG/WEBP + consent, and the four status values.
Two contract-wording items need follow-up (F1 replay `409`-vs-`201`; F2 V5 dual-code
row) and one additive behavior should be documented (F3 draft-save `409`).
No code changes made by this audit.
