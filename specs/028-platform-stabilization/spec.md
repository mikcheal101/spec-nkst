# Feature Specification: Platform Stabilization, Member-Only Mobile Scope, Contributions, and Immutable Audit Ledger

**Feature Branch**: `028-platform-stabilization`

**Created**: 2026-12-15

**Status**: Draft

**Input**: User description: "Specify the unified system stabilization, frontend standardization, mobile member-only scoping, member contributions and receipts experience, and immutable audit-ledger runtime and deployment wiring across the web portal, mobile application, backend services, and Kubernetes/Helm infrastructure. Run a 27-agent squad with up to 10 parallel workers on disjoint files. Follow Article VIII and Principle IX. Write in ASD-STE100. Do not commit or push until Hirekaan Micheal Hemen approves."

## Clarifications

### Session 2026-12-15

- Q: After the audit-ledger service is wired, which path serves the portal audit view? → A: Ledger is canonical read. The ledger service serves the portal audit view. Auth and announcement become producers only. The auth `/api/v1/audit-logs` endpoint stays for auth-local operations. Deduplication uses the event id.
- Q: Which exact set of bottom-bar destinations should the member app show? → A: Exactly 3 tabs. Status/Profile, Announcements, Contributions.
- Q: Which profile fields may a member update on the admin-created base profile? → A: Phone, email, address, and profile photo. Name, class, role, and church stay admin-controlled.
- Q: How long should a contribution idempotency key stay valid? → A: Until the payment intent reaches a final state (settled or failed), plus 24 hours for late webhooks.
- Q: Who may read ledger records through the portal? → A: Add a dedicated audit permission with read and view only. It has no create, no update, and no delete. Reads are scoped to the principal's authorized church subtree.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Member uses a focused mobile app (Priority: P1)

A signed-in member opens the mobile application. The member sees exactly 3 core tabs only. The member can change the password, view and update the profile, and read live announcements. The app does not show tier upgrade, communicant approval, an inert notifications tab, or sermons references. Leadership and admin accounts cannot use the member app.

**Why this priority**: The member app carries excess scope and mixed duties today. A clean member-only surface is the base for every later mobile flow, including contributions.

**Independent Test**: Sign in as a member. Confirm the tab count, run a password change, edit one profile field, open announcements, and try a leadership account. Each result is observable without other stories.

**Acceptance Scenarios**:

1. **Given** a signed-in member, **When** the app opens, **Then** the bottom bar shows exactly 3 destinations (Status/Profile, Announcements, Contributions), each touch target is at least 44x44 pixels, the layout is clean at 375px width, and the screen meets WCAG 2.1 AA contrast.
2. **Given** a signed-in member, **When** the member submits the current password and a valid new password with confirmation, **Then** the password changes and the session stays active.
3. **Given** a signed-in member, **When** the member opens the profile, **Then** the member sees the admin-created base profile, can update allowed fields, and receives clear status feedback.
4. **Given** a signed-in member, **When** the member opens announcements, **Then** live church- and tier-scoped announcements appear with loading, empty, and error states.
5. **Given** an ELDER, ADMIN, SUPER_ADMIN, PASTOR, DEACON, CHURCH_ADMIN, or leadership-title account, **When** it tries to use the member app, **Then** the session guard blocks it and no member data is shown.

---

### User Story 2 - Member gives and gets a receipt (Priority: P1)

An eligible member browses church contribution categories, pays in NGN, USD, or GBP by Paystack checkout or by bank transfer to the shown dedicated account, tracks the status, and reads or shares a receipt. Guest accounts cannot start a contribution.

**Why this priority**: Giving is a core member duty. It touches money, so access control, idempotency, and receipt integrity are critical.

**Independent Test**: As a Standard Member, list categories, submit one payment, retry the same submission, read the history, and open a settled receipt. Repeat as a Guest and confirm denial.

**Acceptance Scenarios**:

1. **Given** a Standard Member or Verified Communicant, **When** the member opens contributions, **Then** active church-scoped categories appear.
2. **Given** an eligible member, **When** the member enters a valid amount in NGN, USD, or GBP and confirms, **Then** one payment intent is created with a client-generated idempotency key.
3. **Given** a member who taps pay twice or retries, **When** the second request arrives, **Then** no duplicate payment intent exists.
4. **Given** a Guest account, **When** it opens contributions or calls the endpoint directly, **Then** the UI hides the feature and the API returns 403 Forbidden with no state change.
5. **Given** a member with settled and pending payments, **When** the member opens history, **Then** entries are paginated, filterable by category, status, currency, and date range, with per-currency totals and status badges.
6. **Given** a settled payment, **When** the member opens its details, **Then** the reference number, timestamp, and shareable confirmation details appear.

---

### User Story 3 - Auditor trusts the ledger (Priority: P2)

An authorized auditor reads the audit ledger through the portal. The ledger service starts in the local stack and in Helm. It accepts appends only. Database privileges and triggers stop edits and deletes. The hash chain detects tampering.

**Why this priority**: The ledger code exists but is not wired. An unwired immutable ledger gives no audit value.

**Independent Test**: Start the local stack. Read a record. Try an update through the API, through the runtime database user, and through direct SQL. Run the integrity check. Render Helm templates.

**Acceptance Scenarios**:

1. **Given** the local stack, **When** it starts, **Then** audit-db listens on host port 3311, the ledger service is healthy, and Liquibase applies the changelog with no port collision and no error.
2. **Given** a ledger entry, **When** a client sends PUT, PATCH, or DELETE, **Then** the service returns 405.
3. **Given** the runtime database user, **When** it runs UPDATE, DELETE, or TRUNCATE on a ledger table, **Then** the database rejects the statement by privilege or trigger.
4. **Given** an existing entry, **When** its stored values are altered out of band, **Then** the integrity check reports a mismatch.
5. **Given** a producer transaction, **When** the audit event is forwarded, **Then** forwarding occurs after commit and the producer never blocks.
6. **Given** the Helm chart, **When** `helm lint` and `helm template` run, **Then** both pass and the NetworkPolicy allows ingress from the gateway only and egress to audit-db and Kafka only.

---

### User Story 4 - Developer builds in a standard structure (Priority: P2)

A developer adds a web or mobile feature. Feature folders, layer files, and shared primitives are already in place. The developer does not find dead code or oversized mixed files.

**Why this priority**: Every later feature inherits this structure. Fixing it once lowers cost for all future work.

**Independent Test**: Inspect the tree. Confirm feature folders, layer separation, shared primitives, and zero dead exports. Confirm each file meets its size ceiling.

**Acceptance Scenarios**:

1. **Given** the web or mobile tree, **When** a reviewer walks one feature, **Then** views, hooks, validation, and API adapters are separate files with one-way dependency flow.
2. **Given** a repeated UI pattern, **When** the reviewer checks for it, **Then** exactly one shared accessible component exists for it and the component meets WCAG 2.1 AA.
3. **Given** the full tree, **When** the size gate runs, **Then** zero files exceed 180 lines (view), 200 lines (logic), 35 lines (function), or 300 lines (test).
4. **Given** the full tree, **When** the dead-code check runs, **Then** zero unused exports, files, hooks, styles, routes, fixtures, or scaffolding remain.

---

### User Story 5 - Owner controls delivery (Priority: P3)

Hirekaan Micheal Hemen reviews all outputs. No commit and no push occurs before the owner approves.

**Why this priority**: The owner is the sole decision-maker. The control protects the repository from unapproved change.

**Independent Test**: Check the working tree and the remote log. Confirm no new commit and no push exist for this feature.

**Acceptance Scenarios**:

1. **Given** completed work, **When** the owner has not approved, **Then** the tree holds uncommitted changes only.
2. **Given** owner approval, **When** the team commits and pushes, **Then** each action matches the approved scope.

---

### Edge Cases

- A Guest reaches contributions by deep link or direct API call. The UI hides the entry and the API returns 403 with zero state change.
- The user double-taps pay, or the network retries. The idempotency key returns the same payment intent.
- Checkout is cancelled or times out. The payment stays pending or becomes failed, and the member can retry safely.
- A bank transfer moves from pending to settled after the webhook. The receipt appears only after settlement.
- A category is deactivated during checkout. The submission fails closed with a clear message and no charge.
- History holds NGN, USD, and GBP entries. Totals stay separate per currency.
- One member or one tenant tries to read another member's contribution. The API denies with exact error codes and zero data leak.
- A leadership account tries the member app. The guard blocks it and keeps other sessions valid.
- A migration or runtime user tries to update or delete a ledger row. The privilege or trigger raises an SQL error.
- The ledger entry is altered directly. The hash chain check fails.
- The local stack starts with old volumes. Port 3311 stays free and no service port collides.
- The password change succeeds. The active session stays valid.

## Requirements *(mandatory)*

### Functional Requirements

**Frontend standardization (web and mobile)**

- **FR-001**: Web and mobile code MUST be organized by feature module. Each module MUST have one clear duty.
- **FR-002**: Each feature MUST separate presentational views, hooks and state orchestration, validation and normalization, and API and storage adapters into distinct files.
- **FR-003**: View components MUST NOT contain raw network payload handling or complex validation rules.
- **FR-004**: Dependencies MUST flow one way from views to hooks to validation and API modules. Reverse imports MUST NOT exist.
- **FR-005**: Files MUST stay within the ceilings: 180 lines per view file, 200 lines per logic file, 35 lines per function or method, and 300 lines per test file.
- **FR-006**: Repeated UI primitives (form fields, clear actions, dropdowns, modals, tables, action bars, badges, icons, status and error states) MUST exist once as shared accessible components with predictable props.
- **FR-007**: Shared components MUST meet WCAG 2.1 AA contrast, use ASD-STE100 copy, contain zero raw Unicode emojis, and work at desktop width and at 375px width.
- **FR-008**: Dead code MUST be removed. Dead code includes unreachable branches, unused exports, files, components, hooks, styles, routes, stale fixtures, and unrequested scaffolding. Active shared utilities and tests MUST be preserved.
- **FR-009**: Web administrative, staff, and clerk workflows MUST stay in the web portal. Mobile member workflows MUST stay in the mobile application.

**Mobile member-only scope and core flows**

- **FR-010**: The mobile application MUST remove the tier upgrade screen, the communicant approval screen including clerk approval mode, and the inert notifications tab from navigation and flows. Clerk approval MUST exist in the web portal only.
- **FR-011**: The mobile application MUST remove all sermons references, including guard entries, cache purge keys, upgrade text, copy, and test fixtures.
- **FR-012**: Mobile role and session guards MUST block leadership and admin accounts (ELDER, ADMIN, SUPER_ADMIN, PASTOR, DEACON, CHURCH_ADMIN, and leadership titles) and MUST preserve active member sessions.
- **FR-013**: The mobile bottom bar MUST show exactly 3 primary member destinations: Status/Profile, Announcements, and Contributions. Each touch target MUST be at least 44x44 pixels. The layout MUST be clean at 375px width.
- **FR-014**: Member sign-in MUST be clean. Unrequested guest placeholders and biometric placeholders MUST be removed.
- **FR-015**: A signed-in member MUST be able to change the password. The flow MUST validate the current password, the new password rules, and the confirmation. The flow MUST NOT drop a valid session.
- **FR-016**: A signed-in member MUST be able to view and update allowed profile fields on the admin-created base profile: phone, email, address, and profile photo. Name, member class, role, and church MUST stay admin-controlled. The flow MUST show clear status feedback.
- **FR-017**: Announcements MUST come from live church- and tier-scoped retrieval with loading, empty, and error states. Static placeholder data MUST be removed.

**Contributions and receipts**

- **FR-018**: Contribution access MUST be limited to authenticated Standard Member and Verified Communicant accounts scoped to their church. Onboarding gating means the member has completed first-login credential rotation. Verification gating means the member class is Standard Member or Verified Communicant. A member who fails either gate MUST receive 403 Forbidden with zero state change.
- **FR-019**: Guest accounts MUST be excluded from contribution UI, navigation, and backend endpoints. Direct navigation and direct API calls MUST fail closed with 403 Forbidden and zero state change.
- **FR-020**: Eligible members MUST be able to browse active church-scoped contribution categories, including tithes, offerings, and custom categories.
- **FR-021**: Members MUST be able to enter a valid amount in NGN and start a payment with a client-generated idempotency key. NGN is the only currency accepted for new money movement (owner decision); stored USD/GBP rows remain readable in history, filters, and per-currency totals (FR-025, FR-026).
- **FR-022**: Double-taps and retries MUST NOT create duplicate payment intents. An idempotency key MUST stay valid until its payment intent reaches a final state (settled or failed), plus 24 hours for late webhooks.
- **FR-023**: The system MUST support Paystack checkout and gateway-verified bank transfer or Dedicated Virtual Account details. Reconciliation MUST occur through backend gateway webhooks and references. In-app manual transfer proof upload MUST NOT exist.
- **FR-024**: Mobile code and device storage MUST hold zero Paystack secret keys, zero webhook secrets, and zero raw card or bank credentials.
- **FR-025**: Members MUST have paginated personal contribution history with filters for category, status, currency, and date range.
- **FR-026**: History totals MUST stay separate per currency. NGN, USD, and GBP MUST never be added together.
- **FR-027**: History MUST show status badges for pending, verified or settled, and failed, plus payment references and timestamps.
- **FR-028**: Settled transactions MUST offer downloadable or shareable confirmation details.
- **FR-029**: Contribution reads and writes MUST enforce ownership and tenant checks. Cross-member and cross-tenant access MUST return exact denial codes with zero data leak.

**Audit-ledger immutability and runtime wiring**

- **FR-030**: The ledger API MUST allow append or ingest (Kafka consumer or internal append endpoint) and read-only GET queries only. PUT, PATCH, and DELETE MUST be rejected with 405.
- **FR-031**: Ledger repositories MUST expose no update method and no delete method.
- **FR-032**: Schema DDL MUST run as a dedicated migration database user. The runtime database user MUST have only SELECT and INSERT on ledger tables. UPDATE, DELETE, and TRUNCATE MUST be revoked.
- **FR-033**: Migrations MUST define BEFORE UPDATE and BEFORE DELETE triggers that raise an SQL error on any modification or deletion attempt, including attempts by elevated sessions.
- **FR-034**: Ledger entries MUST keep monotonic sequence ordering and a SHA-256 hash chain over sequence, timestamp, tenant or church, actor, action, target, payload, and previous hash.
- **FR-035**: A read-only integrity verification endpoint MUST detect any chain mismatch.
- **FR-036**: `src/api/audit-ledger-service/Dockerfile` MUST exist with a multi-stage build, a non-root runtime user, JVM flags, and a healthcheck that matches existing services.
- **FR-037**: `audit-db` and a persistent volume MUST exist in `docker-compose.yaml` and `docker-compose.e2e.yaml`. The database MUST be initialized as `church_audit_ledger_db`.
- **FR-038**: The audit database host port MUST be 3311:3306 to avoid the contributions-db port 3310. The ledger service MUST use an explicit service port.
- **FR-039**: Ledger service startup MUST wait for the audit-db healthcheck and MUST apply the Liquibase changelog cleanly.
- **FR-040**: The ledger service MUST be wired in both compose files with Kafka and datasource configuration.
- **FR-041**: External audit forwarding MUST stay non-blocking after commit per Principle IX. A producer transaction MUST NOT wait on the audit sink.
- **FR-042**: Read and write ownership MUST be explicit. The auth audit-log read path, the announcement post-commit outbox forwarder, and the ledger service MUST each have one stated owner duty. Auth and announcement MUST act as producers. The auth `/api/v1/audit-logs` endpoint MUST own the portal audit read path. The ledger service MUST own append-only ingest, integrity verification, and scoped internal reads. The portal MUST NOT reach the ledger directly.
- **FR-043**: The ledger read APIs MUST return complete, deduplicated append-only ledger records to authorized internal and service queries. Deduplication MUST use the event id. The portal audit read MUST return the auth audit rows as a Spring page envelope.
- **FR-043a**: A dedicated audit permission MUST exist for portal read and view. The audit permission MUST NOT grant create, update, or delete on ledger entries. Ledger reads MUST be scoped to the principal's authorized church subtree in the database query before pagination. An administrator MUST assign the audit permission. No default role holds it. The permission is global-governance-only unless a church-scoped audit column exists.
- **FR-044**: `src/web/nginx.conf` MUST route `/api/v1/audit-logs` to the auth service. It MUST NOT expose the audit-ledger service to portal clients. Client-supplied `X-Ssl-Client-*` identity headers MUST be stripped on every proxied route.
- **FR-045**: Helm MUST contain a Deployment, a Service, ConfigMap or Secret references, readiness and liveness probes, resource limits, and a least-privilege NetworkPolicy. Ingress MUST come from the gateway only. Egress MUST go to audit-db and Kafka only.

**Quality and governance**

- **FR-046**: Unit, integration, contract, and E2E layers MUST meet at least 95% coverage for in-scope production code.
- **FR-047**: ESLint, TypeScript strict mode, Semgrep SAST, SCA dependency scans, and secret scans MUST pass with zero findings.
- **FR-048**: No commit and no push MUST occur until Hirekaan Micheal Hemen approves.
- **FR-049**: All written outputs MUST use ASD-STE100 with short clear sentences, one term for one thing, active voice, and zero raw Unicode emojis.

### Key Entities

- **Member**: A person in a church. Attributes: id, church, role, member class, phone (mandatory), email (optional, null when blank), profile fields.
- **Contribution Category**: An active giving category for one church. Attributes: name, type, active flag.
- **Payment Intent**: One attempt to give. Attributes: member, church, category, amount, currency, idempotency key, channel, status, reference.
- **Receipt**: Confirmation details for a settled payment. Attributes: reference, amount, currency, timestamp, status.
- **Ledger Entry**: One append-only audit record. Attributes: sequence, timestamp, tenant, actor, action, target, payload, previous hash, entry hash.
- **Audit Outbox Event**: A post-commit event forwarded from a producer to the ledger.
- **Audit Permission**: A read-only permission for ledger portal reads. Attributes: name, scope. An administrator assigns it. No default role holds it.
- **Idempotency Key**: A client-generated key for one payment attempt. It stays valid until the intent reaches a final state, plus 24 hours for late webhooks.
- **Integrity Report**: A read-only result of the hash-chain check. Attributes: checked count, first mismatch, status.
- **Shared UI Primitive** (UI concept, not persisted): One accessible component used by web and mobile features.
- **Mobile Tab Destination** (UI concept, not persisted): One primary member destination in the bottom bar.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: The mobile bottom bar shows exactly 3 destinations in 100% of supported device checks, with every touch target at least 44x44 pixels.
- **SC-002**: 100% of tested password changes, profile updates, and announcement reads keep the member session active.
- **SC-003**: A member completes one contribution in under 2 minutes. The measurement is the median of 5 timed runs on the reference Android emulator, from category open to receipt visible.
- **SC-004**: Double-tap and retry tests create exactly 1 payment intent in 100% of runs.
- **SC-005**: Guest accounts receive 403 on 100% of contribution API paths, with zero state change.
- **SC-006**: 0 history views mix currencies in a total.
- **SC-007**: 100% of UPDATE, DELETE, and TRUNCATE attempts on ledger data are rejected by privilege or trigger.
- **SC-008**: 100% of PUT, PATCH, and DELETE HTTP calls to the ledger API return 405.
- **SC-009**: The integrity check detects 100% of tamper test cases.
- **SC-010**: A fresh local start brings up audit-db on port 3311 and the ledger service with 0 port collisions and 0 migration errors.
- **SC-011**: 0 source files exceed the size ceilings.
- **SC-012**: Every in-scope test layer reports at least 95% coverage.
- **SC-013**: 0 lint, SAST, SCA, or secret findings remain.
- **SC-014**: 0 commits and 0 pushes occur before owner approval.

## Assumptions

- The 27-role squad acts as AI review personas. Hirekaan Micheal Hemen is the sole human decision-maker.
- Parallel workers run on disjoint files, up to 10 at one time, per the constitution's parallel execution rule.
- The existing `src/api/audit-ledger-service` code from `021-audit-log-ledger` is the base for Part D. This feature adds runtime and deployment wiring and does not rewrite the domain model.
- The Paystack integration and its test stub exist. This feature adds the member-facing flows and the reconciliation path.
- Clerk and staff approval workflows move to the web portal. The mobile application keeps member duties only.
- The constitution update in `027-constitution-governance-update` is pending. This feature follows the current Article VIII and Principle IX, and it must also comply if the update is ratified.
- Local Docker Compose stays a development and test environment with synthetic credentials. Deployed TLS and authentication stay under the deployment specification.
