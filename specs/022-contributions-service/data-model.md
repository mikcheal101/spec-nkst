# Data Model: Contributions Service

Branch `022-contributions-service`. Spec `spec.md` holds full truth.

All sentences use ASD-STE100. Each sentence carries one fact. Each sentence uses simple present verbs. Each sentence uses active voice. One term names one thing.

## 1 ContributionCategory

A ContributionCategory names one collection target in one church.

### Fields

- `id` identifies the category.
- `churchId` identifies the owning church.
- `name` names the category.
- `type` holds `tithe`, `offering`, or `custom-other`.
- `currency` holds `NGN` or `USD`.
- `active` holds true or false.
- `minAmountMinor` holds the optional minimum in minor units.
- `maxAmountMinor` holds the optional maximum in minor units.
- `createdAt` holds creation time.
- `updatedAt` holds last change time.

### Relationships

- One church owns many categories.
- One category receives many contributions.
- One category change emits many audit events.

### Validation rules

- `churchId` is required. The service derives it from server claims.
- `name` is required. The name holds 1 to 100 characters.
- `type` is required. The type uses one allowed value only.
- `currency` is required. The currency uses `NGN` or `USD` only.
- `active` defaults to false. Members discover active categories only.
- Deactivation stops new submissions. Deactivation keeps past records unchanged.
- Amounts stay within the category minimum and maximum when set.

## 2 Contribution

A Contribution records one member gift to one category.

### Fields

- `id` identifies the contribution.
- `churchId` identifies the owning church.
- `categoryId` identifies the target category.
- `memberId` identifies the giving member.
- `amountMinor` holds the amount in minor units.
- `currency` holds `NGN` or `USD`.
- `idempotencyKey` holds the per-church submission key.
- `status` holds `pending`, `settled`, `reversed`, or `failed`.
- `gatewayReference` holds the gateway payment reference.
- `createdAt` holds creation time.
- `updatedAt` holds last change time.

### Relationships

- One church owns many contributions.
- One category receives many contributions.
- One member gives many contributions.
- One contribution matches zero or more reconciliations.
- One status change emits one or more audit events.

### Validation rules

- `churchId` is required. The service derives it from server claims.
- `categoryId` is required. The category belongs to the same church.
- The category is active at submit time.
- `memberId` is required. The member belongs to the same church.
- `amountMinor` is a positive integer. The amount stays within the category minimum and maximum.
- `currency` uses `NGN` or `USD` only. The service rejects `GBP` with 400.
- The currency matches the category currency.
- `idempotencyKey` is required. The key holds 1 to 128 characters.
- The service rejects cryptocurrency with 400.

## 3 PaymentReconciliation

A PaymentReconciliation links one gateway payment to one contribution.

### Fields

- `id` identifies the reconciliation.
- `churchId` identifies the owning church.
- `contributionId` identifies the matched contribution.
- `gatewayReference` holds the gateway payment reference.
- `gatewayEventId` holds the gateway webhook event identifier.
- `matchResult` holds `matched`, `mismatched`, or `unmatched`.
- `accountExpiresAt` holds the virtual-account expiry.
- `receivedAt` holds webhook receipt time.
- `processedAt` holds processing time.

### Relationships

- One church owns many reconciliations.
- One contribution matches many reconciliations.
- One gateway reference settles at most one contribution.

### Validation rules

- `churchId` is required. The service derives it from server claims.
- `gatewayReference` is required. The reference uses letters, digits, dot, hyphen, and equals only. The reference holds 1 to 128 characters.
- `gatewayEventId` is required. The service uses it for webhook dedupe.
- The service verifies the webhook signature before it writes a reconciliation.
- The service deactivates the account after settlement, failure, or expiry.
- An amount mismatch keeps the contribution pending. The service records the mismatch in the admin review queue and in structured logs.

## 4 ContributionAuditEvent

A ContributionAuditEvent records one immutable audit fact.

### Fields

- `id` identifies the audit event.
- `churchId` identifies the scoped church.
- `actorId` identifies the actor.
- `action` names the action.
- `entityType` names `category` or `contribution`.
- `entityId` identifies the changed record.
- `reasonCode` names the reason.
- `occurredAt` holds event time.
- The record holds zero secret fields.

### Relationships

- One church scopes many audit events.
- One category change emits one audit event.
- One contribution status change emits one audit event.

### Validation rules

- `churchId` is required. The service derives it from server claims.
- `actorId` is required.
- `action` is required.
- `reasonCode` is required.
- The record carries zero secrets. The record carries zero API keys. The record carries zero signing secrets.
- The record is immutable. No update path exists. No delete path exists.
- The service serializes audit payloads with Jackson ObjectMapper. Manual string building is prohibited.

## 5 State machine

- A new contribution starts in `pending`.
- `pending` moves to `settled` on gateway confirmation.
- `pending` moves to `failed` on gateway timeout or gateway failure.
- A pending record older than 24 hours without confirmation moves to failed.
- `settled` moves to `reversed` on gateway refund or chargeback.
- `settled` never returns to `pending`.
- `failed` never moves to `settled` on the same record. The member retries with a new attempt.
- `reversed` is terminal. The original record stays visible.
- Webhooks apply forward transitions only.

## 6 Uniqueness rules

- `idempotencyKey` is unique per church. The same key in another church starts a separate submission.
- A repeated key with the same payload returns the original record.
- A repeated key with a different payload returns 409.
- Webhook dedupe uses `gatewayEventId` plus `gatewayReference`. The service processes the first delivery. The service ignores later copies.
- Each gateway reference settles at most one contribution.

## 7 Scoped-query indexes

- Every query scopes by `churchId` first.
- Category discovery filters by `churchId`, then `active`.
- Contribution listing filters by `churchId`, then category, status, and date range.
- Filters apply in the query before pagination.
- Audit listing filters by `churchId`, then entity, action, and time range.
- Cross-church access returns 403 with zero records.

## 8 Derived totals

- Totals are derived sums. No stored total field exists.
- Totals sum `amountMinor` over `settled` records only.
- Totals exclude `pending` records. Totals exclude `failed` records. Totals exclude `reversed` records.
- Totals group by currency. The service shows one subtotal per currency.
- The service performs zero conversion between currencies.
