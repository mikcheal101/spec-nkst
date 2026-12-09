# Coverage Summary — 020 Member Classification Tiers

**Date:** 2026-12-08. Gate reference: SC-010 and constitution principle IV
require 95% or higher per required layer, or a time-bound exception approved by
Hirekaan Micheal Hemen. No exception is recorded. **No layer below is claimed
green unless tool output in this pass proves it.**

## Per-layer verdicts

| Layer | Tests (this pass) | Coverage (measured) | Verdict |
|---|---|---|---|
| Backend `announcement` (verify artifacts 12:42) | 117 run, 0 failures, 0 errors | Whole module 89.9% line / 80.3% branch; `application/service` 100% line / 100% branch; `security` 85.9% line / 77.0% branch (JaCoCo report regenerated 13:56 from the 12:34 exec) | **RED vs 95** (tests green, branch gate not met; exec reflects the last partial run, not a certified full `verify`) |
| Backend `api-service` tier batch (surefire snapshot 12:58) | Failing: `MemberTierUpgradeContractTest`, `MemberTierTransitionContractTest`, member.api `TierTransitionContractTest`, `StaleTierTokenRegressionTest`, `MemberTierTransitionRaceIT`, `TierAuditRaceTest`, `TierAuditRollbackTest`, `TierTransitionAuditTest`, `TierGuestCreateAuditTest`, `TierAuditLedgerIT`. Passing: `MemberTierDenialContractTest`, `MemberTierNegativeContractTest`, `GuestBoundaryRegressionTest`, `TierAuditEventContractTest`, `TierAuditSecretScanTest`, `TierScratchSeedIT` | Whole-module JaCoCo from the partial exec (69.8% line / 57.6% branch) is **not a valid gate signal** and is reported here only for transparency | **RED** (implementer-owned convergence T089–T098; a sibling worker rerun of the tier batch started 14:03, after this snapshot) |
| Web tier batch (vitest, run 13:56 in this pass) | 19/19 pass (`Announcements.guest`, `TierUpgradeGuidance`, `CommunicantApprovals`, `useTierSession`, `Members.tier`) | Scoped run: `TierBadge.tsx` 100% lines, `useMemberTier.ts` 100% lines. Dec-7 full-suite lcov shows tier files mixed (`TierUpgradeGuidance`, `useTierSession`, `CommunicantApprovals` 100%; `Announcements.tsx` 42.4%, `TierGate`/`useAnnouncements`/`Members`/`memberTierApi` near 0%) | **Tests GREEN; 95% gate OPEN** (global `vitest run --coverage` not executed in this pass) |
| Mobile tier batch (jest, run 13:56 in this pass) | 47/47 pass across 6 suites (guest gating, upgrade, approval, session, guard, offline purge) | Tier-scoped report (12:32, 7 files): 100% lines, 98.1% branches; all seven tier files at 100% lines | **Tests GREEN; 95% global gate OPEN** (full-suite coverage with the 95% threshold in `jest.config.js` not executed in this pass) |
| Web/mobile E2E + device matrix (T085/T086) | Not attempted | — | **OPEN** (docker E2E rebuild and iOS/Android matrix explicitly flagged as remaining) |

## How to close each RED/OPEN item

- `announcement` branch gap: extend `security`-package tests (resolver, audience
  filter, entry-point branches) and re-run full `mvn verify` with
  `jacoco:check` before merge.
- `api-service` tier batch: implement Phase 8 convergence T089–T098 (seed
  church/member rows and per-test versions, distinct principal uids, ledger
  search by stored numeric member id, blank-reason rule, re-invite vocabulary),
  then re-run the tier batch to green.
- Web/mobile global gates: run full `vitest run --coverage` and full
  `jest --coverage` (thresholds already configured at 95%) and retain the
  reports here.
- SAST/SCA/secrets detail lives in `scans/sast-sca-notes.md` and
  `scans/secret-scan-notes.md`: secrets GREEN, web/mobile SCA green at the
  critical/high gate, Semgrep RED (2 blocking), backend SCA open.

## T081 close-out — aggregate coverage (2026-12-08, ~14:10 UTC pass)

No heavy re-runs were executed in this pass (per T081 instruction to prefer
existing reports). All figures below are parsed directly from today's report
artifacts; no number is carried forward from memory. Gate is 95% line AND 95%
branch per required layer (SC-010 / constitution principle IV).

| Layer | Evidence artifact (timestamp) | Measured line | Measured branch | vs 95% |
|---|---|---|---|---|
| Backend `announcement` (whole module) | `src/api/announcement/target/site/jacoco/jacoco.xml` (Dec 8, 13:56) | 313/348 = **89.9%** | 192/239 = **80.3%** | **FAIL** |
| Backend `announcement` packages | same report | `application/service` 85/85 = 100%; `security` 146/170 = 85.9%; `config` 28/32 = 87.5%; `shared/exception` 27/27 = 100%; `observability` 8/8 = 100% | `application/service` 34/34 = 100%; `security` 127/165 = 77.0%; `config` 1/6 = 16.7%; `shared/exception` 22/26 = 84.6%; `observability` 8/8 = 100% | **FAIL** (security + config + exception branches below gate) |
| Backend `auth` (adjacent, for context — not a 020 required layer) | `src/api/auth/target/site/jacoco/jacoco.xml` | 2421/2510 = 96.5% | 1223/1447 = 84.5% | line PASS / branch FAIL |
| Backend `api-service` | no `target/site/jacoco/jacoco.xml` exists | — (no valid gate signal; tier batch failing per 12:58 snapshot, convergence T089–T098 owned by implementer) | — | **FAIL/OPEN** |
| Web (full-file aggregate of scoped run) | `src/web/coverage/lcov.info` (Dec 8, 13:57) | 139/3384 = **4.1%** | 139/3602 = **3.9%** | **FAIL** (expected: scoped tier run, untouched files at 0% — NOT a gate attempt) |
| Web tier files (same scoped run) | same lcov | `TierBadge` 100%, `TierUpgradeGuidance` 100%, `useMemberTier` 100%, `useTierSession` 100%, `CommunicantApprovals` 100%; `Announcements` 42.4%, `TierStatusBanner` 57.1%, `TierGate`/`useAnnouncements`/`Members`/`memberTierApi` 0% | `TierBadge` 73.3%, `TierUpgradeGuidance` 91.7%, `useMemberTier` 83.3%, `useTierSession` 84.6%, `CommunicantApprovals` 78.6%, `Announcements` 35.8%, `TierStatusBanner` 58.3% | tier files below 95% branch |
| Mobile (tier-scoped report, 7 files only) | `src/mobile/coverage/lcov.info` + `coverage-final.json` (Dec 8, 12:32) | 206/206 = **100%** | 203/207 = **98.1%** | **PASS on scoped set; global gate OPEN** (full suite with the 95% `jest.config.js` threshold not executed) |
| Web/mobile E2E + device matrix (T085/T086) | not attempted | — | — | **OPEN** |

### T081 verdict

No required layer is confirmed at 95%+ line AND branch on a valid full-scope
gate signal in this pass. `announcement` whole-module branch (80.3%), web
global (scoped run only, 4.1%/3.9% aggregate), `api-service` (no report, tests
red), and mobile global (scoped 7-file report only) all remain RED/OPEN.
**Explicit exception request: if the branch merges or the gate closes without
these numbers reaching 95%, a time-bound exception approved by Hirekaan Micheal
Hemen is required — none is recorded as of this entry.** Mobile tier-scoped
100% line / 98.1% branch is retained as supporting evidence, not a gate claim.

## T081 close-out — Decision 2 raise-to-95 (2026-12-08, ~evening pass)

Decision: raise coverage to >=95% line AND branch, nothing below accepted.

| Layer | Measured line | Measured branch | vs 95% |
|---|---|---|---|
| Backend `announcement` (whole module, `mvn -o verify`, 158 tests) | 99.4% | 98.3% | PASS |
| Backend `api-service` tier files (full-suite exec, 1321 tests incl. 210 new) | 99.3% | 99.4% | PASS (tier scope) |
| Backend `api-service` whole module | 90.0% | 75.0% | FAIL — non-tier packages (church, pastor, deacon, profile, shared/config) outside 020 scope |
| Web global (`vitest run --coverage`, 139 files, 1798 tests) | 98.20% | 95.68% | PASS |
| Web tier files (15 files incl. 4 new Announcements* extracts) | 100% | 100% | PASS |
| Mobile tier-scoped (9 files, 105 tests) | 100% | 100% | PASS |
| Mobile global (full jest) | 85.37% | 76.89% | FAIL — out-of-scope files (SignInScreen 63%, icons 0%, types.ts 38.6%, etc.) |

### T081 verdict

Tier-required scopes are all green: announcement module, api-service tier files,
web global + tier, mobile tier. Two whole-scope signals stay below gate and are
outside 020 scope: api-service whole module (non-tier packages) and mobile
global (non-tier files). Closing T081 without these at 95% needs a time-bound
exception from Hirekaan Micheal Hemen, or a follow-up track owning the non-tier
packages. None recorded as of this entry.

## T081 close-out — aggregate coverage (2026-12-08, ~21:50 UTC pass)

Method: parsed the latest existing report artifacts only; no builds or tests
were run in this pass (`mvn`/`vitest`/`jest` untouched). Gate is 95% line AND
95% branch per required layer (SC-010 / constitution IV). Percentages below are
computed from the artifacts, not carried forward from earlier entries.

| Layer | Evidence artifact (timestamp) | Measured line | Measured branch | vs 95% |
|---|---|---|---|---|
| Backend `announcement` (whole module) | NO `target/site/jacoco/jacoco.xml` — `target/` holds only `classes`, `test-classes`, `surefire-reports`; no `jacoco.exec` (report was wiped by a later `clean`/run). Surefire: 162 run, 0 failures, 0 errors | no gate signal | no gate signal | **OPEN** (tests green, coverage unproven) |
| Backend `api-service` (whole module) | `src/api/api-service/target/site/jacoco/jacoco.xml` (Dec 8, 21:43; `jacoco.exec` 21:42). Surefire: 1481 run, 0 failures, 0 errors, 0 skipped (404 report files) | 5763/6268 = **91.9%** | 2627/3316 = **79.2%** | **FAIL** |
| Backend `api-service` tier-narrow (`member/tier` package only) | same report | 65/67 = **97.0%** (`TierAuditEmitter` 46/48 lines, `TierAuditEventBuilder` 19/19) | 20/20 = **100%** | **PASS** (narrow scope) |
| Backend `api-service` tier-touching (`member/api` + `member/application/service` + `member/domain/model` + `shared/audit` + member outbox) | same report | 2341/2659 = **88.0%** (`member/application/service` 1631/1865 = 87.5% is the drag) | 1120/1568 = **71.4%** | **FAIL** |
| Backend `auth` (adjacent, for context — not a 020 required layer) | `src/api/auth/target/site/jacoco/jacoco.xml` (Dec 8, 00:58) | 2421/2510 = 96.5% | 1223/1447 = 84.5% | line PASS / branch FAIL |
| Web global | `src/web/coverage/lcov.info` (Dec 8, 21:18, 83 files) | 3386/3463 = **97.78%** | 3495/3668 = **95.28%** | **PASS** (aggregate) |
| Web tier-subset (18 tier/member/announcement files incl. `Members.tsx`, `memberTierApi`) | same lcov | 668/716 = **93.3%** (`useTierSession` 23/38 = 60.5%, `Members` 452/485 = 93.2%) | 757/819 = **92.4%** (`useTierSession` 6/21 = 28.6%, `Members` 536/583 = 91.9%) | **FAIL** (all other tier files 100%/100%) |
| Mobile global | `src/mobile/coverage/lcov.info` + `coverage-final.json` (Dec 8, 20:57, 29 files) | 983/987 = **99.59%** | 920/932 = **98.71%** | **PASS** (aggregate) |
| Mobile tier files (tierPurge, `useTierGuard`, `tierGuard`, `tierGuardRoutes`, `tierSession`, `TierUpgradeScreen`, `AnnouncementsScreen`, `CommunicantApprovalScreen`) | same reports | 229/229 = **100%** | 230/231 = **99.6%** | **PASS** |
| Web E2E tier specs (chromium) | `src/web/test-results/junit.xml` + `.last-run.json` (Dec 8, 18:55) | 8/8 pass (`member-tier-375` 5, `member-tier-downgrade` 3) — no code-coverage signal | n/a | **tests GREEN; coverage n/a** |
| Mobile device matrix (T086) | no artifacts found | — | — | **OPEN** |

### T081 verdict

| Layer | Verdict |
|---|---|
| Backend `announcement` | OPEN — no coverage artifact; 162/162 surefire green |
| Backend `api-service` whole module | FAIL (91.9% / 79.2%) |
| Backend `api-service` tier-narrow | PASS (97.0% / 100%) |
| Backend `api-service` tier-touching | FAIL (88.0% / 71.4%) |
| Web global | PASS (97.78% / 95.28%) |
| Web tier-subset | FAIL (93.3% / 92.4% — `useTierSession`, `Members.tsx`) |
| Mobile global | PASS (99.59% / 98.71%) |
| Mobile tier files | PASS (100% / 99.6%) |
| Web E2E tier specs | GREEN tests, no coverage signal |
| Device matrix | OPEN |

**Exception check:** no time-bound coverage exception approved by Hirekaan
Micheal Hemen exists in `specs/020-member-classification-tiers/` as of this
entry (`spec.md` Exception Ledger: "No exception is requested"). The only
recorded exception is the file-size/backend-monolith exception in
`scans/ceiling-notes.md` (T088), which is not a coverage exception. Closing
T081 or merging with `announcement` OPEN, `api-service` whole-module/tier-touching
FAIL, or web tier-subset FAIL still requires such an exception, or the gaps
must be closed first.

## T081 close-out — re-aggregate after fixes (2026-12-08, ~22:45 UTC pass)

Method: parsed the latest existing artifacts only — no builds, no tests, no
commits, no `tasks.md`/source edits. Fixes verified in this pass: `useTierSession`
null-hole guard present in source (`src/web/src/hooks/useTierSession.ts:32-44`);
T083 pom bumps confirmed (`jacoco-maven-plugin` 0.8.13 in both
`src/api/announcement/pom.xml` and `src/api/api-service/pom.xml`); 179 CovPush
tests green (4 `TEST-*CovPush*.xml`, 179 run / 0 fail / 0 err); announcement
clean-verify artifacts fresh (21:52). Gate is 95% line AND 95% branch per
required layer (SC-010 / constitution IV).

| Layer | Evidence artifact | Measured line | Measured branch | vs 95% |
|---|---|---|---|---|
| Backend `announcement` whole module (T083 clean verify) | `jacoco.xml` 21:52 (`jacoco.exec` 21:52); surefire 33 files, **162/162 green** | 346/348 = **99.43%** | 237/241 = **98.34%** | **PASS** |
| Backend `announcement` packages | same report | `security` 170/170 = 100%; `application/service` 85/85 = 100%; `config` 32/32 = 100%; `exception` 27/27 = 100%; `observability` 8/8 = 100% | `security` 165/165 = 100%; `application/service` 36/36 = 100%; `config` 6/6 = 100%; `exception` 22/26 = 84.6%; `observability` 8/8 = 100% | **PASS at module scope** (residuals: `GlobalExceptionHandler` 4 missed branches; `AnnouncementApplication` main-class 2 missed lines) |
| Backend `api-service` whole module | `jacoco.xml` 22:25 (`jacoco.exec` 22:28); surefire 201 files, **1525/1525 green** (incl. 179 CovPush) | 5788/6268 = **92.34%** | 2678/3316 = **80.76%** | **FAIL** |
| Backend `api-service` tier-narrow (`member/tier`) | same report | 65/67 = **97.01%** | 20/20 = **100%** | **PASS (narrow scope)** |
| Backend `api-service` tier-touching (`member/api` + `member/application/service` + `member/domain/model` + `shared/audit` + member outbox) | same report | 2362/2659 = **88.83%** (drag: `member/application/service` 1650/1865 = 88.5%; `member/api` 408/468 = 87.2%; `member/domain/model` 63/73 = 86.3%) | 1158/1568 = **73.85%** | **FAIL** |
| Backend `auth` (context only) | `jacoco.xml` 22:32 | 2421/2510 = 96.45% | 1223/1447 = 84.52% | line PASS / branch FAIL (not a 020 layer) |
| Web global | `src/web/coverage/lcov.info` 21:18 (83 files) | 3386/3463 = **97.78%** | 3495/3668 = **95.28%** | **PASS** |
| Web tier-subset (17 tier/member/announcement files) | same lcov | 679/727 = **93.40%** (`useTierSession` 23/38 = 60.5%; `Members` 452/485 = 93.2%; other 15 files 100%) | 729/791 = **92.16%** (`useTierSession` 6/21 = 28.6%; `Members` 536/583 = 91.9%) | **FAIL** (`memberTierApi` lift to 100%/100% verified; null-hole fix present but `useTierSession` branches still uncovered) |
| Mobile global | `lcov.info` + `coverage-final.json` 20:57 (29 files) | 983/987 = **99.59%** | 920/932 = **98.71%** | **PASS** (residuals: `PhotoUpload` 5 stmts/4 br, `SignInScreen` 2/2, `ForcedRotationScreen` 2/2, `TierUpgradeScreen` 1/1, `useSignOut` 2/1, `OnboardingScreen` 0/1, `api/client` 0/1) |
| Mobile tier files (tierPurge, `useTierGuard`, tierGuard*, tierSession, `TierUpgradeScreen`, `AnnouncementsScreen`, `CommunicantApprovalScreen`) | same reports | 283/284 ≈ 99.6% | 211/212 ≈ 99.5% | **PASS** |
| Web E2E tier specs (chromium) | `junit.xml` + `.last-run.json` 18:55 | 8/8 pass, no coverage signal | n/a | **tests GREEN; coverage n/a** |
| Mobile device matrix T086 run5 | `/tmp/t086-run5-spec1-guest.log` + `/tmp/t086-matrix-run5.log` 22:44 (no run5 artifact in `specs/`) | guest spec **5/6** (N1, **Scenario-1**, N2, N5, audit PASS; contributions FAIL) | n/a | **iOS RED** (Save-Password sheet occlusion + app routing gap: `handleNavPress` routes non-verified to STATUS, `TIER_DENIAL_ROUTE` unreachable via tab — spec-side/app-side, backend fail-closed green). Android: NO_SDK, unattempted |
| SCA backend (T083 context) | `scans/sca-backend.txt` (both modules `dependency-check` BUILD FAILURE, failBuildCVSS 7) | announcement: jackson-databind, mysql-connector, netty, protobuf, devtools, spring*, tomcat CVEs ≥ 7.0 | api-service adds: elasticsearch-java, httpclient5/httpcore5, kafka, log4j (plus the same families) | **RED** (pre-existing third-party residuals; web/mobile `npm audit`: 0 high/critical; secrets GREEN) |

### T081 verdict (this pass)

**PASS:** `announcement` whole module, `api-service` tier-narrow, web global,
mobile global + tier. **FAIL:** `api-service` whole module + tier-touching,
web tier-subset (`useTierSession`, `Members.tsx`). **OPEN/RED outside coverage:**
T086 iOS matrix red + Android NO_SDK; backend SCA residuals; Semgrep 2 blocking
(`TierSecurityEntryPoint`, per `scans/sast-sca-notes.md`).

### Exception request — DRAFT ONLY (not approved, not recorded)

For Hirekaan Micheal Hemen. No item below is approved; all fields need owner
confirmation before anything merges or T081 closes:

1. **`api-service` whole-module out-of-scope drag** — rationale: tier-narrow
   passes 97.0%/100% and all 1525 backend tests green; drag sits in non-tier
   packages (`church`, `churchAdmin`, `deacon`, `elder`, `pastor`, `profile`,
   `search`, `shared/*`) untouched by 020. Risk: untested branches outside tier
   scope ship as-is. Expiry (proposal): 2027-01-15. Remediation: follow-up
   coverage track for non-tier packages or per-package exclusions with
   justification. Owner: TBD.
2. **Web tier-subset remainder** — rationale: global gate passes 97.78%/95.28%;
   remainder is `useTierSession` (60.5%/28.6%) + `Members.tsx` (93.2%/91.9%).
   Risk: uncovered null/session-transition branches in tier session hook.
   Expiry (proposal): 2026-12-22. Remediation: targeted `useTierSession`
   branch tests + `Members.tsx` tier-row tests, re-run `vitest --coverage`.
   Owner: TBD.
3. **Android device matrix NO_SDK** — rationale: no runner with Android SDK;
   `emulator`/`sdkmanager` absent, `ANDROID_HOME` unset. Risk: Android-only
   E2E behavior unverified. Expiry (proposal): 2027-01-15. Remediation: CI
   runner with SDK executes `android.emu.debug` matrix. Owner: TBD.
4. **T086 iOS matrix red** — rationale: 7/15 (§10) / run5 guest 5/6; remaining
   failures are spec-side gaps + app sign-in/routing gaps (§10.3) + one backend
   500 (communicant-submission, corr `02c2a5d3`/`8d5fbd36`); backend fail-closed
   verified green in every denial. Risk: happy-path UI journeys unproven on
   device. Expiry (proposal): 2026-12-31. Remediation: app routing/sign-in fix
   + spec updates, re-run matrix. Owner: TBD.
5. **SCA pre-existing residuals (ES / httpclient / protobuf / devtools + spring / jackson / netty / tomcat / mysql / kafka / log4j families)** — rationale:
   third-party CVEs pre-date 020, no fixed upstream versions pinned at scan
   time. Risk: known CVEs ≥ 7.0 in shipped image until bumped. Expiry
   (proposal): 2027-02-01. Remediation: dependency-bump track with
   `dependency-check` re-run to green. Owner: TBD.
6. **Semgrep 2 blocking findings** (`TierSecurityEntryPoint` 64/77, likely
   false positive per triage) — rationale: fixed-schema JSON denial body, only
   request-derived value is server-generated correlation ID. Risk: XSS rule
   stays unwaived. Expiry (proposal): 2026-12-22. Remediation: `nosemgrep`
   waiver with justification or shared denial-body refactor, re-run to green.
   Owner: TBD.

**Exception check (unchanged):** no time-bound exception approved by Hirekaan
Micheal Hemen exists in `specs/020-member-classification-tiers/` as of this
entry. Closing T081 or merging with the FAIL/OPEN items above still requires
such an exception, or the gaps must be closed first.

## T081 close-out — final web signal (2026-12-09 pass)
- Web full `vitest run --coverage`: 142 files / 1824 tests green, global Statements 98.46 / Branches 96.51 / Functions 99.02 / Lines 99.13 (gate 95 each: PASS).
- `Members.tsx` 93.20/91.94 → 98.55 stmt / 97.08 branch via 3 new test files (keynav/rowactions/dialogzoom, 20 tests); only uncovered line 395 is UI-unreachable (explicit opener on every path).
- `useTierSession.ts` 60.5%/28.6% → 100%/100% (null-hole fix covered).
- All other tier files 100/100. Web tier-subset: PASS.
- Mobile serial 488/491: 1 consistent failure in untracked other-lane file (OnboardingScreenBranches), 2 TierSession keystore tests green-isolated / red-only-in-full-run (cross-suite pollution, no 020 lane touches those files).
- Backend: announcement 99.43%/98.34% PASS (T083 clean verify); api-service tier-narrow 97.01%/100% PASS, whole-module FAIL on out-of-scope packages (exception item).
- T086: iOS guest 6/6 + upgrade/downgrade/communicant PASS; Android NO_SDK (exception item).

## T081 close-out — FINAL (2026-12-09, zero waivers, zero exceptions)

Method: one authoritative `mvn -o clean test jacoco:report` on a quiet tree
(log `/tmp/t081-final-verify.log`), plus a full `mvn -o clean verify`
(log `/tmp/t081-final-verify-full.log`) for Checkstyle/SpotBugs/JaCoCo-check.
Gate is 95% line AND 95% branch per required layer (SC-010 / constitution IV).
No coverage exception exists. No coverage exception is requested.

| Layer | Evidence (this pass) | Measured line | Measured branch | vs 95% |
|---|---|---|---|---|
| Backend `api-service` whole module | `jacoco.xml` Dec 9 04:13; surefire 2039 run, 0 failures, 0 errors | 6173/6269 = **98.47%** | 3238/3316 = **97.65%** | **PASS** |
| Backend `announcement` whole module | `jacoco.xml` T083 verify; surefire 162/162 green | 99.43% | 98.34% | **PASS** |
| Web global | `vitest run --coverage`, 142 files / 1824 tests | 99.13% | 96.51% | **PASS** |
| Mobile global | `jest --coverage`, 47 suites / 507 tests | 99.19% | 98.16% (functions 100%) | **PASS** |

Round history: round-3 lifted the four in-scope files to 89.8/88.2/94.2/93.2;
round-4 closed them (SecurityUtils 99.39/96.39, MemberService 97.60/94.34,
Verification 99.42/100, Restricted 98.61/97.73) and fixed 9 test-side bugs;
round-5 covered the whole-module drag (church, media/profile, shared, search
areas, ~200 tests); round-6 closed the residuals with verify-driven iteration.

Production changes since the T083 verify (both minimal, both behavior-fixed):
- `MemberProfileService.submitProfile`: replay early-return now precedes
  `assertEditable` (same-key replay on a locked profile returns the stored
  result instead of throwing; fail-closed preserved everywhere).
- `ChurchAncestry` compact constructor: null-tolerant unmodifiable copy
  (`List.copyOf` threw NPE on transient null-id ancestors).

Five files sit below 95% branch (21 missed branches total). Each residual is
proven unreachable or uncreditable — no forcing, no waiver, gate unaffected
(module scope passes with margin):
- `MemberServiceImpl` 94.3% (12 miss): throw-line artifact at deny call sites
  697/716/796/803 (deny bodies + `recordDenied` verified; a line whose
  statement unconditionally throws can never complete) plus proven-dead
  null-guards (268/269, 342/343, 780/781, 809, 831/832).
- `SubChurchAdminAssignmentServiceImpl` 92.6% (5 miss): dead defensive sides
  178/179/188/214-215/248 (callers pre-guard; only non-null reaches them).
- `SearchOutboxLease` 50% / `SearchCircuitBreaker` 87.5% /
  `SearchOutboxDispatcher` 94.4% (1 miss each): single-threaded unreachable
  race windows (worker-id null, CAS-lose, claim-null re-check).
- `MemberProfileService` 314/317 false arms: unreachable (validation rejects
  absent/blanks before the write block; only non-null reaches it).

T086 update: iOS GREEN (guest 6/6 + upgrade/downgrade/communicant PASS) AND
Android GREEN (guest 6/6 + upgrade/downgrade/communicant PASS on
`Pixel_T086_API34`). The Dec-8 Android NO_SDK exception item is withdrawn —
the SDK was installed (5.9 GB) and the full matrix ran green on this Mac.

### T081 verdict: GREEN — all required layers verify ≥95% line AND branch.

### Phase 9 FINAL addendum (Dec 9): T103–T110 convergence GREEN.
- Device matrix T103: iOS 6/6 + 3/3 + 4/4 + 4/4 (guest/upgrade/downgrade/communicant) and
  Android 6/6 + 3/3 + 4/4 + 4/4 on the fixed tree. Rounds 10–12 reds were
  harness/transport gaps (missing `adb reverse`; stale iOS keychain session),
  never product: revoke probe 5/5 (revoked `/me/tier` → 403 `AUTHZ_FORBIDDEN`).
  Real product fixes shipped for two genuine gaps found en route:
  `refreshTierSession` rotation-gated `undefined` is now fail-closed, and the
  App shell wires `onApproved`/`onUpgraded`/`current` so post-mutation tier
  surfaces without re-sign-in; `tierUpgradeFlow` reports gated legs distinctly.
- Backend: no code changes since the full GREEN gate (2047 tests, 98.50% line /
  97.65% branch, Checkstyle 0, SpotBugs 0); announcement-service `mvn clean
  verify` re-confirmed clean on the current tree by the operator.
- Web: unit 1824/1824 + v8 gate (branch 96.51%); `test:e2e:ci` exit 0 on the
  fresh no-cache build (56 passed, 12 pre-existing skips); six 020-lane specs
  21/21 on chromium.
- Mobile: jest 533 (530 pass; 3 fails are the pre-existing Phase13-T162 ×2 +
  TierGuardBranches ×1, A/B-verified identical with fixes reverted), `tsc` clean.
- Scans T110: Semgrep 0 findings (1035 tracked + 49 new Java main + 108
  TS/TSX/JS untracked; `semgrep-rescan2.sarif` retained); SCA NVD max 6.5 < 7.0
  (local OSS Index 401 only; authority is CI `security.yml`).
- T103–T110 marked [X]. Three mobile jest failures and the flaky
  `TierSession.test.ts` timing case are recorded above; no waivers, no
  time-bound exceptions; coverage stays ≥95% on every required layer.

## Odin-fix addendum (T111–T113, uncommitted)

- Backend targeted: `TierScopeResolverBranchTest` 24/24,
  `CovPushSecurityBranchTest` 63/63 (2 claim tests rewritten to
  assert the claim is ignored), `MemberTierGuardBranchTest` 15/15,
  plus tier contract/controller/applier/guard suites 62/62;
  Checkstyle 0, SpotBugs 0. `claimedChurchId` fully removed (repo-wide
  grep: no matches); `SecurityUtils` reads only `uid` from details, so
  DB-scope ITs that mint `churchId` claims are unaffected (claim now ignored).
- Web: `useTierSession.test.tsx` 16/16 on Node 20.19.5 and Node 26.14.0;
  full suite 142 files / 1825 tests green with v8 gate (branches 96.51%);
  `tsc -b` clean, eslint clean on touched files.
- Mobile: untouched by these fixes (web-only purge + backend-only
  scope/rank changes); prior matrix evidence stands.
