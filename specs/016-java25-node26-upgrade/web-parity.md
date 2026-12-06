# Web Parity (T028) — Node 26 verification vs T023 baseline

Date: 2026-12-06. Feature: `016-java25-node26-upgrade`.
Baseline: `specs/016-java25-node26-upgrade/web-baseline.md` (T023, Node 20.19.5).
Verification: `specs/016-java25-node26-upgrade/backend-verification/web-verify.log` (T027, Node 26.14.0) plus the post-fix unit re-run (setup.ts localStorage stub, 1478/1478 both Nodes).
No re-runs in T028; no `src/*` changes.

## Caveat (served frontend)

During T027 E2E the served frontend was still the `node:20`-based `church-web`
image (Up 13h, HTTP 200 on `http://127.0.0.1:3000`); the backend was the new
Java 25 images on 81/82/83 (actuator/health → 401 AUTH_UNAUTHORIZED = app up).
The 6 E2E fixes below therefore reflect the Java 25 backend/seed-state, NOT
Node 26 serving. Node-26-serving E2E awaits a rebuilt web image.

## Tooling parity — SAME

| Check | Baseline (Node 20) | New (Node 26.14.0) |
|---|---|---|
| `npm run test:e2e:tooling` | 4/4 pass (~0.1s) | 4/4 pass (~0.18s) |
| `npm run e2e:browsers:verify` | OK: chromium, firefox, webkit, msedge | OK: chromium, firefox, webkit, msedge |
| Library pins | `@playwright/test` 1.60.0, `axe-core` 4.14.1, `@axe-core/playwright` 4.14.1 | unchanged (same pins) |

## E2E chromium subset — test-by-test (same command, `--project=chromium`)

Command (from `src/web/`): `npx playwright test
e2e/church-search-live-sync.spec.ts
e2e/church-search-live-sync.accessibility.spec.ts e2e/search-latency.spec.ts
--project=chromium`.

Totals: baseline 6 passed / 3 skipped / 8 failed (7m02s) →
new 12 passed / 3 skipped / 2 failed (4m40s).

| Test | Baseline | New | Disposition |
|---|---|---|---|
| accessibility desktop-1920x1080 ("church create confirmation, search surfaces, and dashboard are accessible") | FAIL | PASS | FIXED (1 of 6) |
| accessibility tablet-768x1024 (same title) | FAIL | PASS | FIXED (2 of 6) |
| accessibility mobile-375x812 (same title) | FAIL | PASS | FIXED (3 of 6) |
| live-sync "names and highlights the created church…" | FAIL | PASS | FIXED (4 of 6) |
| live-sync "rejects a duplicate name under the same parent…" | FAIL | PASS | FIXED (5 of 6) |
| live-sync "creates a sub-church…" | FAIL | PASS | FIXED (6 of 6) |
| live-sync "shows grouped suggestions, opens a result, and opens the full results page" | FAIL | FAIL | PRE-EXISTING (same-signature `toBeVisible` 15s timeout family) |
| search-latency "SC-003: 95% of corpus queries render suggestions and results within 2 seconds" | FAIL | FAIL | PRE-EXISTING (same-signature; see latency artifact below) |
| live-sync "no-results state" | PASS | PASS | unchanged |
| dashboard counters ×3 | PASS | PASS | unchanged |
| "signing out…" | PASS | PASS | unchanged |
| "record deleted…" | PASS | PASS | unchanged |
| scoped-admin test | SKIP | SKIP | unchanged |
| "second principal" | SKIP | SKIP | unchanged |
| "super-admin-only church" | SKIP | SKIP | unchanged |

NEW failures on Node 26: **ZERO**. The 2 remaining failures are pre-existing
with the same `expect(locator).toBeVisible()` 15s-timeout signature family as
the baseline (baseline sample: `getByRole('heading', { name: /churches/i })`
never appears though the app shell renders — backend/seed-state, harness
self-test green). Full 4-browser `npm run test:e2e:ci`: NOT_RUN (time; the
chromium leg alone is ~4.6 min and the 2 pre-existing chromium failures would
carry over).

## Unit parity — 1478/1478 both runtimes

Final: full vitest suite **1478/1478 on both Node 20.19.5 and Node 26.14.0**
after the `src/test/setup.ts` localStorage stub (test-env-level fix, no app
source change). History: the initial T027 run (web-verify.log §3) showed
158 failed / 1320 passed with `TypeError: Cannot read properties of undefined
(reading 'clear'|'setItem'|'getItem')` on `localStorage` under jsdom, proven
Node-26-specific (`services/api.test.ts` 4/4 PASS on Node 20 vs 4/4 FAIL on
Node 26, identical node_modules); the stub resolved it on both runtimes.

## Latency artifact (new runtime, chromium)

Source: `/tmp/search-latency-chromium-node26.json` (generated
2026-12-06T21:24:37.845Z, browser chromium, SLA 2000ms, corpus 37, measured
35, warm-up 2):

| Series | passRate | p50 | p95 |
|---|---|---|---|
| suggestion | 0.1714 (6/35) | 0ms | 411ms |
| result | 0.1714 (6/35) | 0ms | 151ms |

Consistent with the SC-003 FAIL→FAIL verdict above (pre-existing, carried over
from baseline, not a Node 26 regression).

## axe parity — 3/3 PASS

Axe assertions live inside `church-search-live-sync.accessibility.spec.ts`
(no standalone axe CLI in `package.json`): baseline 0/3 viewports →
new 3/3 viewports PASS (desktop, tablet, mobile).

## Scan parity — clean except pre-existing fixture hit

| Scan | Result |
|---|---|
| Semgrep (`p/typescript p/react p/secrets`, 110 rules, 377 files) | 0 findings, exit 0 |
| Gitleaks (`detect --source src/web --no-git`) | 1 finding, PRE-EXISTING: `e2e/auth-lifecycle.spec.ts:262` `jwt` rule on hardcoded `eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0IiwiZXhwIjoxfQ.invalidsig` (expired-token test fixture, sig literally "invalidsig"; file last touched by bf06525/74b24f1, unrelated to upgrade; no remediation, allowlist optional) |
| `npm audit --audit-level=high` | exit 0, 0 high/critical; 1 moderate (i18next <26.3.4 GHSA-6jcc-5g8w-32mx, breaking major bump not taken — record only) |

## `@playwright/test` verdict — NO upgrade

`@playwright/test` **1.60.0 works** on Node 26.14.0 (tooling 4/4, browsers
verified, chromium subset ran to completion with zero new failures). Nothing
proved incompatible; **no Playwright upgrade taken or required**.

## Parity verdict — PARITY-OR-BETTER, zero new failures

Tooling SAME, E2E BETTER (6 fixes, 2 pre-existing failures with unchanged
signatures, 0 new), units at parity (1478/1478 both Nodes), axe 3/3, scans
clean modulo the pre-existing dummy-fixture gitleaks hit. The served
frontend during T027 was still the node:20 image, so this verdict covers the
Node 26 toolchain + Java 25 backend combination, not Node-26-served pages.

## H2 resolution — Node 26-served E2E (full 4-browser gate, 2026-12-06)

Caveat above RESOLVED: for this run the frontend on
`http://127.0.0.1:3000` was the freshly built Node 26 image, not the stale
node:20 image.

Build: `docker build -f src/web/Dockerfile -t church-web-node26:verify src/web`
- Build-stage FROM (`src/web/Dockerfile` line 1): `node:26.14.0-alpine`
  (no `src/*` changes; Node v26.14.0 toolchain).
- Image digest:
  `sha256:51f67ed36c29b678aaa5f00a45e20abd29c4e662a358d0e30846b2d88d065d7a`,
  created 2026-12-06T23:07:24Z.

Served proof: container `church-web-node26`
(`ce2fc17ec9d22e543d672b7e21130e61c9b5d22b76ea3752d5fdeccb0e8a747d`,
replacing the removed node:20 `church-web` container `463c21dd4e8c`) on
network `church-management_church-network`, ports `3000→8080`, serving image
`sha256:51f67ed36c29…`; `curl http://127.0.0.1:3000/` → HTTP 200 (Vite
bundle `index-f4Y6PkdZ.js`, emitted by the Node 26 build stage).
Backend: Java 25 images on 81/82/83 (actuator/health → 401
AUTH_UNAUTHORIZED = app up).
Full evidence:
`specs/016-java25-node26-upgrade/backend-verification/web-e2e-node26-image.log`
(gate output + confirmation re-run tail).

Command (from `src/web/`, Node v26.14.0, exact CI command):
`npm run test:e2e:ci` (68 tests, 1 worker, 8.0 min).
Result: **56 passed / 12 skipped / 0 failed, exit 0.**

| Browser | Pass | Skip | Fail |
|---|---|---|---|
| chromium | 14 | 3 | 0 |
| firefox | 14 | 3 | 0 |
| webkit | 14 | 3 | 0 |
| edge | 14 | 3 | 0 |

Skips (unchanged, same 3 per browser): `:186` scoped-admin, `:255`
second principal, `:426` super-admin-only church.

Failing specs: NONE. Under the strict verdict rule, zero failures means zero
beyond the 2 known deterministic pre-existing failures → NO REGRESSION.
Both formerly-failing specs now PASS on all 4 browsers, first try, no
retries:
- `church-search-live-sync.spec.ts:213` grouped suggestions → PASS (3.9s
  chromium / 4.0s firefox / 5.8s webkit / 4.6s edge).
- `search-latency.spec.ts:143` SC-003 → PASS (29.2s / 36.1s / 49.7s /
  31.6s).
Confirmation re-run (chromium, same served image, immediately after the
gate): 2/2 PASS. No login-helper timeouts occurred on any browser, so no
flake adjudication was needed.

Interpretation (vs T049's 46/12/10 on the stale image): the only deliberate
change is the served bundle — fresh Node 26.14.0 build of current `src/web`
instead of the stale node:20-built `church-management-web` image. The 2
"deterministic pre-existing" failures (`:213` toBeVisible, SC-003
silentNoOps) therefore read as stale-bundle artifacts of serving the old
frontend against the new Java 25 backend, not a Node 26 or backend
regression. Recorded as resolved-by-fresh-bundle; not re-litigated beyond
this observation.

## Verdict — PARITY HOLDS (H2 closed): zero new failures; gate fully green on the Node 26-served bundle.
