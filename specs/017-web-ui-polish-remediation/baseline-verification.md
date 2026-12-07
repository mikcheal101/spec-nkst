# T009 — Baseline Verification (Vitest Touched Suites + Helpers Smoke)

**Date (UTC):** 2026-12-07
**Working directory:** `/Users/apple/code/nkst-sys/src/web`
**Spec:** `specs/017-web-ui-polish-remediation` (Phase 2, task T009; depends on T005, T006, T007, T008)
**Environment rule (from T004 baseline):** every `npm`/`npx`/`node` command was run with
`export PATH="/Users/apple/.nvm/versions/node/v26.14.0/bin:$PATH"`.
Verified `node -v` → `v26.14.0`, `npm -v` → `11.21.3` before each step.
Read-only exercise — no source, test, helper, or task-list edits were made.

## 1. Command log with outcomes

| # | Command (from `src/web`) | Outcome |
|---|--------------------------|---------|
| 1 | `node -v && npm -v` (PATH-prefixed) | ✅ `v26.14.0` / `11.21.3` — correct toolchain |
| 2 | Targeted Vitest run, subset (8 files: `locales`, `Profile`, `Profile.account`, `Profile.coverage`, `Members`, `Admins`, `ChurchDetail`, `ConfirmDialog`) | ✅ ran — 1 file failed / 7 passed; 10 tests failed / 267 passed (277 total). Failures confined to `locales.test.ts` (see §2) |
| 3 | Targeted Vitest run, full glob set (21 files: `locales` + all `Profile*.test.tsx` + all `Members*.test.tsx` + `Admins.test.tsx` + all `ChurchDetail*.test.tsx` + `ConfirmDialog.test.tsx`) | ✅ ran — 1 file failed / 20 passed; 10 tests failed / 321 passed (331 total). Same 10 known failures, nothing else |
| 4 | Same 21-file run with `--reporter=json` (per-file counts) | ✅ ran — per-file table below; totals identical (321 passed / 10 failed / 331) |
| 5 | `grep -n "^export" e2e/helpers/button-contrast.ts e2e/helpers/locale-scan.ts e2e/helpers/viewport-matrix.ts` + `ls -la` | ✅ all three helpers exist; export lists recorded (§3) |

## 2. Per-file results (21-file run, `--reporter=json`)

| Test file | Result | Passed | Failed | Total |
|-----------|--------|--------|--------|-------|
| `src/shared/i18n/locales.test.ts` | ❌ FAIL (known, §4) | 12 | 10 | 22 |
| `src/pages/Profile.test.tsx` | ✅ PASS | 6 | 0 | 6 |
| `src/pages/Profile.account.test.tsx` | ✅ PASS | 8 | 0 | 8 |
| `src/pages/Profile.coverage.test.tsx` | ✅ PASS | 8 | 0 | 8 |
| `src/pages/Profile.coverage2.test.tsx` | ✅ PASS | 4 | 0 | 4 |
| `src/pages/Profile.coverage3.test.tsx` | ✅ PASS | 3 | 0 | 3 |
| `src/pages/Profile.coverage4.test.tsx` | ✅ PASS | 4 | 0 | 4 |
| `src/pages/Profile.coverage5.test.tsx` | ✅ PASS | 3 | 0 | 3 |
| `src/pages/Profile.coverage6.test.tsx` | ✅ PASS | 1 | 0 | 1 |
| `src/pages/Profile.coverage7.test.tsx` | ✅ PASS | 2 | 0 | 2 |
| `src/pages/Members.test.tsx` | ✅ PASS | 103 | 0 | 103 |
| `src/pages/Members.dialog.test.tsx` | ✅ PASS | 10 | 0 | 10 |
| `src/pages/Members.outcomes.test.tsx` | ✅ PASS | 9 | 0 | 9 |
| `src/pages/Members.self.test.tsx` | ✅ PASS | 1 | 0 | 1 |
| `src/pages/Members.state.test.tsx` | ✅ PASS | 2 | 0 | 2 |
| `src/pages/Members.scope.test.tsx` | ✅ PASS | 3 | 0 | 3 |
| `src/pages/Members.church-required.test.tsx` | ✅ PASS | 5 | 0 | 5 |
| `src/pages/Admins.test.tsx` | ✅ PASS | 27 | 0 | 27 |
| `src/pages/ChurchDetail.test.tsx` | ✅ PASS | 90 | 0 | 90 |
| `src/pages/ChurchDetail.subchurch-admin.test.tsx` | ✅ PASS | 7 | 0 | 7 |
| `src/shared/components/ConfirmDialog.test.tsx` | ✅ PASS | 13 | 0 | 13 |
| **Total** | **20 pass / 1 known-fail** | **321** | **10** | **331** |

## 3. Helpers smoke (existence + exports, no edits)

All three Phase-2 helpers exist with expected sizes:

- `src/web/e2e/helpers/button-contrast.ts` (9266 bytes) — exports: `WCAG_AA_NORMAL_TEXT_RATIO`, `WHITE_CHANNEL_MINIMUM`, `Rgba`, `parseCssColor`, `relativeLuminance`, `contrastRatio`, `contrastRatioOfColors`, `isNearWhite`, `ButtonColors`, `readButtonColors`, `ButtonStateSnapshot`, `expectButtonDefaultContrast`, `expectButtonWhiteForeground`, `expectDisabledButtonSurface`, `expectButtonIconInheritsForeground`, `PrimaryButtonSurfaceOptions`, `expectPrimaryButtonSurface`.
- `src/web/e2e/helpers/locale-scan.ts` (5718 bytes) — exports: `BUNDLED_LOCALES`, `BundledLocale`, `RAW_I18N_KEY_PATTERN`, `LocaleScanOptions`, `collectRawI18nKeys`, `collectVisibleTexts`, `expectNoRawI18nKeys`, `setLocale`, `forEachBundledLocale`.
- `src/web/e2e/helpers/viewport-matrix.ts` (5020 bytes) — exports: `MatrixViewport`, `VIEWPORT_MATRIX`, `OVERFLOW_TOLERANCE_PX`, `ViewportMatrixOptions`, `expectNoHorizontalPageOverflow`, `ClippedControl`, `expectNoClippedControls`, `runViewportMatrix`.

(The strict `tsc` check on these three helpers already passed per the task brief; re-confirmed here that the files exist with the export surface above. No type changes made.)

## 4. Known-failure baseline table

These failures are pre-existing TDD baselines, NOT regressions. Story phases must turn them green as specified — no other file may newly fail.

| Test file | Expected failures | Count | Owning fix task |
|-----------|-------------------|-------|-----------------|
| `src/shared/i18n/locales.test.ts` | T008 fallback tests: `resolves every Profile/Onboarding key in en (never returns the raw dotted key)`; `es/fr/ha/ig/tiv/yo falls back to translated English text, never the raw dotted key` (6); `es/ig/yo bundles the top-level profile section` (3) | 10 | T025 (adds missing translated strings to `en.json` + `es/fr/ha/ig/tiv/yo.json`) |
| `src/pages/Profile.account.test.tsx` | PASSES 8/8 today **because** it asserts raw key strings (`profile.account.*`, `onboarding.fields.*` — 24 raw-key references confirmed by grep, e.g. `getByLabelText('onboarding.fields.fullName')`, `getByText('profile.account.clearWarning')`); it encodes current leaky behavior, not correct behavior | 0 failing (rewrite pending) | T020 (rewrite to assert translated headings + zero raw keys) |

## 5. Unexpected failures

**None.** Every failing test (10/10) is one of the known T008 TDD fallback tests in `locales.test.ts` listed above. No other file failed; no blocker to record.

## FOUNDATION-GATE verdict: PASS

Story phases (US1–US6) may proceed. Baseline is exactly the expected shape: 321 passing tests across 20 green files, 10 pre-declared TDD failures in `locales.test.ts` owned by T025, and `Profile.account.test.tsx` passing-on-leaky-assertions pending its T020 rewrite.
