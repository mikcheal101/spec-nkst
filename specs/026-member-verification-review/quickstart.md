# Quickstart: Member Verification Review Validation

Use this guide to validate the feature manually. Use ASD-STE100 only.
Refer to `spec.md` for rules.
Refer to `contracts/verification-review.openapi.yaml` for requests.
Refer to `data-model.md` for entities.

## Prerequisites
You need these seeded records:

- Church A and Church B.
- Clerk A with verification authority in Church A.
- Admin A with verification authority in Church A.
- Member A in Church A with one pending submission.
- Member B in Church B with one pending submission.
- Clerk A is not Member A.
- No other pending records exist at start.

## Setup
Do these steps in order:

1. Start the services: `docker compose up -d --build`.
2. Run the seed script: `./scripts/seed-verification-review.sh`.
3. Confirm the queue for Clerk A shows one row for Church A.
4. Keep tokens for Clerk A, Admin A, and Member A ready.
5. Keep the submission identifier and version token ready.

## Scenario 1 - Queue isolation

Steps:

1. Sign in as Clerk A.
2. Send `GET /api/v1/churches/{churchId}/verifications` with Church A identifier as `{churchId}`.
3. Read all rows in the response.

Expect:

- HTTP 200.
- Each row has Church A only.
- No row has Church B.
- Each row shows member identity, type, state, and time.

## Scenario 2 - Filter and page totals

Steps:

1. Sign in as Clerk A.
2. Send `GET /api/v1/churches/{churchId}/verifications?state=pending_verification` with Church A identifier as `{churchId}`.
3. Send `GET /api/v1/churches/{churchId}/verifications?page=1&size=1` with Church A identifier as `{churchId}`.
4. Compare `total` with the row count.

Expect:

- HTTP 200 for each request.
- Filtered results show pending rows only.
- Totals reflect the scoped Church A set only.
- Page 2 shows no Church B rows.

## Scenario 3 - Approve unlocks capability

Steps:

1. Sign in as Clerk A.
2. Open the Member A submission.
3. Send approve with a new idempotency key and current version.
4. Sign in as Member A and call a restricted capability.

Expect:

- Approve returns HTTP 200 and state `verified`.
- Record holds reviewer identity and decision time.
- Restricted call as Member A returns HTTP 200.

## Scenario 4 - Reject reason rule 10 to 500 characters

Steps:

1. Sign in as Clerk A.
2. Create four pending test submissions.
3. Send reject with empty reason for submission one.
4. Send reject with whitespace only for submission two.
5. Send reject with 9 characters for submission three.
6. Send reject with 501 characters for submission four.
7. Send reject with 10 characters for a fifth submission.

Expect:

- Empty, whitespace, 9, and 501 character requests return HTTP 422.
- Each failed submission stays `pending_verification`.
- The 10 character request returns HTTP 200 and state `rejected`.

## Scenario 5 - Concurrent conflict

Steps:

1. Sign in as Clerk A and Admin A.
2. Read one pending submission and copy its version token.
3. Send approve as Clerk A with that version.
4. Send reject as Admin A with the same old version.

Expect:

- First request returns HTTP 200.
- Second request returns HTTP 409.
- No silent overwrite occurs.
- Ledger holds one decision event and one conflict event.

## Scenario 6 - Self-approval block

Steps:

1. Use a reviewer account that also owns the submission.
2. Send approve for that own submission.

Expect:

- Request returns HTTP 403.
- State stays `pending_verification`.
- Ledger records the blocked attempt.

## Scenario 7 - Cross-church IDOR block

Steps:

1. Sign in as Clerk A of Church A.
2. Send `GET` for the Member B submission of Church B by identifier.
3. Send approve for the Member B submission of Church B.

Expect:

- View request returns HTTP 404 with no data.
- Decide request returns HTTP 403 or 404 with no state change.
- No Church B data leaks in responses.

## Scenario 8 - Resubmit supersedes open review

Steps:

1. Sign in as Member A after a rejection.
2. Submit corrected baptism details.
3. Sign in as Clerk A and open the queue.

Expect:

- Resubmit returns HTTP 201 with a new version.
- Old submission keeps its history.
- Queue shows the new pending version only for review.

## Scenario 9 - Admin revoke re-blocks capability

Steps:

1. Use a verified Member A record.
2. Send revoke as Clerk A.
3. Send revoke as Admin A.
4. Call a restricted capability as Member A.

Expect:

- Clerk revoke returns HTTP 403 and state stays `verified`.
- Admin revoke returns HTTP 200 and state becomes `pending_verification`.
- Restricted call returns HTTP 403 with pending status.

## Scenario 10 - Audit ledger completeness

Steps:

1. Do one queue view as Clerk A.
2. Do one approval and one rejection.
3. Read the audit ledger.

Expect:

- HTTP 200 for ledger read.
- Each view, decision, conflict, and transition has one event.
- Each event holds actor, role, scope, church, member, submission, before-state, after-state, and correlation identifier.
- No event holds secrets.
