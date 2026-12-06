# Web Baseline (T023) — Pre-upgrade Playwright + axe-core

Date: 2026-12-06. Host runtime: node v20.19.5 / npm 11.19.1. Web served from
pre-upgrade image (`church-web`, `node:20`-based build) on http://127.0.0.1:3000 (HTTP 200).

## Tooling (all PASS)

| Check | Command | Result |
|---|---|---|
| Playwright tooling self-test | `npm run test:e2e:tooling` (`node --test scripts/playwright-browsers.test.mjs`) | 4/4 pass (~0.1 s) |
| Browser preflight | `npm run e2e:browsers:verify` | OK: chromium, firefox, webkit, msedge |
| Library pins | `node -e` on installed packages | `@playwright/test` 1.60.0, `axe-core` 4.14.1, `@axe-core/playwright` 4.14.1 |

## E2E subset run (chromium only) — RAN, RED baseline

Command (from `src/web/`):

```bash
npx playwright test e2e/church-search-live-sync.spec.ts \
  e2e/church-search-live-sync.accessibility.spec.ts e2e/search-latency.spec.ts \
  --project=chromium
```

Duration: 7m02s. Verdict: **6 passed, 3 skipped, 8 failed**.

Failed (all on pre-upgrade node:20 image + live backend state):

- `church-search-live-sync.accessibility.spec.ts` — desktop-1920x1080, tablet-768x1024, mobile-375x812
  ("church create confirmation, search surfaces, and dashboard are accessible", axe-core WCAG checks)
- `church-search-live-sync.spec.ts` — "names and highlights the created church…",
  "rejects a duplicate name under the same parent…", "creates a sub-church…",
  "shows grouped suggestions, opens a result, and opens the full results page"
- `search-latency.spec.ts` — "SC-003: 95% of corpus queries render suggestions and results within 2 seconds"

Representative failure signature (sampled from retained `test-results/*/error-context.md`):

```text
Error: expect(locator).toBeVisible() failed
Locator: getByRole('heading', { name: /churches/i, level: 2 })
Timeout: 15000ms — Error: element(s) not found
```

The app shell renders (nav: Dashboard/Churches/Members/Admins/Announcements) but the
`/churches` heading content never appears — consistent with live-backend/auth-seed state
rather than a Playwright harness fault (harness self-test and browser preflight are green).

## Deferred to T027/T028 (NOT_RUN, with reason)

- Full 4-browser CI gate (`npm run test:e2e:ci`: the 3 spec files above ×
  chromium + firefox + webkit + edge) — the chromium-only subset already takes ~7 min and is
  RED on the pre-upgrade stack; the remaining firefox/webkit/edge legs are deferred to the
  post-upgrade verification (T027), where the same command will be run on Node.js 26.14.0 and
  compared test-by-test against this baseline in `web-parity.md` (T028).
- Standalone axe-core verdict beyond the accessibility spec above — the axe assertions live
  inside `church-search-live-sync.accessibility.spec.ts`, which RAN (failed, see above); no
  separate axe CLI run exists in `package.json` scripts.

## Parity comparison key (for T028)

Compare per-test: the 6 chromium passes must still pass; the 8 failures must be triaged as
pre-existing (backend/seed-state) vs changed-by-upgrade. Any NEW failure on Node 26 that is
not in the failed list above is a regression candidate.
