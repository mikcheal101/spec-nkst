# Defensive Security Evidence: Portal UX and Layout Fixes

**Feature**: `023-portal-ux-layout-fixes`
**Date**: 2026-12-13
**Language rule**: ASD-STE100. Short sentences. One instruction in each sentence.
**Owner**: Hirekaan Micheal Hemen is the sole decision-maker.

## Exact denial codes (observed, not assumed)

| Caller | Route | Observed result | Data leaked | Side effects |
|--------|-------|-----------------|-------------|--------------|
| Expired credential | `GET /api/v1/members/me/tier` | 401 `AUTH_ACCOUNT_NOT_ELIGIBLE` | None | Zero |
| Cross-tenant scope | `GET /api/v1/members/me/tier` | 403 `AUTHZ_FORBIDDEN`, message `Access denied` | None | Zero, row count equal |
| Unknown service user | `GET /api/v1/profile` | 404 `NOT_FOUND` | None | Zero |
| Cross-tenant scope | `GET /api/v1/profile` | 404 `NOT_FOUND` | None | Zero, row count equal |
| In-scope user | `GET /api/v1/members/me/tier` | 200 with tier record | Own record only | Read only |
| In-scope user | `GET /api/v1/profile` | 200 with profile record | Own record only | Read only |
| Unauthorized web user | Portal routes | Denial panel, no layout, no data, no bootstrapper | None | Zero |
| True 403 or 404 at profile view | `/profile` | Access-denied panel, no Retry, no data | None | Zero |
| Network fault or 5xx at profile view | `/profile` | Load-error state with Retry | None | Zero |

## Zero side-effect proof

- Denied tier call leaves member row count equal. Test reads count before and after. Counts match.
- Denied profile call leaves member row count equal. Test reads count before and after. Counts match.
- Denial bodies hold no tier field. Tests assert absence.
- Denial bodies hold no profile fields. Tests assert absence.
- Valid browser claims with foreign scope still deny. Server reads stored rows only.

## Suites that prove the table

- `TierProfileGetContractTest`: 6 run, 6 green. Covers all six matrix rows.
- Announcement suites: 11 new plus 38 neighbor green. Auth codes unchanged.
- `App.test.tsx` plus `App.routes.test.tsx`: 22 green. Gate plus denial covered.
- Profile suites: 51 green. Panel plus clean load covered.
- Auth suites: 104 green. Token clear plus redirect covered.

## Ruling on defensive guards (T062)

- `OnboardingProfileForm.tsx` line 37 guard stays as defense-in-depth. Caller guards the call. Coverage stays above 95 percent.
- `App.tsx` line 51 guard stays as defense-in-depth. Callers guard the call. Coverage stays above 95 percent.
- `ChurchDetailAdminTable.tsx` line 80 guard stays as defense-in-depth. Caller renders the empty path first. Coverage stays above 95 percent.
- No guard extends CE-023-01. No guard needs removal. Decision by Hirekaan Micheal Hemen.

## Retention

- Reports stay as CI artifacts. HTML plus JUnit reports stay per T054.
- Full 4-browser Playwright proof runs in CI. Local run lists specs only.
- This file plus `contracts/threat-model-notes.md` form the review evidence.
