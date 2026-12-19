# Research: Platform Stabilization, Member-Only Mobile Scope, Contributions, and Immutable Audit Ledger

**Feature**: `028-platform-stabilization` | **Date**: 2026-12-15

This file records the decisions that resolve open choices in the plan. Each entry gives the decision, the rationale, and the alternatives considered.

## D1. Canonical audit read path

- **Decision**: The audit-ledger service serves the portal audit view. Auth and announcement act as producers. The auth `/api/v1/audit-logs` endpoint stays for auth-local operations. Deduplication uses the event id.
- **Rationale**: Only the ledger holds all forwarded events. A single read store gives complete and deduplicated results. The owner confirmed this choice in clarification.
- **Alternatives considered**: Auth stays canonical (rejected: it sees only auth events). Split by event domain (rejected: the portal would merge two views and risk duplicates).

## D2. Ledger immutability defense in depth

- **Decision**: Enforce four layers. First, the API rejects PUT, PATCH, and DELETE with 405. Second, repositories expose no update or delete method. Third, the runtime database account holds only SELECT and INSERT. Fourth, BEFORE UPDATE and BEFORE DELETE triggers raise an SQL error.
- **Rationale**: Each layer can fail alone. A trigger still protects data when an account is elevated. A privilege still protects data when a trigger is missing.
- **Alternatives considered**: API-only guard (rejected: a direct SQL session bypasses it). Trigger-only guard (rejected: defense needs least privilege too).

## D3. Database account split

- **Decision**: Two MySQL accounts. `audit_migrator` owns schema DDL. `audit_app` serves runtime reads and appends with SELECT and INSERT only. The compose init creates both accounts and grants them on `church_audit_ledger_db`.
- **Rationale**: Article III requires least privilege. V5 already revokes DDL from app roles, so the split completes that intent.
- **Alternatives considered**: One account (rejected: it needs DDL rights at runtime). Manual DBA grants (rejected: the local stack must start clean).

## D4. Local port allocation

- **Decision**: The audit database maps host `3311:3306`. The ledger service uses `SERVER_PORT=86` on the compose network and host loopback `8086`. Existing services keep 81, 82, 83, and 85.
- **Rationale**: Host port 3310 belongs to contributions-db. Port 86 is free in the compose files. Loopback binding follows Principle X.
- **Alternatives considered**: Remap contributions-db (rejected: it breaks existing docs and scripts). Use 84 (rejected: no reservation exists, and 86 keeps the growth order clear).

## D5. Mobile scope and tab set

- **Decision**: The bottom bar has exactly 3 tabs: Status/Profile, Announcements, Contributions. Remove the tier upgrade screen, the communicant approval screen with clerk mode, the notifications tab, and every sermons reference. Clerk approval lives in the web portal.
- **Rationale**: The owner confirmed the tab set. Member duties fit in 3 destinations. Leadership duties stay on web.
- **Alternatives considered**: 2 tabs with profile in the header (rejected: profile and status are primary). 4 tabs (rejected: it exceeds the member scope).

## D6. Profile fields and photo

- **Decision**: A member can update phone, email, address, and profile photo. Name, class, role, and church stay admin-controlled. The photo flow reuses the existing `POST /api/v1/members/me/profile/photo` multipart endpoint.
- **Rationale**: The photo endpoint already exists with idempotency and validation. Reuse avoids a second upload path. The owner confirmed the field set.
- **Alternatives considered**: New upload endpoint (rejected: duplicates working code). Include display name (rejected: identity stays admin-controlled).

## D7. Password change

- **Decision**: The mobile screen calls the existing auth endpoint `POST /api/v1/profile/change-password`. The endpoint checks the current password, the policy, and rate limits. The client keeps the current tokens when the response is 200.
- **Rationale**: The endpoint exists with audit and rate limiting. A new endpoint would duplicate security logic.
- **Alternatives considered**: New api-service endpoint (rejected: split credential ownership).

## D8. Idempotency retention

- **Decision**: A contribution idempotency key is unique per member. It stays valid until the payment intent reaches a final state (settled or failed), plus 24 hours for late webhooks. After that, a cleanup job removes it.
- **Rationale**: The owner confirmed this rule. It prevents a duplicate charge after a slow bank transfer and keeps storage bounded.
- **Alternatives considered**: Fixed 24 hours (rejected: a slow transfer can outlive it). Fixed 7 days (rejected: needless storage).

## D9. Audit permission

- **Decision**: Add a permission named `AUDIT_READ` with read and view only. It grants no create, no update, and no delete. Ledger reads scope to the principal church subtree in the SQL predicate before pagination. SUPER_ADMIN can hold the permission with full scope.
- **Rationale**: The owner confirmed a dedicated permission. Principle VIII requires query-level scoping and object containment checks.
- **Alternatives considered**: New audit role (rejected by the owner: permission is enough). All admins unscoped (rejected: cross-church leak).

## D10. Contribution channels and client secrets

- **Decision**: The backend owns the Paystack secret key and webhook secret. Mobile receives only a checkout URL or the DVA display details from the backend. Reconciliation uses signed webhooks and gateway references. Mobile never uploads transfer proof.
- **Rationale**: Article III forbids secrets in client bundles. The gateway is the source of truth for settlement.
- **Alternatives considered**: Client-side Paystack SDK with public key only (acceptable for checkout, but the backend still owns settlement). Manual proof upload (rejected by the spec).

## D11. Post-commit audit forwarding

- **Decision**: Producers write an outbox row in the same transaction. A relay publishes to Kafka after commit through transaction synchronization. Retry uses backoff, and a dead-letter path records failures. The ledger consumer appends with idempotency by event id.
- **Rationale**: Principle IX forbids publish-before-commit and swallowed failures. The producer must never wait on the ledger.
- **Alternatives considered**: Synchronous HTTP forward (rejected: it couples producer latency to the ledger). Publish inside the transaction (rejected: it violates Principle IX).

## D12. Currency handling

- **Decision**: Store amounts as integer minor units with an ISO 4217 currency code. Totals group by currency. The API returns one total object per currency. The history UI never adds across currencies.
- **Rationale**: Floating point loses money. NGN, USD, and GBP have different minor unit scales in practice, so the currency code travels with every amount.
- **Alternatives considered**: One decimal amount field (rejected: rounding risk). Convert to one base currency (rejected: the spec requires separation).

## D13. Receipt sharing

- **Decision**: A settled entry offers an in-app detail view and a platform share sheet with plain text. PDF export is out of scope for this feature.
- **Rationale**: The spec asks for downloadable or shareable confirmation details. A share sheet is enough and needs no new file pipeline.
- **Alternatives considered**: PDF generation (deferred: extra storage and template work).

## D14. Frontend feature module convention

- **Decision**: Add `src/web/src/features/<feature>/` and `src/mobile/src/features/<feature>/` folders. Each feature holds `components/`, `hooks/`, `validation/`, and `api/` files. Route and screen files stay thin. Shared primitives move to `components/ui/`. Existing pages migrate in place without a big-bang rename.
- **Rationale**: The spec requires feature-based boundaries and one-way flow. Incremental migration keeps tests green.
- **Alternatives considered**: Keep flat `pages/` and `screens/` folders (rejected: it preserves the current mixing). Full rewrite (rejected: too risky).

## D15. Dead code detection

- **Decision**: Use `knip` for TypeScript dead exports and files. Use ESLint unused rules for local dead code. Use SpotBugs and a PMD unused-code ruleset for Java. Each tool runs in CI with a zero-finding gate after cleanup.
- **Rationale**: Manual review misses orphaned files. Each tool covers its own language.
- **Alternatives considered**: `ts-prune` (weaker on files), manual search only (rejected: not repeatable).

## D16. Helm wiring pattern

- **Decision**: Follow the existing chart patterns. Add `audit-ledger-deployment.yaml`, `audit-ledger-service.yaml`, ledger entries in `configmap-app.yaml`, an ExternalSecret reference, and `networkpolicy-audit-ledger.yaml`. Ingress comes from the gateway. Egress goes to audit-db and Kafka only. Add probes and resource limits.
- **Rationale**: Existing templates already encode the deployment standard. A new pattern would split the chart conventions.
- **Alternatives considered**: A separate chart (rejected: one release owns the platform).

## D17. Live announcements

- **Decision**: Reuse the announcement service read API with church and tier scope. The mobile screen shows loading, empty, and error states. Static placeholder data is removed.
- **Rationale**: The service already owns announcement data and scoping. A mobile-side copy would drift.
- **Alternatives considered**: Cache-first static data (rejected: the spec requires live data).

## D18. Test-first strategy

- **Decision**: Each task starts with a failing test at the owning layer. Backend uses JUnit 5 with JaCoCo branch checks. Web uses Vitest with per-file thresholds. Mobile uses Jest or Vitest with RNTL. Playwright covers portal journeys. Contract tests cover every new endpoint.
- **Rationale**: Article IV requires TDD and 95% coverage per layer. The existing toolchains already enforce it.
- **Alternatives considered**: Test-after implementation (rejected: violates Article IV).
