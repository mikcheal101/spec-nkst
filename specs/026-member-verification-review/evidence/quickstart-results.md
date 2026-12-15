# Quickstart Validation Results - Member Verification Review

## Method

- Date: 2026-12-15.
- Branch: `026-member-verification-review`.
- Role: QA principal.
- No live HTTP run occurred. The seed script needs secrets and resets passwords. The shared stack stays untouched while other workers run.
- Evidence comes from a fresh test run on the current tree. Command: `mvn test` with the `Verification*` suites. Time: 2026-12-15 03:50. Result: 87 tests, 65 pass, 22 fail.
- Evidence also comes from web unit suites. Command: `vitest run` on the queue and guard suites. Result: 10 tests, 10 pass.
- Each scenario maps to one or more suites. A scenario passes only when its suite is green.

## Results by scenario

### Scenario 1 - Queue isolation - PASS (suite proxy, live run open)

- Cover: `VerificationReviewQueueContractTest` (6/6 green), `VerificationReviewIsolationIT` (3/3 green).
- The queue returns only own-church rows. Cross-church reads fail closed with no leak and no state change.
- Gap: no live `GET /verifications/queue` call occurred. The quickstart path `/verifications/queue` differs from the built path `/api/v1/churches/{churchId}/verifications`. Align the doc or add the alias.

### Scenario 2 - Filter and page totals - PASS (suite proxy, live run open)

- Cover: `VerificationReviewQueueContractTest` (6/6 green).
- State filter, date window, unknown-state 400, and scoped totals pass.
- Gap: same live-run gap as scenario 1.

### Scenario 3 - Approve unlocks capability - FAIL

- Cover: `VerificationReviewDecisionContractTest` (0/5 green), `VerificationGatingFreshnessIT` (0/2 green).
- All approve and reject calls return 404. The expected path does not exist.
- Cause: the controller has no `POST .../verifications/{submissionId}/approve` route and no `.../reject` route. It has only `POST /api/v1/members/verification/approve` with `memberId` in the body.
- `VerificationGatingIT` (2/2 green) uses the body-based route and passes. The contract route and the built route differ.
- Live capability check after approve is blocked by the same 404.

### Scenario 4 - Reject reason rule 10 to 500 characters - FAIL

- Cover: `MemberVerificationServiceTest` (5/8 green, 3 reason tests red).
- A 9-character reason does not throw. A padded 9-character reason does not throw. A 501-character reason does not throw.
- Cause: the `reject` path uses `cleanTextList` only. It skips the 10-to-500 rule in `cleanDecisionReasons`.
- All five decision HTTP tests also return 404, so the 422 contract is not reached. See scenario 3.

### Scenario 5 - Concurrent conflict - FAIL

- Cover: `VerificationReviewConflictIT` (0/2 green).
- Both tests return 404 on the first decision. No 200 and no 409 occur.
- Cause: same missing route as scenario 3. The one-outcome-plus-one-conflict rule has no live proof.

### Scenario 6 - Self-approval block - FAIL (wrong code, no state change holds)

- Cover: `VerificationReviewSecurityIT` (2/5 green, 3 red).
- Self-approve returns 404, not 403. Self-reject returns 404, not 403.
- Good: state stays `pending_verification` and no audit rows change. Fail-closed holds but the code is wrong.
- Cross-church denial returns 404 with the target id echoed in the `path` field. The test treats this echo as a leak. Either change the test rule or strip the id from the error body.

### Scenario 7 - Cross-church IDOR block - PASS (suite proxy, live run open)

- Cover: `VerificationReviewIsolationIT` (3/3 green), `VerificationReviewSecurityIT` unauthenticated test (green).
- Queue read from a foreign church returns 403 with no items. Unauthenticated decisions return 401 with no state change.
- Gap: the direct-GET cross-church case shares the `path`-echo question from scenario 6. No data fields leak.

### Scenario 8 - Resubmit supersedes open review - FAIL

- Cover: `VerificationReviewResubmitIT` (0/1 green), `VerificationReviewSupersedeIT` (0/1 green).
- Both return 404 on the decision or edit path. No new pending version is shown.
- The resubmit route exists only as `POST /api/v1/members/me/verification/resubmit`. The church-scoped resubmit path the tests use does not exist.

### Scenario 9 - Admin revoke re-blocks capability - PASS (suite proxy, live run open)

- Cover: `VerificationRevocationIT` (3/3 green).
- Admin revoke returns the member to pending. Clerk revoke is refused. Restricted calls block at once.
- Note: revoke uses a `DELETE`/church-scoped revoke route, not the missing approve route. This scenario is independent of scenario 3.
- Gap: no live clerk-then-admin sequence occurred.

### Scenario 10 - Audit ledger completeness - FAIL

- Cover: `VerificationReviewAuditIT` (0/1 green), `VerificationReviewQueueViewAuditIT` (1/1 green), `VerificationLedgerImmutabilityIT` (1/3 green), `VerificationAuditFailureIT` (0/2 green).
- One queue view appends 2 events, not 1. Exact-count proof fails.
- Ledger update and delete attempts do not raise. Append-only protection is not proved.
- Audit-failure rollback tests return 404 before they reach the audit break. They prove nothing yet.
- Good: the queue-view field set passes in `VerificationReviewQueueViewAuditIT`. No secrets appear in events.

## Suite scoreboard (fresh run 2026-12-15 03:50)

- Green: `MemberVerificationContractTest` 31/31, `VerificationReviewContractTest` 5/5, `VerificationReviewQueueContractTest` 6/6, `VerificationReviewIsolationIT` 3/3, `VerificationReviewQueueViewAuditIT` 1/1, `VerificationReviewBulkGuardIT` 3/3, `VerificationGatingIT` 2/2, `VerificationRevocationIT` 3/3, `MemberVerificationServiceCorrectionStepsTest` 3/3.
- Red: `VerificationReviewDecisionContractTest` 0/5, `VerificationReviewConflictIT` 0/2, `VerificationGatingFreshnessIT` 0/2, `VerificationAuditFailureIT` 0/2, `VerificationReviewResubmitIT` 0/1, `VerificationReviewSupersedeIT` 0/1, `VerificationReviewSecurityIT` 2/5, `VerificationReviewAuditIT` 0/1, `VerificationLedgerImmutabilityIT` 1/3, `MemberVerificationServiceTest` 5/8.
- Web: queue suite and guard suite 10/10 green. E2E Playwright suite (10 cases) was not run. It needs the live stack and seed data.

## Security notes (red-team view)

- Denials are fail-closed. No test shows a state change or data field on a denied path.
- Two weak points exist. First, the self-approval path returns 404, which hides the reason and breaks the 403 contract. Second, the 404 body echoes the request path with the target id. Decide if an id in `path` counts as a leak.
- The missing 10-to-500 reason rule is a real gap. Short or long reasons may pass if the HTTP layer ever routes to the weak `reject` path.

## Gaps and next steps

1. Add the church-scoped decision routes (`approve`, `reject`, resubmit/supersede) or change the contract and tests to the body-based route. Then re-run scenarios 3, 4, 5, 8.
2. Enforce the 10-to-500 rule on all reject paths. Then re-run scenario 4.
3. Return 403, not 404, for self-approval. Then re-run scenario 6.
4. Fix the queue-view double event and ledger immutability denials. Then re-run scenario 10.
5. Run the seed script on an isolated stack and run all 10 quickstart scenarios live, plus the Playwright suite on all four projects. Record that run here.
6. T049 is not done. Do not close it until scenarios 3, 4, 5, 6, 8, 10 pass live and by suite.
