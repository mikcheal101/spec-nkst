# Quickstart end-to-end validation (T058) — Web Portal Access Hardening

- Date (UTC): 2026-12-14
- Branch: `024-web-portal-access-hardening` (HEAD `fe3e6c1` at run time)
- Scope: T058 only. No source files modified; this evidence file is the only write.
- Method: step-by-step walkthrough of `specs/024-web-portal-access-hardening/quickstart.md`,
  mapping every step to its executed evidence (story results T019/T035/T040/T048/T054,
  coverage T055, static analysis T056, security scans T057, mobile separation T060+T063,
  church-admin assignment T061, E2E matrix T062) plus one fresh `--list` inventory run
  below confirming the five-spec matrix is intact in the working tree.
- Verdict: PASS — every quickstart section validates GREEN across Chrome, Firefox, Safari, Edge including 375px.

## Fresh inventory run (T058, this task)

- Command (in `src/web/`):
  `npx playwright test e2e/portal-denial.spec.ts e2e/announcement-modal.spec.ts e2e/first-login-signout.spec.ts e2e/admins-removal.spec.ts e2e/member-baptism.spec.ts --list`
- Exit code: 0
- Result: `Total: 144 tests in 5 files` (36 per browser project × chromium/firefox/webkit/edge) —
  identical inventory to the executed T062 run, confirming no spec was dropped from the tree.
- Full execution is cited from T062 (not re-run here): the T062 run rebuilt the stack fresh
  (`docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build`),
  executed the explicit 4-project matrix, and recorded **144/144 passed, 0 failed, 0 flaky,
  0 skipped** (Playwright JSON stats `expected: 144, unexpected: 0, flaky: 0`, exit 0).
  Re-running the ~3-minute matrix plus rebuild inside T058 would duplicate that same-day
  GREEN execution with zero additional signal.

## 1. Mutual client separation (User Story 1) — PASS

| Quickstart step | Expectation | Evidence + result |
|---|---|---|
| 1–3. Plain baptised member opens each protected web route; calls a protected API | Inline unauthorized-access page, session stays active, no auto-redirect; API `403 Forbidden`, zero state change | `evidence/story-1-results.md` (T019 GREEN): T011 component test 3/3 PASS (session active, no redirect, safe next action); T010 contract test 2/2 PASS (plain-member `403`); T062: portal-denial baptised-route + non-baptised + API-403 checks 6/6 per project × 4 projects = 24/24 PASS |
| 4. Repeat steps 1–3 as plain non-baptised member | Same denial + `403` | Same sources: non-baptised denial + API-403 covered in T011/T010 and in the T062 portal-denial matrix (all PASS) |
| 5. Each authorized role (`ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, assigned leadership title) accesses permitted pages/APIs | Access granted | T062 portal-denial SC-002: 7 authorized roles (incl. `CHURCH_ADMIN` and Choir Leader) reach the dashboard within 5 s, per project × 4 projects = 28/28 PASS |
| 6–7. Mobile self-service on iOS + Android as plain member | Normal function | `evidence/mobile-separation.md` (T060 PASS, post-T063): guard matrix rows 1–2 — `allowsSelfService('MEMBER') === true`, `allowsSelfService(undefined/null/'') === true`, `selfServiceDenial(...) === null`; applies identically to iOS and Android via the shared `src/mobile/` codebase |
| 8. Mobile self-service on iOS + Android as each leadership/admin role | Denial with standard error, zero state change | T060 PASS: matrix rows 3–9 — `ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, assigned leadership title all denied with `{ code: 'AUTHZ_FORBIDDEN', message: 'Access denied' }`, purity/fresh-object/frozen-input assertions green (Jest 8/8 PASS, `tsc` clean, `eslint` clean) |

Viewport note: portal-denial resizes through 1920/768/375 in-test via `runViewportMatrix`
(`e2e/helpers/viewport-matrix.ts`); 375px explicitly covered (per `evidence/e2e-matrix.md`).

## 2. First-login sign-out (User Story 2) — PASS

| Quickstart step | Expectation | Evidence + result |
|---|---|---|
| 1. Open `/first-login` with a rotation-required user | Sign-out control available | `evidence/story-2-results.md` (T040 GREEN): T036 component test 2/2 PASS |
| 2–3. Select sign-out | Cleared tokens/state + redirect to `/login` within 2 seconds | T036 2/2 PASS (immediate redirect + cleared session); T062 first-login-signout spec 2/2 per project × 4 projects = 8/8 PASS |
| 4. Back navigation | Fresh sign-in request, no restored session | T062 back-navigation check 1/1 per project × 4 = 4/4 PASS (within the 8/8) |

## 3. Admins removal (User Story 3) — PASS

| Quickstart step | Expectation | Evidence + result |
|---|---|---|
| 1. Inspect navigation as each role incl. `CHURCH_ADMIN` | Zero admins page links, zero invite-admin controls | `evidence/story-3-results.md` (T048 GREEN): route/layout guards green; T062 admins-removal 6-role + plain-member zero-link checks 7/7 per project × 4 = 28/28 PASS |
| 2. Open the old admins route directly | Standard not-found page with a next action | T041 `App.routes.test.tsx` 10/10 PASS (`/admins` → unknown-route path); T062 removed-route checks PASS in all 4 projects |
| 3. Call a removed invite-admin endpoint | Standard not-found, zero side effects | T062 removed-endpoint checks PASS in all 4 projects (within admins-removal 36/36) |
| 4. Existing church administrator assignment end to end as an authorized role | Success; existing tests stay green | `evidence/church-admin-assignment.md` (T061 SUCCESS): API+hooks+layout 68/68 PASS, assignment UI journey 46/46 PASS, route-removal guards 38/38 PASS, zero `/admins` page use; assignment flow stays on `/churches/:id` via `/api/v1/churches/{id}/admin-assignments*` only |

## 4. Announcement modal and creation (User Story 4) — PASS

| Quickstart step | Expectation | Evidence + result |
|---|---|---|
| 1–3. Open new announcement modal at 1920px, 768px, 375px | All Priority options (`LOW`, `MEDIUM`, `HIGH`, `URGENT`) fully visible, zero clipping; clean Priority → `Expires At` spacing | `evidence/story-4-results.md` (T035 GREEN): T023 layout test 3/3 PASS; T062 announcement-modal layout check (375px pinned) PASS in all 4 projects |
| 4. Select visible roles | Dark readable text, WCAG 2.1 AA contrast | T023 contrast assertions 3/3 PASS (part of the layout file) |
| 5. Valid payload from `contracts/announcement-create.md` | `201` or `200`, never `500` | T035: `AnnouncementCreateHttpContractTest` 7/7 PASS; T062 valid-submit check PASS × 4 projects |
| 6. Each invalid variant (blank title/content, bad priority/timestamp/unknown role) | `400`/`422` with field errors, zero state change | `AnnouncementCreateValidationTest` 6/6 PASS; T062 invalid-variant checks PASS × 4 projects |
| 7. Same valid payload twice with same idempotency key | One record, same id on retry | `AnnouncementIdempotencyTest` 2/2 PASS (same-key idempotency + simultaneous-race `409`) |
| 8. Two identical payloads at once without a shared key | One record; loser gets `409 Conflict` | Same `AnnouncementIdempotencyTest` race case PASS; T062 race note covered |

Failure-mapping guard: `AnnouncementFailureMappingTest` 3/3 PASS (gRPC/bad-enum → typed errors, never `500`).

## 5. Baptism control (User Story 5) — PASS

| Quickstart step | Expectation | Evidence + result |
|---|---|---|
| 1. Open add-member form at 375px, 768px, desktop | Exactly one toggle switch, clean label alignment | `evidence/story-5-results.md` (T054 GREEN): T049 8/8 PASS; T062 member-baptism viewport blocks (desktop-1280×900 / tablet-768×1024 / mobile-375×812) PASS × 4 projects |
| 2–3. Operate by pointer, touch, keyboard | Reliable toggling, zero clipped text | T062 pointer + keyboard + touch-tap checks PASS × 4 projects |
| 4. Target/contrast/emoji | 44px minimum touch target, WCAG 2.1 AA contrast, zero raw Unicode emojis | T049 assertions 8/8 PASS; T062 44px/AA/emoji check PASS × 4 projects |

## 6. Release gates — PASS

| Gate | Evidence + result |
|---|---|
| Targeted suites per touched flow | Story results GREEN: US1 (web 217 files/2085 tests; API 185), US4 (web 218/2088; API 196), US2 (web 219/2090), US3 (web 219/2091), US5 (web 220/2099) — all exit 0 |
| Full in-scope suites at 95% per-layer coverage | `evidence/coverage.md` (T055 GATES MET): Vitest `--coverage` exit 0 — Stmts 99.02%, Branches 97.58%, Funcs 99.27%, Lines 99.48% (all ≥ 95%); JaCoCo `check` — `All coverage checks have been met.` (0.95 INSTRUCTION/BRANCH); API verify 196/196 BUILD SUCCESS |
| ESLint, TypeScript strict, Checkstyle, SpotBugs | `evidence/static-analysis.md` (T056): `npm run lint` exit 0 zero warnings; `tsc -b` exit 0; Checkstyle 0 violations; SpotBugs 0 findings |
| Semgrep SAST, SCA, secret scans | `evidence/security-scans.md` (T057 GREEN): Semgrep 0 blocking; `npm audit` web 0 vulns, mobile 0 high/critical; gitleaks 0 blocking in tracked files |
| Playwright across Chrome/Firefox/Safari/Edge incl. 375px + negative security journeys | `evidence/e2e-matrix.md` (T062 GREEN): 144/144 passed (chromium 36/36, firefox 36/36, webkit 36/36, edge 36/36); per-spec portal-denial 52/52, announcement-modal 20/20, first-login-signout 8/8, admins-removal 36/36, member-baptism 28/28; fresh `--list` in T058 confirms the 144-test inventory is intact |
| All five new specs in the CI gate shape | Explicit 4-project matrix command mirrors `test:e2e:ci` project shape; `src/web/package.json` unmodified (T062 evidence-only) |

## Summary table

| Quickstart section | Steps | Result |
|---|---|---|
| Mutual client separation (US1) | 8/8 incl. iOS + Android matrix | PASS — story-1 GREEN, T060 PASS, T062 portal-denial 52/52 |
| First-login sign-out (US2) | 4/4 | PASS — story-2 GREEN, T062 sign-out 8/8 |
| Admins removal (US3) | 4/4 incl. church-admin assignment | PASS — story-3 GREEN, T061 SUCCESS, T062 removal 36/36 |
| Announcement modal + creation (US4) | 8/8 incl. 375px | PASS — story-4 GREEN, T062 modal 20/20 |
| Baptism control (US5) | 4/4 incl. 375px | PASS — story-5 GREEN, T062 baptism 28/28 |
| Release gates | coverage, lint/types, scans, 4-browser E2E | PASS — T055/T056/T057/T062 all GREEN |
| **Total** | **all quickstart steps** | **PASS** |
