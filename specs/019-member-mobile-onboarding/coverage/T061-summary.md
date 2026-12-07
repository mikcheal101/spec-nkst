# T061 Coverage Verification Summary — ≥95% line + branch per required layer

- **Feature**: `019-member-mobile-onboarding` | **Task**: T061 | **Branch**: `019-member-mobile-onboarding`
- **Date**: 2026-12-07 ~18:26 WAT (reports regenerated same day: mobile 18:15, auth 18:19, api-service 18:25)
- **Bar**: SC-012 / constitution IV — ≥95% line AND branch per required layer. **No scope exclusions applied** in the slice math below.
- **Verdict**: ❌ **BAR NOT MET — T061 stays OPEN.** No production code changed and no tests added by this subagent (read-only analysis + test execution only; `src/main`, `src/mobile`, `src/test`, `tasks.md` untouched).

## 1. Commands executed (this verification)

```bash
# Mobile unit/component (src/mobile) — fresh run:
npm run test -- --coverage
# -> 6/6 suites, 57/57 tests pass; global thresholds FAIL (see §2)

# Backend auth (src/api/auth) — fresh run, offline first with online fallback:
./mvnw -o test -Dmaven.test.failure.ignore=true jacoco:report
# -> offline repo sufficient, BUILD SUCCESS; 591 tests, 4 failures (ignored, §3)

# Backend api-service (src/api/api-service) — fresh run:
./mvnw -o test -Dmaven.test.failure.ignore=true jacoco:report
# -> BUILD SUCCESS; 1010 tests, 0 failures (§4)

# Slice math: python3 xml parse of each fresh target/site/jacoco/jacoco.xml
# (main classes only; $-suffixed inner classes rolled into their outer class
# only where noted; DTO/builders with 0 executable lines excluded from gaps).

# E2E environment check (read-only):
xcrun simctl list devices available   # no simulators
which applesimutils detox             # not found; no Android SDK;
ls src/mobile/ios src/mobile/android  # absent (Expo managed, never prebuilt)
```

Regenerated raw reports: `src/mobile/coverage/coverage-final.json` + `lcov.info`,
`src/api/auth/target/site/jacoco/jacoco.xml`, `src/api/api-service/target/site/jacoco/jacoco.xml`.
CI retention: `.github/workflows/security.yml` (Backend verify job) uploads
`src/api/*/target/site/jacoco/` as CI artifacts; there is **no CI upload for mobile Jest coverage**
(web vitest coverage only), so this `specs/019-member-mobile-onboarding/coverage/` directory is the
retained mobile evidence.

## 2. Mobile layer — Jest + RNTL (`--coverage`), fresh

Functional: **6/6 suites, 57/57 tests pass** (up from 51 in the prior followup — sibling
workers added tests since; `useVerificationStatus` moved 0% → 57% lines, but `useDraft.ts`
was deleted and `types.ts`/`StatusScreen`/`useSignOut` regressed in % as sources grew).

Global vs 95% bar: **stmts 60.25% / branch 51.33% / funcs 65.38% / lines 62.08% → FAIL** (all four).

Per-file gaps (lines / branch; everything <95% on either metric fails):

| File | Lines | Branch | Note |
|---|---|---|---|
| `api/client.ts` | 100 | 75.86 | branch gap L90,103-105,110-164,171-175,192-198 |
| `api/types.ts` | 36.36 | 34.78 | L170-182,212-239 untested (source grew since followup) |
| `components/PhotoUpload.tsx` | 80.37 | 64.15 | 12 uncovered line ranges |
| `components/icons/*` (7 files + index) | 0 | 0 | entirely untested |
| `hooks/useRotationGuard.ts` | 57.14 | 50 | L43-45 |
| `hooks/useSignOut.ts` | 93.75 | 75 | L48 (regressed from 100% — source grew) |
| `hooks/useVerificationStatus.ts` | 57.14 | 33.33 | L94-113 (improved from 0%, still far) |
| `screens/ForcedRotationScreen.tsx` | 0 | 0 | L30-272, entirely untested |
| `screens/OnboardingScreen.tsx` | 84.31 | 76.47 | 11 uncovered ranges |
| `screens/SignInScreen.tsx` | 0 | 0 | L30-205, entirely untested |
| `screens/StatusScreen.tsx` | 90.9 | 92 | L63,76 (regressed from 100/95.45 — source grew) |
| `security/CredentialStore.ts` | 85 | 83.33 | L45,79,82 |
| `theme/tokens.ts` | 100 | 100 | ✅ only file passing both |

## 3. Backend layer — auth module (`test jacoco:report`, fresh)

Surefire: **591 run, 4 failures (ignored for report), 0 errors → BUILD SUCCESS** (offline `-o` worked).
The 4 failures are **not 019-scoped** and look order/state-dependent (shared rate-limiter budget
in one JVM run): `AuthContractIntegrationTest.rateLimit_signIn_returns429WithRetryAfter`
(expected 401, got 429) + 3× `AuthGovernanceIntegrationTest.setup→signIn` (expected 200, got 429).

019-scoped suites, all green (from surefire-reports): `MemberAuthContractTest` **23/23**,
`CredentialAuditSerializationTest` 3/3, `MemberTemporaryCredentialLifecycleIT` 5/5,
`RotationGateFilterIT` 2/2, `MemberRotationGateIT` 1/1, `RateLimitServiceIT` 6/6 → **40/40**.

019-slice JaCoCo (fresh `jacoco.xml`, main classes; `com.mikkytrionze.auth.user…` RateLimitService shown,
the `common…` namesake reported separately):

| Class | Line | Branch |
|---|---|---|
| FirstLoginController | 151/173 = 87.3% | 59/92 = 64.1% |
| InternalCredentialController | 65/65 = 100% | 46/48 = 95.8% |
| AuthServiceImpl | 115/116 = 99.1% | 46/51 = 90.2% |
| CredentialAuditService | 16/16 = 100% | 5/6 = 83.3% |
| CredentialLifecycleService | 107/109 = 98.2% | 46/52 = 88.5% |
| PasswordPolicyService | 79/83 = 95.2% | 60/66 = 90.9% |
| RateLimitService (user) | 32/36 = 88.9% | 8/10 = 80.0% |
| TemporaryCredentialService | 35/42 = 83.3% | 23/34 = 67.6% |
| UserGovernanceService (user) | 162/173 = 93.6% | 84/120 = 70.0% |
| AuthTokenFilter | 68/73 = 93.2% | 44/52 = 84.6% |
| SecurityStateFilter | 67/69 = 97.1% | 39/41 = 95.1% |
| **Aggregate (019 auth main classes)** | **897/955 = 93.9%** | **460/572 = 80.4%** |

**Auth 019 slice: line 93.9% / branch 80.4% → FAIL vs 95%.**
Note: the `auth/pom.xml` JaCoCo `check` excludes ~30 legacy classes (incl. the `common` RateLimitService
at 54.5%/50.0%, `AuthTokenFilter`, `UserGovernanceService`) — the enforced gate therefore says nothing
about the 019 slice; the numbers above apply no exclusions. Biggest branch gaps: FirstLoginController
(64.1%), TemporaryCredentialService (67.6%), UserGovernanceService (70.0%).

## 4. Backend layer — api-service module (`test jacoco:report`, fresh)

Surefire: **1010 run, 0 failures, 0 errors → BUILD SUCCESS**.
019-scoped suites, all green: `MemberProfileContractTest` **23/23**, `MemberVerificationContractTest`
**30/30**, `MemberOnboardingContractTest` **20/20**, `MemberVerificationGateIT` **5/5**,
`MemberSubmitIdempotencyIT` **1/1** → **79/79**.
(Scope caveat, unchanged: the api-service `check` `<includes>` cover only `search/**` + `dashboard/**`,
so the passing module gate says nothing about 019 coverage.)

019-slice JaCoCo (fresh `jacoco.xml`, main classes):

| Class | Line | Branch |
|---|---|---|
| MemberProfileController | 104/124 = 83.9% | 39/66 = 59.1% |
| MemberProfileControllerAdvice | 18/29 = 62.1% | 4/10 = 40.0% |
| MemberRestrictedController | 54/72 = 75.0% | 28/44 = 63.6% |
| MemberVerificationController | 92/100 = 92.0% | 29/44 = 65.9% |
| MemberProfileService | 378/487 = 77.6% | 252/414 = 60.9% |
| MemberMediaService | 90/133 = 67.7% | 59/150 = 39.3% |
| MemberVerificationService | 256/282 = 90.8% | 93/138 = 67.4% |
| MediaAsset | 12/21 = 57.1% | 14/30 = 46.7% |
| JwtAuthFilter (shared) | 58/69 = 84.1% | 32/46 = 69.6% |
| **Aggregate (019 api-service main classes)** | **1062/1317 = 80.6%** | **550/942 = 58.4%** |

**Api-service 019 slice: line 80.6% / branch 58.4% → FAIL vs 95%.**
Additionally, the wider `Member*`/`Verification*` net (same 019 feature area, outside the strict slice)
is also below bar and will need tests: `MemberServiceImpl` 89.8%/68.5%, `MemberEventOutbox`
84.0%/50.0%, `MemberCredentialReconciliationJob` 84.1%/88.9%, `MemberDeletedStrategy$1`
(anonymous, 3/3 lines missed), `MemberProfileService$CrossChurchException` (2/2 lines missed),
`MemberServiceImpl$1` (7/7 lines missed), `MemberOutboxDispatcher` 80.0%/50.0%,
`MemberEventPublisherImpl` 82.4% lines.

## 5. Layer verdict vs the 95% bar

| Required layer | Line | Branch | Verdict |
|---|---|---|---|
| Mobile unit/component (Jest global) | 62.08% | 51.33% | ❌ FAIL |
| Backend 019 auth slice | 93.9% | 80.4% | ❌ FAIL |
| Backend 019 api-service slice | 80.6% | 58.4% | ❌ FAIL |
| Contract suites (auth 40/40 incl. ITs; api-service 79/79) | pass functionally | n/a (suite-level) | ✅ functional only |
| Mobile E2E-component / cross-stack E2E (Detox: `onboarding`, `rotation`, `verification` specs exist) | NOT RUN | — | ⛔ NOT RUN (no iOS simulator, no applesimutils, no Android SDK, no prebuilt binaries) |

## 6. Gap closure statement

No gaps were closed by this subagent (read-only mandate; code/test edits forbidden). Closure is
**tests-only, no production changes, no scope exclusions**. Recommended tests-only backlog
(for the owning session; drift since the prior followup noted in §2–§4):

1. Mobile: render tests for `SignInScreen` + `ForcedRotationScreen` (all validation states),
   hook tests finishing `useVerificationStatus` + `useRotationGuard`, icon snapshot tests,
   `PhotoUpload` rejection-matrix, `client.ts`/`types.ts` branch tests, `CredentialStore` error paths.
2. Backend auth: branch tests for `TemporaryCredentialService` (67.6%), `UserGovernanceService`
   (70.0%), `FirstLoginController` (64.1%), `AuthTokenFilter` (84.6%); fix-or-quarantine the 4
   rate-limit `429` order-dependent failures (`AuthContractIntegrationTest`,
   `AuthGovernanceIntegrationTest`) — currently masked by `failure.ignore`, they still fail plain `verify`.
3. Backend api-service: branch tests for `MemberMediaService` (39.3%),
   `MemberProfileControllerAdvice` (40.0%), `MemberProfileService` (60.9%),
   `MemberRestrictedController` (63.6%), `MemberVerificationController/Service` (~66–67%),
   plus the wider-net classes listed in §4.
4. E2E: provision simulator/emulator + prebuild, then run the three Detox specs on both
   configurations with coverage/artifacts retained.
5. Re-run this exact evidence procedure after the above; T061 closes only when every row in §5
   reads ≥95% (line AND branch) with no exclusions.

## 7. Retention caveat (action for owning session)

This file lives at `specs/019-member-mobile-onboarding/coverage/T061-summary.md`, but the repo root
`.gitignore:16` ignores the `coverage/` pattern, so this evidence directory is currently
**git-ignored** (`git check-ignore` matches) and would neither commit nor upload. T061 requires
evidence "retained under `specs/019-member-mobile-onboarding/` and CI artifacts". Recommended fix
(owning session, one line, no source impact): append a negation to root `.gitignore`,
`!specs/019-member-mobile-onboarding/coverage/`, and verify `git status` shows the file as
untracked-visible. This subagent did not touch `.gitignore` (shared file, already dirty in the
working tree). Backend raw reports remain committable via the existing CI artifact upload
(`src/api/*/target/site/jacoco/` in `security.yml`); there is no CI upload for mobile Jest
coverage, so un-ignoring this directory is the only retention path for the mobile numbers in §2.
