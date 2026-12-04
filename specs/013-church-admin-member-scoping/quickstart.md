# Quickstart & Validation Scenarios

**Feature**: `013-church-admin-member-scoping` | **Date**: 2026-12-04

This guide proves the five user stories end to end against the real stack. Each scenario states
what to set up, what to do, and what must be true. Run it after implementation; it is also the
source for the Playwright spec.

The feature is a delta on `009-subchurch-admin-management` (hierarchy scope) and
`011-member-onboarding-hardening` (church selector and member onboarding). The setup therefore uses
the same assignment and scope primitives as those features.

---

## 1. Prerequisites

```bash
# From the repository root.
cp .env.example .env          # if absent; then set the required values
```

Required values (already used by compose):

```dotenv
DB_PASSWORD=change-me
JWT_SECRET=<at least 32 characters>
# Used by the internal auth directory lookup for account-only administrators.
INTERNAL_AUTH_TOKEN=<random 32+ characters>
```

Compose wiring:

```yaml
auth:
  environment:
    INTERNAL_AUTH_TOKEN: ${INTERNAL_AUTH_TOKEN:?set INTERNAL_AUTH_TOKEN}

api-service:
  environment:
    INTERNAL_AUTH_TOKEN: ${INTERNAL_AUTH_TOKEN:?set INTERNAL_AUTH_TOKEN}
    AUTH_SERVICE_URL: http://auth:81
```

`/internal/**` is not routed by nginx, so the directory lookup is reachable only on the private
service network.

### Start the stack

```bash
docker compose up -d --build
docker compose ps
curl -fsS http://localhost:81/actuator/health | jq .
curl -fsS http://localhost:82/actuator/health | jq .
```

Expected services: `identity-auth-service`, `identity-api-service`, `church-web`,
`identity-auth-db`, `identity-api-db`, `identity-redis`, `identity-kafka`,
`identity-elasticsearch`.

### Seed the scoping fixture

Create, through the normal admin APIs or the application UI:

| Actor | Scope | Purpose |
|-------|-------|---------|
| `admin-a` | Parent church `A` (active assignment/scope) | Manages `A` and descendants `A1`, `A1a` |
| `admin-b` | Parent church `B` (active assignment/scope) | Peer scope; must never be visible to `admin-a` |
| `elder-a` | Member row in `A`, role `ELDER`, `MEMBERS:VIEW` | Read-only directory viewer |
| `member-a` | Member row in `A1`, no management permissions | Negative principal |
| `super` | `SUPER_ADMIN` | Broader visibility control |

Add at least 25 members in `A`, `A1`, and `A1a`, and at least 5 in `B`. For the paging negative,
ensure an out-of-scope member exists on a later page of an unscoped ordering.

---

## 2. Automated checks

```bash
# api-service (module-scoped; there is no aggregator POM or src/api/mvnw)
cd src/api/api-service
./mvnw -q -Dtest='MemberServiceImplScopeTest,MemberServiceImplSelfExclusionTest,MemberScopingContractTest,MemberRepositoryScopeTest,MemberDirectoryContractTest,SelfTargetGuardTest,SelfTargetMutationContractTest,ChurchAdminSelfTargetTest,DeaconSelfRoleTest,ElderSelfRoleTest' test

# auth (module-scoped)
cd ../auth
./mvnw -q -Dtest='UserGovernanceSelfRoleTest,UserGovernanceListTest,InternalUserDirectoryControllerTest,AuditLogQueryFilterTest' test

# full release gate
cd ../api-service && ./mvnw -q verify
cd ../auth && ./mvnw -q verify

# web
cd ../../web
npm run lint
npm run test
npm run build

# cross-stack
npm run prepare:e2e
npx playwright test e2e/church-admin-member-scoping.spec.ts
```

Expected: no failures; JaCoCo/Vitest coverage for changed modules >=95% line/statement and branch,
or a documented time-bound exception. The only registered constitution exception for this feature is
`CE-013-01` (Tailwind migration deferred); it does not waive the coverage gate.

---

## 3. US1 — Scoped member visibility

### 3.1 List

1. Sign in as `admin-a`.
2. Open **Members** and page through every page.
3. **Expect**: every row belongs to `A`, `A1`, or `A1a`; no row from `B`; `totalElements` equals the
   number of in-scope rows (minus `admin-a`'s own row; see US4).

### 3.2 Search

1. As `admin-a`, search for a name/phone/email that exists only in `B`.
2. Search for a value that exists in `A1a`.
3. **Expect**: the `B`-only value returns an empty page; the `A1a` value returns the member. No
   out-of-scope result appears on any page.

### 3.3 Direct identifier

```bash
# Obtain an access token for admin-a and a member id that belongs to church B.
curl -sS -o /tmp/out.json -w '%{http_code}\n' \
  -H "Authorization: Bearer $ADMIN_A_TOKEN" \
  http://localhost:82/api/v1/members/$B_MEMBER_ID
jq . /tmp/out.json
```

**Expect**: `404`, code `NOT_FOUND`, and the same body keys as a request for a nonexistent id
(`999999999`). No member data; no `403` that would confirm the record exists.

The deprecated `GET /api/v1/members/church-members/{churchId}/{memberId}` route must behave the
same way for one release: it returns `MemberResponse` for an in-scope record and the identical `404`
for an out-of-scope or missing record. It must not return the old `403 AUTHZ_FORBIDDEN` for an
out-of-scope church. Use `GET /api/v1/members/{id}` for new callers.

### 3.4 Scope change

1. Remove `admin-a`'s assignment to `A1a` (or move `A1a` under `B`).
2. Reload the list/search as `admin-a`.
3. **Expect**: `A1a` members disappear on the next request; no stale row remains.

### 3.5 No scope

1. Remove all assignments/scopes from `admin-a`.
2. Open **Members**.
3. **Expect**: explicit empty/no-access state; `totalElements = 0`; no global rows.

### 3.6 Dashboard and global search

1. As `admin-a`, open the dashboard and note the member count.
2. **Expect**: the count is the scoped total for `A`, `A1`, and `A1a`; it never includes `B`.
   The dashboard count is a scoped total and intentionally includes `admin-a` (it is not a
   management list), so it may differ from the self-excluded list total by one.
3. Use the global search for a value that exists only in `B`.
4. **Expect**: no `B` result. A value in `A1a` returns its result.
5. Remove the `A1a` scope and repeat. **Expect**: dashboard and global search drop `A1a` on the
   next request (FR-008), with no stale cache.

### 3.7 Deacon and elder list scope (FR-046)

1. As `admin-a`, call `GET /api/v1/deacons` and `GET /api/v1/elders`.
2. **Expect**: only holders in `A`/`A1`/`A1a`; no `B` holder. Page totals match the scoped set and
   are computed before pagination.
3. Request a `B` deacon/elder id directly.
4. **Expect**: the same `404 NOT_FOUND` shape as a nonexistent id.
5. **Expect**: each row carries `roleAuditProvenance`. A holder with no independent
   `USER_ROLE_ASSIGNED` row in the api-service audit trail is `UNVERIFIED` and is not deleted or
   rewritten; an independently assigned holder is `VERIFIED`.

---

## 4. US2 — Add-member selector

1. Sign in as `admin-a` and open **Add member**.
2. Type a query and page through the selector.
3. **Expect**: every option is in `A`, `A1`, or `A1a`; `B` never appears, even when its name is
   searched.
4. Select a church that is not on the first result page (for example `A1a`) after searching.
5. **Expect**: the selected chip persists while the query changes.
6. Clear the church field and submit.
7. **Expect**: submission is blocked, the church field is identified as required and receives
   focus, and other entered values are preserved.
8. Remove all of `admin-a`'s scopes and reopen the form.
9. **Expect**: explicit no-managed-churches state; creation remains blocked.
10. Bypass the UI:

```bash
curl -sS -o /tmp/create.json -w '%{http_code}\n' \
  -H "Authorization: Bearer $ADMIN_A_TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{\"firstName\":\"X\",\"lastName\":\"Y\",\"gender\":\"M\",\"isBaptised\":false,\"churchId\":$B_CHURCH_ID}" \
  http://localhost:82/api/v1/members
jq . /tmp/create.json
```

**Expect**: `403` (or the existing validation denial), no member row created in `B`, and the church
field identified as invalid.

### 4.1 Edit-mode church selection (FR-017)

1. Open an in-scope member for editing, for example a member of `A1a`.
2. **Expect**: the saved church `A1a` is shown as selected even though it is not on the first page
   of the selector results.
3. Change an unrelated field and save without touching the church.
4. **Expect**: the member stays in `A1a`; no "church required" error and no silent reassignment.
5. Clear the church while editing and save.
6. **Expect**: the same required-field focus/validation as create.

### 4.2 Distinct empty states

1. With no managed churches, open the selector and the form.
2. **Expect**: an explicit **no-managed-churches** state, not "no results for this search".
3. With managed churches but a search that matches nothing, **Expect**: a **no-results** state that
   still allows clearing the query. The two states must be distinguishable to the user and to axe.

---

## 5. US3 — Self-role prohibition

### 5.1 api-service paths

1. As `admin-a`, determine the member id linked to your own `userId`.
2. Call:

```bash
curl -sS -o /tmp/self-deacon.json -w '%{http_code}\n' \
  -H "Authorization: Bearer $ADMIN_A_TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{\"memberId\":$SELF_MEMBER_ID}" \
  http://localhost:82/api/v1/deacons
jq . /tmp/self-deacon.json
```

3. Repeat against `/api/v1/elders`.
4. **Expect**: `403`, code `SELF_ROLE_CHANGE_FORBIDDEN`; no deacon/elder row; no role event; no
   search event.

### 5.2 auth role paths

```bash
curl -sS -o /tmp/self-role.json -w '%{http_code}\n' \
  -H "Authorization: Bearer $SELF_ROLE_TOKEN" \
  -X POST http://localhost:81/api/v1/users/$SELF_USER_ID/roles/DEACON
jq . /tmp/self-role.json
```

Repeat with `ELDER` and with `DELETE` to test removal. **Expect**: `403`,
`SELF_ROLE_CHANGE_FORBIDDEN`, role set unchanged, no success audit.

### 5.3 Independent actor still works

1. As `super`, assign `DEACON` to `admin-a`'s user id.
2. **Expect**: success; role visible on next sign-in/refresh.
3. As `admin-a`, assign `DEACON` to another eligible member in `A1`.
4. **Expect**: success subject to existing eligibility rules.

### 5.4 Concurrency

Send two identical self-role requests in parallel. **Expect**: both denied; no role granted.

### 5.5 Any self-role or self-permission change (FR-045)

The guard is not limited to `DEACON`/`ELDER`; it covers every role and direct-permission mutation.

```bash
# Self-assign a different role (for example CHURCH_ADMIN).
curl -sS -o /tmp/self-other-role.json -w '%{http_code}\n' \
  -H "Authorization: Bearer $SELF_ROLE_TOKEN" \
  -X POST http://localhost:81/api/v1/users/$SELF_USER_ID/roles/CHURCH_ADMIN
jq . /tmp/self-other-role.json

# Self direct-permission grant.
curl -sS -o /tmp/self-perms.json -w '%{http_code}\n' \
  -H "Authorization: Bearer $SELF_ROLE_TOKEN" \
  -H 'Content-Type: application/json' \
  -X PUT http://localhost:81/api/v1/users/$SELF_USER_ID/permissions \
  -d '{"permissions":["ROLES:UPDATE"],"policyEnabled":true,"stepUpToken":"<valid>"}'
jq . /tmp/self-perms.json
```

**Expect**: both `403 SELF_ROLE_CHANGE_FORBIDDEN`; no role/permission/session change; exactly one
denied audit row each; no success event. Confirm an independent actor can still make the same change
for another user.

---

## 6. US4 — Self-exclusion from management lists

1. Sign in as `admin-a` and open **Members**.
2. **Expect**: `admin-a`'s own row is absent; other in-scope rows remain; the displayed total
   matches the visible manageable set.
3. Search for `admin-a`'s name.
4. **Expect**: no self row.
5. If `admin-a` is the only in-scope member, **Expect**: the explicit empty state, not a one-row
   list.
6. Open the church-filtered view for `A1a` (for example the church's member tab or
   `GET /api/v1/members/church-members/$A1A_CHURCH_ID`).
7. **Expect**: `admin-a`'s own row is absent here too; the church-filtered total and pages match the
   same predicate. A read-only viewer still sees the administrator in this list.
8. Direct self actions:

```bash
curl -sS -o /tmp/self-delete.json -w '%{http_code}\n' \
  -H "Authorization: Bearer $ADMIN_A_TOKEN" \
  -X DELETE http://localhost:82/api/v1/members/$SELF_MEMBER_ID
curl -sS -o /tmp/self-admin.json -w '%{http_code}\n' \
  -H "Authorization: Bearer $ADMIN_A_TOKEN" \
  -X PUT http://localhost:82/api/v1/church-admin/$SELF_MEMBER_ID
```

**Expect**: `403 SELF_TARGET_FORBIDDEN` for the self delete and make-admin calls, no soft delete,
no `isAdmin` change, no church-admin event. `AUTHZ_FORBIDDEN` is reserved for a separate
out-of-scope church check, not a self-target.
9. As `super`, open the same list. **Expect**: `admin-a` is visible and manageable.

### Auth governance list

1. As `admin-a`, open the governance/users list (for example **Church Admins** or **Settings**).
2. **Expect**: the list is empty for the non-super-admin church administrator; no self role
   assign/revoke controls. Pastors and treasurers keep their existing governance-list behavior.
3. **Expect** the `Admins` page renders an explicit **governance list unavailable** state. It must
   not join the empty governance list into every member row and mislabel them "no account", and it
   must not offer "Create account" for members that may already have one.
4. As `super`, open the same list. **Expect**: all accounts remain visible.

### Legacy self-assigned role review (FR-026)

1. Seed (or keep) an existing `DEACON`/`ELDER` assignment that predates the guard, ideally where the
   audit row shows actor = target.
2. As a principal holding the audit-read authority (`SETTINGS:READ` or `ROLES:READ`), query the auth
   governance trail:
   `GET /api/v1/audit-logs?action=USER_ROLE_ASSIGNED&targetUserId=$SELF_USER_ID&page=0&size=20`.
   Deacon/elder list provenance is read separately from the api-service audit trail.
3. **Expect**: matching rows are found by the repository query **before** pagination; a self-assigned
   row is identifiable by `actorUserId == resourceId`.
4. **Expect**: no role row is deleted or rewritten by the review. A holder with no independent
   `USER_ROLE_ASSIGNED` row in the api-service audit trail is surfaced as
   `roleAuditProvenance = UNVERIFIED` on the deacon/elder list, not silently accepted.
5. Confirm a page containing a match still reports a total that reflects the filter, not the
   unfiltered table.

---

## 7. US5 — Read-only church-administrator detail

### 7.1 Member viewer / elder viewer

1. Sign in as `elder-a` (`MEMBERS:VIEW`, no `MEMBERS:READ`).
2. Open **Members**. The list is the read-only directory.
3. Click the church administrator row.
4. **Expect**: a read-only profile loads with name, contact, and church affiliation. No permission
   error. No Edit, Delete, Make Church Admin, role, permission, or credential controls.
5. Repeat as `deacon-a` (has `MEMBERS:VIEW` + `MEMBERS:READ`) and confirm the management detail still
   behaves as before for that actor, and that `/members` remains reachable for a `MEMBERS:READ`-only
   user (the route accepts `VIEW` **or** `READ`).

### 7.2 No member row

1. Provision an administrator account directly in `auth` with a `user_church_scope` in `A` and no
   member row.
2. As `elder-a`, open `/members/by-user/<userId>` (or the link from the governance/assignment view).
3. **Expect**: a limited read-only profile with safe identity fields and church affiliation.
4. Remove the scope or move the account to `B`.
5. **Expect**: the same `404 NOT_FOUND` as a nonexistent account.

### 7.3 Negative permissions and scope

1. As `member-a` (no `MEMBERS:VIEW`), request the directory endpoint directly.
2. **Expect**: `403 AUTHZ_FORBIDDEN`; no data.
3. As `elder-a`, request the directory endpoint for an administrator affiliated only with `B`.
4. **Expect**: `404 NOT_FOUND`, identical to a nonexistent id, and exactly one internal denial audit
   row with reason `MEMBER_OUTSIDE_SCOPE` that does not change the response.
5. Inspect the JSON. **Expect**: no `userId`, `isAdmin`, `userType`, roles, permissions,
   credentials, or account-status fields. The `church` object uses the minimal `DirectoryChurch`
   shape (`id`, `name`, `address`) and does not include `parentChurchName`.

### 7.4 Return navigation

1. From the Members list, set a search/filter/sort/page.
2. Open a detail and navigate back.
3. **Expect**: the previous list state is preserved (FR-039).

---

## 8. Cross-cutting negative security

Run each as a caller who must be denied, and assert **status + code + zero side effects**:

| Case | Expected |
|------|----------|
| `admin-a` requests `B` member in list/search/direct id | Not present / `404 NOT_FOUND` |
| `admin-a` requests `B` church's member list | `403 AUTHZ_FORBIDDEN`, no rows |
| `admin-a` supplies `churchId=B` in list/create | Scope unchanged / create denied, no row |
| `admin-a` self-deacons | `403 SELF_ROLE_CHANGE_FORBIDDEN`, no role |
| `admin-a` self-elders | `403 SELF_ROLE_CHANGE_FORBIDDEN`, no role |
| `admin-a` self-assigns any other role | `403 SELF_ROLE_CHANGE_FORBIDDEN`, no role |
| `admin-a` self-grants direct permissions | `403 SELF_ROLE_CHANGE_FORBIDDEN`, no grant |
| `admin-a` self-deletes | `403 SELF_TARGET_FORBIDDEN`, no soft delete |
| `admin-a` self-promotes church admin | `403 SELF_TARGET_FORBIDDEN`, no `isAdmin` change |
| `member-a` opens directory without `MEMBERS:VIEW` | `403 AUTHZ_FORBIDDEN`, no data |
| `elder-a` opens `B` admin directory | `404 NOT_FOUND`, no data, one denial audit |
| internal directory without token | `401/403`, no identity data |
| repeated self-role request | denied every time, no duplicate role |

For each denial, verify database/outbox state before and after:
`members.deleted`, `members.is_admin`, `user_roles`, `deacons`, `elders`,
`subchurch_admin_assignments`, and the relevant audit/outbox tables are unchanged (except a denied
audit row where the service records one).

---

## 9. Accessibility and performance

### Accessibility (WCAG 2.1 AA)

- Keyboard-only: open the selector, type, arrow through options, select, clear, and submit with a
  missing church; focus is visible and the error is announced.
- Screen reader: result count/loading/empty/error states are announced; the selected chip is
  reachable; the read-only profile has a clear heading and no dead controls.
- Empty/denial states: readable, announced, and not colour-only.
- Run axe on the Members list, add-member dialog, read-only profile, and empty state.

### Performance (SC-009)

Seed 100 churches in the hierarchy and 10,000 members, then measure:

- first page of `GET /api/v1/members` (list and search),
- first page of `GET /api/v1/churches?search=...`,
- the read-only detail endpoint.

**Expect**: results visible within 2 seconds; page 2 does not degrade relative to page 1; totals
are correct and no out-of-scope record appears. Record timings as evidence alongside the existing
performance tests.

---

## 10. Regression checks

- `009`: create a sub-church, assign/change/remove an administrator, and verify the existing
  hierarchy rules and audit trail still pass.
- `011`: add a member through the selector, complete onboarding/credential issuance, and verify the
  existing one-time credential and first-login flows still pass.
- `010`: global search and dashboard counts still use the same scoped resolver and do not regress.
