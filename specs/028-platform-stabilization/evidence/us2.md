# US2 Evidence: Member gives and gets a receipt

Date: 2026-12-16
Owner review: not recorded in this run.
Scope: T069 evidence capture only. No source, test, task, plan, or spec file was changed.

## Commands and results

1. `cd /Users/apple/code/nkst-sys/src/mobile && npx jest --runInBand --coverage --collectCoverageFrom='src/features/contributions/**/*.{ts,tsx}' src/features/contributions`
   - Result: PASS. 16 test suites passed. 137 tests passed. 0 failed.
   - Coverage (contributions feature, scoped by collectCoverageFrom): Statements 99.6%, Branches 97.79%, Functions 100%, Lines 100%.
   - Notable uncovered branch lines reported by Jest: `contributionParsing.ts` line 128; `contributionsApi.ts` line 159; `HistoryList.tsx` lines 32-37,78; `useContributionForm.ts` line 106; `useContributionHistory.ts` lines 98-101.
   - Test run emitted React `act(...)` warnings from `ContributionsScreen`/hooks tests. Tests still passed; warnings were not fixed in this session.

2. `cd /Users/apple/code/nkst-sys/src/api/contributions-service && /usr/local/bin/mvn -q test`
   - Result: TEST REPORTS PASS / RUN TERMINATED ABNORMALLY.
   - Surefire XML reports present: 70 files, 650 tests, 0 failures, 0 errors, 0 skipped (aggregated from `target/surefire-reports/TEST-*.xml` after command completion).
   - The command completed in background but ended with abnormal shutdown output: `Surefire is going to kill self fork JVM. The exit has elapsed 30 seconds after System.exit(0).` Hikari/MySQL connection-closed and communications-link warnings were logged during shutdown.
   - Gate claim: test cases recorded as passed (0 failures/errors). Run cleanliness is not clean because of abnormal JVM termination/shutdown warnings.

3. Targeted US2 suites recorded in surefire XML (all passed):
   - `TEST-contrib.contract.MemberContributionContractTest.xml`: tests=7 failures=0 errors=0 skipped=0
   - `TEST-contrib.integration.MemberContributionAccessTest.xml`: tests=11 failures=0 errors=0 skipped=0
   - `TEST-contrib.integration.ContributionIdempotencyTest.xml`: tests=7 failures=0 errors=0 skipped=0
   - `TEST-contrib.unit.CurrencyTotalsTest.xml`: tests=5 failures=0 errors=0 skipped=0
   - `TEST-contrib.integration.PaystackWebhookSettlementTest.xml`: tests=5 failures=0 errors=0 skipped=0

## SC-003 median contribution time

- Status: PENDING (not measured).
- Spec target (SC-003): "A member completes one contribution in under 2 minutes. The measurement is the median of 5 timed runs on the reference Android emulator, from category open to receipt visible."
- How to measure: Run 5 timed end-to-end flows on the reference Android emulator. Start timer at category open. Stop timer when receipt is visible. Record all 5 durations and compute median. Use a settled payment path and the same build/config for all runs.

## Threat notes

- Authorization: `MemberContributionAccessTest` recorded 11 tests, 0 failures/errors. Full-module surefire aggregate recorded 0 failures/errors, but run ended with abnormal JVM shutdown.
- Secret exposure: `secretStorage.test.ts` passed in mobile contributions tests (source/storage secret handling signal). No repository secret scan was run in this session.
- Cross-church scope: Access/isolation suites passed in recorded reports; no separate manual cross-tenant proof beyond executed tests. Abnormal test-run termination means confidence is reduced for full-gate hygiene.
- Double submit: `useSubmitContribution.test.ts` passed. `ContributionIdempotencyTest` recorded 7 tests, 0 failures/errors.

## Blockers

- SC-003 median contribution time not measured; no timed emulator artifact exists.
- Contributions-service Maven run terminated abnormally after tests (`Surefire ... kill self fork JVM`, Hikari shutdown/connection warnings). Test reports show 0 failures/errors, but gate is not clean.
- Mobile E2E Detox flows for contributions were not run.
- React `act(...)` warnings appeared in mobile contributions tests; tests passed but warnings indicate test harness/state timing issues to review.
- No SAST/SCA/secret scan run was included in this US2 capture.

## T069 - US2 Gates

Date: 2026-12-16
Owner review: not recorded in this run.
Scope: gate runs and evidence capture only. No source, test, task, plan, spec, or other evidence file was changed.

### Commands and exact results

1. Contributions backend gate (tests, coverage gate, checkstyle, spotbugs)
   - Command: `cd src/api/contributions-service && ../api-service/mvnw -f pom.xml verify`
   - Result: BUILD SUCCESS, exit 0, total time 28:52 min.
   - Surefire: Tests run: 650, Failures: 0, Errors: 0, Skipped: 0.
   - JaCoCo check: "All coverage checks have been met." The pom gate requires 95% for instruction, line, and branch. Measured from `target/site/jacoco/jacoco.csv` (101 classes): instruction 98.85%, line 98.43%, branch 96.53%.
   - Checkstyle: 0 violations.
   - SpotBugs: BugInstance size 0, Error size 0, no errors or warnings.
   - Log note: Surefire logs `kill self fork JVM` 30 seconds after exit, with MySQL connection-refused lines during shutdown. The build result is SUCCESS and the reports are complete.

2. Mobile contributions suites
   - Command: `cd src/mobile && npx jest src/features/contributions`
   - First run (under parallel load): 16 suites, 1 failed, 136 passed. The failure was a 5000 ms timeout in `ContributionsScreenHistory.test.tsx` ("switches to the history tab and marks it selected").
   - Isolated rerun: `npx jest src/features/contributions/__tests__/ContributionsScreenHistory.test.tsx --runInBand` -> 1 suite passed, 10 tests passed.
   - Clean rerun: 16 suites passed, 137 tests passed, exit 0. The first failure was load-induced and did not repeat.

3. Web contributions and audit surfaces
   - Command: `cd src/web && npx vitest run src/features/contributions src/features/audit`
   - Result: 14 test files passed, 181 tests passed, exit 0.

4. SC-003 median contribution time
   - Target (SC-003): under 2 minutes. The measurement is the median of 5 timed runs on the reference Android emulator, from category open to receipt visible.
   - Status: BLOCKED. No valid sample exists. Median and p95 are not available.
   - Harness: the repository has `src/mobile/e2e/support/standardMemberFixture.js` and `contributionsBridge.js`. The Detox specs T052 and T053 are not run in this environment (no emulator device). A one-off API probe was written OUTSIDE the repo at `/private/var/folders/wp/3087_ybx3m11q540r3cpqq940000gn/T/opencode/t069-sc003-timing.js`. The probe lists categories, submits 5 contributions with unique idempotency keys, sends one signed webhook per reference, polls the receipt, replays the first key, and counts Paystack initialize calls.
   - Probe runs, 2 attempts: both stopped at run 0. `POST /api/v1/contributions` returned 503 `RETRYABLE_FAULT` ("Transient fault. Retry the request."). The service log shows `code=PAYSTACK_BASE_URL_REJECTED`.
   - Root cause A: `docker-compose.e2e.yaml` sets `PAYSTACK_BASE_URL: http://paystack-stub:8080`. `PaystackClient.assertAllowlisted` accepts only loopback hosts (127.0.0.1, localhost, ::1) or `*.paystack.co`. The host `paystack-stub` is rejected.
   - Root cause B: the running `identity-contributions-service` image was created 2026-12-13T09:31:02Z, before the current tree. Its HTTP surface differs from the source: `GET /api/v1/contributions` returns 405 with `Allow: POST, OPTIONS`, and `GET /api/v1/contributions/4/receipt` returns 404.
   - Observed race: later submits returned 422 `UNPROCESSABLE_CONTENT` because another process deactivated and reseeded categories on the shared stack during the run (category 4 active at 20:28, category 8 active at 20:35). The stack is not quiescent.

5. Receipt check
   - Status: BLOCKED. No contribution can be created, so no new receipt exists to read.
   - The running image does not expose the receipt route (`GET` and `OPTIONS /api/v1/contributions/4/receipt` return 404), so an existing settled row could not be read through this stack either.
   - The receipt contract is covered by the backend gate: `MemberContributionContractTest` passed, and `ReceiptService` tests passed inside the 650-test run.

### Findings

- The E2E compose Paystack host and the Paystack client allowlist conflict. Checkout initialization cannot succeed in this stack.
- The running stack is stale relative to the working tree. Results from it do not represent the current code.
- The shared stack was mutated by other processes during the run. Category ids changed.

### Threat notes

- No secrets are recorded here. The probe reads `PAYSTACK_WEBHOOK_SECRET` from the container environment in memory only. It prints no token, key, secret, or gateway reference.
- No double charge: the gateway call was rejected before any HTTP request left the service. No checkout was initialized and no payment was created. The failed submit transaction rolled back.
- Idempotency: the probe uses one unique key per timed run. The replay step did not execute because run 0 failed. Idempotency is covered by the backend gate (`ContributionIdempotencyTest`: 7 tests, 0 failures).
- Authorization: the probe used the documented E2E test identities (`test-member-token`, `test-admin-token`) with the E2E-only token seam. These are not production credentials.
- Concurrent mutation of the shared stack was observed. It affects timing validity, not access control.

### Residual risks

- SC-003 is unverified, for both the API proxy and the required Android emulator journey.
- The E2E stack cannot exercise checkout until the Paystack host is loopback or `*.paystack.co`, or the allowlist covers the stub.
- Latency measured on the stale stack would not represent the current code, even after the gateway fix.
- One mobile suite timed out under load. Later runs passed. Flakiness remains possible.
- The Surefire self-kill shutdown warning remains in the backend log even though the build succeeded.

## T069 - Paystack stub allowlist and Android reference device (2026-12-17)

This section records the work done on the two T069 blockers. T069 stays OPEN:
the SC-003 median contribution time is still not measured.

### Paystack stub URL (fixed and deployed, not yet proven by a giving run)

- Root cause (recorded earlier): `PAYSTACK_BASE_URL=http://paystack-stub:8080`
  was rejected by `PaystackClient.assertAllowlisted` (loopback or
  `*.paystack.co` only).
- Fix: `PaystackHostAllowlist` accepts an explicitly listed stub host over
  `http` on port 8080 only. The list comes from
  `PAYSTACK_ALLOWED_STUB_HOSTS` (property `paystack.allowed-stub-hosts`,
  default empty). Only `docker-compose.e2e.yaml` sets it to `paystack-stub`.
  Production compose and Helm never set it, so production validation is
  unchanged: an unset list rejects the stub host exactly as before.
- Gate: `src/api/contributions-service` `../api-service/mvnw -f pom.xml verify`
  -> 661 tests, 0 failures, "All coverage checks have been met",
  BUILD SUCCESS. Bundle coverage: LINE 98.40%, BRANCH 96.69%.
- Deployed: the container was rebuilt and now reports
  `PAYSTACK_ALLOWED_STUB_HOSTS=paystack-stub`; the mobile-api-bridge was
  restarted.
- LIMIT: no giving submission reached the service after the rebuild, so
  `PAYSTACK_BASE_URL_REJECTED` is proven gone only by the unit tests, not by
  a live run. The iOS giving specs stop at `contributions-screen` (60 s
  timeout), and the Android giving specs stop at sign-in (30 s timeout). A
  direct API probe stopped at mTLS identity (`NO_IDENTITY`).

### Android reference device (SC-003)

- `adb` is present at `~/Library/Android/sdk/platform-tools/adb` (it was not
  on PATH). One AVD exists: `Pixel_T086_API34` (API 34, x86_64, 1080x1920,
  420 dpi, Pixel profile). It boots and the debug APK is installed.
- It is not the exact Pixel 6 reference profile named in `.detoxrc.js`
  (`Pixel_6_API_34`), so any timing from it carries a device-profile caveat.
- SC-003 needs the median of 5 timed runs from category open to receipt
  visible. The giving UI does not reach the contributions screen on either
  platform, so no timed run exists and no median is reported.
- Decision needed from the owner: provide the reference device and a working
  member giving path, or accept a documented waiver. This section does not
  assume a waiver.
