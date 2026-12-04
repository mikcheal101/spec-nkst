# Backward-Compatibility Contract Audit (T115)

**Feature**: `013-church-admin-member-scoping`
**Recorded**: 2026-12-04
**Scope**: FR-043 / T082 / T115 — every pre-013 member, church, deacon/elder, and auth route keeps its
status code, envelope, and response fields, with the single documented exception of the deprecated
church-member route and purely additive scoping fields.

## Result

The audit found **no undocumented breaking change**. The only intentional behavior change is the
deprecated `GET /api/v1/members/church-members/{churchId}/{memberId}` out-of-scope response moving
from `403 AUTHZ_FORBIDDEN` to `404 NOT_FOUND`, matching `GET /api/v1/members/{id}`. The directory
endpoint is additive. Deacon/elder holder rows gain one additive field (`roleAuditProvenance`);
detail responses keep the unchanged management schema.

## Route-by-route evidence

| Surface | Contract kept | Evidence |
|---------|---------------|----------|
| `GET /api/v1/members` | `200`, `{content, page}` management page, unchanged `MemberResponse` fields | `MemberScopingContractTest.listReturnsTheScopedServerPageWithoutClientFiltering` |
| `GET /api/v1/members/search` | `200`, `{content, page}` envelope | `MemberScopingContractTest.searchReturnsTheScopedServerPage` |
| `GET /api/v1/members/{id}` | `200` management detail; missing/out-of-scope share `404 NOT_FOUND` body | `MemberScopingContractTest.missingAndOutOfScopeMemberDetailsShareTheSame404Body` |
| `GET /api/v1/members/church-members/{churchId}/{memberId}` | Still `@Deprecated`; in-scope `200 MemberResponse`; out-of-scope/missing now `404 NOT_FOUND` | `MemberScopingContractTest.deprecatedChurchMemberRouteReturns404AndIsMarkedDeprecated`, `...StillReturnsMemberResponseInScope` |
| `GET /api/v1/members/{id}/directory` | Additive read-only projection; `userId`/`isAdmin`/`baptismRecord` never exposed | `MemberDirectoryContractTest`, T099 assertions |
| `GET /api/v1/deacons`, `GET /api/v1/elders` | `200`, `{content, page}` envelope; every holder row carries additive `roleAuditProvenance` | `DeaconElderScopingContractTest.deaconListKeepsThePageEnvelopeAndCarriesProvenanceOnEveryHolderRow`, `elderList...` |
| `GET /api/v1/deacons/search`, `GET /api/v1/elders/search` | `200` member page with no provenance marker | `DeaconElderScopingContractTest.prospectiveSearchStaysAMemberPageWithoutAProvenanceMarker` |
| `GET /api/v1/deacons/{id}`, `GET /api/v1/elders/{id}` | `200` unchanged management `MemberResponse`; no additive marker; missing/out-of-scope `404 NOT_FOUND` parity; self-update `403 SELF_TARGET_FORBIDDEN` | `DeaconElderScopingContractTest.deaconAndElderDetailKeepTheUnchangedManagementSchema`, `outOfScopeAndMissing*`, `aSelfTargetedDeaconUpdateIsForbiddenWithTheFixedCode` |
| Pre-013 auth user/governance routes | Unchanged status/fields; internal directory route remains token-gated and nginx keeps `/internal/` unrouted | `InternalUserDirectoryControllerTest`, `InternalRouteExposureTest`, `UserGovernance*` suites |

## Explicitly asserted change

| Route | Before 013 | After 013 | Reason |
|-------|-----------|-----------|--------|
| `GET /api/v1/members/church-members/{churchId}/{memberId}` (out-of-scope/missing) | `403 AUTHZ_FORBIDDEN` | `404 NOT_FOUND` | FR-015/FR-043 non-disclosure: the deprecated route must be indistinguishable from member detail |

The deprecated route remains for in-scope callers and is annotated `@Deprecated`; no client is forced
to migrate to satisfy a status change for records it is allowed to read.

## Additive-only surfaces

- `GET /api/v1/members/{id}/directory` (read-only directory projection).
- `roleAuditProvenance` on deacon/elder holder rows, derived from verification audit history.
- `actorUserId` filter on the auth audit-log search (query parameter only; the existing `actor`
  username filter and page envelope are unchanged).

No other member, church, deacon/elder, or auth route changed its status code, envelope, or fields.
