# Threat Model Notes: Portal UX and Layout Fixes

**Feature**: `023-portal-ux-layout-fixes`
**Date**: 2026-12-13
**Language rule**: ASD-STE100. Short sentences. One instruction in each sentence.
**Owner**: Hirekaan Micheal Hemen is the sole decision-maker.
**Status**: Draft for review. Findings below rest on executed tests only.

## 1. IDOR and cross-tenant access

- Tier route denies foreign church scope fail-closed. Cross-tenant call returns 403 with code `AUTHZ_FORBIDDEN`. Body holds no tier and no member id. Member row count stays equal. Proof: `TierProfileGetContractTest` cross-tenant row.
- Profile route denies foreign church scope fail-closed. Cross-tenant call returns 404 with code `NOT_FOUND`. Body holds no profile fields. Proof: same contract class.
- Unknown service user returns 404 with code `NOT_FOUND`. Body holds no user data. Proof: `ghost-nobody` row.
- Expired tier credential returns 401 with code `AUTH_ACCOUNT_NOT_ELIGIBLE`. Denial happens in the JWT filter. No service logic runs. Proof: `cred_state` EXPIRED row.
- Announcement POST keeps fail-closed codes exact. `IllegalStateException` maps as before. `AccessDeniedException` maps as before. Proof: Squad H suite, 11 new plus 38 neighbor tests green.

## 2. Privilege escalation

- Portal entry needs one allowed role or a leadership title. Allowed roles: ELDER, ADMIN, SUPER_ADMIN, PASTOR, DEACON, CHURCH_ADMIN. Check ignores case and `ROLE_` prefix. Proof: `App.test.tsx` plus `App.routes.test.tsx`, 22 tests green.
- Plain members see a denial panel. Layout does not render. Page data does not render. Bootstrapper does not run. Proof: same suites.
- Existing permission checks stay unchanged. Allowed users keep all SecurityGate checks. Proof: same suites.
- Self-role assignment stays prohibited per constitution. No task changes role grants. No test grants a role.

## 3. Broken object and function authorization

- The `/admins` route is gone. The invite-admin feature is gone. No path reaches the removed page. Proof: zero `Admins` hits in owned files.
- Admin table actions run behind existing permission checks. Checks did not weaken. Proof: layout plus route suites green.

## 4. Credential and session weakness

- Refresh failure shows a sign-in-again button. Activation clears access and refresh tokens first. Then it goes to `/login`. Proof: `FirstLoginRecovery.test.tsx`, 5 tests green.
- Empty token state still goes to `/login`. Double activation causes no error. Proof: same suite.
- Sign-out clears local session at once. It goes to `/login` at once. Server logout runs after and cannot block redirect. Proof: full auth suite, 104 tests green.
- Rotation still precedes protected access. No change weakens first-login rotation.

## 5. Data leakage in logs and responses

- Denial bodies hold no profile data and no tier data. Proof: contract tests assert absent fields.
- Widget diagnostics go to structured telemetry only. UI shows fixed fallback copy only. Proof: Dashboard suites, 22 plus 8 tests green.
- Token values never enter logs. Data model forbids token logging. Proof: code review of token paths.

## 6. Race conditions and duplicate writes

- Token clear runs before navigation. Double activation is safe. Proof: recovery suite.
- Announcement persist uses one converter for roles. Round trip keeps roles and expiry exact. Proof: persistence suite green.
- No new endpoint enters this feature. No new mutation path enters this feature.

## Residual items

- Full 4-browser Playwright proof runs in CI per T054. Local run lists 16 valid tests only.
- `Members.tsx` stays over ceiling at 1429 lines. Narrow baptism edit only. Needs Hirekaan ruling.
- One ESLint warning was fixed with a justified per-line suppression in test code. Zero errors remain.
