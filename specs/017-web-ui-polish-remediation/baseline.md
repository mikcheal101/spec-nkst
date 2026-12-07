# T004 — E2E Readiness Baseline

**Date (UTC):** 2026-12-07
**Working directory:** `/Users/apple/code/nkst-sys/src/web`
**Spec:** `specs/017-web-ui-polish-remediation` (Phase 1, task T004)

## Runtime versions

| Tool | Version | Expected (`package.json` engines) | Match |
|------|---------|-----------------------------------|-------|
| node | v26.14.0 (via `/Users/apple/.nvm/versions/node/v26.14.0/bin`) | 26.14.0 | ✅ exact |
| npm | 11.21.3 | 11.21.3 | ✅ exact |
| Playwright (`npx playwright --version`) | 1.60.0 | ^1.60.0 | ✅ |

> ⚠️ **Caveat (environment, not a code blocker):** the default `node` on `PATH`
> (`/Users/apple/.nvm/versions/node/v20.19.5/bin/node`, system `/usr/local/bin/node`)
> is **v20.19.5 / npm 11.19.1**, which FAILS the engines check — a bare `npm ci`
> under it exits in ~1.2s with `EBADENGINE` (`Required: {"node":"26.14.0","npm":"11.21.3"}`,
> `Actual: {"node":"v20.19.5","npm":"11.19.1"}`). Node **v26.14.0 is installed via
> nvm** (`~/.nvm/versions/node/v26.14.0`, alongside v25.5.0). Every command below
> was run with `export PATH="/Users/apple/.nvm/versions/node/v26.14.0/bin:$PATH"`.
> All downstream Playwright workers (T011, T022, T028, T033, T038, T042, T043, T045, T046)
> MUST use that PATH prefix (or `nvm use 26.14.0`) or they will hit the same EBADENGINE failure.

## Per-command outcomes

### 1. `npm ci` — ✅ PASS
- Duration: ~11s wall (`added 422 packages, audited 429 packages in 11s`).
- Notes: 1 moderate severity vulnerability (pre-existing, see `npm audit`);
  only warnings were a deprecated `eslint@9.39.5` notice and
  `install-scripts` notices for `esbuild`/`fsevents` postinstall scripts.
- First-attempt failure (recorded honestly): bare `npm ci` under default node
  v20.19.5 → `npm error code EBADENGINE` / `engine Not compatible with your
  version of node/npm`. Resolved by switching to nvm node v26.14.0; NOT a repo defect.

### 2. `npm run build` (`tsc -b && vite build`) — ✅ PASS
- Duration: ~15.1s wall (vite itself: `✓ built in 2.77s`, 186 modules transformed).
- Output: `dist/index.html` (0.92 kB), `dist/assets/index-CezWonXM.css` (53.98 kB),
  `dist/assets/index-f4Y6PkdZ.js` (889.40 kB).
- First error: none. Only diagnostic is the standard Rollup chunk-size warning
  (`Some chunks are larger than 500 kB after minification`), non-blocking.

### 3. `npm run prepare:e2e` (`node scripts/prepare-e2e-auth.mjs`) — ✅ PASS
- Duration: ~2.7s wall.
- Backend pre-check: `http://127.0.0.1:81/actuator/health` → HTTP 401,
  `http://127.0.0.1:82/actuator/health` → HTTP 401 (401 = services alive,
  auth-gated, as the script expects — `waitForServices()` treats any HTTP response as up).
- Script output: `prepare:e2e: ensured parent church 6, linked users 3/4,
  rotated+verified password before SUPER_ADMIN grant for user 2; wrote
  /Users/apple/code/nkst-sys/src/web/.env.e2e`.
- First error: none. Credentials persisted to gitignored `src/web/.env.e2e` (mode 0600).

### 4. Playwright browser verification — ✅ PASS (all 4 release-gate browsers)
- Command used: `npm run e2e:browsers:verify`
  (`node scripts/playwright-browsers.mjs verify` — launch-only, no installs, no suite run).
- Duration: ~11.4s wall.
- Result:
  - `PLAYWRIGHT_BROWSER_OK chromium`
  - `PLAYWRIGHT_BROWSER_OK firefox`
  - `PLAYWRIGHT_BROWSER_OK webkit`
  - `PLAYWRIGHT_BROWSER_OK msedge`
  - `PLAYWRIGHT_PREFLIGHT_OK browsers=chromium,firefox,webkit,msedge`
- Installed locations: `~/Library/Caches/ms-playwright` contains
  `chromium-1223`, `chromium-1255`, `chromium_headless_shell-1223/1255`,
  `firefox-1522`, `firefox-1572`, `webkit-2287`, `webkit-2388`, `ffmpeg-1011/1013`;
  Edge resolved via system install at
  `/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge` (present).
- Full E2E suite was deliberately NOT run (per task scope).

## Verdict: GO-WITH-CAVEATS

- **GO** for all downstream Playwright phases: toolchain installs cleanly, the
  production build compiles, E2E auth provisioning succeeds against live backends,
  and all four release-gate browsers launch.
- **CAVEAT (sole):** workers must run every `npm`/`npx`/`node` command under
  Node v26.14.0 (`export PATH="/Users/apple/.nvm/versions/node/v26.14.0/bin:$PATH"`);
  the default PATH node v20.19.5 fails the engines gate. This affects
  T011, T022, T028, T033, T038, T042, T043, T045, T046 equally — environment setup,
  not test/code health.
- **No BLOCKED tasks.** No step failed or timed out once the correct Node major
  was selected; there are no error logs to attach beyond the EBADENGINE note above
  (default-node only, resolved).
