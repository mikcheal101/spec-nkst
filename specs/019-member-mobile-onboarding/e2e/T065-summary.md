# T065 Validation Summary — quickstart scenarios 1–9 (E2E evidence)

**Feature**: `019-member-mobile-onboarding` | **Task**: T065 | **Date (UTC)**: 2026-12-07
**Branch**: `019-member-mobile-onboarding` | **Scope**: read-only validation + this evidence file only
**Method**: static mapping (quickstart §§3–12 → automated suites) + fresh re-run of every
runnable suite. **No live Detox execution** — devices unavailable (§1). No `src/`, test, or
`tasks.md` edits made by this task.

**Verdict**: 9/9 scenarios STATIC-VALIDATED (implementation + contract/IT/component suites
green, re-confirmed today); live device E2E **NOT RUN** → live-execution half of T065 stays OPEN.

Related evidence (owned by sibling tasks, not duplicated here): `coverage-T061-followup.md`
(T061 coverage bar), `gates/` (T062 lint/typecheck/security gates), `quickstart-T065-followup.md`
(prior static validation pass — this file supersedes it with fresh 2026-12-07 runs).

## 1. Reality check — why live E2E is NOT RUN (verified today)

- `xcrun simctl list devices available` → runtimes `iOS 18.3 / 18.4 / 26.2` listed with
  **zero devices** under every runtime. Nothing to boot.
- `emulator -list-avds` → `command not found`; `adb` also absent. No Android target exists.
- Detox targets in `src/mobile/.detoxrc.js` (`ios.sim.debug` iPhone + `android.emu.debug`
  Pixel, matching the SC-001 reference profile) therefore cannot launch.
- `node --check` (run today, `src/mobile/`): `e2e/rotation.e2e.js`, `e2e/onboarding.e2e.js`,
  `e2e/verification.e2e.js`, `.detoxrc.js` → **4/4 SYNTAX OK**.
- Photo fixtures verified on disk today: `valid.jpg` 102400 B (100 KiB, valid path),
  `photo-oversized.jpg` 5243904 B (> 5 MiB → 413), `photo-undersized.jpg` 5120 B
  (< 10 KiB → 422), `not-an-image.txt` 103 B (→ 415). Names match the spec references.

## 2. Fresh runnable-suite runs (today, 2026-12-07)

| Suite | Command | Result |
|---|---|---|
| Auth contract (T022, QS 1–2) | `./mvnw -o -q test -Dtest='MemberAuthContractTest'` (`src/api/auth`) | **23/23 PASS** (`Tests run: 23, Failures: 0, Errors: 0`) |
| Verification contract (T049, QS 6–9) | `./mvnw -o -q test -Dtest='MemberVerificationContractTest,...'` (`src/api/api-service`) | **30/30 PASS** |
| Profile contract (T037, QS 3–5) | same run as above | **23/23 PASS** |
| Mobile Jest (QS 1–5 guards/screens) | `npx jest` (`src/mobile`) | **57/57 PASS, 6/6 suites** (growth vs 51 in prior followup — new tests landed since) |
| Detox E2E (`rotation`/`onboarding`/`verification`) | `detox test --configuration <ios.sim.debug\|android.emu.debug>` | **NOT RUN** — no devices (§1) |

JUnit evidence paths (fresh surefire reports from the runs above):
- `src/api/auth/target/surefire-reports/com.mikkytrionze.auth.contract.MemberAuthContractTest.txt`
- `src/api/api-service/target/surefire-reports/com.mikkytrionze.churchmanagement.contract.MemberVerificationContractTest.txt`
- `src/api/api-service/target/surefire-reports/com.mikkytrionze.churchmanagement.contract.MemberProfileContractTest.txt`

Prior full-module evidence (reused, not re-run here): auth 019 ITs 14/14
(`MemberTemporaryCredentialLifecycleIT` 5/5, `RotationGateFilterIT` 2/2,
`MemberRotationGateIT` 1/1, `RateLimitServiceIT` 6/6), api-service full `verify`
1010/1010 incl. `MemberVerificationGateIT` 5/5 and `MemberSubmitIdempotencyIT` 1/1 —
see `coverage-T061-followup.md` §§1–4 and `quickstart-T065-followup.md` §1.

## 3. Per-scenario disposition (quickstart §§3–11 → automated suite)

Legend: **STATIC-VALIDATED** = implementation trace + green contract/IT/component suite (today
or prior full-module evidence). **NOT-RUN** = live Detox on iOS simulator + Android emulator.

### Scenario 1 — First login lands on forced rotation (QS §3) → STATIC-VALIDATED / Detox NOT-RUN
- Impl: `SignInScreen.tsx`, `useRotationGuard.ts`, `AuthTokenFilter` + `SecurityStateFilter`
  (authoritative `403 ROTATION_REQUIRED`, fail-closed, audit, no state change), A1 sign-in.
- Green cover: `MemberAuthContractTest` 23/23 (today) — A1 success/`INVALID_CREDENTIALS`;
  `RotationGateFilterIT` 2/2 + `MemberRotationGateIT` 1/1 (bypass denial, refresh-keeps-gate);
  `useRotationGuard` 6 + `client` exact-code tests (in today's 57/57 Jest).
- Detox map: `rotation.e2e.js` blocks 1–3.

### Scenario 2 — 12-char rotation unlocks onboarding (QS §4) → STATIC-VALIDATED / Detox NOT-RUN
- Impl: `ForcedRotationScreen.tsx` (12-char upper/lower/digit/special, reuse + confirm),
  `PasswordPolicyService`, `TemporaryCredentialService` (7-day expiry, single-use),
  `CredentialLifecycleService` (single-winner, epoch bump), A2 change-password,
  `CredentialAuditService` (Jackson-only, no-secret assertions).
- Green cover: `MemberAuthContractTest` 23/23 (today) — A2 reuse/weak/valid;
  `MemberTemporaryCredentialLifecycleIT` 5/5 + `RateLimitServiceIT` 6/6 (429 + Retry-After).
- Detox map: `rotation.e2e.js` blocks 4–7.

### Scenario 3 — Draft save and resume (QS §5) → STATIC-VALIDATED / Detox NOT-RUN
- Impl: P1 `PUT …/profile/draft` + P2 `GET …/draft` (`MemberProfileController`,
  `MemberProfileService`), draft-nullable `MemberProfile`, `useDraft.ts`, `OnboardingScreen.tsx`.
- Green cover: `MemberProfileContractTest` 23/23 (today) — P1/P2 incl. `STATUS_LOCKED`;
  `OnboardingScreen.test.tsx` 19 (in today's 57/57 Jest).
- Caveat (unchanged): `useDraft.ts` has 0% unit coverage — owned by T061, not this task.
- Detox map: `onboarding.e2e.js` Scenario 3 block.

### Scenario 4 — Invalid/oversized photo rejection (QS §6) → STATIC-VALIDATED / Detox NOT-RUN
- Impl: `PhotoUpload.tsx` (type/size pre-checks, consent=true required per FR-123),
  P3 `POST …/profile/photo` (`MemberMediaService`: MIME + raw-byte 10 KB–5 MB checks,
  tenant-scoped keys, idempotent `photoId` replay).
- Green cover: `MemberProfileContractTest` 23/23 (today) — 413/415/422 with field lists;
  fixtures verified on disk today (§1).
- Detox map: `onboarding.e2e.js` Scenario 4 photo-matrix block.

### Scenario 5 — Submit → `pending_verification` + status screen (QS §7) → STATIC-VALIDATED / Detox NOT-RUN
- Impl: P4 `POST …/profile/submit` (server-authoritative validation, 409
  `PHONE_CONFLICT`/`EMAIL_CONFLICT` "already exists" — global cross-church uniqueness),
  `StatusScreen.tsx`, V1 status read.
- Green cover: `MemberProfileContractTest` 23/23 (today) — submit/missing-field list/409/
  `STATUS_LOCKED`; `MemberSubmitIdempotencyIT` 1/1 (same key → one profile, no duplicate
  media); `StatusScreen.test.tsx` 10/10 incl. 375 px readability (in today's 57/57 Jest).
- Detox map: `onboarding.e2e.js` Scenario 5 block.

### Scenario 6 — Restricted-feature denial while pending (QS §8) → STATIC-VALIDATED / Detox NOT-RUN
- Impl: V2 decision endpoint `POST …/verification/access` (`MemberRestrictedController`:
  `STATUS_GATED` for any non-`verified` incl. missing/unknown, fail-closed) +
  `useVerificationStatus` navigation gate. Nav testIDs `nav-contributions`,
  `nav-directory-restricted`, `nav-workflows-restricted` confirmed present in
  `src/mobile/App.tsx` (T077 landed — closes the gap flagged in `e2e-T048-T057-static-check.md` §5.1).
- Green cover: `MemberVerificationContractTest` 30/30 (today) — V2 `STATUS_GATED`.
- Note: QS §8 curls show literal product paths; the enforced 019 mechanism is the V2 decision
  endpoint (contract-asserted). Recommend a quickstart erratum pointing §8 curls at V2.
- Detox map: `verification.e2e.js` Scenario 6 block (nav loop + 3× direct-API 403).

### Scenario 7 — Admin approve → `verified` + access (QS §9) → STATIC-VALIDATED / Detox NOT-RUN
- Impl: `POST …/verification/approve` (V3, admin-only, pending→verified, one audit event),
  church-scoped grants, `verified-access` testID.
- Green cover: `MemberVerificationContractTest` 30/30 (today) — V3 + `ADMIN_ONLY` +
  `INVALID_TRANSITION` (verified→pending rejected, status unchanged) + exact-count audit.
- Detox map: `verification.e2e.js` Scenario 7 block (file order 6→8→7 is the one valid chain).

### Scenario 8 — Reject with reason → correction → resubmit (QS §10) → STATIC-VALIDATED / Detox NOT-RUN
- Impl: `POST …/verification/reject` (V4: reasonless → 422 unchanged; reasoned → `rejected` +
  reasons/steps + audit), `POST …/verification/resubmit` (V5: rejected→pending,
  double-tap-safe idempotent), resubmit UI testIDs present.
- Green cover: `MemberVerificationContractTest` 30/30 (today) — V4/V5 incl. exact-count audit
  (one event per transition).
- Detox map: `verification.e2e.js` Scenario 8 block.

### Scenario 9 — Cross-church denial (QS §11) → STATIC-VALIDATED / Detox NOT-RUN
- Impl: church-scope mismatch → `403 CROSS_CHURCH_DENIED` before status evaluation
  (`MemberRestrictedController`), scope from verified server-side claims,
  global phone/email uniqueness (cross-church duplicate → 409 naming field).
- Green cover: `MemberVerificationContractTest` 30/30 (today) — V2 `CROSS_CHURCH_DENIED`;
  `MemberVerificationGateIT` 5/5 (cross-church denial, invalid-transition no-side-effect,
  cross-church duplicate 409) + zero-disclosure assertions.
- Note: QS §11 curls are illustrative probes; the enforced mechanism is the V2
  `churchId`-mismatch denial. Same erratum recommendation as Scenario 6.
- Detox map: `verification.e2e.js` Scenario 9 block.

## 4. Checklist roll-up + SC-001

| # | Scenario | Static | Detox exec | Evidence |
|---|---|---|---|---|
| 1 | First login → rotation | ✅ | ⛔ NOT-RUN | Auth contract 23/23 (today); `rotation.e2e.js` |
| 2 | 12-char rotation | ✅ | ⛔ NOT-RUN | Auth contract 23/23 + lifecycle/rate-limit ITs; `rotation.e2e.js` |
| 3 | Draft save/resume | ✅ | ⛔ NOT-RUN | Profile contract 23/23 (today); `onboarding.e2e.js` |
| 4 | Photo rejection matrix | ✅ | ⛔ NOT-RUN | Profile contract 23/23 (today); fixtures §1; `onboarding.e2e.js` |
| 5 | Submit → pending | ✅ | ⛔ NOT-RUN | Profile contract 23/23 (today) + idempotency IT; `onboarding.e2e.js` |
| 6 | Pending denial | ✅ | ⛔ NOT-RUN | Verification contract 30/30 (today); `verification.e2e.js` |
| 7 | Approve → verified | ✅ | ⛔ NOT-RUN | Verification contract 30/30 (today); `verification.e2e.js` |
| 8 | Reject → resubmit | ✅ | ⛔ NOT-RUN | Verification contract 30/30 (today); `verification.e2e.js` |
| 9 | Cross-church denial | ✅ | ⛔ NOT-RUN | Verification contract 30/30 (today) + gate IT 5/5; `verification.e2e.js` |

**SC-001** (10-minute first-time completion on reference iPhone-simulator + Pixel-emulator
profile): ⛔ **NOT MEASURED** — no simulator devices and no Android emulator exist in this
environment (§1). Requires a runner with both Detox targets.

Audit-row / log-scan evidence: asserted at suite level (exact-count audit assertions in
`MemberVerificationContractTest` 30/30; no-secret serialization tests) — raw audit-row dumps
and live-stack log scans require the provisioned stack (§2 setup) and are deferred to the
device run alongside the Detox reports.

## 5. What closes the live half of T065

1. Provision fixtures per quickstart §2 on a runner with one iPhone simulator + one Pixel
   emulator (`ios.sim.debug`, `android.emu.debug`).
2. Run `rotation.e2e.js`, `onboarding.e2e.js`, `verification.e2e.js` on both targets; attach
   Detox reports under `specs/019-member-mobile-onboarding/`.
3. Measure and record the SC-001 end-to-end duration against the 10-minute bar.
4. Apply the §§8/11 quickstart erratum (point illustrative curls at the V2 decision endpoint).
5. Capture live audit-row dumps + credential-leak log scan from the live stack run.
