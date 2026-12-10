# Feature Specification: Append-Only Audit Log Ledger

**Feature Branch**: `021-audit-log-ledger`

**Created**: 2026-12-09

**Status**: Draft

**Input**: User description: "Create a standalone append-only audit log microservice acting as a system ledger for recording security, authentication, credential and super-admin profile changes, role/scope updates, and data mutations across church, member, and admin workflows, executed by a 27-agent squad (5 backend: 2 principal, 3 senior; 4 frontend web: 2 principal, 1 web architect, 1 senior; 4 mobile; 3 QA: 1 principal, 2 senior; 2 UI/UX: 1 principal, 1 senior; 3 principal infra; 3 principal DBAs; 6 security: 3 red team, 3 defensive security) running up to 10 subagents or parallel workers at a time across ledger immutability, tenant access scoping, and redaction/query sections on disjoint files to speed up drafting. Write all specifications, plans, and audit outputs strictly in ASD-STE100 (Simplified Technical English) with Hirekaan Micheal Hemen as sole human decision-maker."

**Decision Owner**: Hirekaan Micheal Hemen is the sole human decision-maker. The process requires no other human sign-off.

**Language Rule**: This document uses ASD-STE100. It uses short clear sentences. It uses active voice. It uses one term for one thing.

## Clarifications

### Session 2026-12-09

- Q: What scope defines idempotency key uniqueness for Audit Events? → A: Global — one key value maps to one Audit Event across the full ledger.
- Q: How does the Service authenticate producer calls for sync and async ingestion? → A: Mutual TLS with service identity for sync API and async messaging.
- Q: What sustained ingest rate and burst size must the Service sustain without loss? → A: 200 events per second sustained, 2000 event burst.
- Q: What maximum page size must the Service enforce for paged reads? → A: 100 records per page maximum.
- Q: Does version 1 include the legal hold removal path, or does version 1 forbid all removal? → A: Version 1 forbids all removal — defer hold procedure to later governance.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Append Immutable Security Events (Priority: P1)

A producer sends a security event. The Service stores the event as a new Audit Event. The Service never changes a stored Audit Event. The Service never deletes a stored Audit Event.

**Why this priority**: This story gives the core ledger value. Without it no audit trust exists.

**Independent Test**: Send one authentication attempt. Read the Audit Event back. Try to change it. Try to delete it. Verify the store rejects both tries and keeps the record unchanged.

**Acceptance Scenarios**:

1. **Given** a valid business action occurs, **When** the producer sends an Audit Event with mandatory metadata, **Then** the Service stores one new Audit Event with a server-assigned UTC timestamp and returns a durable identifier.
2. **Given** a stored Audit Event exists, **When** an actor sends an update request for that Audit Event, **Then** the Service rejects the request with a defined denial code and keeps the Audit Event unchanged.
3. **Given** a stored Audit Event exists, **When** an actor sends a delete request for that Audit Event, **Then** the Service rejects the request with a defined denial code and keeps the Audit Event readable.

---

### User Story 2 - Ingest Events Reliably With Idempotency (Priority: P1)

A producer sends church, member, and admin events through sync API and async messaging. The Service stores each unique event once. Retries do not create duplicates. Retries do not change stored records.

**Why this priority**: Producers retry on timeout. Duplicates destroy ledger trust.

**Independent Test**: Send one role update with an idempotency key. Retry with the same key. Verify the Service stores one Audit Event and returns the original identifier.

**Acceptance Scenarios**:

1. **Given** a producer sends a valid role update with a new idempotency key, **When** the Service receives the request, **Then** the Service stores one Audit Event and returns success.
2. **Given** a producer retries the same event with the same idempotency key, **When** the Service receives the retry, **Then** the Service returns success without creating a second record and without changing the stored record.
3. **Given** a producer sends an event without an idempotency key, **When** the Service receives the request, **Then** the Service rejects the request with a validation error.

---

### User Story 3 - Redact Secrets Before Storage And Before Response (Priority: P1)

A producer sends payloads that contain secrets. The Service removes secrets before storage. The Service removes secrets before response. Logs, metrics, traces, and error replies contain zero secrets.

**Why this priority**: The ledger stores sensitive actions. Raw secrets in the ledger create a severe leak.

**Independent Test**: Send an event with a password, a token, and an API key in nested fields. Read the stored Audit Event. Inspect logs and error replies. Verify all copies show a redacted marker and no raw secret.

**Acceptance Scenarios**:

1. **Given** an ingress payload contains a password, a token, and an API key, **When** the Service stores the Audit Event, **Then** the stored Audit Event shows the redacted marker in each secret field and holds zero raw secrets.
2. **Given** a stored Audit Event holds redacted secrets, **When** a caller reads the Audit Event, **Then** the response shows the redacted marker and holds zero raw secrets.
3. **Given** storage fails three times, **When** the Service handles the failure, **Then** the Service returns the same error code and message on each call, writes zero secrets to logs and traces, and moves the Audit Event to the fallback buffer.

---

### User Story 4 - Enforce Church Scope On Every Read (Priority: P2)

A church admin queries the ledger. The Service returns only events for the admin church. A super-admin reads across churches only under explicit scoped approval.

**Why this priority**: Cross-church reads break tenant trust and violate zero-trust rules.

**Independent Test**: Query as church A admin. Query church B data as church A admin. Verify the first query returns only church A events. Verify the second query fails with a forbidden code and returns no events.

**Acceptance Scenarios**:

1. **Given** an authenticated church admin with church ID C-A, **When** the admin queries Audit Events, **Then** the Service returns only events with church ID C-A.
2. **Given** an authenticated church admin with church ID C-A, **When** the admin queries events with church ID C-B, **Then** the Service denies the request with a forbidden code and returns no events.
3. **Given** an authenticated super-admin without an approved cross-church grant, **When** the super-admin queries events across churches, **Then** the Service denies the request with a forbidden code.

---

### User Story 5 - Query And Page Audit Events Deterministically (Priority: P2)

An authorized auditor filters events by actor, target, category, outcome, correlation, and time. Pages return in stable order. Page size stays bounded.

**Why this priority**: Auditors must find exact events fast during incident review.

**Independent Test**: Store 250 events in one church scope. Request page 1 and page 2 with the same filters and sort. Verify pages hold disjoint events in stable order with no gaps and no duplicates.

**Acceptance Scenarios**:

1. **Given** 250 matching Audit Events in one church scope, **When** the reader requests page 1 and page 2 with the same filters and sort, **Then** the Service returns disjoint pages in stable order with no duplicates and no omissions.
2. **Given** an auditor filters by correlation ID and UTC time range, **When** the Service runs the query, **Then** the Service returns only matching events in the scope and reports the correct total count.
3. **Given** a query requests a page size above the maximum bound, **When** the Service runs the query, **Then** the Service clamps the size to the maximum and returns a bounded page.

---

### Edge Cases

- Direct storage access bypasses the Service layer. The storage layer still blocks the change and the delete. The system records the blocked attempt for review.
- Duplicate event identifier arrives. The Service keeps the first Audit Event. The Service rejects the second record.
- Clock adjustment or leap second occurs. The Service keeps timestamps monotonic. The Service never assigns an earlier timestamp than the last stored timestamp.
- Nested secrets hide in mutation metadata objects and arrays. The Service redacts secrets recursively and replaces unreadable values with the redacted marker.
- Producer resends the same message after a timeout. The Service stores one Audit Event and returns the original identifier.
- Storage or message transport stays unavailable during ingestion. The Service queues to the fallback buffer or rejects with a defined retryable code. The Service loses zero acknowledged Audit Events and restores full ingestion after recovery.
- High-volume burst arrives with out-of-order and skewed timestamps. The Service appends each Audit Event once. Reads order by ledger sequence, then event identifier. The Service keeps original event time plus server time as data only.
- Query specifies an inverted UTC time range. The Service rejects the query as invalid.
- Caller presents conflicting church IDs. The Service denies the request.
- Legal hold requires restricted removal. Version 1 forbids all removal. A later governance decision defines the hold procedure.

## Requirements *(mandatory)*

### Functional Requirements

**Ledger immutability and tamper resistance**

- **FR-001**: The Service MUST provide a create operation for Audit Events. The Service MUST provide a read operation for Audit Events. The Service MUST provide no update operation. The Service MUST provide no delete operation.
- **FR-002**: The Service MUST record mandatory metadata for each Audit Event including event identifier, church identifier, actor identifier, actor role, actor scope, target type, target identifier, category, action, source service, correlation identifier, and outcome. The server assigns the event identifier as UUID on append when the producer omits it. The server accepts a producer-supplied UUID as the event identifier. The server rejects a duplicate event identifier and keeps the first record.
- **FR-003**: The server MUST assign the timestamp for each Audit Event. The timestamp MUST use UTC. The timestamp MUST stay monotonic. The client MUST NOT supply the timestamp.
- **FR-004**: The Service MUST record sanitized before-context and after-context for each state change. The sanitized context MUST hold no password, no token, and no secret.
- **FR-005**: The system MUST deny update permission to standard roles. The system MUST deny delete permission to standard roles. The system MUST grant write permission for append only.
- **FR-006**: The storage layer MUST block each update attempt on stored Audit Events. The storage layer MUST block each delete attempt on stored Audit Events. The block MUST apply to all roles with no exception in version 1. These three rules form defense in depth. FR-001 removes the operation at the API. FR-005 removes the permission at the role. FR-006 blocks the write at the store.
- **FR-007**: The system MUST verify ledger integrity. Verification MUST detect each missing record. Verification MUST detect each altered record. Verification MUST detect each reordered record.
- **FR-008**: The system MUST run verification every 5 minutes. Detection lag MUST NOT exceed 5 minutes. The system MUST report each verification result. The report MUST identify the first failed Audit Event by event identifier. The report MUST show pass status or fail status for each verified range.

**Event coverage and ingestion contracts**

- **FR-009**: The Service MUST accept one Audit Event per ingestion request from each producer. One service owns all appends.
- **FR-010**: The Service MUST require producer name, event type, actor identifier, church identifier, occurred-at time, and idempotency key for each Audit Event. The event identifier is optional in the request.
- **FR-011**: The Service MUST accept security events for authentication attempts, session rotations, password rotations, credential issuance, and credential revocation.
- **FR-012**: The Service MUST accept admin events for super-admin profile changes, role updates, permission updates, and scope updates.
- **FR-013**: The Service MUST accept domain events for church mutations, member mutations, and admin workflow mutations. All listed categories in FR-011 through FR-013 use one shared ingest path. ENUM validation covers each category and each action. Validation accepts each listed category and action. Validation rejects each unknown category and each unknown action.
- **FR-014**: The Service MUST accept Audit Events through sync internal API and through async messaging.
- **FR-015**: The Service MUST treat the idempotency key as globally unique across the full ledger. The Service MUST reject a duplicate idempotency key without creating a new record and without changing the stored record.

**Redaction and secret-safe failure handling**

- **FR-016**: The Service MUST redact each secret at ingress before persistence. The Service MUST replace each secret value with the redacted marker.
- **FR-017**: The Service MUST redact each secret at egress before response. The Service MUST replace each secret value with the redacted marker before it returns any Audit Event.
- **FR-018**: The Service MUST never persist a raw secret. Persistence MUST store only the redacted marker for each detected secret field. FR-018 is the store invariant for FR-016 and FR-017.
- **FR-019**: The Service MUST exclude secrets from all logs, stack traces, metrics, and error responses. The Service MUST emit only the redacted marker, the field name, and the error code.
- **FR-020**: The Service MUST return a deterministic error response on failure. The error response MUST hold only a fixed error code, a fixed message, and a correlation identifier. The Service MUST use 400 for validation. The Service MUST use 401 for no identity. The Service MUST use 403 for forbidden or scope denial. The Service MUST use 409 for key conflict. The Service MUST use 429 for rate exceeded. The Service MUST use 503 for retryable failure.
- **FR-021**: The Service MUST bound retries to 3 attempts with backoff. The Service MUST move the Audit Event to MySQL table fallback_buffer after the third failure and keep ordering metadata.
- **FR-022**: The Service MUST keep the fallback buffer in MySQL table fallback_buffer across restarts. Kafka carries the replay signal only. The Service MUST replay the fallback buffer in ledger-intent order without duplicating stored Audit Events.

**Church access scoping, querying, and filtering**

- **FR-023**: The Service MUST derive church scope server-side from the verified caller identity on every read request.
- **FR-024**: The Service MUST deny the read request when church scope is missing, ambiguous, or unverified.
- **FR-025**: The Service MUST apply church scope as a mandatory query predicate before pagination on every list, search, and read query. It provides no export in version 1.
- **FR-026**: The Service MUST restrict church admins to Audit Events that carry their own church identifier.
- **FR-027**: The Service MUST grant cross-church reads to super-admins only with a valid grant. Hirekaan Micheal Hemen issues each grant. Each grant record holds super-admin identifier, church set, purpose, expiry date, and revocation flag. The Service MUST deny each read without a valid unexpired grant.
- **FR-028**: The Service MUST support indexed filtering by church identifier, actor identifier, target type, target identifier, event category, event action, outcome, correlation identifier, and UTC time range.
- **FR-029**: The Service MUST return deterministic paginated results with a maximum of 100 records per page and stable sort order.
- **FR-030**: The Service MUST authenticate each producer call with mutual TLS and verified service identity for sync API and async messaging. The Service MUST deny each unauthenticated producer call. Certificates MUST rotate every 90 days maximum. The Service MUST check revocation on each call. The Service MUST deny each revoked identity.

### Key Entities *(include if feature involves data)*

- **Audit Event**: One immutable ledger record. It holds event identifier, UTC server timestamp, church identifier, actor identity with role and scope, target type and identifier, category and action, source service, correlation identifier, outcome, and sanitized before-context and after-context. The server assigns the event identifier as UUID when the producer omits it.
- **Audit Ledger**: The full append-only store of Audit Events. It permits create and read only. It permits no update and no delete through normal paths.
- **Actor**: An authenticated user or service that causes an action. The Actor carries identity, role, and verified scope.
- **Church**: The tenant boundary for isolation. Church identifier scopes all writes and all reads. Tenant means Church in this document.
- **Target**: The object of the action. The Target carries type and identifier for church, member, credential, role, or profile objects.
- **Idempotency Key**: A producer-supplied unique key per event. It prevents duplicate storage on retry.
- **Correlation Identifier**: A value that links related actions across services. It supports end-to-end tracing.
- **Fallback Buffer**: A durable store in MySQL table fallback_buffer for undelivered Audit Events. It keeps ledger-intent order and survives restarts. Kafka carries the replay signal only.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Normal load means 200 events per second with nominal 2KB payloads. A producer appends an Audit Event in one write and receives a durable identifier in under 2 seconds under normal load.
- **SC-002**: An authorized auditor retrieves scoped Audit Events in ledger sequence order, then event identifier order, with complete payload and correct timestamp on first query attempt in 95% of trials.
- **SC-003**: The system rejects 100% of update attempts on stored Audit Events with a defined denial code and performs zero side effects.
- **SC-004**: The system rejects 100% of delete attempts on stored Audit Events with a defined denial code and performs zero side effects.
- **SC-005**: The system isolates Audit Events by Church and returns only the requesting Church events in 100% of scoped read tests.
- **SC-006**: The system redacts 100% of planted secrets in nested payload tests before persistence and stores zero cleartext secrets.
- **SC-007**: The system stores one Audit Event per idempotency key in 100% of duplicate delivery and retry tests.
- **SC-008**: The system sustains 200 events per second and absorbs a 2000 event burst with no loss, preserves ingestion order and completeness, and reports audit_ledger_ingest_delay_seconds and audit_ledger_ingest_loss_total to the operator.

## Verification Gates

- Unit tests cover touched logic at 95% or more branch coverage.
- Integration tests cover touched surfaces at 95% or more including routes, storage, messaging, and config boundaries.
- Contract tests cover 95% or more of public paths including success, validation error, authorization, idempotency, and compatibility cases.
- End-to-end tests or a traceable journey matrix cover 95% or more of in-scope critical journeys.
- Static checks pass with zero blocking findings including style, bug patterns, SAST, dependency risks, and secret scans.
- Negative security tests pass for update attempts, delete attempts, cross-tenant reads, and IDOR with exact denial codes and zero side effects.
- Integrity verification proves detection of missing, altered, and reordered records.

## Assumptions

- The Service runs as a standalone microservice with its own bounded context and its own persistence interactions.
- The platform uses externalized runtime configuration with no hardcoded secrets.
- Producers send UTC occurred-at time plus a unique idempotency key. The server assigns the authoritative ledger timestamp.
- Church admins access only their own Church data. Super-admin cross-church access needs explicit scoped approval.
- No bulk import and no public sign-up flow exist in version 1. Provisioning stays administrative.
- Mobile and web clients do not write directly to the ledger. They act through authorized backend producers.
- Retention and legal hold rules follow a later governance decision by Hirekaan Micheal Hemen. Version 1 keeps all Audit Events with no removal path and no silent purge.
- The AI squad runs up to 10 parallel workers on disjoint files. Workers merge into one conflict-free result. Hirekaan Micheal Hemen resolves all conflicts.
- PR #19 review remediation (all merged before merge): single-writer hash chain with startup reload and UNIQUE(prior_hash); deny-by-default mTLS with trust-store validation and 90-day issuance age; event_type allowlist plus ingest size caps; 500 INTERNAL_FAULT for non-retryable faults; fallback rows born retryable at attempt zero; grants enforce issuer at write time with explicit revoke before replacement; internal read endpoints stay closed until a server-side scope source exists.
- Occurred-at stays data-only in version 1 with no future or skew bound. Reads order by ledger sequence, so producer postdating cannot corrupt query order. A bound may follow in a later governance decision by Hirekaan Micheal Hemen.
