# 013 Threat Model — Church Admin Member Scoping

**Scope:** member/church/deacon/elder/directory read and mutation paths in `api-service`, the
auth governance paths, and the cross-stack web journeys. Every threat below names the negative
test that proves the control and the expected status/code. All denials are asserted to leave no
unauthorized row, role, event, outbox row, success audit, or credential behind.

| # | Threat | Control | Negative evidence | Expected result |
|---|--------|---------|-------------------|-----------------|
| 1 | Cross-church IDOR on member detail | Load once, then `hasChurchScope(member.church.id, true)`; denial is the same `404` as a missing id | `MemberServiceImplScopeTest.outOfScopeDetailIsANotFoundWithOneDenialAndNeverAccessDenied`, `MemberScopingContractTest.missingAndOutOfScopeMemberDetailsShareTheSame404Body` | `404 NOT_FOUND`, one `MEMBER_READ`/`MEMBER_OUTSIDE_SCOPE` denial, no member data |
| 2 | Cross-church IDOR on deacon/elder detail | Scoped `findByChurchIdIn`; out-of-scope is `404` | `DeaconServiceImplTest`, `ElderServiceImplTest`, `DeaconSelfRoleTest` | `404 NOT_FOUND`, no holder row |
| 3 | Scope widening via request parameters | Scope always comes from the authenticated principal; no `churchIds` request parameter exists | `ChurchSelectorScopeContractTest`, `MemberRepositoryScopeTest` | Only `A`/`A1`/`A1a` returned; peer `B` absent; empty scope returns total `0` |
| 4 | Peer hierarchy leaks through search | Search predicate is `m.church.id IN :churchIds` applied before pagination | `MemberRepositoryScopeTest.scopedSearchNeverReturnsAPeerHierarchyHit`, `MemberServiceImplScopeTest.searchNeverResolvesTheLoggedInChurchForAScopedActor` | Empty result for a `B`-only term; no `getLoggedInUserChurch()` |
| 5 | Self-elevation to deacon/elder through api-service | `SelfTargetGuard.assertNotSelfRoleChange` runs before duplicate check/save/event | `DeaconSelfRoleTest.selfDeaconCreationIsDeniedBeforeSaveOrEvent`, `ElderSelfRoleTest.selfElderCreationIsDeniedBeforeSaveOrEvent`, `SelfTargetGuardTest` | `403 SELF_ROLE_CHANGE_FORBIDDEN`, no `deacons`/`elders` row, no event, no provenance |
| 6 | Self-elevation through auth role/permission governance | `UserGovernanceService.assertNotSelfRoleChange` for every role and direct permissions | `UserGovernanceSelfRoleTest` (all `ERole` values + direct permissions), `UserGovernanceConcurrencyTest` | `403 SELF_ROLE_CHANGE_FORBIDDEN`, roles/permissions unchanged, no session cutoff, exactly one `DENIED` audit per attempt |
| 7 | Race: two parallel self assignments | Guard runs before any repository write; each transaction denies independently | `UserGovernanceConcurrencyTest.twoParallelSelfAssignmentsAreBothDeniedWithNoRoleWrite` | Both denied; no role/success audit |
| 8 | Self-lockout via update/delete/make-admin | `assertNotSelfMember` first, before load/scope/mutation | `SelfTargetMutationContractTest`, `MemberServiceImplScopeTest.selfTargetGuardRunsBeforeLoadingTheRecord`, `ChurchAdminSelfTargetTest` | `403 SELF_TARGET_FORBIDDEN`, no field/admin change, no event |
| 9 | Self row used as a launchpad in management lists | SQL `(:excludeMemberId IS NULL OR m.id <> :excludeMemberId)` only for a non-super-admin management viewer | `MemberRepositorySelfExclusionTest`, `MemberServiceImplSelfExclusionTest` | Self row absent from list/search/church list; totals truthful; read-only viewer still sees admin |
| 10 | Non-disclosure difference between missing and out-of-scope | Same `ResourceNotFoundException` path and body; denial audit only for an existing out-of-scope record | `MemberScopingContractTest`, `MemberDirectoryContractTest`, `MemberServiceImplScopeTest.missingIdWritesNoDenialWhileAnExistingOutOfScopeRecordWritesOne`, `MemberDirectoryServiceTest` | Byte-identical `404` body keys; no denial row for a genuinely missing id |
| 11 | Internal directory endpoint spoofing | `InternalServiceTokenFilter` on `/internal/**`; nginx returns 404 for `/internal/` | `InternalUserDirectoryControllerTest`, `InternalRouteExposureTest`, `IdentityDirectoryClientTest` | Missing/wrong token `401` with no identity data; public edge `404`; blank token fails closed |
| 12 | Directory projection leaking management fields | Dedicated allow-listed DTO/mapper; no `userId`, `isAdmin`, baptism, roles, credential, or account status | `MemberDirectoryMapperTest`, `MemberDirectoryContractTest` | Only identity/contact/minimal church + `readOnly` |
| 13 | Stale scope after assignment change | Scope resolved per request; no cached result in the service | `MemberServiceImplScopeTest.scopeChangeIsReflectedOnTheNextRequestWithoutACachedResult`, `DashboardScopeTest` | Next request uses the new set; no peer count/hit |
| 14 | Out-of-scope create with a forged `churchId` | `assertChurchScope` before any church/member/outbox/credential side effect | `MemberCreateScopeTest` | `403 AUTHZ_FORBIDDEN`, no member/outbox/provision call |
| 15 | Deacon update on a record in a second managed church | Load by member id, then scope-check the resolved target church | `DeaconSelfRoleTest.updateDeaconLoadsByMemberIdWhenTheRecordBelongsToASecondManagedChurch` | Update succeeds in scope; single-church lookup is never used |
| 16 | TOCTOU between scope check and mutation | Scope/self checks run after the authoritative load and before any field write; writes are transactional | Service tests above + repository tests | No partial mutation on denial |
| 17 | Legacy self-assigned role silently trusted | `roleAuditProvenance` is `VERIFIED` only for an independent `USER_ROLE_ASSIGNED` row | `AuditLogQueryFilterTest.provenanceIsVerifiedOnlyForAnIndependentAssignmentRow`, `DeaconListScopeTest`, `ElderListScopeTest` | No row/self row → `UNVERIFIED`; never delete/rewrite |

## Zero-side-effect statement

For every negative case in the table, the test asserts the repository save/delete, outbox enqueue,
event publisher, credential provisioning, session cutoff, and `SUCCESS` audit are never invoked.
Denial auditing is the only allowed side effect, and it is asserted to be exactly one row with the
expected reason code.
