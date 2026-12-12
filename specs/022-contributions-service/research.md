# Research: Contributions Service

**Date**: 2026-12-10
**Spec**: specs/022-contributions-service/spec.md
**Method**: Two parallel recon workers (Paystack API surface, repository service conventions) plus six owner clarification answers. No open NEEDS CLARIFICATION remains.

## 1. Payment Gateway Selection

**Decision**: Paystack serves as the payment gateway. Base URL is `https://api.paystack.co`. Auth uses a bearer secret key from the environment.

**Rationale**: The feature brief names Paystack. Paystack supports NGN rails, international cards, dedicated virtual accounts, and signed webhooks.

**Alternatives considered**: Other gateways (for example Flutterwave) were rejected because the brief already selects Paystack and the plan avoids re-litigating mandates.

## 2. Checkout Charge Flow

**Decision**: The service calls `POST /transaction/initialize` with email, amount in minor units, currency, a generated reference, and contribution metadata. The member pays at the returned authorization URL. The service fulfils only after `GET /transaction/verify/:reference` reports success with matching amount and currency.

**Rationale**: Server-side verification closes the trust gap between redirect return and real payment. Amount and currency matching blocks amount-tampering fulfilment.

**Alternatives considered**: Trusting the redirect callback alone was rejected because callbacks carry no payment proof.

## 3. Webhook Verification and Handling

**Decision**: The service accepts `charge.success` for checkout and virtual-account payments. The service verifies the `x-paystack-signature` header as hex HMAC-SHA512 over raw request bytes with constant-time compare. The service returns 200 fast and processes async. The service re-verifies each payment through the verify endpoint before any state change. Dedupe runs on event plus gateway reference under a unique constraint. The exact refund event name is unconfirmed. The builder confirms the name from Paystack docs before reversal work.

**Rationale**: Raw-byte verification defeats re-serialization attacks. Re-verification defeats forged webhooks. Async processing meets gateway timeouts. Dedupe keys make retries safe.

**Alternatives considered**: New `Paystack-Signature` timestamped headers stay as a future upgrade. Synchronous fulfilment inside the webhook handler was rejected because gateway timeouts would mark paid gifts as failed.

## 4. Bank Transfer Without Proof Uploads

**Decision**: The service requests one dedicated virtual account per contribution from the gateway. The member pays into that account. The gateway sends `charge.success` on payment. The service settles the matching pending contribution. Members upload zero proof. The service deactivates the virtual account after settlement, failure, or 24-hour expiry. Deactivation recycles the gateway account quota.

**Rationale**: A dedicated account per contribution binds the payment to the gift with no member typing and no manual review.

**Alternatives considered**: One static church account with member-quoted references was rejected because wrong or missing references cause matching failures and review queues.

## 5. Supported Currencies

**Decision**: Version 1 charges NGN and USD only. The service rejects GBP and all other currencies with 400. GBP support waits for a follow-up specification after gateway selection. This follows owner answer A from research-driven clarification on 2026-12-10.

**Rationale**: Paystack exposes no GBP charge currency for this integration. Two supported currencies keep reconciliation exact.

**Alternatives considered**: Charging an NGN equivalent for GBP intent was rejected by the owner in favor of a clean two-currency version 1 with GBP deferred.

## 6. Totals and Reconciliation Matching

**Decision**: Totals appear as one subtotal per currency over settled records only. The service never converts. Reconciliation matches gateway reference plus amount plus currency. Mismatches stay pending and raise review alerts.

**Rationale**: Per-currency sums keep every total exactly auditable. Three-way matching blocks partial-payment fulfilment.

**Alternatives considered**: Base-currency conversion was rejected by the owner because it needs an exchange-rate source and breaks exact-sum audit.

## 7. Idempotency Scope

**Decision**: Idempotency keys are unique inside each church. The same key in another church starts a separate submission. Repeats with the same payload return the original record. Repeats with different payloads return 409.

**Rationale**: Per-church scope keeps duplicate handling inside the tenant boundary and prevents cross-church record linkage.

**Alternatives considered**: Global key uniqueness was rejected because a collision could surface another church record.

## 8. Status Machine and Reversals

**Decision**: States are pending, settled, reversed, and failed. Pending becomes settled or failed. Settled becomes reversed after a gateway refund or chargeback. Movement is forward only. Reversed records leave totals but stay visible for audit. A pending record without confirmation for 24 hours moves to failed.

**Rationale**: A terminal reversed state records refunds without rewriting history or breaking the forward-only rule.

**Alternatives considered**: Keeping settled records unchanged on refund was rejected by the owner. Silent deletion was never an option because audit must survive.

## 9. Roles and Tenant Isolation

**Decision**: Church-admins govern categories for their own church. Super-admins govern everywhere. No new roles exist in version 1. Scope derives from verified server claims. Denials return 403 with zero side effects. Filters run in the database query before pagination.

**Rationale**: The existing permission model already carries scoped authority and audit coverage. Query-level scoping defeats IDOR and cross-tenant leaks.

**Alternatives considered**: A dedicated contribution-manager role was rejected by the owner to keep the permission surface lean.

## 10. Service Shape and Quality Gates

**Decision**: The new module at `src/api/contributions-service/` copies the audit ledger service shape: Spring Boot 4, Java 25, Flyway migrations, mTLS filter, scope resolver, Kafka consumer with idempotent ingest, transactional outbox relay, Testcontainers integration tests. Gates stay identical: Checkstyle 200/35 ceilings, SpotBugs, JaCoCo 95% instruction and branch, `./mvnw -B verify` per module.

**Rationale**: A proven sibling shape removes structural risk. Identical gates keep CI green by construction.

**Alternatives considered**: A new structure was rejected because it adds review surface with zero behavioral gain.
