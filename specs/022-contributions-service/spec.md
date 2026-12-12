# Feature Specification: Contributions Service

**Feature Branch**: `022-contributions-service`

**Created**: 2026-12-10

**Status**: Draft

**Input**: User description: "Create and deliver a standalone contributions microservice as a lean foundation for future expansion specs, supporting Nigerian Naira (NGN), USD, and GBP (with cryptocurrency deferred pending gateway selection), end-to-end across backend, admin portal, and member-facing flows, executed by a 27-agent squad running up to 10 parallel workers at a time. Write all specifications, plans, and audit outputs strictly in ASD-STE100 with Hirekaan Micheal Hemen as sole human decision-maker and zero concurrent edits to the same file."

**Language rule**: This specification uses ASD-STE100 Simplified Technical English. Each sentence carries one instruction. Each sentence uses simple verbs in present tense.

**Note**: The Input quote predates clarification. Normative scope is NGN and USD only. GBP and cryptocurrency wait for follow-up specifications.

## Clarifications

### Session 2026-12-10

- Q: How must the service present aggregated totals when settled contributions use different currencies (NGN, USD, GBP)? → A: Show one subtotal per currency; never convert between currencies.
- Q: How must the service issue bank-transfer payment details for each pending contribution? → A: The gateway generates a dedicated virtual account per contribution and handles reconciliation (Short answer, maps to Option A).
- Q: Which roles may govern contribution categories in each church? → A: Only church-admins for their own church and super-admins govern categories. No new roles exist.
- Q: Must an idempotency key stay unique inside one church, or across all churches? → A: Keys stay unique inside each church. The same key in another church starts a separate submission.
- Q: How must the service handle a gateway refund or chargeback after a contribution is already settled? → A: The service moves the record to reversed. Totals drop the reversed amount. The original record stays visible.
- Q: Paystack charges NGN and USD only, not GBP. How must the service serve members who choose GBP? → A: The service rejects GBP with 400. GBP support waits for a follow-up specification.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Member gives through gateway checkout (Priority: P1)

A member opens the contribution list of his church. The member selects an active category. The member enters an amount in NGN or USD. The member pays through Paystack checkout. The gateway sends a webhook. The service verifies the payment. The contribution status changes to settled. The member sees a receipt.

**Why this priority**: This story delivers the core value. Money moves from member to church. Verification occurs without manual work.

**Independent Test**: A test member can complete a full checkout for one category and receive a settled receipt, with no admin reporting present.

**Acceptance Scenarios**:

1. **Given** an authenticated member of Church A and an active tithe category, **When** the member submits 5000 NGN through Paystack checkout and the gateway confirms payment, **Then** the contribution status becomes settled and a receipt shows the amount, the currency, and the category.
2. **Given** a submitted contribution with an idempotency key, **When** the member submits the same key again, **Then** the service returns the original contribution and creates zero duplicates.
3. **Given** a member of Church A, **When** the member requests categories, **Then** the service returns only active categories of Church A.

---

### User Story 2 - Admin governs contribution categories (Priority: P1)

An authorized admin opens the admin portal. The admin creates a category of type tithe, offering, or custom-other. The admin activates the category. Members can then discover the category. The admin deactivates the category when the church stops the collection. The service records each change in the audit trail.

**Why this priority**: Members cannot give without governed categories. Role control prevents unauthorized changes.

**Independent Test**: An authorized admin can create, activate, and deactivate one category, and each change appears in the audit trail with actor and timestamp.

**Acceptance Scenarios**:

1. **Given** an admin with the required category role in Church A, **When** the admin creates an offering category in NGN, **Then** members of Church A can discover the category after activation.
2. **Given** a user without the required role, **When** the user attempts to create a category, **Then** the service denies the request with 403 and records zero changes.
3. **Given** an active category with past contributions, **When** an admin deactivates the category, **Then** new submissions stop and past records stay unchanged.

---

### User Story 3 - Admin views records, totals, and audit trail (Priority: P2)

An authorized admin opens contribution records of his church. The admin filters records by category, status, and date. The admin views aggregated totals. The admin opens the audit trail for category changes and status transitions. The audit trail contains zero secrets.

**Why this priority**: Visibility proves trust. Totals must match settled records exactly. Audit data supports review.

**Independent Test**: An admin can filter records of his church and view totals that equal the sum of settled contributions, with no member flow present.

**Acceptance Scenarios**:

1. **Given** settled and pending contributions in Church A, **When** an admin requests totals, **Then** totals include only settled contributions of Church A.
2. **Given** an admin of Church A, **When** the admin requests records of Church B, **Then** the service denies the request with 403 and returns zero records.
3. **Given** a category change by an admin, **When** a reviewer opens the audit trail, **Then** the trail shows actor, action, timestamp, and reason code with zero API keys and zero signing secrets.

---

### User Story 4 - Bank transfer settles without proof upload (Priority: P2)

A member selects bank transfer for a contribution. The service provides gateway transfer details for the exact amount. The member pays from his bank. The gateway sends a webhook with the payment reference. The service matches the reference and settles the contribution. The member uploads zero proof.

**Why this priority**: Bank transfer is a required channel. Automatic matching removes manual proof review.

**Independent Test**: A test bank transfer with a valid gateway reference settles the matching pending contribution with no manual step.

**Acceptance Scenarios**:

1. **Given** a pending bank-transfer contribution with a reference, **When** the gateway webhook confirms the same reference, **Then** the status becomes settled exactly once.
2. **Given** a settled contribution, **When** a duplicate webhook arrives for the same reference, **Then** the service ignores the duplicate and keeps one settled record.
3. **Given** a gateway timeout with no confirmation, **When** the 24-hour period ends, **Then** the status becomes failed and the member can retry with a new attempt.

---

### Edge Cases

- An idempotency key collides with a different payload. The service rejects the second request with 409 and keeps the first record.
- Webhooks arrive out of order. The service applies only forward state transitions. The service never moves a settled record back to pending.
- Duplicate webhooks arrive. The service processes the first webhook. The service ignores later copies.
- The currency is invalid, unsupported, or GBP. The service rejects the submission with 400 before payment starts. GBP support waits for a follow-up specification.
- The category is inactive or the category belongs to another church. The service rejects the submission with 422 or 403.
- A user requests data of another church. The service denies the request with 403. The service records zero side effects.
- The gateway times out or the gateway fails. The contribution stays pending for 24 hours. The contribution then becomes failed. The member can retry.
- The webhook amount differs from the submitted amount. The service flags a reconciliation mismatch. The service keeps the contribution pending. The service records the mismatch in the admin review queue and in structured logs.
- A currency code outside NGN and USD appears (for example BTC). The service rejects it. Cryptocurrency support waits for gateway selection in a follow-up specification.
- The dedicated virtual account expires after 24 hours without payment. The contribution becomes failed. The service deactivates the account.
- A gateway refund or chargeback arrives for a settled contribution. The service moves the record to reversed. Totals drop the reversed amount. The original record stays visible for audit.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The service MUST scope all categories, contributions, queries, and totals to one church/tenant. The service MUST derive scope from verified server-side principal claims only.
- **FR-002**: The service MUST deny cross-tenant access with 403. Denial MUST cause zero state change and zero data disclosure.
- **FR-003**: The service MUST support category types tithe, offering, and custom-other. Each category MUST carry name, type, currency, status, minimum amount, maximum amount, and owning church.
- **FR-004**: Only church-admins (for their own church) and super-admins MUST create, update, activate, or deactivate categories. No new roles exist in this version. All other users MUST receive 403.
- **FR-005**: The service MUST accept only NGN and USD. The service MUST reject GBP and all other currencies with 400. GBP support waits for a follow-up specification.
- **FR-006**: The service MUST require an idempotency key for each contribution submission. Keys MUST be unique inside each church. The same key in another church MUST start a separate submission. A repeated key with the same payload MUST return the original record. A repeated key with a different payload MUST return 409.
- **FR-007**: Members MUST discover only active categories of their own church. Inactive categories MUST NOT appear in member discovery.
- **FR-008**: Members MUST submit contributions through Paystack checkout or bank transfer. For bank transfer, the service MUST request a dedicated virtual account from the gateway for each contribution. The member pays into that account. The service MUST NOT require manual transfer proof uploads.
- **FR-009**: The service MUST verify gateway webhooks through signatures before state changes. Unsigned or invalid webhooks MUST NOT change state.
- **FR-010**: The service MUST track status through `pending`, `settled`, `reversed`, and `failed`. Transitions MUST move forward only. Pending becomes settled or failed. Settled becomes reversed after a gateway refund or chargeback. A settled record MUST NEVER return to pending.
- **FR-011**: The service MUST handle duplicate webhooks idempotently. Each payment reference MUST settle at most one contribution.
- **FR-012**: The service MUST reconcile bank transfers by gateway reference against the dedicated virtual account automatically. Unmatched references MUST stay pending and record the mismatch in the admin review queue and in structured logs.
- **FR-013**: The service MUST expose church-scoped records with filters for category, status, and date range. Filters MUST apply in the database query before pagination.
- **FR-014**: Aggregated totals MUST equal the exact sum of settled contributions in scope. Totals MUST appear as one subtotal per currency (NGN total, USD total). The service MUST NOT convert between currencies. Pending, failed, and reversed records MUST NOT affect totals.
- **FR-015**: The service MUST emit structured audit events for category changes, status transitions, and sensitive access. Audit events MUST exclude secrets, API keys, signing secrets, and raw credentials.
- **FR-016**: The service MUST validate all inputs server-side. Amounts MUST be positive and within the category minimum and maximum. References MUST use letters, digits, dot, hyphen, and equals only. References MUST hold 1 to 128 characters.
- **FR-017**: The service MUST reject cryptocurrency payments until a follow-up specification selects a gateway.
- **FR-018**: The service MUST return standardized errors with codes and correlation IDs. Error responses MUST NOT disclose secrets or internal paths.

### Key Entities *(include if feature involves data)*

- **Church/Tenant**: The isolation boundary. It owns categories and contributions. It derives from the verified principal, never from client input.
- **ContributionCategory**: A named collection target. Key attributes: church, name, type (tithe, offering, custom-other), currency, active status, minimum amount, maximum amount.
- **Contribution**: One member gift. Key attributes: church, category, member, amount, currency, idempotency key, status (pending, settled, reversed, failed).
- **PaymentReconciliation**: The link between a gateway payment and a contribution. Key attributes: gateway reference, matched contribution, match result, virtual-account expiry, timestamps.
- **ContributionAuditEvent**: One immutable audit record. Key attributes: actor, action, church scope, reason code, timestamp, zero secret fields.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A member completes a checkout contribution and sees a settled receipt in under 3 minutes on a 3G connection or better.
- **SC-002**: 100% of duplicate webhook deliveries cause zero double-settled contributions in test runs.
- **SC-003**: 100% of cross-tenant access attempts in negative tests receive 403 with zero leaked records and zero side effects.
- **SC-004**: 99% of confirmed gateway payments reach settled status within 5 minutes of webhook receipt.
- **SC-005**: Admin totals match the exact per-currency sum of settled records in every test run, with zero mismatch and zero conversion.
- **SC-006**: 95% of first-time members complete a contribution without help in usability tests. This target guides design and stays non-binding for release.
- **SC-007**: Zero audit events in test runs contain secrets, API keys, or signing secrets.
- **SC-008**: The service rejects 100% of invalid-currency and inactive-category submissions before payment starts.

## Assumptions

- Paystack serves as the payment gateway, per `https://paystack.com/docs/api/`. Bank transfer uses gateway-issued transfer details and references. Members upload zero proof.
- Only authenticated members submit contributions. The platform has no public sign-up. Accounts come from administrative provisioning.
- Category roles reuse the existing church-admin and super-admin permission model. Hirekaan Micheal Hemen approves any new role.
- MySQL stores all durable contribution data through versioned migrations. Kafka carries contribution lifecycle events.
- Cryptocurrency, fee computation, and advanced reconciliation wait for follow-up specifications after gateway selection.
- Hirekaan Micheal Hemen is the sole human decision-maker. The 27-agent squad runs at most 10 parallel workers. Zero concurrent edits to one file occur. All outputs use ASD-STE100.
