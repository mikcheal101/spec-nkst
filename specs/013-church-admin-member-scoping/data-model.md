# Data Model: Church Admin Member Visibility & Scope Isolation

**Feature**: `013-church-admin-member-scoping` | **Date**: 2026-12-04

This feature changes who can see and act on existing records. It introduces **no new domain
entity, table, role, or permission**. The only schema change is an additive index changeset to
support scoped reads at the stated scale (100 churches / 10,000 members per hierarchy).

---

## 1. Existing Entities Used

### Church
- **Source**: `churches` table / `Church` entity.
- **Relevant fields**: `id`, `name`, `address`, `status`, `churchType`, `parentChurch.id`,
  `deleted`, audit fields.
- **Rules**:
  - A hierarchy is walked from each assigned/scoped root through `parent_church_id` until no
    children remain.
  - A church outside the resolved scope is not selectable in the add-member form and not a valid
    member target.
  - A deleted/inactive church keeps existing member rows readable only through the caller's scope
    rules; creation requires an active church (`saveMember` already rejects inactive).

### UserChurchScope (explicit management grant)
- **Source**: `user_church_scopes` table / `UserChurchScope`.
- **Relevant fields**: `id`, `user_id`, `church_id`, `scope_role`, audit fields.
- **Rules**:
  - A row grants management visibility for the named church and every descendant.
  - Unique per `(user_id, church_id)` (`uk_user_church_scope`).
  - Rows are additive; they are never used to subtract from another grant.

### SubChurchAdminAssignment (delegated management grant)
- **Source**: `subchurch_admin_assignments` table / `SubChurchAdminAssignment`.
- **Relevant fields**: `id`, `church_id`, `assignee_user_id`, `assignee_member_id`,
  `assigned_by_user_id`, `scope_type`, `status`, `action_type`, `reason`, `removed_at`,
  `correlation_id`, audit fields.
- **Rules**:
  - Only `status = ACTIVE` rows grant scope.
  - An active assignment grants the assigned church and all descendants.
  - `assignee_user_id` is canonical; `assignee_member_id` is traceability only.
  - Lifecycle history (`SUPERSEDED`, `REMOVED`) never grants scope.

### Member
- **Source**: `members` table / `Member`.
- **Relevant fields**: `id`, `userId`, `church.id`, `isAdmin`, `userType`, first/middle/last name,
  `gender`, `tel`, `emailAddress`, `address`, `isBaptised`, `baptismRecord`, `deleted`, audit fields.
- **Rules**:
  - `@SQLRestriction("deleted = false")` keeps soft-deleted rows out of normal reads.
  - `isAdmin` / `userType = 'CHURCH_ADMIN'` are legacy/presentation state, **not** an authorization
    source. Visibility comes from `getScopedChurchIds()` only.
  - `userId` may be null for legacy/unlinked member rows. A null `userId` does not grant or receive
    account access.
  - A church administrator may be an auth account without a member row; that case is handled by the
    directory-by-user projection (Section 5).

### User (auth-owned identity)
- **Source**: `users` table / `User` in `auth`.
- **Relevant fields for this feature**: `id`, `username`, first/middle/last name, email, phone,
  roles, permissions, account status, `permissionEpoch`.
- **Rules**:
  - Role mutation is authoritative in `auth`.
  - The governance list returns no rows to non-super-admin church administrators; other
    non-super-admin roles keep their existing behavior.
  - The internal directory projection exposes only the safe fields listed in Section 5.

### Role / RoleAssignment
- **Source**: `roles`, `user_roles`, `permissions` in `auth`.
- **Relevant roles**: `DEACON`, `ELDER` (self-role prohibition), `CHURCH_ADMIN` (management context).
- **Rules**:
  - No user may assign, change, or remove `DEACON`/`ELDER` on their own user id.
  - Independent authorized actors retain the existing ability to assign/remove these roles for
    anyone, including a church administrator.

---

## 2. Derived Model: Managed Scope Principal

Not persisted. Computed per request by `SecurityUtils.getScopedChurchIds()`.

| Field | Type | Rule |
|-------|------|------|
| `userId` | `Long` / null | `Member.userId` resolved from the authenticated principal; null when no member row |
| `memberId` | `Long` / null | Current member id, used for self-exclusion and self-target checks |
| `roots` | `Set<Long>` | Explicit `user_church_scopes` church ids ∪ active assignment church ids |
| `scopedChurchIds` | `Set<Long>` | `roots` ∪ every descendant, de-duplicated |
| `managementViewer` | `boolean` | Non-super-admin **and** holds any action a management row exposes: `MEMBERS:UPDATE`/`DELETE`, `DEACONS:CREATE`/`UPDATE`, `ELDERS:CREATE`/`UPDATE`, or `CHURCH:UPDATE` |
| `superAdmin` | `boolean` | Existing `ROLE_SUPER_ADMIN`/`SUPER_ADMIN` authority |

**Invariants**

1. `scopedChurchIds.isEmpty()` ⇒ no member rows, no selector options, no detail access. Never
   fall back to `findAll`/`searchAll`.
2. `scopedChurchIds` is passed to the repository before `Pageable`; never used to filter an already
   fetched page.
3. `memberId` is excluded from management list/search predicates only when `managementViewer` is
   true.
4. Super admins keep their existing unrestricted visibility; the church-admin rules do not reduce
   it.

---

## 3. Management Member List Projection

Used by `GET /api/v1/members`, `GET /api/v1/members/search`, and
`GET /api/v1/members/church-members/{churchId}` for non-super-admins.

| Input | Query behaviour | Result |
|-------|-----------------|--------|
| empty `scopedChurchIds` | short-circuit | empty page, `totalElements = 0` |
| non-empty scope, viewer not a management viewer | `m.church.id IN :scopedChurchIds` | management `MemberResponse` rows including administrators; `totalElements` = scoped total |
| non-empty scope, management viewer with a member row | `m.church.id IN :scopedChurchIds AND m.id <> :selfMemberId` | manageable rows; `totalElements` excludes self |
| church-filtered list (`/church-members/{churchId}`) | `m.church.id = :churchId` plus the same conditional `m.id <> :selfMemberId` | the self row is absent here too; out-of-scope church keeps `403` |
| `baptised` filter present | add `m.isBaptised = :baptised` to the same predicate | filtered count/pages remain correct |
| search term present | same predicate + name/phone/email `LIKE` | only in-scope, manageable matches |

**Rules**

- Self-exclusion is a SQL predicate, not a post-fetch removal.
- The displayed count and all pages use the same predicate.
- `managementViewer` covers every action a row exposes: `MEMBERS:UPDATE`/`DELETE`,
  `DEACONS:CREATE`/`UPDATE`, `ELDERS:CREATE`/`UPDATE`, and `CHURCH:UPDATE`.
- A direct request for the excluded self row is still denied by the self-target guard rather than
  reported as missing.
- A read-only viewer (e.g. `ELDER` with `MEMBERS:VIEW`) still sees the church administrator row so
  the read-only detail link is usable (US5).
- The dashboard member counter remains a scoped total (includes the administrator) and is not a
  management list; this difference is intentional and documented so it is not mistaken for a leak.

---

## 4. Member Directory Projection (read-only)

Returned by `GET /api/v1/members/{id}/directory`.

| Field | Type | Included | Notes |
|-------|------|----------|-------|
| `id` | `Long` | yes | Member id |
| `firstName` | `String` | yes | |
| `middleName` | `String` / null | yes | |
| `lastName` | `String` | yes | |
| `gender` | `String` | yes | Presentation value |
| `emailAddress` | `String` / null | yes | Contact |
| `tel` | `String` / null | yes | Contact |
| `address` | `String` / null | yes | Contact/affiliation context |
| `church.id` | `Long` | yes | |
| `church.name` | `String` | yes | |
| `church.address` | `String` / null | yes | |
| `readOnly` | `boolean` | yes | Always `true` |
| `userId` | `Long` | **no** | Account linkage withheld |
| `isAdmin` / `userType` | `boolean`/`String` | **no** | Role/administration state withheld |
| `baptismRecord` | object | **no** | Not needed for identity/contact; avoids extra data |
| roles/permissions/credentials | any | **no** | Never present in this projection |

**Rules**

- This projection is returned only by `GET /api/v1/members/{id}/directory` (and its account-only
  sibling). `GET /api/v1/members`, `GET /api/v1/members/search`, and
  `GET /api/v1/members/church-members/{churchId}` continue to return the unchanged management
  `MemberResponse`; they are not read-only projections even when the caller holds only
  `MEMBERS:VIEW`.
- Requires `MEMBERS:VIEW` and an in-scope church.
- `church.id`, `church.name`, `church.address` only. The directory uses its own minimal
  `DirectoryChurch` shape, not the selector's `ChurchSummary` (which also carries
  `parentChurchName`).
- Missing member, out-of-scope member, or unresolvable affiliation ⇒ same `404 NOT_FOUND` shape as a
  nonexistent record.
- The projection is read-only; no update/delete/make-admin/role endpoint accepts it.

---

## 5. Account-Only Administrator Directory Projection

Returned by `GET /api/v1/members/directory/by-user/{userId}` when the administrator has no linked
member row.

| Field | Type | Source | Notes |
|-------|------|--------|-------|
| `userId` | `Long` | request/auth | |
| `username` | `String` | auth internal lookup | Identifying handle only |
| `fullName` | `String` / null | auth internal lookup | `users.full_name` is the only stored name field |
| `email` | `String` / null | auth internal lookup | Contact |
| `phoneNumber` | `String` / null | auth internal lookup | Contact |
| `church.id` / `church.name` / `church.address` | `Long`/`String`/`String` | `user_church_scopes` or active assignment | Affiliation; address is nullable |
| `readOnly` | `boolean` | derived | Always `true` |

**Affiliation resolution order**

1. Active `SubChurchAdminAssignment.assignee_user_id = :userId` → its `church_id`.
2. Explicit `user_church_scopes.user_id = :userId` → its `church_id` (if multiple, the first
   deterministically ordered by church id for display; all are considered for authorization).
3. If neither exists ⇒ no resolvable affiliation ⇒ `404`.

**Authorization**

- The caller must hold `MEMBERS:VIEW`.
- At least one affiliation church id must be in the caller's `scopedChurchIds`.
- Otherwise return the same `404 NOT_FOUND` as a missing member.
- The auth lookup is service-token guarded and returns only the fields above.

---

## 6. Self-Role / Self-Target Rules

| Operation | Path | Rule | Denial |
|-----------|------|------|--------|
| Assign deacon | `POST /api/v1/deacons` | `targetMember.userId != currentUserId` and target church in scope | `403 SELF_ROLE_CHANGE_FORBIDDEN` (self) or `403 AUTHZ_FORBIDDEN` (out-of-scope church), no `Deacon` row/event |
| Assign elder | `POST /api/v1/elders` | `targetMember.userId != currentUserId` and target church in scope | `403 SELF_ROLE_CHANGE_FORBIDDEN` (self) or `403 AUTHZ_FORBIDDEN` (out-of-scope church), no `Elder` row/event |
| Assign/remove any role | `POST/DELETE /api/v1/users/{id}/roles/{role}` | `actor.id != targetUserId` (all roles, not only deacon/elder) | `403 SELF_ROLE_CHANGE_FORBIDDEN`, no role set/session change, denied audit |
| Change own direct permissions | `PUT /api/v1/users/{id}/permissions` | `actor.id != targetUserId` | `403 SELF_ROLE_CHANGE_FORBIDDEN`, no permission change, denied audit |
| Update member | `PUT /api/v1/members/{id}` | `id != currentMemberId` | `403 SELF_TARGET_FORBIDDEN`, no field change |
| Delete member | `DELETE /api/v1/members/{id}` | `id != currentMemberId` | `403 SELF_TARGET_FORBIDDEN`, no soft delete |
| Make church admin | `PUT /api/v1/church-admin/{id}` | `id != currentMemberId`; target church in scope (an out-of-scope church is the separate `403 AUTHZ_FORBIDDEN` case) | `403 SELF_TARGET_FORBIDDEN`, no `isAdmin` change |
| Update deacon member | `PUT /api/v1/deacons/{id}` | target member id != current member id and target church in scope | `403 SELF_TARGET_FORBIDDEN` (self) or `404 NOT_FOUND` (out-of-scope), no field change |

**Rules**

- Denial runs before any save, event, outbox row, or audit-success row.
- Self-target precedence: once the target record is loaded by id, the self-target guard runs before
  any scope assertion, so a caller acting on their own member or deacon record receives
  `403 SELF_TARGET_FORBIDDEN` even when that record's church is outside their scope; scope is
  evaluated only for non-self targets, and a non-self out-of-scope record returns `404 NOT_FOUND`.
- Every denial writes exactly one denied audit outcome (`outcome = "DENIED"`, stable reason code,
  correlation id) and never a success event.
- Pre-existing self-assigned deacon/elder rows are not deleted automatically (FR-026). They remain
  visible to principals holding `DEACONS:VIEW`/`ELDERS:VIEW` within their managed scope (detail
  requires `DEACONS:READ`/`ELDERS:READ`), the legacy condition is reviewable by a principal holding
  the audit-read authority (`SETTINGS:READ` or `ROLES:READ`), and no new self-directed change is
  allowed.
- Concurrent duplicate/self requests both fail deterministically; no retry converts a denial into a
  grant.

---

## 7. Denial and Error States

| Condition | Status | Code | Body/notes |
|-----------|--------|------|------------|
| Missing member id | `404` | `NOT_FOUND` | Standard `ErrorResponse` |
| Member exists outside caller scope (detail/update/delete) | `404` | `NOT_FOUND` | Same shape as missing; no data; one internal denial audit row |
| Member/account outside scope or unaffiliated (directory) | `404` | `NOT_FOUND` | Same shape as missing; no data; one internal denial audit row |
| Target member outside caller scope (deacon update) | `404` | `NOT_FOUND` | Same shape as missing; no field change; one internal denial audit row |
| Church exists outside caller scope (church-scoped list) | `403` | `AUTHZ_FORBIDDEN` | Existing `009` list semantics |
| Church exists outside caller scope (deprecated church-scoped detail) | `404` | `NOT_FOUND` | Same shape as missing; deprecation aligns it with `GET /api/v1/members/{id}` |
| Missing `MEMBERS:VIEW` | `403` | `AUTHZ_FORBIDDEN` | Enforced by `@PreAuthorize` |
| Self role change (any role) | `403` | `SELF_ROLE_CHANGE_FORBIDDEN` | Clear message, no mutation |
| Self direct-permission change | `403` | `SELF_ROLE_CHANGE_FORBIDDEN` | Clear message, no mutation |
| Self member update/delete/make-admin | `403` | `SELF_TARGET_FORBIDDEN` | Clear message, no mutation |
| Create member for out-of-scope church | `403` | `AUTHZ_FORBIDDEN` | No member row created |
| Missing/invalid internal service token | `401/403` | Internal auth code | No identity data returned |
| Auth directory lookup unavailable | `404` | `NOT_FOUND` | Fail closed; no partial profile |

All responses keep the existing `ErrorResponse` fields: `timestamp`, `status`, `error`, `code`,
`message`, `path`, `correlationId`, optional `details`.

---

## 8. Schema Change (additive only)

**File**: `src/api/api-service/src/main/resources/db/changelog/v2/017-member-scope-indexes.xml`

| Index | Table | Columns | Purpose |
|-------|-------|---------|---------|
| `idx_members_church_deleted` | `members` | `(church_id, deleted)` | Scoped list/search with soft-delete predicate |
| `idx_members_church_user` | `members` | `(church_id, user_id)` | Scoped join/lookup and self-exclusion planning |

- `preConditions`: table/column existence checks.
- `onFail="MARK_RAN"` for idempotent rollout, matching existing changesets.
- Rollback: drop both indexes if present.
- No column is added, removed, or retyped. No data migration.

---

## 9. State Transitions

### Scope change
`Assignment/Scope Granted` → next request resolves new `scopedChurchIds` → previously out-of-scope
members become visible; no stale cache.
`Assignment/Scope Removed` → next request resolves smaller/empty set → affected members disappear;
detail returns `404`; no fallback.

### Self-role attempt
`Self Role/Permission Request` (any role, not only deacon/elder) → validate target exists → compare
target identity to actor → on match, `403 SELF_ROLE_CHANGE_FORBIDDEN` → no role/permission/session/
event → exactly one denied audit. On non-match, existing duplicate/eligibility rules proceed
unchanged.

### Self-target management attempt
`Self Update/Delete/Make-Admin Request` → resolve target → compare target member id to current →
on match, `403 SELF_TARGET_FORBIDDEN` → no mutation. Row may be absent from the list; direct request
is still denied.

### Read-only detail
`Directory Request` → authenticate → `MEMBERS:VIEW` → resolve member/account → resolve scope →
on success, safe projection `200`; on missing/out-of-scope/unaffiliated, `404 NOT_FOUND` plus one
internal denial audit row that does not alter the response.

---

## 10. Legacy Self-Assigned Role Review

FR-026 requires pre-existing self-assigned `DEACON`/`ELDER` records to be preserved and detectable,
without claiming provenance that does not exist.

| Input | Source | Rule |
|-------|--------|------|
| Role holder + linked user id | `deacons`/`elders` join `members` | Returned by the scoped deacon/elder lists; never deleted by this feature |
| Assignment actor (api-service) | api-service `audit_log` where `action = USER_ROLE_ASSIGNED` and `resource_id` = target user id | Written by `createDeacon` and `makeElder` only; `updateDeacon` writes no assignment row; filtered before pagination |
| Assignment actor (auth governance) | auth `audit_log` where `action = USER_ROLE_ASSIGNED` | The review path for auth governance assignments; filtered by `actor_user_id` / `resource_id` before pagination |
| Self-assigned condition | `actor_user_id = resource_id` | Flagged when the audit row exists |
| Missing provenance | no matching row in the api-service trail | Reported as `roleAuditProvenance = UNVERIFIED` on the deacon/elder list response, not silently treated as valid |

**Rules**

- Every api-service role assignment (`createDeacon`, `makeElder`) writes exactly one `SUCCESS`
  `USER_ROLE_ASSIGNED` audit row with the actor, target user id, and correlation id. `updateDeacon`
  changes member fields only and writes no assignment row, so a field-only update never upgrades a
  legacy record to `VERIFIED`. `roleAuditProvenance` is derived from this local trail; no auth
  cross-service join is performed.
- Both the auth and api-service audit list endpoints must apply `action`, actor, target, and
  correlation filters in the repository query before `Pageable`; filtering an already-fetched page
  is prohibited by Constitution VIII.
- Review is read-only and restricted to a principal holding the existing audit-read authority
  (`SETTINGS:READ` or `ROLES:READ`).
- No role row is modified or removed by the review path.
