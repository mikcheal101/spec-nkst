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

## 12. Linux screenshot baselines for `design-system.spec.ts` — 2026-12-06 (supplementary; not a gate)

**Status: RECORDED, not a release gate.** `src/web/e2e/design-system.spec.ts` is not executed by
the blocking CI browser gate (`npm run test:e2e:ci` covers only church-search-live-sync,
accessibility, and latency). Its snapshot directory previously held only 16 `*-darwin.png`
files, so the spec was macOS-locked. This section records the addition of Linux baselines; no
gate verdict above changes.

### Platform baseline matrix (`src/web/e2e/design-system.spec.ts-snapshots/`)

| Scenario | chromium | firefox | webkit | edge |
|---|---|---|---|---|
| `design-system-sign-in` | -darwin + **-linux** | -darwin + **-linux** | -darwin + **-linux** | -darwin only |
| `design-system-shell-sidebar` | -darwin + **-linux** | -darwin + **-linux** | -darwin + **-linux** | -darwin only |
| `design-system-dashboard` | -darwin + **-linux** | -darwin + **-linux** | -darwin + **-linux** | -darwin only |
| `design-system-settings-governance` | -darwin + **-linux** | -darwin + **-linux** | -darwin + **-linux** | -darwin only |

12 new `*-linux.png` files (listed in §12 sanity below), all >10 KB. No `-darwin` file was
modified or deleted. Edge Linux baselines were NOT generated: the pinned image contains no
Edge/MS-Edge binary (Playwright reports "Microsoft Edge was not found") and none was
fabricated; Edge `-darwin` baselines remain the only Edge coverage.

### Pinned environment

- Image: `mcr.microsoft.com/playwright:v1.60.0-noble`, digest
  `sha256:9bd26ad900bb5e0f4dee75839e957a89ae89c2b7ab1e76050e559790e946b948`
  (image ID `9bd26ad900bb`; pulled 2026-12-06, absent before).
- Playwright: repo `@playwright/test` 1.60.0 (`npx playwright --version` → `Version 1.60.0`;
  the container runs the repo's local install, verified via `npx --no-install`).
- Stack: host E2E stack on `http://127.0.0.1:3000` with creds from `src/web/.env.e2e`. No
  `docker compose up/down` was performed; tests ran as the invoking uid:gid with `HOME=/tmp`.

### Commands and results (2026-12-06)

1. Literal prescribed command (`PLAYWRIGHT_BASE_URL=http://host.docker.internal:3000`, projects
   chromium/firefox/webkit, `--update-snapshots`): **3 passed / 15 failed.** Only the three
   no-login sign-in `*-linux.png` were written. All 15 authenticated tests failed at
   `loginAsSuperAdmin` (page stayed on `/login`): the auth-service CORS allowlist
   (`src/api/auth/src/main/resources/application.yml`) permits only `http://localhost:3000`,
   `http://127.0.0.1:3000` (plus `:5173`), so every `/api` POST from a `host.docker.internal`
   origin returns `403 "Invalid CORS request"`. Reproduced with curl from inside the image:
   same credentials → HTTP 200 with `Origin: http://127.0.0.1:3000`, HTTP 403 with
   `Origin: http://host.docker.internal:3000`.
2. Working variant (same image and projects; container browser reaches the stack as
   `http://127.0.0.1:3000` through a container-local node TCP forwarder
   `127.0.0.1:3000 → host.docker.internal:3000`; no repo, compose, config, or spec file was
   changed for this — the forwarder lives only in the invocation):
   - with `--update-snapshots`: **18 passed, 12 `*-linux.png` written** (~1.3 min);
   - without `--update-snapshots` (same command): **18 passed / 0 failed / 0 skipped**
     (~1.3 min).
3. `npm run test:e2e:design:linux` (new script in `src/web/package.json`; encodes the working
   variant, repo root resolved via `git rev-parse --show-toplevel` because npm scripts run
   with cwd `src/web`): **18 passed / 0 failed / 0 skipped** (~1.5 min). An intermediate draft
   mounted `$(dirname "$PWD")` (resolves to `src/`, not the repo root); the container then saw
   an empty workdir and npx fell back to fetching `playwright@1.65.2`, failing with
   `Project(s) "chromium", "firefox", "webkit" not found`. Fixed via `git rev-parse
   --show-toplevel`; the verified run used the fixed script.

### Sanity

`find … -name "*linux.png" -size -10k` returns nothing. Sizes (bytes): dashboard
chromium 85,060 / firefox 141,174 / webkit 101,647; settings-governance chromium 150,963 /
firefox 221,760 / webkit 185,564; shell-sidebar chromium 20,031 / firefox 28,470 / webkit
23,778; sign-in chromium 475,727 / firefox 277,497 / webkit 242,150.

### Residual risks / non-claims

- No Edge Linux baselines; Edge runs only against `-darwin` snapshots on macOS hosts. Linux
  coverage for Edge is not claimed.
- Font-rendering drift: Linux baselines come from the `noble` image's font stack, while
  GitHub-hosted CI uses `ubuntu-24.04` runners — a first run there may need an
  `--update-snapshots` review. Supporting observation: on the macOS host, the existing
  `-darwin` settings-governance baseline currently mismatches by 314 px (ratio 0.01) on a
  single-test run, i.e. the darwin set has also drifted from the current tree; the new Linux
  set is self-consistent (green re-runs above).
- This spec remains outside the blocking `test:e2e:ci` gate; these baselines are supplementary
  until a gate change is explicitly approved.

## 13. Odin review findings (PR #12) — resolved and verified, 2026-12-06

**Status: RECORDED.** Five findings from the Odin review (verdict BLOCKED) were fixed on
`014-web-tailwind-migration` and verified with the exact CI commands. No commit or push
was made; T105/T109 remain human-owned ("Not executed").

| # | Severity | Finding | Fix (files) |
|---|---|---|---|
| 1 | HIGH | Boot-time session loss after access-token expiry (no refresh on mount) | `src/web/src/context/AuthContext.tsx` (`readBootState`, one-shot boot effect with `bootRefreshStarted` latch, `performRefresh` shared with `refreshSession`); E2E `auth-lifecycle.spec.ts` Session Persistence test |
| 2 | MEDIUM | `docker-compose.yaml` hardcodes 1200/min budgets for every deployment | Base compose back to `${…:-120}`/`${…:-600}`; new `docker-compose.e2e.yaml` carries 1200/1200; all E2E stack-up sites (workflow, AGENTS.md, README.md) use the merge; `scripts/check-compose-rate-limits.mjs` asserted in CI |
| 3 | MEDIUM | Darwin-only screenshot baselines | 12 `*-linux.png` (chromium/firefox/webkit × 4 scenarios) generated in pinned `mcr.microsoft.com/playwright:v1.60.0-noble`; `test:e2e:design:linux` script; see §12 |
| 4 | LOW | `GlobalSearch` duplicate `!important` utility sets | Single non-`!` class set (`top-[calc(100%+4px)] z-50 max-h-[420px] overflow-y-auto rounded-md … shadow-raised`); regression test in `GlobalSearch.test.tsx` |
| 5 | LOW | Duplicated 429 retry loops that never verify the envelope | Shared `src/web/e2e/helpers/rate-limit.ts` (retries only `{code:'RATE_LIMITED'}` + `Retry-After`, fail-fast otherwise); 3 specs refactored; `src/web/src/test/rate-limit-retry.test.ts` (17 tests) |

**Extra defect found while proving #1 live (same root area, fixed in this change):**
`authApi.refreshToken()` sent the stale access token in `Authorization`, so the auth
service `AuthTokenFilter` answered 401 `AUTH_TOKEN_REVOKED` before the refresh service ran —
reproduced with curl (garbage header → 401, no header → 200 with rotated tokens). `request()`
in `src/web/src/services/api.ts` now omits `Authorization` on `/auth/refresh` (which
authenticates via the body token); unit tests in `api.request.test.ts` cover both sides.

**Verification (all exit 0, 2026-12-06, stack rebuilt with `-f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build`):**
- `npx eslint src --max-warnings=0`, `npx tsc -b` — clean
- `npx vitest run --coverage` — 116 files / 1478 tests passed; Stmts 98.23, Branches 95.26, Funcs 99.03, Lines 98.82 (all ≥ 95 gates)
- `npm run test:e2e:ci` (exact CI shape) — 56 passed / 12 skipped (pre-existing skips) / 0 failed (6.6 min)
- `npm run test:e2e:design:linux` — 18 passed / 0 failed
- Targeted `auth-lifecycle` boot-recovery test on chromium — passed (999 ms): expired access + live refresh stays on `/dashboard` with a rotated future-`exp` token
- `node scripts/check-compose-rate-limits.mjs` — base 120/600, E2E merge 1200/1200; negative probe (expect 999 in a /tmp copy) exits 1 naming service/variable/expected/actual
- Full-tree review: no weakened assertions, no secrets, locales intact, T105/T109 untouched; one rogue `src/web/e2e/` line added to `.gitignore` by a worker was reverted (it would have hidden the new baselines)

**Residual risks:** `PastorDetail` pagination test flakes under full-suite load (fails ~1/3 full runs, always passes isolated; file fully mocks `AuthContext`, unrelated to this change). Edge Linux baselines still absent (no Edge in the pinned image). The `-darwin` settings-governance baseline has drifted 314 px (0.01) from the current tree (see §12).
