# Contract: Tier and Profile Endpoint Behavior (Portal UX and Layout Fixes)

**Feature**: `023-portal-ux-layout-fixes`
**Date**: 2026-12-13
**Language rule**: ASD-STE100.
**Scope**: Existing contracts only. No new endpoint. No schema change.

## GET /api/v1/members/me/tier (MemberTierController)

| Caller | Expected result |
|--------|-----------------|
| Authenticated user in authorized church scope | 200 with tier record |
| Missing, expired, or unverifiable credential | Fail-closed 401 or 403, no data |
| Cross-tenant or unauthorized scope | Fail-closed 403, no data, zero side effects |

## GET /api/v1/profile (ProfileController)

| Caller | Expected result |
|--------|-----------------|
| Authenticated user in authorized church scope | 200 with profile record |
| Authenticated user unknown to service | 404 with exact code (no user data) |
| Cross-tenant request | Fail-closed 403 or 404, no data, zero side effects |

## Integration evidence (WS-B)

- The integration surface is controller-to-service wiring for tier and profile routes.
- Three explicit suites prove VG-002. Tier wiring suite covers tier route to service wiring. Profile suite covers profile endpoints and service checks. Controller-to-service suite covers wiring in touched api-service modules.
- Backend wiring checks run in the touched api-service suites. The Polish full-suite run confirms them at >=95% of touched surfaces.
- No new integration path enters this feature.

## Frontend mapping (WS-B)

- In-scope 200 responses fill profile and tier state with no error banner.
- True 403 or 404 responses render the AccessDeniedPanel (no Retry, no data).
- Network or 5xx faults render the existing load-error state (Retry allowed).
- Tests assert exact codes per row above and confirm zero side effects on denial.
- Client changes go in `src/web/src/services/memberTierApi.ts` and the tier hooks only. `src/web/src/services/api.ts` stays read-only. An edit needs a failing test that proves the fault. Hirekaan Micheal Hemen must approve the edit. Any wider task wording on `api.ts` edits is superseded by this lock.
