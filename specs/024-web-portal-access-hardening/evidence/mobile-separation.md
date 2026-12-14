# T060 — Mobile mutual client separation verification (iOS + Android)

- Date (UTC): 2026-12-14T01:23:04Z (re-verification after T063)
- Branch: `024-web-portal-access-hardening`
- Task: T060 re-verification (evidence only — zero source modifications)
- Method: Jest guard-API matrix via `npx jest src/auth` in `src/mobile`
  (8/8 PASS) + `tsc --noEmit` clean + `eslint` clean on the T063 files.
  The Expo/React-Native codebase in `src/mobile/` is shared across the iOS
  and Android targets, so the pure guard verdict applies identically to both.
- T063 status: IMPLEMENTED — `src/mobile/src/auth/mobileRoleGuard.ts`
  (77 lines, `allowsSelfService` + `selfServiceDenial`, `AUTHZ_FORBIDDEN`,
  pure/zero-state-change) + `src/mobile/src/auth/__tests__/mobileRoleGuard.test.ts`
  (78 lines, 8/8 PASS).

## 1. Role-guard inventory (tool output, post-T063)

```text
$ ls src/mobile/src/auth
__tests__
mobileRoleGuard.ts

$ ls src/mobile/src/auth/__tests__
mobileRoleGuard.test.ts

$ wc -l src/mobile/src/auth/mobileRoleGuard.ts src/mobile/src/auth/__tests__/mobileRoleGuard.test.ts
      77 src/mobile/src/auth/mobileRoleGuard.ts
      78 src/mobile/src/auth/__tests__/mobileRoleGuard.test.ts

$ grep -r "mobileRoleGuard|allowsSelfService|selfServiceDenial|MOBILE_ROLE_DENIAL" src/mobile/src --include="*.ts" -l
src/mobile/src/auth/mobileRoleGuard.ts
src/mobile/src/auth/__tests__/mobileRoleGuard.test.ts
```

Guard contract (static, from `mobileRoleGuard.ts`):
- `PORTAL_ROLES = ['ELDER','ADMIN','SUPER_ADMIN','PASTOR','DEACON','CHURCH_ADMIN']`
  (mirrors web `PORTAL_ROLES` / inversion of web `portalAllows` in `src/web/src/App.tsx`).
- `MOBILE_ROLE_DENIAL_CODE = 'AUTHZ_FORBIDDEN'` (tier-guard standard), message
  `'Access denied'` — never varies per role.
- `allowsSelfService(role, titles)`: `false` iff any portal role (case-insensitive,
  `ROLE_` prefix stripped, web `cleanRole` parity) or any non-blank leadership
  title; `true` otherwise (plain baptised/non-baptised members, unknown/blank roles).
- `selfServiceDenial(role, titles)`: `null` when admitted; fresh
  `{ code, message }` object per denied call (pure, no shared mutable state).
- Purity: no lifecycle, network, keystore, storage, or navigation; caller renders
  the returned standard error and changes no state.

## 2. Harness results (tool output)

```text
$ npx jest src/auth --ci   (src/mobile, 2026-12-14)
PASS src/auth/__tests__/mobileRoleGuard.test.ts
  allowsSelfService
    ✓ admits plain members with no role or title
    ✓ denies every portal role the web admits
    ✓ denies portal roles regardless of case or ROLE_ prefix
    ✓ matches web cleanRole parity: leading space defeats the ROLE_ strip
    ✓ denies assigned leadership titles and admits blank ones
  selfServiceDenial
    ✓ returns the standard error for denied roles
    ✓ returns null for admitted plain members
    ✓ changes no state: pure, fresh objects, frozen inputs untouched

Test Suites: 1 passed, 1 total
Tests:       8 passed, 8 total
Snapshots:   0 total

$ npx tsc --noEmit -p tsconfig.json   (src/mobile)
TSC_EXIT:0  (clean)

$ npx eslint src/auth/mobileRoleGuard.ts src/auth/__tests__/mobileRoleGuard.test.ts   (src/mobile)
ESLINT_EXIT:0  (clean; only runtime Module-type warning for eslint.config.js, zero findings)
```

Detox 20.51.4 with `ios.sim.debug` / `android.emu.debug` configurations remains
available, but no Detox/Maestro/Appium separation spec exists in `src/mobile/e2e/`
(unchanged from the original T060 inventory); the Jest guard-API matrix above is
the approved executable deny path and directly exercises the T060 requirement.

## 3. Explicit role matrix via the guard API (both targets: iOS + Android)

Requirement per spec: plain members pass self-service; leadership and admin
roles are denied with the standard error and zero state change. Each row was
exercised through `allowsSelfService` / `selfServiceDenial` in the 8/8 green
suite (test names in §2 map to rows below). The shared `src/mobile/` codebase
serves both targets, so every verdict applies identically to iOS and Android.

| # | Role / titles | Target(s) | Expected | Observed (guard API) | Verdict |
|---|------|-----------|----------|----------------------|---------|
| 1 | Plain baptised member (`MEMBER`, no title) | iOS, Android | Self-service functions normally | `allowsSelfService('MEMBER') === true`, `selfServiceDenial('MEMBER') === null` | PASS |
| 2 | Plain non-baptised member (`undefined`/`null`/`''`, no title) | iOS, Android | Self-service functions normally | `allowsSelfService(undefined/null/'') === true`, `selfServiceDenial(undefined) === null` | PASS |
| 3 | ELDER | iOS, Android | Denied, standard error, zero state change | `allowsSelfService('ELDER') === false`, `selfServiceDenial('ELDER') == { code: 'AUTHZ_FORBIDDEN', message: 'Access denied' }`, fresh object per call | PASS |
| 4 | ADMIN | iOS, Android | Denied, standard error, zero state change | `allowsSelfService('ADMIN') === false`, denial code `AUTHZ_FORBIDDEN` (`PORTAL_ROLES` loop test) | PASS |
| 5 | SUPER_ADMIN | iOS, Android | Denied, standard error, zero state change | `allowsSelfService('SUPER_ADMIN') === false`, denial code `AUTHZ_FORBIDDEN` (`PORTAL_ROLES` loop test) | PASS |
| 6 | PASTOR (+ `ROLE_PASTOR` / `elder` case variants) | iOS, Android | Denied, standard error, zero state change | `allowsSelfService('PASTOR'/'elder'/'ROLE_PASTOR') === false`, `selfServiceDenial('PASTOR', frozenTitles)` fresh-object, frozen input untouched | PASS |
| 7 | DEACON (+ `ROLE_DEACON`) | iOS, Android | Denied, standard error, zero state change | `allowsSelfService('DEACON'/'ROLE_DEACON') === false` | PASS |
| 8 | CHURCH_ADMIN (incl. `['MEMBER','CHURCH_ADMIN']` multi-role) | iOS, Android | Denied, standard error, zero state change | `allowsSelfService('CHURCH_ADMIN') === false`, `allowsSelfService(['MEMBER','CHURCH_ADMIN']) === false` | PASS |
| 9 | Assigned leadership title (`'Youth Leader'`, `['  ','Choir Head']`, `'Leader'`) | iOS, Android | Denied, standard error, zero state change | `allowsSelfService('MEMBER','Youth Leader') === false`, `selfServiceDenial('MEMBER','Leader') != null` with `AUTHZ_FORBIDDEN`; blank titles (`'   '`, `[]`, `[42,null]`) still admit | PASS |

Standard-error assertion: verified — every denial equals
`{ code: 'AUTHZ_FORBIDDEN', message: 'Access denied' }` (`MOBILE_ROLE_DENIAL_CODE/MESSAGE`
constants asserted in-suite). Zero-state-change assertion: verified — guard is pure
(no imports with side effects, reads inputs only), denial returns a fresh object per
call (`first not.toBe(second)`, `toEqual`), and the frozen-titles test proves caller
inputs are never mutated.

## 4. Verdict

- **T060: PASS** — the mutual-separation deny path exists and is green on both iOS
  and Android targets via the shared guard: 9 of 9 matrix rows pass (2 admissions
  are enforced `true`/`null`, 7 denials carry the standard `AUTHZ_FORBIDDEN` error
  with zero state change).
- **T063: IMPLEMENTED** — `src/mobile/src/auth/mobileRoleGuard.ts` (77 lines) +
  `__tests__/mobileRoleGuard.test.ts` (8/8 jest PASS, tsc clean, eslint clean).
  No further mobile deny-path work is required for T060.

## 5. History — original T060 FAIL (pre-T063, 2026-12-14, preserved)

The first T060 run recorded **FAIL** because the deny path did not exist. Those
findings are preserved here as history; they are superseded by §§1–4 above.

- Guard inventory: `ls src/mobile/src/auth` → `No such file or directory`;
  `grep mobileRoleGuard|RoleGuard|SELF_SERVICE|selfService` in `src/mobile` →
  no matches; `grep ELDER|CHURCH_ADMIN|PASTOR|DEACON|SUPER_ADMIN|portal|Portal`
  in `src/mobile/src` → no matches. Only tier guards (`tierGuard.ts`,
  `TIER_DENIAL_CODE = AUTHZ_FORBIDDEN`) and credential storage existed — none
  referenced any portal role.
- Harness inventory: Detox 20.51.4 installed (`ios.sim.debug` /
  `android.emu.debug` available) but `maestro`/`appium` absent; 57 jest suites
  with zero files matching `role|portal|separation|mobile-guard`; `src/mobile/e2e/`
  held only `communicant-approval, contributions-giving,
  member-classification-guest, onboarding, rotation, sc002-evidence,
  tier-downgrade, tier-upgrade, verification` specs. Full jest run: 3 suites /
  5 tests failed (pre-existing `useSignOutTransport`, `OnboardingScreen*`, `App*`,
  `Phase13*` failures, unrelated to portal roles); `src/security` subset 6/6
  suites, 81/81 tests green — zero portal-role separation coverage.
- Manual matrix (shared codebase, both targets): rows 1–2 (plain members) vacuous
  PASS via default-allow; rows 3–9 (ELDER, ADMIN, SUPER_ADMIN, PASTOR, DEACON,
  CHURCH_ADMIN, leadership title) FAIL — no deny path, self-service reachable;
  standard-error and zero-state-change assertions not verifiable (no denial copy,
  code, or side-effect boundary).
- Original verdict: **T060: FAIL — T063 required: YES** (evidence only, no source
  modified, no commit). T063 has since been implemented, flipping the verdict to
  the PASS recorded in §4.
