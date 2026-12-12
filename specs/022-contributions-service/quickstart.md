# Quickstart: Contributions Service

This guide proves the full giving flow end to end. Use test keys only. Use no real secrets.

See `contracts/` for request shapes. Contract paths below are canonical. See `data-model.md` for entities and states.

## Prerequisites

- Install Java 25 LTS. Verify with `java -version`.
- Install Docker. Testcontainers needs Docker for MySQL and Kafka.
- Export Paystack test placeholders only. Never commit real secrets.
- Variable names match `e2e/contributions/prove-stack.sh` exactly. Define every
  variable before use.

```bash
export CONTRIB_BASE_URL="http://localhost:85"
export CONTRIB_ADMIN_TOKEN="test-admin-token"
export CONTRIB_MEMBER_TOKEN="test-member-token"
export PAYSTACK_SECRET_KEY="sk_test_test-secret_e2e"
export PAYSTACK_PUBLIC_KEY="pk_test_test-secret_e2e"
export PAYSTACK_WEBHOOK_SECRET="whsec_test_e2e_stub"
export PAYSTACK_STUB_ADMIN_URL="http://localhost:8085"

BASE="${CONTRIB_BASE_URL%/}/api/v1"
ADMIN_TOKEN="${CONTRIB_ADMIN_TOKEN:-test-admin-token}"
MEMBER_TOKEN="${CONTRIB_MEMBER_TOKEN:-test-member-token}"
WEBHOOK_SECRET="${PAYSTACK_WEBHOOK_SECRET:-whsec_test_e2e_stub}"
STUB_ADMIN="${PAYSTACK_STUB_ADMIN_URL:-http://localhost:8085}"
KEY="qs-$(date +%Y%m%d%H%M%S)"
CATEGORY_ID="<id-from-step-1>"
CONTRIBUTION_ID="<id-from-step-3>"
WEBHOOK_BODY="<exact-webhook-bytes-from-step-3>"
WEBHOOK_SIGNATURE="<hmac-sha512-hex-from-step-3>"
```
- Use two test churches. Provision one admin and one member per church.
- Mobile keeps the existing tier guard. Checkout wiring changes zero guard behavior.

## Verify Module

Run the module gate from the repository root. Require exit 0.

```bash
cd src/api/contributions-service && ./mvnw -B verify
```

Expect JaCoCo branch coverage at or above 95 percent. Expect zero Checkstyle violations.

## 1. Admin Creates And Activates Category

- Send `POST $BASE/admin/categories` with `Content-Type: application/json` and `Authorization: Bearer $ADMIN_TOKEN`. Include name, type, and currency.
- Send `PUT $BASE/admin/categories/$CATEGORY_ID` with active true as Church A admin.
- Expect `201` on create. Expect `200` on update. Record the id as `CATEGORY_ID`.
- Expect the category to appear in member discovery.

## 2. Member Discovers Categories

- Send `GET $BASE/contributions/categories` with `Authorization: Bearer $MEMBER_TOKEN`.
- Expect `200` with only active Church A categories.
- Expect zero inactive categories. Expect zero Church B categories.

## 3. Checkout Submit Plus Test Webhook To Settled

- Send `POST $BASE/contributions` with `Content-Type: application/json`, `Authorization: Bearer $MEMBER_TOKEN`, and `Idempotency-Key: $KEY`. Include `$CATEGORY_ID`, amount, and currency.
- Expect `201` with status `pending` and a Paystack checkout reference. Record the id as `CONTRIBUTION_ID`.
- Compute `WEBHOOK_SIGNATURE` as HMAC-SHA512 hex over the exact `$WEBHOOK_BODY` bytes with `$WEBHOOK_SECRET`. Send one test `charge.success` webhook with `X-Paystack-Signature: $WEBHOOK_SIGNATURE`.
- Expect status `settled`. Expect the receipt to show amount, currency, and category.

```bash
curl -X POST "$BASE/contributions" \
  -H 'Content-Type: application/json' \
  -H 'X-Ssl-Client-Verified: SUCCESS' -H 'X-Ssl-Client-CN: e2e-runner' \
  -H "Authorization: Bearer $MEMBER_TOKEN" \
  -H "Idempotency-Key: $KEY" \
  -d '{"category_id":"'"$CATEGORY_ID"'","amountMinor":500000,"currency":"NGN"}'
curl -X POST "$BASE/internal/webhooks/paystack" \
  -H 'Content-Type: application/json' \
  -H "X-Paystack-Signature: $WEBHOOK_SIGNATURE" \
  -H 'X-Ssl-Client-Verified: SUCCESS' -H 'X-Ssl-Client-CN: paystack-e2e' \
  --data-binary "$WEBHOOK_BODY"
curl "$BASE/contributions/$CONTRIBUTION_ID" \
  -H "Authorization: Bearer $MEMBER_TOKEN" \
  -H 'X-Ssl-Client-Verified: SUCCESS' -H 'X-Ssl-Client-CN: e2e-runner'
```

## 4. Duplicate Webhook Ignored

- Resend `$WEBHOOK_BODY` with the same reference and `X-Paystack-Signature: $WEBHOOK_SIGNATURE`.
- Expect `200`. The OpenAPI contract defines no response body for this
  endpoint, so `result` is not a response field.
- Expect one settled record. Expect zero new contributions.

## 5. Cross-Church-Scoped-Reads

- Send `GET $BASE/admin/contributions` with a Church B admin token. The list has no
  requested-church parameter.
- Expect `200` with only Church B records. Expect zero Church A records.
- Send `GET $BASE/contributions/$CONTRIBUTION_ID` with the Church B token for a Church A record.
- Expect `403` with a standard error code and correlation ID.
- Expect zero records. Expect zero state change.

## 6. Admin Totals Equal Settled Sums Per Currency

- Settle one NGN gift and one USD gift in Church A. Keep one gift pending.
- Send `GET $BASE/admin/contributions/totals` with `Authorization: Bearer $ADMIN_TOKEN`.
- Expect one subtotal per currency. Expect no conversion.
- Expect totals to equal the settled sums only. Expect pending to add zero.

## 7. Bank-Transfer Virtual-Account Flow

- Send `POST $BASE/contributions/bank-transfer/initiate` with `Content-Type: application/json`, `$CATEGORY_ID`, amount, and currency.
- Expect `201` with status `pending` and one dedicated virtual account.
- Pay the exact amount into the account from a test bank.
- Send the test transfer webhook with the same reference.
- Expect status `settled` exactly once. Expect zero proof upload.

## 8. Refund Webhook Moves Settled To Reversed

- Send one test refund webhook for a settled reference.
- Expect status `reversed`. Expect the original record to stay visible.
- Send `GET $BASE/admin/contributions/totals` again with `Authorization: Bearer $ADMIN_TOKEN`.
- Expect totals to drop the reversed amount. Expect pending and failed to add zero.

## 9. Loading, Empty, Error, Timeout, Offline States
- Show loading state during checkout start. Show empty state with zero categories. Show error state on 400 and 422 with the coded message. Retry once on timeout, then fail cleanly.
- Mobile keeps the tier guard green. Mobile queues one retry offline and never duplicates a settled record.
- Expect zero leaked records in every denial state.
