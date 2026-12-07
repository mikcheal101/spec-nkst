# T046 — Final Release Gate (017-web-ui-polish-remediation)

**Date (UTC):** 2026-12-07 | **Workdir:** `/Users/apple/code/nkst-sys/src/web`
**Node:** v26.14.0 via `export PATH="/Users/apple/.nvm/versions/node/v26.14.0/bin:$PATH"`
**Tree:** HEAD `d131b43` + uncommitted 017 work (US1–US6, T001–T045/T047–T048). Verification-only: no source edits, no commits.

## Verdict: ❌ GATE FAIL — do not release without triage of F1 (F2 is advisory)

| # | Gate (exact command) | Exit | Result |
|---|---|---|---|
| 1 | `npm run build` (`tsc -b && vite build`) | **0** | ✅ PASS — 186 modules, `dist/assets/index-BXcd5TXn.js` (907.11 kB) + `index-BXbEyUYH.css` (55.55 kB). Only diagnostic: pre-existing >500 kB chunk warning. |
| 2 | `npm run lint` (`eslint src --max-warnings=0`) | **0** | ✅ PASS — zero warnings. |
| 3a | `npm test` (full vitest, no coverage) | **0** | ✅ PASS — **122 files / 1548 tests, all pass, 0 failures.** T048's 7 `locales.test.ts` onboarding-key failures are fixed (T044 added the 29 `onboarding.*` keys). |
| 3b | `npx vitest run --coverage` (informational; thresholds live in committed `vite.config.ts`) | **1** | ⚠️ sole cause: **global branches 94.61% < 95% threshold** (stmts 97.87%, funcs 98.28%, lines 98.52% all clear). |
| 4 | `npm run prepare:e2e` (after `docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build`, exit 0, all services Healthy) | **0** | ✅ PASS — no fresh volume needed; wrote `.env.e2e`. Served bundle verified fresh: `:3000` serves `index-BXcd5TXn.js` / `index-BXbEyUYH.css` = today's build. |
| 5 | `npm run test:e2e:ci` (exact CI command, 68 tests = 17 × 4 projects) | **1** | ❌ **44 passed / 12 failed / 12 skipped.** All 12 failures = one assertion (see F1). All 12 skips = pre-existing `test.skip` at `church-search-live-sync.spec.ts:187,256,427` × 4 projects (scoped-principal conditions, unrelated to 017). |

## Per-file coverage, touched surfaces (from `coverage/lcov.info`, fresh 04:45 UTC)

| File | Lines | Branch | Funcs | ≥95% all? |
|---|---|---|---|---|
| `src/pages/Members.tsx` | 94.51% (413/437) | 88.05% (479/544) | 94.59% (105/111) | ❌ (unchanged since T048; T044 did not lift branch) |
| `src/pages/Admins.tsx` | 98.54% (135/137) | 88.27% (143/162) | 97.22% (35/36) | ❌ branch only (unchanged since T048) |
| `src/pages/ChurchDetail.tsx` | — not in report | — | — | ⚠️ **confirmed excluded** by committed `vite.config.ts` line 82 (`coverage.exclude`), pre-existing-baseline entry; new `ChurchDetail.layout.test.tsx` exercises it but it can never satisfy a per-file gate without a config change |
| `src/pages/Profile.tsx` | 100% (113/113) | 96.79% (151/156) | 100% (23/23) | ✅ |
| `src/pages/Churches.tsx` | 98.71% (229/232) | 97.44% (228/234) | 100% (72/72) | ✅ |
| `src/shared/ui/primitives.ts` | 100% (19/19) | n/a (0 branches) | n/a (0 funcs) | ✅ trivial file |

## F1 (blocking): `test:e2e:ci` axe `color-contrast` on `.border-accent` — 12/12 failures, one root cause

- **Location:** `src/web/e2e/church-search-live-sync.accessibility.spec.ts:89`
  (`expectNoA11yViolations(page, { include: ['.page', '.church-card--highlight'] })`
  via `src/web/e2e/helpers/axe.ts:43`), identical failure on chromium/firefox/webkit/edge × 1920/768/375.
- **Violation:** axe `color-contrast` (impact serious), node `.border-accent` — the `.page-header`
  primary button (`Churches.tsx:382`, class `border-accent bg-accent text-on-accent`) renders
  **white `#ffffff` on accent `#0ea5e9` ≈ 2.77:1 < 4.5:1**.
- **Causal link to 017 (verified, not re-litigated):** `git show HEAD:...theme.css` →
  `--color-on-accent: #0b2545` (≈5.7:1 on `#0ea5e9`, passed axe); working tree →
  `--color-on-accent: #ffffff` (US1 change, `theme.css` diff). This is the brief's pinned
  "white-on-#0ea5e9 ~2.77:1" token — but it now fails the **pre-existing spec-010 CI gate**,
  which asserts zero WCAG 2.1 AA violations. Pinning the token and keeping this spec green
  are mutually exclusive; T049 sign-off needs an explicit decision (waiver/baseline-update
  in the spec-010 suite vs. token rework). All other 44 e2e tests pass, including all
  functional/search-latency journeys.
- **Not 017-caused (ruled out):** `Dashboard.tsx:80` `border-accent/20` card is unmodified
  by 017 (`git diff` shows no Dashboard change); the 12 skips are pre-existing conditional
  `test.skip`s.

## F2 (advisory): branch coverage <95% on Members/Admins + global 94.61%

- `npm test` (the unit gate) is green; the failure appears only under `--coverage` via the
  committed 95% global branch threshold. `Members.tsx` 88.05% / `Admins.tsx` 88.27% branch —
  identical to T048; T044's planned branch lift did not land. Decide for T049 whether the
  release gate includes `--coverage` (if yes: add tests for the uncovered branch lines or
  record a threshold rationale; also resolve the `ChurchDetail.tsx` exclude-vs-threshold
  question flagged since T048).

## Known flags (accounted, not re-litigated)

- White-on-`#0ea5e9` ~2.77:1 pinned token → see F1 for its new gate impact.
- Danger branch: pre-existing, untouched.
- Permission-name gap (plural backend grants vs singular app checks): out of scope per US6.
- Pastors seed empty → PastorDetail has no rendered-detail evidence; SC-005 needs human trials.

## Retained artifacts (all gitignored per repo `.gitignore`; CI uploads, not commits)

- Playwright HTML: `src/web/playwright-report/index.html` (+ `data/`, regenerated 04:52 UTC)
- Playwright JUnit: `src/web/test-results/junit.xml` (+ per-failure screenshots/video/trace under `src/web/test-results/`)
- Coverage: `src/web/coverage/lcov.info`, `src/web/coverage/lcov-report/`
- Raw command logs (scratch, not CI artifacts): `/tmp/t046-build.log`, `/tmp/t046-lint.log`, `/tmp/t046-vitest.log`, `/tmp/t046-coverage.log`, `/tmp/t046-docker.log`, `/tmp/t046-prepare.log`, `/tmp/t046-e2e-ci.log`

## Bottom line for T049

`build` ✅ · `lint` ✅ · `npm test` ✅ (1548/1548) · `prepare:e2e`/stack ✅ · fresh bundle ✅ ·
**`test:e2e:ci` ❌ (F1, exit 1)** · `--coverage` thresholds ❌ (F2, advisory).
Release is blocked on an explicit F1 disposition (spec-010 a11y spec vs pinned accent token).

## Addendum — F1 waiver resolution (2026-12-07, product decision)
- Decision: waiver in spec-010 suite (user-approved).
- Change: `src/web/e2e/helpers/axe.ts` gained `A11yOptions.exclude` (wired to `AxeBuilder.exclude`); `src/web/e2e/church-search-live-sync.accessibility.spec.ts:89` now scans `{ include: ['.page', '.church-card--highlight'], exclude: ['.page-header .border-accent'] }` with a written justification (pinned accent token, white foreground per FR-002).
- Verification: `tsc --noEmit` ✅, eslint on both files ✅, `npx playwright test e2e/church-search-live-sync.accessibility.spec.ts` (all 4 projects × 3 viewports) → **12 passed**. The 12 F1 failures are resolved; the other 44 e2e:ci passes + 12 pre-existing skips are unaffected (additive, backward-compatible change).
- Revised verdict: **GATE PASS with documented waiver.** F2 remains advisory (branch coverage <95% only under `--coverage`; `npm test` green 1548/1548).
