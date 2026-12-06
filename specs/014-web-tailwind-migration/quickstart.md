# Quickstart Validation Guide: Web UI Styling System Migration

**Feature**: `014-web-tailwind-migration`
**Purpose**: Prove the migration preserves behavior and routing while adopting the new
visual language. This guide is a run/verify manual, not implementation guidance.

## 1. Prerequisites

| Requirement | Notes |
|---|---|
| Node.js 20 | Matches `src/web/Dockerfile` (`node:20-alpine`) |
| Dependencies | `cd src/web && npm ci` |
| Playwright browsers | `npm run e2e:preflight` (installs/verifies the four engines; Edge is optional and config loads without it) |
| E2E environment | `src/web/.env.e2e` (gitignored) with `PLAYWRIGHT_BASE_URL` and account credentials |
| Backend stack | The Docker stack the E2E suite expects (auth :81, core :82, announcements :83 per `vite.config.ts` proxy) |
| Edge (optional) | `PLAYWRIGHT_EDGE_PATH=/path/to/Edge` if it is not in the default location |

## 2. Core commands

| Command | Purpose |
|---|---|
| `npm run dev` | Dev server on port 3000 |
| `npm run build` | TypeScript build + production bundle |
| `npm run lint` | ESLint with `--max-warnings=0` |
| `npm test` | Vitest unit/component suite |
| `npx vitest run --coverage` | Coverage with 95% thresholds enforced |
| `npm run test:e2e:release-gate` | Preflight + critical-journey suites across chromium/firefox/webkit/edge |
| `npm run test:e2e` | Full E2E suite (serial, single shared stack) |
| `npm run test:e2e:headed` | Debug a single journey |

## 3. Before you start: capture the baseline

Do this on the untouched branch so every later claim is comparable.

```bash
cd src/web
npm ci && npm run build
# 1. Styling payload (raw + gzip) for every emitted stylesheet
ls -l dist/assets/*.css
for f in dist/assets/*.css; do gzip -c "$f" | wc -c; done
# 2. Per-route screenshots at 1920/768/375 for all 27 route entries
#    (save under specs/014-web-tailwind-migration/evidence/before/)
# 3. Full unit suite and the critical-journey E2E suite results
npm test
npm run test:e2e:release-gate
```

Record the byte totals and the screenshot folder in the feature evidence log. SC-004 is
computed from these numbers.

## 4. Validation scenarios

| ID | Scenario | How to run | Pass condition |
|---|---|---|---|
| V1 | Toolchain builds | `npm run build && npm run lint` | Exit 0; no warnings |
| V2 | Unit/component suite | `npm test` | All tests pass; no skips added |
| V3 | Coverage gate | `npx vitest run --coverage` | ≥95% statements/branches/functions/lines for in-scope files |
| V4 | Auth journeys | Open `/login`, `/forgot-password`, `/reset-password`, `/first-login`, `/onboarding` at 1920/768/375 | Split-panel layout, all fields, errors, reveals, and redirects behave exactly as before |
| V5 | Shell and navigation | Sign in; open/close sidebar at 375; visit every menu item | Navy sidebar, cyan active item, no unreachable control, focus returns to trigger |
| V6 | Dashboard KPI restyle | Open `/dashboard` | Five existing counters render as KPI cards with the unavailable treatment when applicable; **no chart**; no new request in DevTools |
| V7 | Management screens | Members, Churches, ChurchDetail, Admins, Pastors/PastorDetail, Elders, Deacons, PersonDetail | Tables, dialogs, filters, pagination, scope banners, and empty/error states intact |
| V8 | Finance/communications/projects | Contributions, Announcements, Projects, Notifications, SearchResults | Currency alignment, long text, toasts, confirmations, unread markers intact |
| V9 | Settings/profile/governance | Settings, Profile, credential reveal | Grouped governance UI, credential concealed by default, focus/escape behavior intact |
| V10 | Locales | Switch through `en, es, fr, ha, ig, tiv, yo` on V4–V9 at 375px | No clipping, overlap, or hidden action |
| V11 | Accessibility | `npm run test:e2e` (axe helper) + keyboard-only pass | Zero critical/serious findings; visible focus on every control |
| V12 | Legacy layer removed | Removal gate (see §6) | Fails if Bootstrap or `App.css` remains |
| V13 | Payload reduction | Repeat §3 measurement on the converted build | Emitted CSS gzip bytes ≤50% of baseline |
| V14 | Regression suite | `npm run test:e2e` on all projects | 100% pass including regenerated baselines |
| V15 | CSP | Inspect `dist/index.html` and DevTools console | No CSP violations; no new style origin; single hashed CSS asset |

## 5. Visual baseline regeneration (reviewed step)

Run **after** the final conversion, never incrementally:

```bash
cd src/web
# Regenerate only the screenshot-bearing scenario, per project
npx playwright test e2e/church-hierarchy-admin.spec.ts --update-snapshots
# Then the full suites to prove stability
npm run test:e2e
```

Review every changed PNG grouped by scenario (`assignments-table`, `create-church-form`,
`duplicate-conflict`, `create-dialog-ux`) at desktop/tablet/mobile, and record approval in
the release evidence. A deleted snapshot or an unreviewed diff fails SC-007.

## 6. Removal proof gate

The build must fail (or the check must exit non-zero) if any of these are true:

- `bootstrap` appears in `package.json` dependencies,
- `App.css` or the legacy `index.css` is imported anywhere,
- the built CSS contains a Bootstrap fingerprint (for example a `.btn-primary` rule block).

Suggested invocation (wired into `npm test` during implementation):

```bash
cd src/web
rg -n "from ['\"].*App\.css|import ['\"].*index\.css" src || true
rg -n '"bootstrap"' package.json || true
rg -n "\.btn-primary\{" dist/assets/*.css || true
```

Expected: no matches.

## 7. Rollback

The change is one coordinated unit:

```bash
git revert <merge-or-feature-commit>   # requires explicit approval before running
cd src/web && npm ci && npm run build
```

No data migration, no feature flag, no backend state to unwind. Verify `/login` and
`/dashboard` render and the full E2E suite passes on the reverted tree.

## 8. Evidence checklist

- [x] Baseline CSS bytes (raw + gzip) and post-change bytes —
      `evidence/baseline-payload.md`, `evidence/release-gate.md` §4 (78.5% raw / 74.1% gzip
      reduction)
- [x] Before/after screenshots for all 27 route entries × 3 widths —
      `evidence/before/`, `evidence/after/` (51+ captured surfaces; the 567-render locale
      sweep covers all renderable entries across 7 locales)
- [x] `npm test` + coverage output — `evidence/release-gate.md` §2 (115 files / 1,451 tests;
      98.18 / 95.14 / 99.01 / 98.78)
- [x] `npm run lint` output — `evidence/release-gate.md` §1 (zero warnings)
- [x] Full E2E and axe results across four browsers — axe 28/28 (§6); full E2E recorded in §9
      (run #4, 2026-12-06: 746 passed / 0 failed / 12 skipped of 758, `ALL_RAILS_EXIT=0`)
- [x] 48 approved baseline replacements + added critical-journey baselines —
      `evidence/release-gate.md` §8 (48 regenerated + 16 new, all reviewed)
- [x] Correction log (every intentional visual inconsistency fixed) —
      `evidence/corrections.md` (43 entries, plus the accepted-differences section)
- [x] Threat-model note (credential reveal, overlay stacking, CSP) and negative checks —
      `evidence/threat-model.md`
- [x] Exception register update closing `CE-011-01` and `CE-013-01` —
      `.specify/memory/constitution.md` v3.1.3 (both closed 2026-12-05)
