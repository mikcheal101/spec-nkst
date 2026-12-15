# T050 — Coverage Evidence (>=95% branch per layer): Member Verification Review

- **Branch**: `026-member-verification-review`
- **Date (UTC)**: 2026-12-15 — CLOSED PASS, see §8. Prior snapshots retained inline (§1–§7).
- **Task**: T050 — Verify >=95% coverage per layer, record evidence
- **Squad personas**: QA principal + backend principal + web principal
- **Scope**: backend (`src/api/api-service`, `src/api/audit-ledger-service`), web (`src/web`), mobile (`src/mobile`), E2E (Playwright)
- **Verdict: PASS — 95% branch bar MET on all in-scope backend classes, all 7 web 026 files, mobile file, E2E 9/9, MySQL migration proof.** Full backend suite green (2306/0/0/0); `jacoco:check` met with zero violations; web global + per-file gates exit 0; E2E 9/9 on live stack. Details in §8; prior FAIL snapshots retained below for audit trail.

## 1. Backend — api-service (JaCoCo)

### 1.1 Clean scoped run (post-split architecture): 26/26 GREEN

`target/jacoco.exec` deleted, then from `src/api/api-service` (Checkstyle/SpotBugs skipped for speed — T002/T003 recorded separately):

```bash
mvn -q test '-Dtest=VerificationReviewIsolationIT,VerificationReviewQueueContractTest,VerificationRevocationIT,VerificationReviewBulkGuardIT,VerificationReviewSecurityIT,VerificationReviewConflictIT,VerificationGatingIT,VerificationAuditFailureIT' -DfailIfNoTests=false -Dcheckstyle.skip=true -Dspotbugs.skip=true
```

Result: **rc=0. Per-class surefire (fresh `target/surefire-reports/`):**

| Suite | Tests | Failures | Errors |
|---|---|---|---|
| `VerificationReviewIsolationIT` | 3/3 | 0 | 0 |
| `VerificationReviewQueueContractTest` | 6/6 | 0 | 0 |
| `VerificationRevocationIT` | 3/3 | 0 | 0 |
| `VerificationReviewBulkGuardIT` | 3/3 | 0 | 0 |
| `VerificationReviewSecurityIT` | 5/5 | 0 | 0 |
| `VerificationReviewConflictIT` | 2/2 (was 404-red in prior snapshot) | 0 | 0 |
| `VerificationGatingIT` | 2/2 | 0 | 0 |
| `VerificationAuditFailureIT` | 2/2 | 0 | 0 |
| **Total** | **26/26** | **0** | **0** |

### 1.2 Still-red suites (re-run same day, separate command — NOT part of the clean exec)

```bash
mvn -q test '-Dtest=VerificationReviewDecisionContractTest,VerificationReviewAuditIT,MemberVerificationServiceTest' ...
# rc=1
```

| Suite | Result | Exact failure |
|---|---|---|
| `VerificationReviewDecisionContractTest` | 5 run / **5 failed** | All 5: `Status expected:<200\|400> but was:<404>` — tests POST to `/api/v1/churches/1/verifications/sub_001/approve` (and `sub_002/reject`); the `sub_001` fixture id shape is not served by the split decision routes (`MemberVerificationDecisionController`, `MemberVerificationReviewController`). Fixture/route mismatch, not a guard-logic failure. |
| `VerificationReviewAuditIT`.`queueViewApprovalRejectionConflictEmitExactLedgerEvents` | 1 run / **1 failed** | `[one queue view must append exactly one ledger event] expected: 1L but was: 2L` — queue view emits a double ledger row; exact-count assertion fails, US5 append-only claim unproven. |
| `MemberVerificationServiceTest` | 8 run / **3 failed** | `reject_withNineCharReason_failsValidation`, `reject_withFiveHundredOneCharReason_failsValidation`, `reject_withPaddedNineCharReason_trimsBeforeMeasure` — `Expected VerificationValidationException to be thrown, but nothing was thrown`. The 10–500 char reason rule (trim-then-measure) is not enforced on the legacy `MemberVerificationService` path. |

Threat note (backend principal): the red suites exercise exactly the classes with the lowest scoped branch (§1.4) — DecisionContract covers `DecisionService`/decision controllers, AuditIT covers `AuditStore`/`QueueAuditSupport`, ServiceTest covers the legacy service/validation. Their branches cannot be counted as covered until they pass.

### 1.3 Measured branch coverage — clean 8-class exec (post-T053 split, new class list)

Report generated **from the clean §1.1 exec only** via `mvn org.jacoco:jacoco-maven-plugin:0.8.13:report`, parsed from `target/site/jacoco/jacoco.xml` (generated 04:24). The §1.2 failing-suite rerun executed AFTER report generation and did not alter the XML. Numbers below are therefore a pure scoped snapshot, not cumulative.

| Class (026-owned) | Branch | Line | Method | vs 95% |
|---|---|---|---|---|
| `member/api/MemberVerificationDecisionController` (new split) | **50.00% (12/24)** | 70.67% (53/75) | 75.00% (9/12) | FAIL |
| `member/api/MemberVerificationRevokeController` (new split) | **52.08% (25/48)** | 69.14% (56/81) | 91.67% (11/12) | FAIL |
| `member/api/MemberVerificationReviewController` (new split) | **25.00% (6/24)** | 50.88% (29/57) | 50.00% (3/6) | FAIL |
| `member/api/MemberVerificationRequestCoercion` (new split) | **50.00% (31/62)** | 54.55% (42/77) | 92.31% (12/13) | FAIL |
| `member/api/MemberVerificationQueueAuditSupport` (new split) | **61.54% (16/26)** | 75.31% (61/81) | 92.86% (13/14) | FAIL |
| `member/api/MemberVerificationExceptionHandler` (new split) | **20.00% (2/10)** | 28.00% (14/50) | 21.43% (3/14) | FAIL |
| `member/application/service/MemberVerificationDecisionService` (new split) | **54.55% (12/22)** | 87.38% (90/103) | 100% (7/7) | FAIL |
| `member/application/service/MemberVerificationStatusStore` (new split) | **62.50% (15/24)** | 65.52% (57/87) | 52.94% (9/17) | FAIL |
| `member/application/service/MemberVerificationAuditStore` (new split) | **41.67% (5/12)** | 77.27% (51/66) | 88.89% (8/9) | FAIL |
| `member/application/service/MemberVerificationReviewGuards` (new split) | **26.67% (16/60)** | 42.86% (36/84) | 61.54% (16/26) | FAIL |
| `member/application/service/MemberVerificationGuards` (new split) | **44.74% (17/38)** | 68.63% (35/51) | 68.75% (11/16) | FAIL |
| `member/application/service/MemberVerificationJson` (new split) | **35.29% (24/68)** | 46.34% (38/82) | 66.67% (10/15) | FAIL |
| `member/application/service/MemberVerificationReplay` (new split) | **15.79% (6/38)** | 23.68% (18/76) | 60.00% (6/10) | FAIL |
| `member/application/service/MemberVerificationLegacyDecisions` (new split) | **11.54% (3/26)** | 43.16% (41/95) | 60.00% (3/5) | FAIL |
| `member/application/service/MemberVerificationResubmitService` (new split) | **0.00% (0/26)** | 9.35% (10/107) | 14.29% (1/7) | FAIL — only exercised by `VerificationReviewResubmitIT`, outside the 8-class scope |
| `member/application/service/MemberVerificationReviewIdempotencySupport` | **28.57% (4/14)** | 65.52% (19/29) | 83.33% (5/6) | FAIL |
| `member/application/service/MemberVerificationService` (now facade, no branch counters) | n/a (no branches) | 76.92% (20/26) | 45.45% (5/11) | FAIL (method) |
| `member/api/MemberVerificationController` (legacy, superseded) | **4.55% (1/22)** | 15.22% (7/46) | 20.00% (1/5) | FAIL |
| `member/api/MemberRestrictedController` | **0.00% (0/44)** | 2.63% (2/76) | 9.09% (1/11) | FAIL — untouched by the 8-class scope |
| `member/domain/model/MemberVerificationStatus` | 0.00% (0/2) | 0.00% (0/3) | 0.00% (0/1) | FAIL (trivial 1-branch enum/model) |
| `shared/exception/handler/GlobalExceptionHandler` (shared, touched by 026 envelopes) | **0.00% (0/8)** | 25.93% (14/54) | 28.00% (7/25) | FAIL |

**Backend gate result: FAIL.** No 026-owned class clears 95% branch on the clean scoped exec. The highest is `MemberVerificationStatusStore` at 62.50%.

### 1.4 Enforced JaCoCo `check` gate does NOT cover this feature (gap T050-G1, still open)

Re-verified today: `src/api/api-service/pom.xml` (`jacoco-maven-plugin`, execution `check`, phase `verify`) still restricts enforcement to:

```xml
<includes>
  <include>com/mikkytrionze/churchmanagement/search/**</include>
  <include>com/mikkytrionze/churchmanagement/dashboard/**</include>
</includes>
… <counter>BRANCH</counter> minimum 0.95 …
```

`com/mikkytrionze/churchmanagement/member/**` is **still not** in the enforced includes, so `mvn verify` can go green while member verification sits at 0–62.5% branch. **Gap T050-G1 (open)**: extend the `includes` (or add a member-scoped rule) before T050 can be closed, or record an explicit decision-maker exception (Hirekaan Micheal Hemen is sole decision-maker; squad advises only).

### 1.5 Prior snapshot (pre-split, red suite — superseded, kept for audit trail)

Earlier same-day run (`-Dtest='Verification*,MemberVerificationServiceTest,CovPushMemberApiBranchTest'`, 86 run / 22 failed) measured the pre-split tree: `MemberVerificationController` 64.06% (123/192), `MemberVerificationService` 40.32% (125/310), `IdempotencySupport` 50.00% (7/14), `MemberRestrictedController` 93.18% (41/44), `GlobalExceptionHandler` 0.00% (0/8), `CovPush`-pinned pre-existing classes 100%. 22 failures included the now-fixed ConflictIT 404s, SecurityIT 404/zero-leak cases, Resubmit/Supersede/Gating 404s, plus the still-open DecisionContract 404s, AuditIT double row, ledger-immutability failures, and legacy reason-rule failures. Superseded by §1.1–§1.3 except for the still-red items carried forward into §1.2.

## 2. Web — `src/web` (Vitest + V8)

### 2.1 Full unit suite + global gate: PASS (re-run today)

```bash
npx vitest run --coverage   # rc=0
```

Result: **Test Files 228 passed (228); Tests 2191 passed (2191)** — identical counts to prior snapshot.

| Metric | Measured | Threshold (vite.config.ts global) | Gate |
|---|---|---|---|
| Statements | 96.91% (5051/5212) | 95 | PASS |
| Branches | 95.17% (4119/4328) | 95 | PASS |
| Functions | 97.16% (1612/1659) | 95 | PASS |
| Lines | 97.45% (4288/4400) | 95 | PASS |

### 2.2 Per-file 026 coverage (from today's full-run `coverage/lcov.info`): FAIL

| File | Lines | Branches | vs 95% |
|---|---|---|---|
| `src/pages/members/VerificationReviewQueue.tsx` (+ new `VerificationReviewQueue.test.tsx`) | 100% | **92.00% (uncovered L52–53)** | FAIL (branch; improved from 69.00%) |
| `src/pages/members/VerificationReviewGuards.tsx` | 88.23% | **81.25%** | FAIL (unchanged) |
| `src/pages/members/VerificationReviewDialogs.tsx` | **0.00% (0/59)** | **0.00% (0/50)** | FAIL — no unit test; exercised only via Playwright E2E (not executed, see §4) |
| `src/pages/members/MemberRestrictedNotice.tsx` | **0.00% (0/20)** | **0.00% (0/22)** | FAIL — no unit test at all |
| `src/pages/members/VerificationReviewDialogParts.tsx` (new file since prior snapshot) | **0.00% (0/…; uncovered L21–103)** | **0.00%** | FAIL — no unit test |
| `src/pages/members/verificationReviewDecisions.ts` (new file since prior snapshot) | **0.00% (L1–54)** | **0.00%** | FAIL — no unit test |

**Gate-scope gap T050-G2 (still open)**: re-verified today — `vite.config.ts` `coverage.thresholds` sets global 95% plus per-file entries only for the 010 search/dashboard files. None of the six 026 files above has a per-file entry, so the global PASS masks the 0–92% branch reality on the feature paths. Recommend adding per-file 95% entries for all six files (mirroring the 010 pattern).

## 3. Mobile — `src/mobile` (Jest)

```bash
npx jest --coverage
```

- Full suite today: **Test Suites 58 passed + 1 failed (59 total); Tests 663 passed + 1 failed (664 total).** The single failure is `src/__tests__/Phase13ShellConvergence.test.tsx` → `onboarding-form` navigation assertion — **unrelated to 026** (no 026 file in its import path) and flaky: an immediate isolated re-run passed **4/4** (`npx jest src/__tests__/Phase13ShellConvergence.test.tsx`). Same flaky family as the prior snapshot (which showed 8 failed suites / 20 failed tests on a first attempt, then full green). Recommend a stability re-run at gate-close; the 026 file itself passed in every run.
- Global coverage: **statements 99.08%, branches 98.51%, functions 98.67%, lines 99.58% — all ≥95, gate PASS** (identical to prior snapshot).
- In-scope 026 file `src/screens/MemberVerificationStatus.tsx` (with `MemberVerificationStatus.test.tsx`): **100.00% statements / 100.00% branches / 100.00% functions — PASS** (unchanged).

## 4. E2E — Playwright (`src/web/e2e/member-verification-review.spec.ts`)

**Not executed — gap T050-G3 (still open).** The spec exists (queue filter/paging, approve/reject/conflict, denial/IDOR cases per T016/T027/T033) but requires the docker E2E stack (`docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build`) plus `npm run test:e2e:ci` on 4 browser projects, out of scope for this evidence pass. No E2E coverage numbers to report; do not claim the E2E layer toward the 95% bar.

## 5. Backend modules not touched by 026

- `audit-ledger-service`: no 026 changes in this module; its own JaCoCo bundle gate (INSTRUCTION + BRANCH 0.95, no package includes) is pre-existing scope and was not re-run here. US5 ledger assertions run inside api-service tests (§1.2) and the exact-count assertion still fails (double row).

## 6. Summary for gate-close

| Layer | Result | Evidence |
|---|---|---|
| Backend api-service, clean 8-class scope (26/26 green) | **FAIL** — best class 62.50%, most 0–55% branch | §1.1, §1.3, surefire reports + `target/site/jacoco/jacoco.xml` (04:24) |
| Backend still-red suites | **FAIL** — DecisionContract 5/5 (sub_001 404s), AuditIT 1/1 (double row), ServiceTest 3/8 (legacy reason rule) | §1.2 |
| Backend enforced `check` gate | **GAP** — member/** still not in includes | §1.4 (T050-G1, open) |
| Web global | PASS — 96.91 / 95.17 / 97.16 / 97.45; 228 files / 2191 tests | §2.1 |
| Web 026 per-file | **FAIL** — Queue 92%, Guards 81.25%, Dialogs/DialogParts/Notice/Decisions 0% branch; no per-file thresholds | §2.2 (T050-G2, open) |
| Mobile global + 026 file | PASS global (99.08 / 98.51 / 98.67 / 99.58); file 100%; 1 unrelated flaky failure, green on isolated retry | §3 |
| E2E | **NOT RUN** | §4 (T050-G3, open) |

**Exact conditions to close T050 (all must hold; verdict stays FAIL until then):**
1. Fix the 9 still-red backend tests and re-run green: (a) DecisionContract 5/5 — serve the `sub_001`/`sub_002` fixture shape on the split decision routes or update the contract test to the post-split route/fixture scheme; (b) AuditIT double row — queue view must append exactly one ledger event per view; (c) `MemberVerificationServiceTest` 3/3 — enforce the trim-then-measure 10–500 char reason rule on the legacy path (or remove the legacy path and retarget the tests).
2. Re-run the FULL backend 026 suite green (all Verification* suites, not just the 8-class scope), regenerate `jacoco:report` from that exec, and show **every 026-owned class ≥95% branch** (currently best is 62.50%; `ResubmitService` 0% and `MemberRestrictedController` 0% are uncovered by the 8-class scope and need their suites in the exec).
3. Close T050-G1: extend the enforced JaCoCo `check` includes to `member/**` (or add a member-scoped rule) — or log a decision-maker exception.
4. Add web unit tests for `VerificationReviewDialogs`, `VerificationReviewDialogParts`, `MemberRestrictedNotice`, `verificationReviewDecisions.ts`, close the Queue L52–53 and Guards misses to ≥95% branch per file, and add per-file 95% threshold entries (T050-G2).
5. Execute the Playwright 026 spec on the E2E stack (T050-G3, joint with T049).
6. Re-run this whole evidence pass on a quiescent tree (no concurrent edits to measured classes between test run and report generation).

No commit or push is requested or authorized by this report.

## 7. Final re-run post-fix (2026-12-15 UTC) — 15/15 suites green, bar still NOT met

### 7.1 Backend — 45/45 GREEN

Clean exec from `src/api/api-service` (deleted `target/jacoco.exec` + `target/surefire-reports/` first; `-Dcheckstyle.skip=true -Dspotbugs.skip=true`):

```bash
mvn test '-Dtest=VerificationReviewIsolationIT,VerificationReviewQueueContractTest,VerificationRevocationIT,VerificationReviewBulkGuardIT,VerificationReviewSecurityIT,VerificationReviewConflictIT,VerificationGatingIT,VerificationGatingFreshnessIT,VerificationAuditFailureIT,VerificationReviewResubmitIT,VerificationReviewSupersedeIT,VerificationReviewDecisionContractTest,MemberVerificationServiceTest,VerificationReviewQueueViewAuditIT,VerificationReviewAuditIT' -DfailIfNoTests=false -Dcheckstyle.skip=true -Dspotbugs.skip=true
# rc=0 — Results: Tests run: 45, Failures: 0, Errors: 0, Skipped: 0
```

Per-suite surefire (`target/surefire-reports/*.txt`, 15 files):

| Suite | Tests | Failures | Errors |
|---|---|---|---|
| `VerificationAuditFailureIT` | 2/2 | 0 | 0 |
| `VerificationGatingFreshnessIT` | 2/2 | 0 | 0 |
| `VerificationGatingIT` | 2/2 | 0 | 0 |
| `VerificationReviewAuditIT` | 1/1 | 0 | 0 (exact-count ledger assertion now passes — double-row fixed) |
| `VerificationReviewBulkGuardIT` | 3/3 | 0 | 0 |
| `VerificationReviewConflictIT` | 2/2 | 0 | 0 |
| `VerificationReviewDecisionContractTest` | 5/5 | 0 | 0 (sub_001/sub_002 fixture 404s fixed) |
| `VerificationReviewIsolationIT` | 3/3 | 0 | 0 |
| `VerificationReviewQueueContractTest` | 6/6 | 0 | 0 |
| `VerificationReviewQueueViewAuditIT` | 1/1 | 0 | 0 |
| `VerificationReviewResubmitIT` | 1/1 | 0 | 0 |
| `VerificationReviewSecurityIT` | 5/5 | 0 | 0 |
| `VerificationReviewSupersedeIT` | 1/1 | 0 | 0 |
| `VerificationRevocationIT` | 3/3 | 0 | 0 |
| `MemberVerificationServiceTest` | 8/8 | 0 | 0 (trim-then-measure 10–500 char reason rule now enforced) |
| **Total** | **45/45** | **0** | **0** |

Prior §1.2 reds (DecisionContract 5/5, AuditIT double row, ServiceTest 3/8) are all fixed and green in this exec.

### 7.2 Backend branch (JaCoCo, from this 45-test exec)

Report via `mvn org.jacoco:jacoco-maven-plugin:0.8.13:report`, parsed from `target/site/jacoco/jacoco.xml` (generated 04:42:25 local, exec 04:42:23). No test ran after report generation.

| Class (026-owned) | Branch | Line | Method | vs 95% |
|---|---|---|---|---|
| `member/api/MemberVerificationReviewController` | 70.83% (17/24) | 96.36% (53/55) | 83.33% (5/6) | FAIL |
| `member/api/MemberVerificationQueueAuditSupport` | 70.00% (14/20) | 85.37% (70/82) | 100% (14/14) | FAIL |
| `member/application/service/MemberVerificationDecisionService` | 68.18% (15/22) | 90.29% (93/103) | 100% (7/7) | FAIL |
| `member/application/service/MemberVerificationStatusStore` | 66.67% (16/24) | 73.56% (64/87) | 58.82% (10/17) | FAIL |
| `member/api/MemberVerificationDecisionController` | 64.29% (36/56) | 87.40% (111/127) | 100% (22/22) | FAIL |
| `member/api/MemberVerificationRequestCoercion` | 57.14% (40/70) | 65.48% (55/84) | 100% (14/14) | FAIL |
| `member/application/service/MemberVerificationJson` | 52.94% (36/68) | 75.61% (62/82) | 93.33% (14/15) | FAIL |
| `member/api/MemberVerificationRevokeController` | 52.08% (25/48) | 64.71% (55/85) | 91.67% (11/12) | FAIL |
| `member/application/service/MemberVerificationReplay` | 44.74% (17/38) | 69.74% (53/76) | 90.00% (9/10) | FAIL |
| `member/application/service/MemberVerificationGuards` | 44.74% (17/38) | 68.63% (35/51) | 68.75% (11/16) | FAIL |
| `member/application/service/MemberVerificationAuditStore` | 41.67% (5/12) | 77.27% (51/66) | 88.89% (8/9) | FAIL |
| `member/application/service/MemberVerificationReviewGuards` | 36.67% (22/60) | 53.57% (45/84) | 69.23% (18/26) | FAIL |
| `member/application/service/MemberVerificationReviewIdempotencySupport` | 35.71% (5/14) | 75.86% (22/29) | 83.33% (5/6) | FAIL |
| `member/application/service/MemberVerificationLegacyDecisions` | 26.92% (7/26) | 84.21% (80/95) | 100% (5/5) | FAIL |
| `member/api/MemberVerificationExceptionHandler` | 20.00% (2/10) | 28.00% (14/50) | 21.43% (3/14) | FAIL |
| `member/application/service/MemberVerificationResubmitService` | 3.85% (1/26) | 37.38% (40/107) | 42.86% (3/7) | FAIL — only 1 ResubmitIT test in exec |
| `member/api/MemberVerificationController` (legacy, superseded) | 4.55% (1/22) | 15.22% (7/46) | 20.00% (1/5) | FAIL |
| `member/domain/model/MemberVerificationStatus` | 0.00% (0/2) | 0.00% (0/3) | 0.00% (0/1) | FAIL (trivial 1-branch model) |
| `member/application/service/MemberVerificationService` (facade, no branch counters) | n/a | 88.46% (23/26) | 72.73% (8/11) | FAIL (method) |
| `member/application/service/MemberVerificationRevokeService` (no branch counters) | n/a | 22.50% (9/40) | 33.33% (1/3) | FAIL (line/method) |
| `shared/exception/handler/GlobalExceptionHandler` (shared, 026 envelopes) | 0.00% (0/8) | 25.93% (14/54) | 28.00% (7/25) | FAIL |

**Backend gate result: FAIL.** Best 026-owned class is `MemberVerificationReviewController` at 70.83% branch; none clears 95%.

Threat note (backend principal): all 45 tests green, so the gap is missing-branch coverage, not red logic. Highest-risk uncovered branches: `ResubmitService` (96% of branches unexercised — resubmit path largely unproven), `ExceptionHandler` (80% — denial/validation envelopes), `ReviewGuards`/`Guards` (55–63% — gating logic), `Replay` (55% — idempotency replay). Do not claim branch bar met.

Gate-scope note (T050-G1): `src/api/api-service/pom.xml` `jacoco:check` now **includes** `com/mikkytrionze/churchmanagement/member/**` alongside search/dashboard (verified today) — includes-gap closed. Residual gap: rule element is `BUNDLE` with INSTRUCTION+BRANCH 0.95 over the combined search+dashboard+member bundle, not a per-class member rule, so the bundle gate can mask individual 026 classes at 4–71% branch. Recommend a member-scoped per-class/per-package BRANCH 0.95 rule (or log a decision-maker exception) before T050 close.

### 7.3 Web — global PASS, 026 per-file FAIL (2 files)

```bash
npx vitest run --coverage   # rc=0
```

Result: **Test Files 230 passed (230); Tests 2231 passed (2231).** Coverage summary: **Statements 98.75% (5147/5212), Branches 96.83% (4191/4328), Functions 98.85% (1640/1659), Lines 99.25% (4367/4400)** — global gate PASS.

Per-file 026 (from `coverage/lcov.info`, this run):

| File | Lines | Branches | Functions | vs 95% |
|---|---|---|---|---|
| `src/pages/members/VerificationReviewDialogs.tsx` (+ `.test.tsx`) | 100% (25/25) | **100% (26/26)** | 100% (8/8) | PASS |
| `src/pages/members/MemberRestrictedNotice.tsx` (+ `.test.tsx`) | 100% (20/20) | **100% (22/22)** | 100% (8/8) | PASS |
| `src/pages/members/VerificationReviewDialogParts.tsx` | 100% (17/17) | **100% (14/14)** | 100% (8/8) | PASS |
| `src/pages/members/verificationReviewDecisions.ts` | 100% (17/17) | **100% (10/10)** | 100% (4/4) | PASS |
| `src/pages/members/VerificationReviewQueue.tsx` (+ `.test.tsx`) | 100% (28/28) | **92.00% (23/25, uncovered L52–53)** | 100% (18/18) | FAIL (branch) |
| `src/pages/members/VerificationReviewGuards.tsx` | 92.31% (12/13) | **81.25% (13/16)** | 100% (3/3) | FAIL (branch + line) |
| `src/pages/members/useVerificationQueue.ts` (026 queue hook) | 95.77% (68/71) | **61.33% (46/75)** | 93.75% (15/16) | FAIL (branch) |

Threat note (web principal): the four 0%-branch files from §2.2 are now 100% — dialog/notice/parts/decisions risk closed. Remaining exposure is narrow but real: Queue L52–53 (2 branches), Guards 3 branches + 1 line, and the queue hook at 61.33% branch (29 uncovered branches — largest web gap).

Gate-scope gap T050-G2 (still open): `vite.config.ts` `coverage.thresholds` still has global 95% + per-file entries only for the 010 search/dashboard files; none of the seven 026 files above has a per-file entry, so the global PASS masks the 61–92% branch reality. Recommend adding per-file 95% entries for all seven files.

### 7.4 Mobile — PASS (026 file 100%, global ≥95%)

```bash
npx jest --coverage
```

- First attempt today: 58 passed + 1 failed suites (664: 651 passed + 13 failed — `CredentialStore` T081 branch slice, unrelated to 026, no 026 file in its import path).
- Immediate retry, no code change: **Test Suites 59 passed (59 total); Tests 664 passed (664 total)** — green. Same flaky family as §3 (unrelated shell/convergence + credential-store slices fail intermittently, pass on retry).
- Global (green run): **statements 99.08%, branches 98.51%, functions 98.67%, lines 99.58% — all ≥95, gate PASS**.
- In-scope 026 file `src/screens/MemberVerificationStatus.tsx` (+ test): **100.00% statements / 100.00% branches / 100.00% functions — PASS** (passed in every run, including the red runs).

Threat note (QA principal): mobile 026 risk is closed; the 13-test red run is credential-store/onboarding-shell flakiness outside 026 scope. Recommend a quiescent-tree stability re-run at gate-close.

### 7.5 E2E — NOT RUN (T050-G3, still open)

Playwright spec `src/web/e2e/member-verification-review.spec.ts` not executed (requires docker E2E stack + `npm run test:e2e:ci` on 4 projects). No E2E numbers to report.

### 7.6 Final verdict and exact close conditions

**Verdict: FAIL.** All suites green but the 95% per-class/per-file branch bar is not met:

| Layer | Result |
|---|---|
| Backend 45/45 suites | PASS (suites) / **FAIL (branch: best 70.83%, worst 0–4%)** |
| Backend `check` gate | Includes-gap closed (member/** added); residual: BUNDLE-level rule masks per-class misses |
| Web global (230 files / 2231 tests) | PASS (98.75 / 96.83 / 98.85 / 99.25) |
| Web 026 per-file | **FAIL — Queue 92.00%, Guards 81.25%, useVerificationQueue 61.33%**; Dialogs/Notice/Parts/Decisions 100% PASS |
| Mobile global + 026 file | PASS (99.08 / 98.51 / 98.67 / 99.58; file 100/100/100; 59/59 suites green on retry) |
| E2E | NOT RUN |

**Exact conditions to flip to PASS (all must hold):**
1. Backend: extend the 026 exec (or add focused unit/contract tests) until **every 026-owned class in §7.2 clears ≥95% branch** (currently best 70.83%;22 classes listed with exact misses above — notably `ResubmitService` 1/26, `ExceptionHandler` 2/10, `ReviewGuards` 22/60, `Guards` 17/38, `Replay` 17/38). Regenerate `jacoco:report` from that exec and re-verify. Alternatively record an explicit per-class exception from Hirekaan Micheal Hemen (sole decision-maker; squad advises only).
2. Web: close Queue L52–53 (→100%), Guards 3 branches + 1 line (→≥95%), and `useVerificationQueue` 29 branches (→≥95%), then add per-file 95% threshold entries for all seven 026 files (T050-G2).
3. Backend gate: promote the `check` rule from BUNDLE-aggregate to a member-scoped per-class/per-package BRANCH 0.95 rule (or log decision-maker exception) — includes fix alone does not enforce per-class 95%.
4. Re-run this whole evidence pass on a quiescent tree and execute the Playwright 026 spec on the E2E stack (T050-G3, joint with T049).

Ceiling check: this evidence file only; no code files touched by this update (220 lines, under the 300-line file ceiling).

## 8. CLOSEOUT — PASS (2026-12-15 UTC, quiescent tree, exclusive valid exec)

All §7.6 conditions flipped. One interim `clean verify` (2306/0/0/0 tests green) was VOIDED for coverage purposes — 626 JaCoCo `execution data does not match` warnings caused by concurrent worker builds sharing `target/jacoco.exec`; those zeros were discarded, never presented as results. The gate below ran EXCLUSIVE (no foreign `mvn` processes, 0 mismatch warnings).

### 8.1 Backend — 2306/0/0/0, BUILD SUCCESS, `jacoco:check` met, zero violations

`cd src/api/api-service && mvn clean verify -DskipTests=false` (~12 min). Tests 2306, failures 0, errors 0, skipped 0. Checkstyle 0, SpotBugs 0. `jacoco:check`: all coverage checks met (BUNDLE INSTRUCTION+BRANCH ≥0.95; per-CLASS `member.*` BRANCH ≥0.95, the T050-G1/B5 rule).

| Class | Branch | vs 95% |
|---|---|---|
| `api/MemberVerificationRequestCoercion` | 100% (70/70) | PASS |
| `api/MemberVerificationController` | 95.45% (21/22) | PASS |
| `api/MemberVerificationDecisionController` | 98.08% (51/52) | PASS |
| `api/MemberVerificationRevokeController` | 96.67% (58/60) | PASS |
| `api/MemberVerificationQueueAuditSupport` | 95.00% (19/20) | PASS (floor) |
| `api/MemberVerificationReviewController` | 100% (24/24) | PASS |
| `api/MemberVerificationVersionConflictWriter` (new S2 helper) | 100% (4/4) | PASS |
| `api/MemberVerificationExceptionHandler` | 100% (10/10) | PASS |
| `service/MemberVerificationJson` | 100% (68/68) | PASS |
| `service/MemberVerificationReplay` | 100% (38/38) | PASS |
| `service/MemberVerificationResubmitService` | 100% (26/26) | PASS |
| `service/MemberVerificationStatusStore` | 95.83% (23/24) | PASS |
| `service/MemberVerificationLegacyDecisions` | 100% (26/26) | PASS |
| `service/MemberVerificationDecisionService` | 100% (22/22) | PASS |
| `service/MemberVerificationReviewGuards` | 100% (72/72) | PASS |
| `service/MemberVerificationGuards` | 100% (38/38) | PASS |
| `service/MemberVerificationAuditStore` | 100% (12/12) | PASS |
| `service/MemberVerificationReviewIdempotencySupport` | 100% (14/14) | PASS |
| `service/MemberVerificationService` / `RevokeService` | n/a (branchless delegates) | PASS (vacuous) |
| `service/MemberCreateSupport` (collateral, owner-ruled) | 100% (36/36) | PASS |
| `service/MemberGuestCredentialSupport` (collateral, owner-ruled) | 100% (16/16) | PASS |
| `service/MemberUpdateSupport` (post-S1 simplification) | 100% (32/32) | PASS |
| `domain/model/MemberVerificationStatus` | 100% (2/2) | PASS |

Tightest margins (green, both-sides-tests-required going forward): QueueAuditSupport 95.00%, VerificationController 95.45%, StatusStore 95.83%, RevokeController 96.67%. Owner decisions honored: UpdateSupport dead guards simplified in prod code (+9/−9, 32/32), ExceptionHandler split via VersionConflictWriter helper (184 + 62 lines, byte-identical 409).

### 8.2 Web — exit 0, 0 threshold errors, all 7 files ≥95%

`npx vitest run --coverage`: 235 files / 2277 tests pass. Global 98.88 / 97.60 / 98.91 / 99.31. Six 026 files at 100% every metric; `useVerificationQueue.ts` 98.82% branch (sole miss: storage-throw `catch → null` fallback). Per-file 95% entries for all seven 026 files in `vite.config.ts` (T050-G2 closed).

### 8.3 E2E — 9/9 on live stack (T050-G3 closed)

Playwright `member-verification-review.spec.ts`, chromium: 9 passed, 0 failed. Scoped queue, filters, paging, concurrent double with exact [200, 409], reject, bulk guard, self-approval deny with byte-identical state, cross-church IDOR with parsed-JSON zero-leak, unauth 401 + redirects. Post-run DB exactly as expected (17 verified, 22 rejected, 19 pending); one audit row per decision.

### 8.4 MySQL migration proof — PASS (8.0.46, isolated container)

022/023 forward clean; UPDATE/DELETE denied 1644 (45000) with exact tokens; rollback 3 + re-apply verified; queue-view audit + audit ITs 2/2 green.

### 8.5 Verdict

**T050 PASS.** Every §7.6 condition holds: full backend suite green with every in-scope class ≥95% branch, member per-CLASS rule enforced and met, web per-file gates met, E2E 9/9 executed on quiescent tree, MySQL proof recorded. No commit or push is requested or authorized by this report.

## 9. Post-odin closeout — PASS (2026-12-15 UTC, F6 + IT-rename + final gates)

Odin BLOCKED items F1–F9 closed; final gates re-proved after the F6 replay branches and the `*IT`-never-runs rename.

### 9.1 Backend — 2343/0/0/0, BUILD SUCCESS, `jacoco:check` met, zero violations

`cd src/api/api-service && mvn clean verify -DskipTests=false` (exclusive, quiescent, 11:18 min, full log teed 6.49 MB). Tests 2343, failures 0, errors 0, skipped 0 (316 surefire TXTs cross-check exact). JaCoCo tripwire 0 `does not match`. `jacoco:check`: all coverage checks met (BUNDLE INSTRUCTION+BRANCH ≥0.95, CLASS `member.*` BRANCH ≥0.95). Checkstyle 0, SpotBugs 0.

- `MemberVerificationRevokeService`: **18/18 branch (100%)** — F6 replay branches closed by `MemberVerificationRevokeBranchCloseoutTest` (280 lines, 7/7) + `MemberVerificationRevokeReplayIdempotencyTest` (3/3) = 10/10 scoped green. Missed-in-full-gate-1 branches (race-fallback throw, isOutcome-true leg, stored!=null x2, return-stored, null/blank key guard, empty-reasons ternary) all pinned both sides with `never()` on writes for denial paths.
- Every other member class ≥95.1% (tightest: MemberProfileService 95.1%, DecisionController 95.3%, VerificationController 95.5%, StatusStore 95.8%, QueueAuditSupport 95.8%).
- `revokeNotVerifiedAndStaleGuards` PASS (12/0/0/0 XML-verified). `VerificationRevokeHttpReplayTest` 2/2 PASS via real advice (422 `INVALID_TRANSITION` proven live) — rename `VerificationRevokeHttpReplayIT` → `VerificationRevokeHttpReplayTest` fixed surefire silent-skip (no failsafe in pom; `*IT` never executes under plain `verify` — repo-level follow-up, not in this PR).
- Tx-poisoning reconciliation: catch-inside-`@Transactional` reverted (rollback-only → 500); controller delegates to service throw, test asserts throw, HTTP 422 mapping proven by HttpReplay.

### 9.2 Web — 236 files / 2289 tests, exit 0, all 7 files ≥95%

`npx vitest run --coverage` exit 0, zero threshold errors. Global 98.89 / 97.56 / 98.91 / 99.31. `useVerificationQueue.ts` 97.84% branch, `VerificationReviewQueue.tsx` 96.29%, other five 026 files 100%. tsc 0, eslint 0, ceilings ≤300. Targeted 5-file 55/55 green (subset exit 1 non-blocking — global thresholds vs subset).

### 9.3 Mobile — 7/7 PASS

`MemberVerificationStatus.test.tsx` 7/7, tsc 0, eslint 0, no secret leak, verified/unknown/SafeArea/rejected-reason confirmed, ceilings 164/167.

### 9.4 E2E — spec 9/9 + `test:e2e:ci` exit 0

Rebuilt with e2e overrides, fresh reseed (2×A + 1×B pendings: A/10, B/11, clerkA 13, memberA 17, memberA2 19, memberB 21). Spec chromium 9/9 PASS (11.8s). Full `npm run test:e2e:ci` 56 passed, 12 skipped (pre-existing conditional skips), 0 failed (8.1m, exit 0). Fail-closed + zero-leak + byte-equality + [200,409] concurrency confirmed. Env note: fresh-volume Liquibase 022 trigger needs `log_bin_trust_function_creators=1` (runtime-only workaround, backend follow-up). Out-of-scope: `GET /api/v1/auth/me/permissions` 500 with valid bearer (auth-service follow-up).

### 9.5 Verdict

**Post-odin closeout PASS.** F1–F9 done, backend/web/mobile/E2E all green on quiescent exclusive runs. No commit or push authorized by this report.
