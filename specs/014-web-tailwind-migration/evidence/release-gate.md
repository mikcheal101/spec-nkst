# Release Gate Evidence

**Date**: 2026-12-05
**Branch**: `014-web-tailwind-migration` (uncommitted)
**Scope**: `src/web` presentation layer only.

## 1. Build, typecheck, lint — T081

| Gate | Command | Result |
|---|---|---|
| Typecheck + production build | `npm run build` (`tsc -b && vite build`) | **PASS** — 179 modules; one CSS asset and one JS asset emitted |
| Lint | `npm run lint` (`eslint src --max-warnings=0`) | **PASS** — zero warnings |

Build output (final bundle, 2026-12-05):

```text
dist/index.html                   0.92 kB │ gzip:   0.48 kB
dist/assets/index-BYfBjC6b.css   53.03 kB │ gzip:   9.90 kB
dist/assets/index-u_de44vo.js   908.40 kB │ gzip: 232.16 kB
```

The JS chunk-size warning is pre-existing (the app is not code-split in this feature) and is
not a styling regression.

## 2. Unit/component suite and coverage — T082

Command: `npx vitest run --coverage`

```text
Test Files  115 passed (115)
     Tests  1451 passed (1451)

Statements   : 98.18% ( 3131/3189 )
Branches     : 95.14% ( 2682/2819 )
Functions    : 99.01% ( 1009/1019 )
Lines        : 98.78% ( 2769/2803 )
```

All four metrics are ≥95%; zero skipped tests. The final run added the two Settings
regression assertions for canonical role authorities (correction 22) and role-panel layout.

## 3. Production artifact / CSP — T088

`dist/index.html` retains the exact CSP meta tag from `index.html`:

```text
default-src 'self'; script-src 'self';
style-src 'self' 'unsafe-inline' https://fonts.googleapis.com;
font-src 'self' https://fonts.gstatic.com; img-src 'self' data:;
connect-src 'self' http://localhost:* https://*.churchmanagement.org;
```

- Exactly one hashed stylesheet is linked: `/assets/index-BYfBjC6b.css`.
- `dist/index.html` contains **zero** `<style>` blocks.
- No Bootstrap asset is emitted and no `App.css`/legacy `index.css` is referenced.
- `style-src` is unchanged; `'unsafe-inline'` was already required by SweetAlert2/react-hot-toast.
- A source search for `createElement('style')`, `insertRule`, and `styleSheet` in `src/`
  returns no application-code match. Library bundles (React DOM style hoisting, goober,
  SweetAlert2) contain runtime style insertion, as they did before this change; the single app
  stylesheet is build-time.

## 4. Payload — SC-004 / T087

| Metric | Baseline | After | Reduction |
|---|---:|---:|---:|
| Raw | 246,251 B | 53,033 B | **78.5%** |
| Gzip (level 9) | 37,957 B | 9,864 B | **74.0%** |

**PASS** (≥50%). Denominator and method in `evidence/baseline-payload.md`; the `After` figures
are that file's row for `dist/assets/index-BYfBjC6b.css`, the stylesheet the E2E stack actually
serves. A host `npm run build` over the full working tree emits `index-gbCB8gti.css` at
53,933 B raw / 9,910 B gzip because Tailwind's scanner also sees three standalone utilities
(`shadow`, `ring-accent/25`, `transition`) that the Docker build context does not; that variant
is still 78.1% / 73.8% smaller, so the SC-004 verdict does not depend on which build is measured.

## 5. Performance — SC-005 / T095

| Profile | Primary content (median) | LCP | CLS | Verdict |
|---|---:|---:|---:|---|
| Fast 3G | 2,233 ms | 1,872 ms | 0 | PASS (≤2,500 ms) |
| 4G | 1,072 ms | 992 ms | 0 | PASS |

Five KPI cards render; no chart and no additional request. Details in
`evidence/performance.md`.

## 6. Accessibility gate — SC-003 / T086

Command:

```bash
npx playwright test e2e/church-search-live-sync.accessibility.spec.ts \
  e2e/accessibility-responsive.spec.ts \
  --project=chromium --project=firefox --project=webkit --project=edge
```

**Result: 28/28 passed** (WCAG 2.1 AA axe scans of church-create confirmation, search
surfaces, and dashboard at 1920/768/375 plus the responsive login smoke suite) with **zero
critical/serious violations**. Fixes found by earlier runs and closed before the gate:

1. `LanguageSwitcher` `<select>` had no accessible name → `aria-label` added.
2. Dashboard verse reference `text-ink-muted` on `#ecf6fb` was 4.33:1 → `text-ink-secondary`
   (≥7:1).
3. Firefox/WebKit rendered no indicator for programmatic/pointer focus because the converted
   base layer styled only `:focus-visible` → the pre-migration always-visible `:focus`
   outline was restored (correction 20).

Keyboard-only, 200% zoom, focus-indicator, target-size, mobile-drawer, and status-labelling
checks are recorded in `evidence/usability.md` (all pass).

## 7. Locale sweep — SC-006 / T096

7 locales × 27 route entries × 3 viewports = **567 renders** with
`evidence/tools/locale-sweep-all.mjs`:

| Viewport | Renders | Horizontal overflow | Clipped visible content |
|---|---:|---:|---:|
| 1920×1080 | 189 | 0 px | none |
| 768×1024 | 189 | 0 px | none |
| 375×812 | 189 | 0 px | none |

The sweep found a real 47 px mobile overflow on `/churches/:id` (grid-item blowout); fixed
with `min-w-0` on the collapsible card (correction 21) and re-verified to 0 px in all seven
locales. Locale application is proven by translated sign-in labels. Eleven route entries are
permission-guarded to `/dashboard` for the seeded role exactly as before the migration
(contributions, projects, elders, deacons, notifications, and the singular/plural pastors
guard); that is unchanged authorization behavior, recorded in `evidence/locales.md`.

## 8. Playwright baselines — T083 / T084

| Set | Command | Result |
|---|---|---|
| T083 — 48 church-hierarchy baselines | `npx playwright test e2e/church-hierarchy-admin.spec.ts --update-snapshots` (4 browsers) | **36/36 tests pass**, 48 PNGs regenerated (12 scenarios × 4 browsers); every changed PNG reviewed |
| T084 — 16 critical-journey baselines | `npx playwright test e2e/design-system.spec.ts --update-snapshots` (4 browsers) | **24/24 tests pass**, 16 new PNGs for sign-in, shell/sidebar, dashboard, settings-governance |
| Post-fix re-check | both specs + both accessibility specs, normal mode, 4 browsers | **88/88 passed** against the current production bundle (36 hierarchy + 24 design-system + 28 axe/responsive) |

The regenerated mobile assignment-table baselines keep Playwright's mask colour over the
dynamic cells; the create-church form masks the typed inputs; all other areas render normally.

## 9. Full E2E matrix — T085

Run 1 used `npm run test:e2e`; runs 2–4 used `/tmp/run-rails.sh`, which drives the same
24 spec files and the same six projects but in three phases, because this suite is stateful:
phase A runs four parallel rails (one browser each), phase B runs the excluded groups serially
(B1 live counters + US1, B2 latency/performance, B3 hierarchy one browser at a time), and
phase C runs the 768/375 scoping projects. The exclusions and their reasons are in the
launcher header; no assertion was relaxed to make the phases work.

**Run 4 — evidence run, 2026-12-06** (launcher log `/tmp/e2e-rail-summary.log`, rail logs
`/tmp/e2e-rail-<browser>.log`, matrix stdout `/tmp/e2e-matrix-run4.out`)

**Result: 746 passed / 0 failed / 12 skipped of 758, `ALL_RAILS_EXIT=0`, 1,387 s (23.1 min),
`LAUNCHER_EXIT=0`.**

| Phase | Scope | Result |
|---|---|---|
| A — four rails | 24 spec files × chromium/firefox/webkit/edge, excluding the B groups | 158 passed + 2 skipped per browser (632 passed, 8 skipped); chromium 8.5m, firefox 11.0m, webkit 13.2m, edge 8.3m |
| B1 — counters + US1 | `church-search-live-sync.spec.ts` serial, four desktop projects | 24 passed / 4 skipped, `PHASE_B1_EXIT=0` |
| B2 — latency/perf | `search-latency.spec.ts` + `church-selector-performance.spec.ts`, four projects | 8 passed, `PHASE_B2_EXIT=0` |
| B3 — hierarchy | `church-hierarchy-admin.spec.ts` serial, one browser at a time | 9 passed per browser; `PHASE_B3_PROJECT_EXIT=0` for chromium, firefox, webkit and edge |
| C — scoping | `church-admin-member-scoping.spec.ts`, chromium-tablet + chromium-mobile | 46 passed, `PHASE_C_EXIT=0` |

Provenance:

- Started 2026-12-06T00:43:22, finished 01:06:29, on the frozen tree that contains the fixes
  below. No application or spec source file changed while the run was in flight: `find` over
  `src/web/src`, `src/web/e2e` and `src/api` for files newer than the start time returns only
  the four `e2e/evidence/search-latency-*.json` files written by the perf specs themselves.
  The only other in-flight writes were this evidence file and `quickstart.md`, which no spec
  loads.
- Preflight: served bundle `assets/index-D4PZUBT7.js` (expiry guard present, 4 × `/login`,
  0 × `/dashboard` in the bundle), dev-compose rate-limit budget 1200/min, 20 unauthenticated
  probes → 20 × 401 and no 429.
- Bundle identity: the served JS was extracted from the container and compared byte-for-byte
  with a host rebuild of this tree — SHA-256 `5cf29ded…c56a266f` on both sides (the host build
  renames the file to `index-BsUWQaiA.js`). The served stylesheet (`index-BYfBjC6b.css`,
  53,033 B) differs from the host build (`index-gbCB8gti.css`, 53,933 B) only by three extra
  utility rules, as noted in §4; the E2E run therefore executed the app JS of this tree.
- The 12 skips are the pre-existing conditional skips (8 in phase A, 4 in B1) and are identical
  in every run recorded here.

**CI-shape gate (release-required, separate from this matrix).** CI's browser job does not run
this matrix; it runs `npm run test:e2e:ci` — three specs × chromium/firefox/webkit/edge, serial
(`workers: 1`, `fullyParallel: false`). The launcher phases above are supplementary coverage and
were not accepted as a substitute. On 2026-12-06 CI run 47588607445 failed the mobile-375
accessibility case in Firefox and WebKit while the rails run was green: correction 43 fixed the
mobile header regression that collapsed global search. The workflow step now calls the same
package script that local pre-push uses, so the two commands cannot drift.

**2026-12-06 — `npm run test:e2e:ci`: 56 passed / 0 failed / 12 skipped, `CI_EXIT=0`, 5.9 min**
(chromium → firefox → webkit → edge, serial). At 375 px the search/panel measured 119 px and the
listbox 117 px, with `scrollWidth == innerWidth == 375`.

**Prior matrix runs (recorded as-is, not as passes).** The two `npm run test:e2e` runs were
taken against a stale web image (correction 35); the three launcher runs are numbered #2–#4 in
`corrections.md` entries 40–42.

| Started | Command | Result | What it established |
|---|---|---|---|
| 2026-12-05 18:0x | `npm run test:e2e` | 743 passed / 3 failed / 12 skipped (45.3m), `FULL_E2E_EXIT=1` | Expired-token redirect (Firefox), hierarchy option ordering (Firefox), SC-008 240 s timeout (Edge) |
| 2026-12-05 19:13 | `npm run test:e2e` | 738 passed / 8 failed / 12 skipped (52.1m), `FULL_E2E_EXIT=1` | Same specs failing again under load, plus a tablet accessibility case; tree was edited mid-run, so the run describes the tree as loaded (correction 35) |
| 2026-12-06 00:05 | `/tmp/run-rails.sh` | 1 failed per browser in phase A; B2 green, B3 chromium green before supersession | The approved dashboard baseline rotated its daily verse at local midnight (correction 41) |
| 2026-12-06 00:25 | `/tmp/run-rails.sh` | 1 failed (WebKit) in phase A, all other rails and phases green | The loading-state test raced a millisecond login (correction 42) |

Each discovery run was stopped or superseded once its failure was understood, and every failure
was fixed in source or test determinism rather than by loosening an assertion:

- 31–34: expired-token redirect (`parseToken` rejects expired `exp`; 401 recovery lands on
  `/login`), hierarchy option ordering, SC-008 budget/clean-up, and the dev-only rate-limit
  allowance (1200/min override). Production defaults stay 120/600 and are pinned by
  `RateLimitFilterWiringTest` in both services.
- 38: SC-008's unbounded clean-up click replaced by `toBeHidden`; `ATTEMPTS=20`, `TARGET=95`
  and the submitted-ID assertion are unchanged.
- 39: reindex test support waits for Elasticsearch readiness (timeouts applied after `start()`).
- 40: hierarchy spec runs one browser at a time because its assignment lifecycle mutates the
  shared fixture users and its parent list is client-side; targeted proof 9/9 on each browser.
- 41: the dashboard baseline freezes the page clock to a calendar day whose verse index matches
  the approved baseline, so the date-rotating verse cannot diff the screenshot.
- 42: the loading-state test holds the real login response for 1.5 s so the spinner is
  observable, then still requires the sign-in to complete.

**T085 and T103 are complete on this evidence**, with the caveat that the parallel launcher is
supplementary: the release CI gate is the serial `npm run test:e2e:ci` run recorded above.
Targeted runs that preceded it are recorded in `corrections.md` and are not presented as matrix
passes.

## 10. Not executed in this session (tracked, not claimed)

| Task | Blocker |
|---|---|
| T105/T098/SC-009/SC-014 — human usability walkthroughs | Requires 5 participants per journey; protocol and automated pass are ready, but the human outcome metric cannot be produced by the agent |

T078–T080 are complete: `App.css`/`index.css` are gone, Bootstrap is uninstalled, and the
header/`audit`/`app.css` ownership audit shows zero unexplained classes. T089/T090/T091 are
complete in `threat-model.md`, `corrections.md`, and the constitution exception register.
T099 is complete: 426 literal objects were converted, and the remaining inline styles are all
runtime-computed (see `inline-style-inventory.md`).

## 11. Four-browser x three-width route matrix — T106 / SC-001 (recorded, gate decision reserved)

Tool: `evidence/tools/route-matrix-all.mjs` → `/tmp/route-matrix-all.json`
(log: `/tmp/route-matrix-all.log`, which ends with `WROTE /tmp/route-matrix-all.json` and
contains the same per-cell summary printed below; it carries no `MATRIX_EXIT=` marker line).

Computed from `/tmp/route-matrix-all.json` (324 entries = 4 browsers × 3 viewports × 27 route
entries: 4 public + 23 authenticated; script definitions of `overflowRoutes` =
`overflowPx > 0`, `clippedRoutes` = `clipped.length > 0`):

| Browser | Viewport | Routes | Overflow routes (`overflowPx > 0`) | Clipped routes | Worst `overflowPx` |
|---|---|---:|---|---|---:|
| chromium | 1920 | 27 | 0 | 0 | 0 px |
| chromium | 768 | 27 | 0 | 0 | 0 px |
| chromium | 375 | 27 | 0 | 0 | 0 px |
| firefox | 1920 | 27 | 0 | 0 | 0 px |
| firefox | 768 | 27 | 0 | 0 | 0 px |
| firefox | 375 | 27 | 0 | 0 | 0 px |
| webkit | 1920 | 27 | 0 | 0 | 0 px |
| webkit | 768 | 27 | 0 | 0 | 0 px |
| webkit | 375 | 27 | 0 | 0 | 0 px |
| edge | 1920 | 27 | 0 | 0 | 0 px |
| edge | 768 | 27 | 0 | 0 | 0 px |
| edge | 375 | 27 | 0 | 0 | 0 px |

Totals: **324/324 entries present** (every browser × viewport cell has all 27 slugs);
**0 entries with `overflowPx > 0`**; **0 entries with `clipped.length > 0`**.

Honesty note — sub-viewport table rects at 375 px (not page overflow): in all four browsers
at the 375 viewport, 3 routes report non-empty `offenders` with `overflowPx: 0` and no
clipping: `/members` (table rect right ≈ 640), `/admins` (table rect right ≈ 491), and
`/churches/6` (table rect right ≈ 401–409). The document itself does not scroll
horizontally (`overflowPx` 0 in all 324 entries); the wide tables sit inside their scroll
containers. Detail is in the JSON (`offenders[0].tag === "table"` for those 12 entries).

T106 is **complete** (recorded 2026-12-05/06): `tasks.md` T106 now cites this matrix. The
SC-001 **gate decision** (accept the evidence) remains with the coordinator/human reviewers and
is not implied by the recorded cells.
