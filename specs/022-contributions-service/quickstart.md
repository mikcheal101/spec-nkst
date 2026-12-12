# Quickstart: Contributions Service

This guide proves the full giving flow end to end. Use test keys only. Use no real secrets.

See `contracts/` for request shapes. Contract paths below are canonical. See `data-model.md` for entities and states.

## Prerequisites

- Install Java 25 LTS. Verify with `java -version`.
- Install Docker. Testcontainers needs Docker for MySQL and Kafka.
- Export Paystack test placeholders only. Never commit real secrets.
- Use two test churches. Provision one admin and one member per church.
- Mobile keeps the existing tier guard. Checkout wiring changes zero guard behavior.

```bash
export PAYSTACK_SECRET_KEY="sk_test_placeholder"
export PAYSTACK_PUBLIC_KEY="pk_test_placeholder"
export PAYSTACK_WEBHOOK_SECRET="whsec_test_placeholder"
```

## Verify Module

Run the module gate from the repository root. Require exit 0.

```bash
cd src/api/contributions-service && ./mvnw -B verify
```

Expect JaCoCo branch coverage at or above 95 percent. Expect zero Checkstyle violations.

## 1. Admin Creates And Activates Category

- Send `POST /admin/categories` as Church A admin. Include name, type, and currency.
- Send `PUT /admin/categories/{id}` with active true as Church A admin.
- Expect `201` on create. Expect `200` on update.
- Expect the category to appear in member discovery.

## 2. Member Discovers Categories

- Send `GET /contributions/categories` as Church A member.
- Expect `200` with only active Church A categories.
- Expect zero inactive categories. Expect zero Church B categories.

## 3. Checkout Submit Plus Test Webhook To Settled

- Send `POST /contributions` as Church A member. Include category, amount, currency, and idempotency key.
- Expect `201` with status `pending` and a Paystack checkout reference.
- Send one test `charge.success` webhook for the reference. Sign the webhook with the test secret.
- Expect status `settled`. Expect the receipt to show amount, currency, and category.

```bash
curl -X POST "$BASE_URL/contributions" -H "Authorization: Bearer $MEMBER_TOKEN" -H "Idempotency-Key: $KEY_1"
curl -X POST "$BASE_URL/internal/webhooks/paystack" -H "x-paystack-signature: $TEST_SIG"
curl "$BASE_URL/contributions/$ID" -H "Authorization: Bearer $MEMBER_TOKEN"
```

## 4. Duplicate Webhook Ignored

- Resend the same webhook with the same reference and signature.
- Expect `200`. The OpenAPI contract defines no response body for this
  endpoint, so `result` is not a response field.
- Expect one settled record. Expect zero new contributions.

## 5. Cross-Church Read Denied With 403

- Send `GET /admin/contributions` with a Church B token. The list has no
  requested-church parameter.
- Expect `200` with only Church B records. Expect zero Church A records.
- Send `GET /contributions/{church-a-id}` with the Church B token.
- Expect `403` with a standard error code and correlation ID.
- Expect zero records. Expect zero state change.

## 6. Admin Totals Equal Settled Sums Per Currency

- Settle one NGN gift and one USD gift in Church A. Keep one gift pending.
- Send `GET /admin/contributions/totals` as Church A admin.
- Expect one subtotal per currency. Expect no conversion.
- Expect totals to equal the settled sums only. Expect pending to add zero.

## 7. Bank-Transfer Virtual-Account Flow

- Send `POST /contributions/bank-transfer/initiate` with category, amount, and currency.
- Expect `201` with status `pending` and one dedicated virtual account.
- Pay the exact amount into the account from a test bank.
- Send the test transfer webhook with the same reference.
- Expect status `settled` exactly once. Expect zero proof upload.

## 8. Refund Webhook Moves Settled To Reversed

- Send one test refund webhook for a settled reference.
- Expect status `reversed`. Expect the original record to stay visible.
- Send `GET /admin/contributions/totals` again as admin.
- Expect totals to drop the reversed amount. Expect pending and failed to add zero.

## 9. Loading, Empty, Error, Timeout, Offline States
- Show loading state during checkout start. Show empty state with zero categories. Show error state on 400 and 422 with the coded message. Retry once on timeout, then fail cleanly.
- Mobile keeps the tier guard green. Mobile queues one retry offline and never duplicates a settled record.
- Expect zero leaked records in every denial state.
