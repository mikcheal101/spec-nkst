# T062 — Five-spec E2E matrix (portal-denial, announcement-modal, first-login-signout, admins-removal, member-baptism)

- Date (UTC): 2026-12-14 (run window 02:19–02:22 UTC; Playwright stats duration 159.4s ≈ 2.7 min)
- Branch: `024-web-portal-access-hardening` (HEAD `fe3e6c1`)
- Scope: evidence only. No source files modified. `src/web/package.json` NOT modified (no new script; explicit matrix command used).
- Verdict: GREEN — 144/144 passed.

## Fresh-build record (mandatory rebuild per AGENTS.md E2E rule)

From repo root:

```bash
docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build
```

- Full `--build` rebuild completed immediately before the run (fresh bundle served, incl. the
  `select.mf-input height:2.625rem` base.css fix).
- Health at run start and end: dev server `http://localhost:3000` → 200; `identity-auth-service`,
  `identity-api-service`, `identity-announcement-service` healthy; `church-web` running.
- E2E rate-limit overrides active (no 429-shaped failures observed).

## Matrix command (explicit; mirrors `test:e2e:ci` project shape)

In `src/web/` (Playwright 1.60.0, local):

```bash
npx playwright test e2e/portal-denial.spec.ts e2e/announcement-modal.spec.ts e2e/first-login-signout.spec.ts e2e/admins-removal.spec.ts e2e/member-baptism.spec.ts --project=chromium --project=firefox --project=webkit --project=edge --reporter=list,json
```

Fixes in tree at run time (since the 124/144 run): (1) portal-denial Choir Leader fake-JWT
`hasAuthority: true`; (2) announcement-modal 4x `continue()`→`fallback()`; (3) member-baptism
toggle.click/tap instead of off-viewport coordinates + `select.mf-input height:2.625rem` in base.css.

## Run result (authoritative: Playwright JSON stats `expected: 144, skipped: 0, unexpected: 0, flaky: 0`; list reporter `144 passed (2.7m)`; process exit 0)

**144 tests in 5 files, 36 per browser project** (× chromium/firefox/webkit/edge):

| Spec | Tests per project | × 4 projects |
|---|---|---|
| `portal-denial.spec.ts` (13: 4 baptised-route + 1 non-baptised + 1 API-403 + 7 authorized-role) | 13 | 52 |
| `announcement-modal.spec.ts` (5) | 5 | 20 |
| `first-login-signout.spec.ts` (2) | 2 | 8 |
| `admins-removal.spec.ts` (9: 6 role + 1 plain-member + 2 removed-route/endpoint) | 9 | 36 |
| `member-baptism.spec.ts` (7) | 7 | 28 |
| **Total** | **36** | **144** |

| Project | Tests | Passed | Failed |
|---|---|---|---|
| chromium | 36 | 36 | 0 |
| firefox | 36 | 36 | 0 |
| webkit (Safari) | 36 | 36 | 0 |
| edge | 36 | 36 | 0 |
| **Total** | **144** | **144** | **0** |

Per-spec totals (all projects): portal-denial 52/52; announcement-modal 20/20;
first-login-signout 8/8; admins-removal 36/36; member-baptism 28/28.

## Viewport coverage (1920 / 768 / 375)

- Playwright projects run at 1920px (`playwright.config.ts`: all four browser projects pin `viewport 1920x1080`).
  768/375 are covered **in-spec**, not by separate projects (separate 768/375 projects exist only for
  `church-admin-member-scoping.spec.ts`; adding matrix projects would require a config edit, which T062 defers):
  - `portal-denial.spec.ts` resizes through 1920/768/375 in-test via `runViewportMatrix` (`e2e/helpers/viewport-matrix.ts`).
  - `announcement-modal.spec.ts` pins `test.use({ viewport: 375x812 })`.
  - `member-baptism.spec.ts` has explicit viewport blocks (desktop-1280x900 / tablet-768x1024 / mobile-375x812) plus 375px operation tests.
  - `first-login-signout.spec.ts` and `admins-removal.spec.ts` run at the project viewport (1920px) only.

## Failure groups

None. Zero failures, zero flakes, zero skipped. All 20 failures from the prior 124/144 run are resolved:
Choir Leader claim gap (4), announcement-modal submit/invalid-variant dialog races (7),
baptism pointer/touch toggle state (8), webkit clipped MaleFemale probe (1).

## Delta vs prior run

- 124/144 → 144/144. `portal-denial` 48/52 → 52/52; `announcement-modal` 13/20 → 20/20;
  `member-baptism` 19/28 → 28/28; `first-login-signout` 8/8 and `admins-removal` 36/36 unchanged.

## Caveats

- Full per-test log retained at `/tmp/t062-matrix.log` (list + JSON reporters, 4160 lines).
  This run used `--reporter=list,json` (no `junit.xml` emitted); JSON stats
  (`expected: 144, unexpected: 0, flaky: 0`) plus exit 0 are the complete record.
- `npx playwright --version` from repo root resolves a remote 1.66.0 wrapper; the run used the local 1.60.0
  in `src/web/`.
- No commit made. No source modified. Only this evidence file written by the T062 rerun.
