# Phase 0 Research: Member Classification Tiers

**Branch**: `020-member-classification-tiers`
**Date**: 2026-12-08
**Decision authority**: Hirekaan Micheal Hemen decides all conflicts.
**Language rule**: This file uses ASD-STE100. Each sentence is short. Each sentence uses active voice. Each sentence uses one term for one concept. The term for scope is `church`. The term for rank is `tier`. The term for the record is `audit event`.

## Locked Decisions

The clarification session fixed five decisions. This research records them. This research does not revisit them.

1. Standard Member sermon and contribution access uses a per-item eligibility flag. Church staff set the flag.
2. Suspension limits the member to Guest-level access. The member sees only audience `all` announcements.
3. The backend re-checks the tier from authoritative data on every protected request. The backend honors zero staleness.
4. Audit write failure rolls back the tier mutation. No change commits without its audit event.
5. One member belongs to exactly one church. Multi-church membership stays out of scope.

## Grounding Sources

- `src/api/api-service/.../member/domain/model/MemberProfile.java` holds `CommunicantStatus` and `churchId`. It holds no tier column. It holds no version column.
- `src/api/announcement/.../security/ScopeService.java` resolves scope from authoritative data. It derives scope from the verified principal. It never trusts client-supplied IDs.
- `src/api/api-service/.../shared/security/SecurityUtils.java` resolves scope from server-side claims. It checks scope before reads. It fails closed on missing claims.
- `src/api/auth/.../common/domain/model/AuditLog.java` holds the audit record. `AuditLogRepository.java` filters in the query before pagination.

## Topic A: Uncached Guard Layer Placement With Principal-Derived Scope

### Decision

The guard runs in an uncached layer. The layer sits in the controller or facade. The layer runs before any cached read. The guard derives scope only from the verified principal. The guard validates each client-supplied ID against the authorized scope. The guard fails closed on missing claims.

### Rationale

`ScopeService` and `SecurityUtils` already derive scope from server-side claims. The pattern matches constitution principles III and VIII. The uncached layer blocks cache reuse across principals. The guard keeps cached reads safe. The guard stops IDOR at the trust boundary.

### Alternatives considered

- Cache key includes principal and scope. The team rejected this option as the default. The option needs proof of key isolation for each surface. The option adds regression cost for each endpoint.
- Guard runs inside the cached method. The team rejected this option. The option lets one principal warm the cache. The option lets a second principal read the warm entry.

Test hook: two principals request the same protected resource. The second principal receives `403`. The cache holds no cross-principal entry.

## Topic B: Per-Request Authoritative Tier Re-Check Pattern

### Decision

The backend loads the current tier from MySQL on every protected request. The backend ignores the token tier claim for authority. The backend treats the token claim only as a hint. The backend denies access that exceeds the current tier.

### Rationale

Locked decision 3 requires zero staleness. A fresh read removes stale privilege after upgrade or downgrade. The pattern matches `SecurityUtils.getCurrentMemberOrNull`. That method reads the member row from the database. The pattern matches principle III. The server decides. The client never decides.

### Alternatives considered

- Short TTL cache for tier state. The team rejected this option. The option permits stale privilege inside the TTL window. The option violates locked decision 3.
- Token claim acts as authority until refresh. The team rejected this option. The option grants downgraded members continued access. The option breaks fail-closed behavior.

Test hook: downgrade a member mid-session. The next protected request returns `403`. The response carries no restricted data.

## Topic C: Optimistic Locking With @Version And Deterministic Conflict Response

### Decision

The tier holder adds a `@Version` column. The writer supplies the expected version with each transition. The database rejects a stale version. The loser receives `409 Conflict`. The loser changes no state. The ledger records only completed transitions.

### Rationale

`MemberProfile` holds no version column today. The spec requires optimistic locking for tier transitions. A `@Version` column gives the database the race decision. The pattern prevents lost updates. The pattern matches principle IX. The exact `409` code gives clients a deterministic retry signal.

### Alternatives considered

- Pessimistic row lock on the member row. The team rejected this option. The option holds the lock across validation and audit. The option reduces throughput under concurrent admin action.
- Last-writer-wins with no version check. The team rejected this option. The option corrupts tier state under race. The option writes extra audit events for overwritten transitions.

Test hook: two admins submit transitions with the same version. One request returns success. One request returns `409`. The ledger holds exactly one audit event.

## Topic D: Transactional Outbox And After-Commit Publishing With Rollback-On-Failure

### Decision

The tier mutation and the audit event commit in one transaction. The service publishes external side effects only after commit. The service uses a transactional outbox or an after-commit hook. Audit write failure rolls back the tier mutation.

### Rationale

Locked decision 4 forbids silent commit without audit. The codebase already uses after-commit hooks (`MemberDeletedStrategy`) and outbox tables for church-admin events. The same pattern fits tier transitions. The pattern matches principle IX. The database and the audit ledger stay in agreement.

### Alternatives considered

- Publish Kafka event before commit. The team rejected this option. The option notifies consumers of a change that later rolls back. The option leaves consumers and the database in disagreement.
- Log audit failure and keep the mutation. The team rejected this option. The option breaks locked decision 4. The option hides privilege changes from reviewers.

Test hook: force the audit write to fail. The tier value stays unchanged. The ledger holds zero new audit events. The outbox holds zero new dispatches.

## Topic E: Additive Eligibility-Flag Migration With Backfill

### Decision

Each sermon and each contribution gains one nullable eligibility column. The migration adds the column only. The migration changes no existing column. A backfill sets existing rows to ineligible. Church staff then enable eligible items one by one. The contract keeps backward compatibility during rollout.

### Rationale

Principle II requires additive migrations. A nullable column keeps old readers working. A conservative backfill fails closed for Standard Members. Staff action then opens each item. The plan requires versioned migration with prechecks. The approach matches expand-contract discipline.

### Alternatives considered

- Non-nullable column with database default eligible. The team rejected this option. The option opens restricted content before staff review. The option fails open.
- Separate eligibility table with join. The team rejected this option. The option adds a join to each read path. The option adds pagination risk for scoped queries.

Test hook: run the migration on a copy of production data. Old code reads new schema without error. All existing sermons read as ineligible until staff action.

## Topic F: Mobile Offline Purge And Keystore Tier-State Handling

### Decision

The mobile app stores the session only in the encrypted keystore (`expo-secure-store`). The app stores no tier authority in the keystore. The app treats cached restricted content as disposable. Downgrade or revocation triggers purge of cached restricted data. Offline open of purged content shows tier guidance instead.

### Rationale

The codebase already stores credentials in the platform keystore only. The backend re-checks tier on each request. The device cannot reach the backend while offline. Purge removes the stale copy. Guidance replaces the blocked content. The pattern matches principle III. The client never grants its own access.

### Alternatives considered

- Keep cached content readable offline until next sync. The team rejected this option. The option grants downgraded members continued access. The option violates immediate revocation.
- Store tier in the keystore as authority. The team rejected this option. The option lets a stale token grant privilege. The option breaks zero staleness.

Test hook: downgrade a member with cached communicant data. The app purges the cache. Offline open shows guidance. Offline open shows no restricted content.

## Topic G: Identical-403 Denial Pattern That Hides Resource Existence

### Decision

Denied and nonexistent protected resources return the same `403` response. The response carries no data. The response carries no existence signal. The response carries no cross-church data. The guard checks scope before lookup where existence disclosure poses a risk.

### Rationale

The spec requires identical denial for Guests, Standard Members, and cross-church attempts. `AuditLogRepository.search` already filters in the query before pagination. Scope-first checks keep totals and errors scoped. The pattern matches principles VIII and XI. Attackers learn nothing from ID probing.

### Alternatives considered

- Return `404` for nonexistent IDs and `403` for denied IDs. The team rejected this option. The option lets attackers enumerate real IDs. The option leaks existence.
- Return `403` with a reason that names the missing scope. The team rejected this option. The option leaks church structure. The option aids targeted attacks.

Test hook: request a forbidden ID and a random ID. Both responses return identical status and body shape. Both attempts write one audit event each.
