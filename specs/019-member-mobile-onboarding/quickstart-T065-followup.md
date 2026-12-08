# T065 Quickstart Validation — Followup (NEW file, does not replace any prior evidence)

**Feature**: `019-member-mobile-onboarding` | **Date**: 2026-12-07 | **Task**: T065 | **Branch**: `019-member-mobile-onboarding`
**Method**: static validation (screens + endpoints + contracts implemented) cross-checked against the
green suites in §1. **No live Detox execution** — see §2. SC-001 10-minute duration NOT MEASURED.
**Verdict**: static validation passes 9/9 scenarios; live execution NOT RUN → T065 remains OPEN.

## 1. Green suites used as the validation base (all re-confirmed 2026-12-07)

- Mobile Jest: **51/51** (6/6 suites: `useRotationGuard` 6, `client` 8, `CredentialStore` 4,
  `useSignOut` 4, `StatusScreen` 10, `OnboardingScreen` 19).
- Auth: `MemberAuthContractTest` **23/23** (fresh `./mvnw verify`); explicit IT run **14/14**
  (`MemberTemporaryCredentialLifecycleIT` 5/5, `RotationGateFilterIT` 2/2, `MemberRotationGateIT` 1/1,
  `RateLimitServiceIT` 6/6). Full auth `verify` is red on one legacy test only
  (`GatedTokenContractTest.firstLoginChangePasswordIsReachableWhileGated`, expects
  `$.mustChangePassword` — pre-019 shape; see coverage-T061-followup.md §3).
- Api-service: fresh `./mvnw verify` **1010/1010** incl. `MemberProfileContractTest` **23/23**,
  `MemberVerificationContractTest` **30/30**, `MemberOnboardingContractTest` **20/20**,
  `MemberVerificationGateIT` **5/5**, `MemberSubmitIdempotencyIT` **1/1**.
- Detox specs exist and fixtures exist (`e2e/rotation.e2e.js`, `e2e/onboarding.e2e.js`,
  `e2e/verification.e2e.js`; fixtures `valid.jpg` 100 KB, `photo-oversized.jpg` 5 MB,
  `photo-undersized.jpg` 5 KB, `not-an-image.txt`), but were NOT executed (§2).

## 2. Why Detox execution is NOT RUN (honestly recorded)

- Android: `emulator` binary not present (`command not found`); no AVDs.
- iOS: `xcrun simctl list devices available` shows runtimes (18.3/18.4/26.2) with **zero devices**.
- `detox` targets from `src/mobile/.detoxrc.js` (`ios.sim.debug` iPhone + `android.emu.debug` Pixel)
  therefore cannot launch. Detox specs are validated statically only (headers pin each spec to its
  quickstart scenarios; `verification.e2e.js` consumes `StatusScreen` testIDs — all 10 verified
  present: `status-loading/scroll/content`, `status-pending-guidance`, `rejection-reasons`,
  `correction-steps`, `resubmit-button/loading`, `start-onboarding-button`, `verified-access`).

## 3. Per-scenario disposition

Legend: **STATIC-VALIDATED** = implementation + contract tests green, app/endpoint trace verified.
**NOT-RUN** = requires a live device/emulator or live stack interaction not performed here.

### Scenario 1 — First login lands on forced rotation → STATIC-VALIDATED / Detox NOT-RUN

- Implemented: `SignInScreen.tsx`, `useRotationGuard.ts` (redirects every non-rotation route while
  `mustChangePassword`), `AuthTokenFilter` + `SecurityStateFilter` (authoritative `403
  ROTATION_REQUIRED`, fail-closed, audit, no state change), A1 `POST /api/v1/auth/sign-in`.
- Green cover: `MemberAuthContractTest` (A1 success/`INVALID_CREDENTIALS`), `RotationGateFilterIT`
  (bypass denial + refresh-keeps-gate), `MemberRotationGateIT`, `useRotationGuard` (6 tests),
  `client` (exact `ROTATION_REQUIRED` recognition). Detox `rotation.e2e.js` steps 1–3 map 1:1.

### Scenario 2 — 12-char rotation unlocks onboarding → STATIC-VALIDATED / Detox NOT-RUN

- Implemented: `ForcedRotationScreen.tsx` (12-char upper/lower/digit/special, reuse rejection,
  confirm match), `PasswordPolicyService` (unit 13/13), `TemporaryCredentialService` (7-day expiry,
  single-use), `CredentialLifecycleService` (single-winner, epoch bump), A2
  `POST /api/v1/auth/first-login/change-password`, `CredentialAuditService` (Jackson-only, no
  secrets; serialization test 3/3).
- Green cover: `MemberAuthContractTest` (A2 reuse/weak/valid), `MemberTemporaryCredentialLifecycleIT`
  (provision → TTL → expiry → admin reprovision), `RateLimitServiceIT` (429 + Retry-After, no state
  change). Detox `rotation.e2e.js` steps 4–7 map 1:1.

### Scenario 3 — Draft save and resume → STATIC-VALIDATED / Detox NOT-RUN

- Implemented: `useDraft.ts` (autosave/manual save, resume with photo preview, idempotency key per
  intent), `OnboardingScreen.tsx`, P1 `PUT /api/v1/members/me/profile/draft` + P2
  `GET .../draft` (`MemberProfileController`), draft-nullable `MemberProfile`.
- Green cover: `OnboardingScreen.test.tsx` 19/19 (incl. validation-error/denial states),
  `MemberProfileContractTest` 23/23 (P1/P2 incl. `STATUS_LOCKED`). Detox `onboarding.e2e.js`
  scenario-3 block maps 1:1. ⚠️ Gap: `useDraft.ts` has 0% unit coverage (recorded in T061);
  resume logic is covered at component/contract level only.

### Scenario 4 — Invalid/oversized photo rejection → STATIC-VALIDATED / Detox NOT-RUN

- Implemented: `PhotoUpload.tsx` (type/size pre-checks, unchecked consent default,
  `testID="photo-preview"` on success), P3 `POST .../profile/photo` (`MemberMediaService`: MIME +
  raw-byte size checks 10 KB–5 MB, tenant-scoped keys, idempotent `photoId` replay, consent=true
  required per FR-123 — consent wiring verified present in component).
- Green cover: `MemberProfileContractTest` (413/415/422 with field lists, server-side rejection),
  `OnboardingScreen` suite, fixtures verified on disk (JPG 100 KB / oversized 5 MB / undersized
  5 KB / `.txt`). Detox `onboarding.e2e.js` photo-matrix block maps 1:1.

### Scenario 5 — Submit → `pending_verification` + status screen → STATIC-VALIDATED / Detox NOT-RUN

- Implemented: P4 `POST .../profile/submit` (server-authoritative validation, 409
  `PHONE_CONFLICT`/`EMAIL_CONFLICT` with "already exists" — global cross-church uniqueness),
  `StatusScreen.tsx` (wait guidance, 375 px), `GET /api/v1/members/me/verification/status` (V1).
- Green cover: `MemberProfileContractTest` (submit/missing-field list/409/`STATUS_LOCKED` on
  edit-while-pending), `MemberSubmitIdempotencyIT` (same `idempotencyKey` → one profile, no
  duplicate media), `StatusScreen.test.tsx` 10/10 (pending wait guidance, 375 px readability).

### Scenario 6 — Restricted-feature denial while pending → STATIC-VALIDATED / Detox NOT-RUN

- Implemented: V2 decision endpoint `POST /api/v1/members/me/verification/access`
  (`MemberRestrictedController`: `STATUS_GATED` for any non-`verified` incl. missing/unknown,
  fail-closed before business logic) + `useVerificationStatus` navigation gate (restricted routes
  only for `verified`).
- Green cover: `MemberVerificationContractTest` 30/30 (V2 `STATUS_GATED`), `StatusScreen` suite.
- ⚠️ Honest note: quickstart §8 curls literal paths (`/api/v1/contributions`,
  `/api/v1/members/directory` expecting 403). The implemented 019 design guards the restricted
  surface via the contract-V2 decision endpoint (contract §4, `feature` + `churchId`), not those
  literal GET paths (verified absent from `src/main`). The security intent (fail-closed denial, no
  leakage, audit) is what the contract suites assert. Recommend a quickstart erratum pointing the
  §8 curls at the V2 endpoint.

### Scenario 7 — Admin approve → `verified` + access → STATIC-VALIDATED / Detox NOT-RUN

- Implemented: `POST .../verification/approve` (V3, admin-only, `pending→verified`, one audit
  event), status screen `verified-access` testID present, church-scoped grants.
- Green cover: `MemberVerificationContractTest` (V3 + `ADMIN_ONLY` + `INVALID_TRANSITION`
  `verified→pending` rejected with status unchanged + exact-count audit assertions).
  Detox `verification.e2e.js` (chain order 6→8→7) maps 1:1.

### Scenario 8 — Reject with reason → correction → resubmit → STATIC-VALIDATED / Detox NOT-RUN

- Implemented: `POST .../verification/reject` (V4: reasonless → 422, status unchanged; reasoned →
  `rejected` + reasons/correction steps + audit), `POST .../me/verification/resubmit` (V5:
  `rejected→pending`, double-tap-safe idempotent), resubmit UI
  (`rejection-reasons`, `correction-steps`, `resubmit-button/loading` testIDs present).
- Green cover: `MemberVerificationContractTest` (V4/V5 incl. exact-count audit), 100%-style
  assertions live in the contract suite (reasons required, resubmit returns to pending).
  Detox `verification.e2e.js` scenario-8 block maps 1:1.

### Scenario 9 — Cross-church denial → STATIC-VALIDATED / Detox NOT-RUN

- Implemented: church-scope mismatch → `403 CROSS_CHURCH_DENIED` before status evaluation
  (`MemberRestrictedController`), status-derived scope from verified server-side claims
  (`JwtAuthFilter` + `SecurityStateFilter`), global phone/email uniqueness (duplicate in another
  church → 409 naming field, "already exists").
- Green cover: `MemberVerificationGateIT` 5/5 (cross-church denial, invalid-transition no-side-effect,
  cross-church duplicate 409), `MemberVerificationContractTest` (V2 `CROSS_CHURCH_DENIED`).
- ⚠️ Same literal-path note as scenario 6: quickstart §11 curls
  (`/api/v1/churches/<id>/members|contributions`) are illustrative probes; the enforced mechanism
  is the V2 `churchId`-mismatch denial, contract-asserted. Zero-disclosure property asserted by
  the gate IT.

## 4. Checklist roll-up

| # | Scenario | Static | Detox exec | Notes |
|---|---|---|---|---|
| 1 | First login → rotation | ✅ pass | ⛔ NOT-RUN | suites §1; spec `rotation.e2e.js` |
| 2 | 12-char rotation | ✅ pass | ⛔ NOT-RUN | incl. audit no-secret assertions |
| 3 | Draft save/resume | ✅ pass | ⛔ NOT-RUN | `useDraft` 0% unit cov (T061 backlog) |
| 4 | Photo rejection matrix | ✅ pass | ⛔ NOT-RUN | fixtures verified on disk |
| 5 | Submit → pending | ✅ pass | ⛔ NOT-RUN | idempotency IT green |
| 6 | Pending denial | ✅ pass | ⛔ NOT-RUN | literal curl paths need erratum (see §3) |
| 7 | Approve → verified | ✅ pass | ⛔ NOT-RUN | invalid-transition asserted |
| 8 | Reject → resubmit | ✅ pass | ⛔ NOT-RUN | exact-count audit asserted |
| 9 | Cross-church denial | ✅ pass | ⛔ NOT-RUN | literal curl paths need erratum (see §3) |

SC-001 (10-minute first-time completion on reference iPhone-simulator + Pixel-emulator profile):
⛔ NOT MEASURED — no devices available in this environment.

## 5. What closes T065

1. Provision fixtures per quickstart §2 on hardware/a CI runner with one iPhone simulator + one
   Android emulator (`ios.sim.debug`, `android.emu.debug`).
2. Run `rotation.e2e.js`, `onboarding.e2e.js`, `verification.e2e.js` on both targets; attach Detox
   reports under `specs/019-member-mobile-onboarding/`.
3. Measure and record the SC-001 end-to-end duration against the 10-minute bar.
4. Apply the §8/§11 quickstart erratum (point illustrative curls at the V2 decision endpoint).
5. Retain JUnit/JaCoCo/E2E/audit-row/log-scan evidence alongside this file (this followup retains
   the static half; live E2E + log-scan on the live stack remain for the device run).
