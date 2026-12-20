# Data Model: Platform Stabilization, Member-Only Mobile Scope, Contributions, and Immutable Audit Ledger

**Feature**: `028-platform-stabilization` | **Date**: 2026-12-15

This model lists the entities that the feature reads or changes. It gives fields, rules, and state transitions. It does not give SQL or class bodies.

## Member profile

The member row already exists. This feature changes which fields a member can edit.

| Field | Owner | Rule |
|---|---|---|
| `phone` | Member can edit | Mandatory. Normalize before save. Store one canonical form. |
| `email` | Member can edit | Optional. A blank value normalizes to null. A bad format is rejected. |
| `address` | Member can edit | Optional free text. Enforce the length limit. |
| `photoId` | Member can edit | Must reference an uploaded photo. The existing upload endpoint sets it. |
| `firstName`, `lastName` | Admin only | A member update request that carries them is rejected or ignored by contract. |
| `memberClass`, `role`, `churchId`, `status` | Admin only | Never accepted from the member update path. |

**Relationships**: A member belongs to one church. A member has many payment intents. A member has many idempotency keys.

## Audit permission

| Field | Rule |
|---|---|
| `permission` | The value is `AUDIT_READ`. It grants read and view only. |
| `principal` | The user or role that holds it. |
| `churchScope` | Reads limit to the principal authorized church subtree. |

**Rule**: `AUDIT_READ` grants no create, no update, and no delete. The database account rule enforces the same limit below the API.

## Contribution category

| Field | Rule |
|---|---|
| `id` | Stable identifier. |
| `churchId` | Must match the member church. |
| `name` | Display name. |
| `type` | Tithe, offering, or custom. |
| `active` | Only active categories appear in discovery and accept new intents. |

**Relationships**: One church has many categories. One category has many payment intents.

## Payment intent

| Field | Rule |
|---|---|
| `id` | Stable identifier. |
| `memberId` | Owner. Every read checks it. |
| `churchId` | Derived from the member. Never taken from the client. |
| `categoryId` | Must be active and in the same church at submit time. |
| `amountMinor` | Positive integer in minor units. |
| `currency` | One of `NGN`, `USD`, `GBP`. |
| `idempotencyKey` | Client-generated. Unique per member. |
| `channel` | `PAYSTACK_CHECKOUT` or `DEDICATED_VIRTUAL_ACCOUNT`. |
| `status` | `PENDING`, `SETTLED`, or `FAILED`. |
| `gatewayReference` | Unique when present. |
| `createdAt`, `settledAt`, `failureReason` | Timestamps and reason. |

**State transitions**:

- `PENDING` to `SETTLED` on a verified gateway webhook.
- `PENDING` to `FAILED` on a gateway failure, cancel, or timeout.
- `SETTLED` and `FAILED` are terminal. No later transition is allowed.

**Rules**: A duplicate submit with the same key returns the first intent. A cross-member or cross-tenant read returns the denial code with no data. Totals group by currency.

## Idempotency key

| Field | Rule |
|---|---|
| `key` | Client value. Unique with `memberId`. |
| `memberId` | Owner. |
| `paymentIntentId` | The intent created by the first request. |
| `expiresAt` | Set to the final-state time plus 24 hours. Active while the intent is pending. |

**State transitions**: `ACTIVE` to `RETIRED` after the final state plus 24 hours. A cleanup job removes retired rows.

## Receipt

A read-only projection of one settled payment intent.

| Field | Rule |
|---|---|
| `reference` | The gateway reference. |
| `amountMinor`, `currency` | Exact settled values. |
| `settledAt` | Settlement timestamp. |
| `status` | `SETTLED` only. |
| `shareText` | Plain text for the platform share sheet. |

## Audit outbox event

| Field | Rule |
|---|---|
| `eventId` | Unique. The dedup key for the ledger. |
| `producer` | `auth`, `announcement`, or a future owner. |
| `tenantId`, `actor`, `action`, `target` | Event facts. |
| `payload` | JSON, serialized by a real serializer. |
| `createdAt`, `publishedAt`, `status` | `NEW`, `PUBLISHED`, or `DEAD_LETTER`. |

**State transitions**: `NEW` to `PUBLISHED` after commit and Kafka ack. `NEW` to `DEAD_LETTER` after retry exhaustion. A producer transaction never waits for either transition.

## Ledger entry

| Field | Rule |
|---|---|
| `sequence` | Monotonic. Unique. Assigned by the append path. |
| `eventId` | Unique. A repeated event is ignored or returns the first entry. |
| `occurredAt` | Event timestamp. |
| `tenantId`, `actor`, `action`, `target` | Event facts. |
| `payload` | Canonical JSON. |
| `previousHash` | Hash of the prior entry. Unique. |
| `entryHash` | SHA-256 over sequence, occurredAt, tenantId, actor, action, target, payload, and previousHash. |

**Rules**: Insert only. No update. No delete. No truncate. The chain check recomputes each `entryHash` from the stored fields and compares each `previousHash` to the prior `entryHash`.

## Integrity report

| Field | Rule |
|---|---|
| `verified` | True only when every link matches. |
| `checkedEntries` | Count of verified entries. |
| `firstBadSequence` | Null on success. The first mismatch on failure. |

**Rule**: The report is read-only. It changes no ledger row.
