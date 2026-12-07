# E2E static check — T036 / T048 / T057 (feature 019)

**Date (UTC)**: 2026-12-07
**Branch**: `019-member-mobile-onboarding`
**Scope**: `src/mobile/e2e/rotation.e2e.js` (T036), `src/mobile/e2e/onboarding.e2e.js` (T048),
`src/mobile/e2e/verification.e2e.js` (T057), `src/mobile/e2e/fixtures/*`, `src/mobile/.detoxrc.js`
**Method**: static only — `node --check`, quickstart scenario mapping, fixture byte-size audit,
testID cross-reference (read-only grep of `src/mobile/src/**`; no app code edited).
**Simulator/emulator execution: NOT RUN** (no iOS simulator / Android emulator available in this environment).

## 1. Syntax checks (`node --check`)

All four files parse cleanly:

| File | Result |
| ---- | ------ |
| `src/mobile/e2e/rotation.e2e.js` | SYNTAX OK |
| `src/mobile/e2e/onboarding.e2e.js` | SYNTAX OK |
| `src/mobile/e2e/verification.e2e.js` | SYNTAX OK |
| `src/mobile/.detoxrc.js` | SYNTAX OK |

Command used (from `src/mobile/`):

```bash
for f in e2e/rotation.e2e.js e2e/onboarding.e2e.js e2e/verification.e2e.js .detoxrc.js; do node --check "$f"; done
```

No output = no syntax errors (exit 0 for all four).

## 2. quickstart.md scenarios 1–9 → spec block mapping

Source: `specs/019-member-mobile-onboarding/quickstart.md` sections 3–11.

| QS scenario | Spec file → block | Verdict |
| ----------- | ----------------- | ------- |
| 1 — first login lands on forced rotation | `rotation.e2e.js` → `it` blocks 1–3: fresh-launch form, wrong-creds denial with non-disclosing message + gate holds, temp-password login → rotation screen + `onboarding-form` hidden | COVERED |
| 2 — 12-char rotation unlocks onboarding | `rotation.e2e.js` → `it` blocks 4–7: temp-reuse rejected, weak (`short1!A`) rejected, restart → rotation again, valid rotation → `onboarding-form` visible | COVERED |
| 3 — draft save and resume | `onboarding.e2e.js` → `describe Scenario 3` (2 `it`s: partial address save + restart restore + photo-missing hint; photo-preview resume branch) | COVERED |
| 4 — photo rejection matrix | `onboarding.e2e.js` → `describe Scenario 4` (5 `it`s: consent=false, 415 `.txt`, 413 oversized, 422 undersized, valid JPG preview) | COVERED (with caveat — see §5.2) |
| 5 — submit → `pending_verification` | `onboarding.e2e.js` → `describe Scenario 5` (5 `it`s: 422 missing-fields list, valid submit → wait guidance, 403 `STATUS_LOCKED`, 409 already-exists, idempotent retry) | COVERED (with caveat — see §5.2) |
| 6 — pending denial | `verification.e2e.js` → `describe Scenario 6` (2 `it`s: nav-loop denial + `verified-access` hidden; direct-API 403 `STATUS_GATED` × 3 features) | COVERED (blocked on §5.1 nav testIDs) |
| 7 — approve → verified | `verification.e2e.js` → `describe Scenario 7` (approve → `verified-access` + granted features; invalid verified→pending → 422 `INVALID_TRANSITION`) | COVERED |
| 8 — reject + resubmit | `verification.e2e.js` → `describe Scenario 8` (reasonless reject → 422 `VALIDATION_FAILED`; reject → reasons/steps/resubmit → pending; double-tap idempotency) | COVERED |
| 9 — cross-church denial | `verification.e2e.js` → `describe Scenario 9` (403 `CROSS_CHURCH_DENIED` for members, contributions, and all V2 features; no `church-B` leak) | COVERED |

Execution order note: `verification.e2e.js` runs blocks in file order 6 → 8 → 7 → 9, which is the
one valid status chain (pending → rejected → pending → verified). This is documented in the file
header and matches the contract (no verified → pending transition). Correct as written.

Deliberately out of E2E scope (per spec headers; covered by backend contract tests, not by these specs):
expired-temporary-password checklist (QS §3), rate-limit retry (rotation header cites FR-013/FR-015),
audit-log assertions. Not gaps — acknowledged delegations.

## 3. Photo fixture rejection-matrix audit

| Fixture | Bytes | `file(1)` | Requirement | Verdict |
| ------- | ----- | --------- | ----------- | ------- |
| `valid.jpg` | 102400 (100 KiB) | JPEG | 10 KiB ≤ size ≤ 5 MiB | PASS — valid upload path |
| `not-an-image.txt` | 103 | ASCII text | unsupported type → 415 naming JPG/JPEG/PNG/WEBP | PASS — rejection path |
| `photo-oversized.jpg` | 5243904 (5 MiB + 1024 B) | JPEG | > 5 MiB (5242880 B) → 413 naming 5 MB limit | PASS — only 1 KiB over the limit, still strictly greater, so the 413 branch triggers |
| `photo-undersized.jpg` | 5120 (5 KiB) | JPEG | < 10 KiB (10240 B) → 422 naming 10 KB minimum | PASS — rejection path |

All four rejection-matrix inputs exist with the right type/size to exercise their branch.
Filenames match the references in `onboarding.e2e.js` header and scenario-4 test comments.

## 4. `.detoxrc.js` harness check

- `testRunner` jest with `setupTimeout: 120000` — present.
- `behavior.init.exposeGlobals: true` — present (specs rely on global `device`/`element`/`by`/`waitFor`).
- Configurations `ios.sim.debug` (iPhone 15 simulator) and `android.emu.debug` (`Pixel_6_API_34`
  emulator) — both present, matching quickstart §1 / SC-001 reference profile.
- Apps `ios.debug` / `android.debug` point at Expo dev-client build outputs with a Metro-traffic
  `detoxURLBlacklistRegex` — consistent with the "Expo managed, no ios/android dirs" comment.
- No platform branches in any of the three specs — one shared codebase runs under either
  configuration, as claimed in each file header.

## 5. Findings (non-blocking for static check; must clear before green E2E)

### 5.1 `nav-*` testIDs have no app-side provider yet (verification.e2e.js scenario 6)

`verification.e2e.js` taps `nav-contributions`, `nav-directory-restricted`, `nav-workflows-restricted`.
Read-only grep of `src/mobile/src/**` finds **zero** definitions of these testIDs — they exist only
in the spec (plus the header's own `NAV` contract note pointing at the T056 navigation shell).
Scenario 6's navigation loop will fail at runtime until the shell provides them. The spec header
already declares this contract explicitly, so this is a tracked dependency, not a spec bug — but it
means T057 cannot go green before the T056 gate lands with exactly these testIDs.

All other testIDs consumed by the three specs (`signin-*`, `rotation-*`, `onboarding-*`,
`photo-*`, `status-*`, `rejection-reasons`, `correction-steps`, `resubmit-*`,
`start-onboarding-button`, `verified-access`, `missing-fields-list`, `onboarding-error`)
resolve to real `testID=` definitions in `SignInScreen.tsx`, `ForcedRotationScreen.tsx`,
`OnboardingScreen.tsx`, `PhotoUpload.tsx`, or `StatusScreen.tsx`.

### 5.2 `try/catch` fallbacks in `onboarding.e2e.js` make rejection assertions best-effort

The 415 / 413 / 422 `it` blocks (and the 403-locked, 409-duplicate, idempotency blocks in scenario 5)
wrap the denial assertion in `try/catch` and accept `photo-preview` visibility (or a skipped branch)
as a green fallback, because the picker harness currently stubs the valid photo. Statically this is
fine, but at runtime these tests **can pass without ever seeing the denial message** — i.e. a broken
server-side rejection would not fail the suite. Recommend tightening to strict assertions once the
harness binds real fixtures to the picker (the comments already describe this as the intended end state).

### 5.3 Minor: `onboarding.e2e.js` `beforeEach` assumes a live session

`beforeEach` calls `device.reloadReactNative()` then waits for `onboarding-form`. On a truly fresh
install (no rotated member session) that form never appears and every test times out. The file header
lists "one rotated member session" as a precondition, so this is consistent — just noting that the
first-run order dependency (rotation spec → onboarding spec with the same backend) is load-bearing.

## 6. Summary

- `node --check`: 4/4 pass.
- quickstart scenarios 1–9: 9/9 map to spec blocks (table in §2).
- Photo fixtures: 4/4 present with correct type/size for the rejection matrix (§3).
- Harness: both Detox targets configured; specs are platform-branch-free (§4).
- Execution on simulators/emulators: **NOT RUN** — no devices available here.
- Open items before a green device run: nav-shell testIDs (§5.1), strict rejection assertions (§5.2).
