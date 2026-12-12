# Threat Model: Contributions Service

Branch `022-contributions-service`. Spec `spec.md` holds full truth. Data model `data-model.md` sections 5-7 hold state rules.

All sentences use ASD-STE100. Each sentence carries one fact. Each sentence uses simple present verbs. Each sentence uses active voice.

## 1 Scope

This review covers T053 only. It covers the built code in `contrib/security/*`, `contrib/messaging/ContributionWebhookConsumer.java`, `contrib/service/ContributionService.java`, and controllers. It maps trust boundaries to defenses in code. It cites negative tests as evidence.

## 2 Trust Boundaries

The member boundary crosses the internet into `ContributionController`. The admin boundary crosses the portal into `AdminCategoryController` and `AdminReportingController`. The gateway boundary crosses Paystack into `ContributionWebhookConsumer.receiveWebhook`. The service boundary crosses mTLS into `MtlsAuthFilter.doFilterInternal`. The data boundary crosses JPA into church-scoped repositories. The event boundary crosses Kafka through `OutboxRelay`.

Server claims own the scope. Client input never owns the scope. The design denies closed on missing identity.

## 3 IDOR And Cross-Tenant Access

### 3.1 Client-Supplied Church ID

Threat: an attacker sends `church_id` of Church B. The service reads records of Church B.

Defense: `ScopeResolver.resolveChurchScope` derives scope from the verified caller only. `ContributionController.scopeOf` converts the resolved scope to Long. `ContributionService.submit` loads the category with `findByChurchIdAndId`. `ReportingService.churchIdOf` resolves the caller church before any query. Every query filters by `churchId` first.

Evidence: `ReportingIsolationTest.crossChurchReadIsDeniedWithZeroSideEffects` asserts 403 and `SCOPE_DENIED`. It asserts record counts stay equal. `CheckoutContractTest.submitCrossChurchCategory_denied` repeats the denial for shape mapping only.

### 3.2 Stale Scope And Multi-Church Claims

Threat: an attacker reuses a stale token. The token carries zero or two churches. The service grants the wrong scope.

Defense: `ScopeResolver.resolveChurchScope` throws `ScopeDeniedException` on null caller. It throws on unverified caller. It throws when the church set size differs from one. `AdminCategoryController.verifiedContext` builds the caller from authentication only. `AdminReportingController.requireCaller` builds the caller from authentication only.

Evidence: `ReportingIsolationTest.crossChurchAdminListDeniedWithScopeCodeAndZeroSideEffects` asserts 403 and scope code on conflicting scope. It asserts zero record disclosure. `CategoryGovernanceTest.memberWriteDeniedWith403AndZeroRecords` asserts 403 with zero records. `ReportingContractTest.crossChurchTotals_returns403WithZeroSideEffects` repeats the denial for shape mapping only.

## 4 Privilege Escalation And Self-Role

### 4.1 Member Takes Admin Action

Threat: a member calls `POST /admin/categories`. The service creates a category.

Defense: `CategoryGuard.requireCategoryAdmin` allows `church-admin` in own church only. It allows `super-admin` in any church. It denies null caller. It denies blank subject. It denies unknown roles. `CategoryService.requireCategoryAdmin` repeats the check with `ScopeResolver.requireScopeMatch`.

Evidence: `CategoryGuardTest.memberOwnChurch_denied403` asserts `ForbiddenException`. `CategoryGuardTest.unknownRoles_deniedNoNewRoles` asserts denial for auditor and finance roles. `CategoryContractTest.createAsMember_denied403WithErrorShapeAndNoSideEffects` asserts 403 and zero side effects.

### 4.2 Self-Grant Of Super-Admin

Threat: an attacker grants `super-admin` to self. The attacker governs all churches.

Defense: `SuperAdminGrantStore.grant` rejects blank subject. It rejects blank issuer. It rejects subject equal to issuer. It rejects issuer without stored grant. `SuperAdminGrantStore.revoke` removes the grant at once. Revocation stays idempotent.

Evidence: `CategoryGuardTest.superAdminAnyChurch_allowed` asserts only true super-admin passes. `CategoryGovernanceTest.crossChurchAdminWriteDeniedWith403AndZeroSideEffects` asserts 403 with zero side effects. `CategoryContractTest.crossChurchAdminWrite_deniedWithoutDisclosure` repeats the denial for shape mapping only. No test grants self-role. The code path throws `GrantDeniedException`.

## 5 Broken Object And Function Auth

### 5.1 Object-Level Bypass On Receipt

Threat: an attacker guesses a contribution ID. The attacker reads a receipt of another church.

Defense: `ContributionController.receipt` scopes the lookup with `findByChurchIdAndId`. It throws `ForbiddenException` on miss. It never falls back to unscoped lookup. `ContributionController.memberOf` derives member ID from the verified subject.

Evidence: `ReportingIsolationTest.crossChurchReadIsDeniedWithZeroSideEffects` asserts 403 on foreign ID. It asserts church counts stay unchanged. `CheckoutFlowTest` reads receipts only with the owning member caller.

### 5.2 Function-Level Bypass On Category Admin

Threat: an attacker calls `PUT /admin/categories/{id}` without role. The service updates the category.

Defense: `AdminCategoryController.resolve` runs `CategoryGuard.requireCategoryAdmin` before the service. `CategoryService.create` runs `requireCategoryAdmin` again. `CategoryService.update` runs `requireCategoryAdmin` again. `CategoryService.deactivate` runs `requireCategoryAdmin` again. `CategoryService.loadScoped` loads with `findByChurchIdAndId`.

Evidence: `CategoryGovernanceTest.memberWriteDeniedWith403AndZeroRecords` asserts 403 with zero records. `CategoryGuardTest.churchAdminOtherChurch_denied` asserts denial across churches. `MtlsAuthFilterTest.missingIdentity_deniesWithGeneratedCorrelationId` asserts 401 and `NO_IDENTITY`. `CategoryContractTest.listAsMember_denied403` repeats the denial for shape mapping only.

## 6 Credential And Session Handling

### 6.1 mTLS Identity Spoof

Threat: an attacker presents a missing certificate. The attacker presents an expired certificate. The attacker presents a revoked service.

Defense: `MtlsAuthFilter.doFilterInternal` denies null identity with 401. It denies revoked service with 401. `MtlsAuthFilter.verifyChain` checks validity dates. It rejects certificates older than 90 days. It checks the chain trust. `MtlsAuthFilter.normalize` enforces the service-name pattern. It enforces the allow list.

Evidence: `MtlsAuthFilterTest.missingIdentity_deniesWithGeneratedCorrelationId` asserts 401 and `NO_IDENTITY`. `MtlsAuthFilterTest.revokedService_deniesAndEchoesTrimmedCorrelationId` asserts denial on revoked service. `MtlsAuthFilterChainTest.expiredChain_denies` asserts denial on expired chain. `CheckoutContractTest.webhookInvalidSignature_causesNoStateChange` asserts 401 for shape mapping only.

### 6.2 Webhook Forgery

Threat: an attacker posts an unsigned webhook. The attacker replays a captured payload. The service settles a fake gift.

Defense: `ContributionWebhookConsumer.verifySignature` fails closed on blank secret. It fails closed on blank signature. It parses hex strictly. It compares with `MessageDigest.isEqual`. `ContributionWebhookConsumer.receiveWebhook` verifies before parsing. `ContributionWebhookConsumer.settleAsync` calls `confirmedByGateway` before `applyTransfer`.

Evidence: `CheckoutContractTest.webhookInvalidSignature_causesNoStateChange` asserts 401. It asserts status stays not settled. `CheckoutFlowTest.checkoutSettlesExactlyOnceWithReplayAndConflictGuards` asserts one settled record after duplicate delivery.

### 6.3 Predictable Credentials

Threat: the service generates a guessable reference. The service logs a secret. The attacker hijacks payment.

Defense: `ContributionService.submit` generates `c-` plus random UUID. `ContributionWebhookConsumer` never logs references or amounts. `IdempotencyService.replayOrThrow` logs codes only. Application config stores zero secrets. Secrets arrive from environment only.

Evidence: `CheckoutFlowTest` asserts a non-blank gateway reference. `ExceptionScrubberTest.secretValueShapesRedacted` asserts secret shapes stay redacted. `ErrorHandlerTest.bodiesContainZeroSecrets` asserts bodies hold zero secrets.

### 6.4 E2E Weakened Mode

The E2E override excludes the Spring Boot security auto-configuration. Proof scripts and the mobile bridge exercise the test-bearer path only. Certificate-chain proof lives in `MtlsAuthFilterChainTest` unit tests.

## 7 Injection And Serialization

### 7.1 Input Injection

Threat: an attacker sends SQL metacharacters. The attacker sends path characters in references. The service stores unsafe values.

Defense: `ContributionValidator.checkGatewayReference` allows letters, digits, dot, hyphen, and equals only. It limits length to 1-128. `ContributionValidator.checkIdempotencyKey` enforces the same token rule. `ContributionValidator.checkAmount` requires positive minor units. `ContributionValidator.checkCurrency` allows NGN and USD only. Controllers parse IDs with `Long.valueOf` and fail closed.

Evidence: `CheckoutRulesTest.referenceCharsetRejected` asserts `GATEWAY_REFERENCE_INVALID`. `CheckoutRulesTest.referenceOver128Rejected` asserts rejection over 128 chars. `CheckoutRulesTest.idempotencyKeyCharsetEnforced` asserts `IDEMPOTENCY_KEY_INVALID`. `CheckoutContractTest.submitGbp_rejectedWith400` asserts 400.

### 7.2 Deserialization Abuse

Threat: an attacker sends unknown JSON fields. The attacker sends crafted audit payloads. The service executes unsafe code.

Defense: `JacksonConfig.objectMapper` disables fail on unknown properties. It writes dates as ISO-8601. It pins UTC timezone. `ContributionAuditEvent.serializePayload` uses the shared mapper. Manual string building stays prohibited. `ContributionWebhookConsumer.readJson` throws `ValidationFailedException` on bad body.

Evidence: `ReportingContractTest.recordsWithAllFilters_returns200AndForwardsFiltersToQuery` asserts shape holds. `CheckoutContractTest.contributionShape_usesCanonicalCodes` asserts canonical codes only. No test builds JSON by hand.

## 8 Leakage Through Logs, Responses, Cache, And Errors

### 8.1 Secret Leakage In Logs

Threat: an error log carries a token. An audit row carries a signing secret. A reviewer copies the secret.

Defense: `ExceptionScrubber.scrub` replaces credential values with `[REDACTED]`. `ExceptionScrubber.logWarn` logs code, correlation, and field only. `ExceptionScrubber.codeFor` maps failures to fixed codes. `ContributionAuditEvent` holds actor, action, entity, reason, and time only. It holds zero secret fields.

Evidence: `ExceptionScrubberTest.scrubbedFailureHoldsOnlyCodeFieldCorrelation` asserts scrubbed failures hold code only. `ExceptionScrubberTest.logWarnEmitsOnlyCodeCorrelationField` asserts logs carry code only. `ErrorHandlerTest.bodiesContainZeroSecrets` asserts bodies hold zero secrets.

### 8.2 Disclosure In Error Responses

Threat: an error response leaks a stack trace. It leaks an internal path. It leaks another church ID.

Defense: `ErrorHandler` returns code, message, and correlation only. `ErrorHandler.handleForbidden` returns fixed `FORBIDDEN`. `ErrorHandler.handleScopeDenied` returns fixed `SCOPE_DENIED`. `ErrorHandler.handleUnknown` returns `INTERNAL_FAULT`. It never returns exception text. `ContributionController.receipt` maps miss to 403 with zero disclosure.

Evidence: `ReportingIsolationTest.crossChurchReadIsDeniedWithZeroSideEffects` asserts 403 and `SCOPE_DENIED`. It asserts zero record disclosure. `CategoryContractTest.crossChurchAdminWrite_deniedWithoutDisclosure` repeats the denial for shape mapping only.

### 8.3 Cache Cross-Talk

Threat: a cache returns Church A records to Church B. Totals mix churches.

Defense: `ScopeResolver` keeps zero state. It caches zero authentication data. `ReportingService.records` resolves church on each call. `TotalsPresenter.subtotals` sums the scoped list only. No shared cache exists in version 1.

Evidence: `ReportingIsolationTest.reportsStayScopedWithExactFiltersAndPerCurrencySettledTotals` asserts per-church rows. It asserts NGN and USD subtotals match settled sums. It asserts size equals two keys.

## 9 Exposed Ports And Admin Surfaces

### 9.1 Open Management Endpoints

Threat: an attacker scans management ports. The attacker reads env or config. The attacker triggers shutdown.

Defense: `application.yaml` exposes health, info, prometheus, and metrics only. It never exposes env or config. `MtlsAuthFilter.shouldNotFilter` skips health and info only. `ErrorHandler` maps framework errors to fixed codes. Server port reads from `SERVER_PORT` with default 85.

Evidence: Config review shows `management.endpoints.web.exposure.include` holds four safe names. No test hits env or config. `MtlsAuthFilterTest.missingIdentity_deniesWithGeneratedCorrelationId` proves auth stays on. Section 6.4 states the E2E weakened mode.

### 9.2 Internal Webhook Exposure

Threat: an attacker calls `/internal/webhooks/paystack` directly. The attacker settles without payment.

Defense: `ContributionWebhookConsumer.receiveWebhook` requires HMAC-SHA512. It requires gateway confirmation via `confirmedByGateway`. It matches reference, amount, and currency. Unmatched references stay pending with `UNMATCHED` row.

Evidence: `CheckoutContractTest.webhookInvalidSignature_causesNoStateChange` asserts 401 on bad HMAC. `ReconciliationRulesTest.mismatchHoldKeepsPendingWithMismatchRow` asserts pending plus mismatch row. `BankTransferFlowTest` covers the same hold path.

## 10 Race, Duplicate, And TOCTOU

### 10.1 Double Submit

Threat: a client retries a submit. The service creates two contributions. The member pays twice.

Defense: `Contribution` carries unique key on `church_id` plus `idempotency_key`. `IdempotencyService.findExisting` scopes lookup by church. `IdempotencyService.replayOrThrow` returns the original on same payload. It throws `ReferenceConflictException` on different payload. `ContributionService.submit` checks the key inside the transaction.

Evidence: `CheckoutRulesTest.idempotencySamePayloadReturnsOriginal` asserts replay returns the record. `CheckoutRulesTest.idempotencyDifferentPayloadConflicts409` asserts conflict. `CheckoutRulesTest.idempotencyScopedPerChurch` asserts same key in another church starts clean. `CheckoutFlowTest` asserts same key returns same ID and same key with new amount gets 409.

### 10.2 Duplicate And Out-Of-Order Webhook

Threat: the gateway sends two copies. The gateway sends events out of order. The service double-settles.

Defense: `PaymentReconciliation` dedupes on `gatewayEventId` plus `gatewayReference`. `ContributionWebhookConsumer.isDuplicate` checks the store first. `ContributionService.settle` returns early on seen event. `ContributionService.transition` applies `canTransitionTo` only. Settled never returns to pending.

Evidence: `CheckoutFlowTest.checkoutSettlesExactlyOnceWithReplayAndConflictGuards` asserts one settled record after duplicate webhook. `ReconciliationRulesTest.settledNeverReturnsToPending` asserts denial. `ReconciliationRulesTest.failedNeverReturnsToSettled` asserts denial. `CheckoutRulesTest.entityNeverReturnsToPending` asserts `IllegalStateException`.

### 10.3 Refund And Timeout Race

Threat: a refund arrives during settlement. A timeout fires after settlement. The record flips wrongly.

Defense: `Contribution.canTransitionTo` allows pending to settled or failed only. It allows settled to reversed only. `Contribution.transitionTo` throws on illegal move. `ReversalService.applyRefund` moves settled to reversed only. `SettlementTimeoutService.isExpired` fires after 24 hours only. `TotalsPresenter.subtotals` counts settled only.

Evidence: `ReconciliationRulesTest.refundMovesSettledToReversed` asserts settled becomes reversed. `ReconciliationRulesTest.refundRejectsPendingRecord` asserts rejection. `ReconciliationRulesTest.pendingExpiresAfter24Hours` asserts 24-hour expiry. `ReportingIsolationTest` asserts totals exclude pending and reversed.

## 11 Coverage Summary

Unit tests cover validator, guard, idempotency, transitions, and reconciliation. Contract tests cover category, checkout, bank transfer, and reporting. Integration tests cover checkout flow, bank transfer flow, category governance, and reporting isolation. Negative tests assert 401 on missing identity. They assert 403 on cross-tenant reads. They assert 403 on member admin writes. They assert 409 on key conflict. They assert 400 on GBP and crypto.

## 12 Risk Register

No known HIGH or CRITICAL finding stays unremediated. The table lists accepted risks only.

| ID | Risk | Severity | Owner | Rationale | Expiry |
|----|------|----------|-------|-----------|--------|
| R-001 | Test bearer tokens exist in controllers | LOW | Hirekaan Micheal Hemen | Contract-test seam only. Production uses verified authentication. | 2027-03-10 |
| R-002 | In-memory super-admin grants need restart-safe store | MEDIUM | Hirekaan Micheal Hemen | JPA switch interface exists. Single instance holds truth now. | 2027-03-10 |

This review records zero HIGH findings. This review records zero CRITICAL findings. The two accepted risks carry owner, rationale, and expiry.
