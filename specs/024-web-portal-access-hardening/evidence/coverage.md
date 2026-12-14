# Per-layer 95% coverage evidence (T055)

- Date (UTC): 2026-12-14T01:29:15Z (run window ~01:12–01:29 UTC)
- Branch: `024-web-portal-access-hardening` (commit `fe3e6c1`, short SHA at run time)
- Scope: T055 only. No source files modified; this evidence file is the only write.
- Verdict: GATES MET — Vitest coverage thresholds pass (exit 0, all metrics ≥ 95%),
  JaCoCo `check` passes (`All coverage checks have been met.`), full API verify is
  green (196/196, BUILD SUCCESS). Plain `npm run test` shows only known
  pre-existing flakes in files untouched by this feature (see §1).

## 1. Web unit suite — full `npm run test` (in `src/web/`)

Two consecutive full runs (flake variance documented honestly):

- Run 1: exit 1 — `Test Files 3 failed | 217 passed (220)` /
  `Tests 3 failed | 2096 passed (2099)`, duration ~362 s.
- Run 2 (logged to `$TMPDIR/t055-web-test.log`): exit 1 —
  `Test Files 3 failed | 217 passed (220)` /
  `Tests 4 failed | 2095 passed (2099)`, duration ~239 s.
- Failing files (identical set across investigation, all pre-existing and
  **untouched by this feature** — none appears in `git status` modified/untracked):
  - `playwright.config.test.ts > playwright.config Edge resilience > loads when no
    Edge binary is discoverable` — environment-dependent (Edge discoverability on
    this machine), not feature code.
  - `src/pages/Members.create-outcomes-b.test.tsx` (2 tests: position/gender/status
    filter flags; timed-out-create reconciliation) — known flake already noted in
    `evidence/story-3-results.md` ("`Members.create-outcomes-b` flake noted in the
    task").
  - `src/pages/PastorDetail.test.tsx > PastorDetail > debounces member search` —
    known flaky debounce-timing test already noted in `evidence/story-1-results.md`
    ("Known flaky `PastorDetail debounces member search`").
- None of the five new/updated 024 web spec files fails (see §4: 26/26 green in a
  scoped rerun immediately after).

## 2. Web coverage — `npx vitest run --coverage` (in `src/web/`)

- Exit code: 0 (vitest enforces the `vite.config.ts` thresholds — exit 0 means every
  global and per-file gate passed).
- Result: `Test Files 220 passed (220)` / `Tests 2099 passed (2099)` — full suite
  green under coverage (confirms §1 failures are intermittent flakes).
- V8 coverage summary:
  - Statements: 99.02% (4789/4836)
  - Branches: 97.58% (3992/4091)
  - Functions: 99.27% (1513/1524)
  - Lines: 99.48% (4068/4089)
- Gate config (`vite.config.ts` → `test.coverage`): provider `v8`, global thresholds
  `statements/branches/functions/lines: 95`, plus per-file 95% gates on every metric
  for the in-scope files (`GlobalSearch.tsx`, `Layout.tsx`, `useGlobalSearch.ts`,
  `queryInvalidation.ts`, `useChurches.ts`, `useDashboard.ts`, `useAnnouncements.ts`,
  `Churches.tsx`, `ChurchDetail.tsx`, `Dashboard.tsx`, `SearchResults.tsx`,
  `services/api.ts`), with pre-existing untouched files excluded and baselined per
  `specs/010-church-search-live-sync/coverage-baseline.md`.
- Verdict: Vitest 95%-per-layer gate is MET (all four metrics ≥ 95%, exit 0).

## 3. API — `./mvnw verify` (in `src/api/announcement/`)

- Exit code: 0 — `BUILD SUCCESS`.
- Result: `Tests run: 196, Failures: 0, Errors: 0, Skipped: 0`.
- JaCoCo `check` (`jacoco:0.8.13:check`): `All coverage checks have been met.`
  - Pom scope (recorded exactly as configured — the task brief's "LINE/BRANCH" is
    corrected here): bundle limited to `AnnouncementController`,
    `AnnouncementServiceImpl`, `AnnouncementRepository` with `COVEREDRATIO minimum
    0.95` on the **INSTRUCTION** and **BRANCH** counters (element `BUNDLE`).
  - Verdict: JaCoCo 95% gate is MET for the announcement module.
- Checkstyle (`checkstyle-verify`): `You have 0 Checkstyle violations.`
- SpotBugs (`spotbugs-verify`): `BugInstance size is 0`, `Error size is 0`,
  `No errors/warnings found`.

## 4. New contract / integration / component specs per story (fresh counts)

### API specs (from `target/surefire-reports/*.txt` after the §3 verify)

| Story | Spec | Tests |
|---|---|---|
| US1 (T010) | `contract/PortalDenialContractTest` (plain-member 403) | 2/2 PASS |
| US1 (T013) | `security/PortalIsolationTest` (cross-church denial, no self-elevation) | 4/4 PASS |
| US4 (T020) | `contract/AnnouncementCreateValidationTest` (valid create + invalid `400`/`422` variants) | 6/6 PASS |
| US4 (ex-blocker) | `api/AnnouncementCreateHttpContractTest` (HTTP contract incl. `$.code` alignment) | 7/7 PASS |
| US4 (T021) | `application/service/AnnouncementIdempotencyTest` (same-key idempotency + simultaneous-race 409) | 2/2 PASS |
| US4 (T022) | `api/AnnouncementFailureMappingTest` (gRPC/bad-enum → typed errors, never 500) | 3/3 PASS |

### Web specs (fresh scoped rerun, in `src/web/`)

- Command: `npx vitest run src/App.denial.test.tsx src/App.routes.test.tsx
  src/pages/FirstLogin.signout.test.tsx src/pages/AnnouncementModal.layout.test.tsx
  src/pages/members/MemberBaptismFields.test.tsx`
- Exit code: 0 — `Test Files 5 passed (5)` / `Tests 26 passed (26)` in ~8 s.
- Breakdown: US1 `App.denial.test.tsx` 3/3 (T011 inline denial) · US3
  `App.routes.test.tsx` 10/10 (T041 `/admins` → not-found) · US2
  `FirstLogin.signout.test.tsx` 2/2 (T036 immediate redirect + cleared session) ·
  US4 `AnnouncementModal.layout.test.tsx` 3/3 (T023 no clipping/spacing/contrast) ·
  US5 `MemberBaptismFields.test.tsx` 8/8 (T049 single toggle/target/contrast).
  3+10+2+3+8 = 26 ✓.

## 5. E2E matrix — five new specs (`--list` only, in `src/web/`)

- Browsers are never launched here (execution needs the dev server + seeded auth);
  counts below are fresh `--list` output, matching the per-story evidence.
  Full cross-browser/viewport execution belongs to T062.

| Spec | Story | Listed |
|---|---|---|
| `e2e/portal-denial.spec.ts` (13 tests × chromium, firefox, webkit, edge) | US1 (T012) | 52 |
| `e2e/announcement-modal.spec.ts` (5 × 4 projects, 375px SC-005) | US4 (T024) | 20 |
| `e2e/first-login-signout.spec.ts` (2 × 4 projects) | US2 (T037) | 8 |
| `e2e/admins-removal.spec.ts` (9 × 4 projects) | US3 (T042) | 36 |
| `e2e/member-baptism.spec.ts` (7 × 4 projects, 375px/768px/desktop) | US5 (T050) | 28 |
| **Total** (`--list` over all five files) | — | **144 tests in 5 files** |

## 6. Story-result citations (prior gates this roll-up builds on)

- Story 1 (`evidence/story-1-results.md`, T019 GREEN): web 217 files / 2085 tests,
  API 185 tests, JaCoCo/Checkstyle/SpotBugs PASS.
- Story 4 (`evidence/story-4-results.md`, T035 GREEN): web 218 files / 2088 tests,
  API 196 tests, JaCoCo `All coverage checks have been met.` (0.95 INSTRUCTION/BRANCH),
  both T035 blockers resolved.
- Story 2 (`evidence/story-2-results.md`, T040 GREEN): web 219 files / 2090 tests,
  T036 2/2, auth-context 75/75, T037 8 listed.
- Story 3 (`evidence/story-3-results.md`, T048 GREEN): web 219 files / 2091 tests,
  T041 10/10, i18n 22/22, T042 36 listed.
- Story 5 (`evidence/story-5-results.md`, T054 GREEN): web 220 files / 2099 tests,
  T049 8/8, Members.* blocker-fix 70/70, T050 28 listed.
- Current totals (220 files / 2099 web tests, 196 API tests) are consistent with the
  story-5 head; growth from story-1 (217/2085, 185 API) tracks exactly the specs
  added by US4/US2/US3/US5.

## Summary table

| Layer | Command (cwd) | Exit | Count / status |
|---|---|---|---|
| Web unit (full) | `npm run test` (`src/web/`) | 1 (known flakes only) | 220 files / 2099 tests; 2095–2096 PASS, 3–4 flaky FAIL in untouched files |
| Web coverage | `npx vitest run --coverage` (`src/web/`) | 0 | 220/220 files, 2099/2099 PASS; Stmts 99.02%, Branches 97.58%, Funcs 99.27%, Lines 99.48% — all ≥ 95% |
| API verify | `./mvnw verify` (`src/api/announcement/`) | 0 | 196 tests PASS; BUILD SUCCESS |
| JaCoCo check | part of `./mvnw verify` | 0 | All coverage checks met (0.95 INSTRUCTION/BRANCH on 3-class bundle) |
| API Checkstyle | part of `./mvnw verify` | 0 | 0 violations |
| API SpotBugs | part of `./mvnw verify` | 0 | 0 bugs, 0 errors |
| New API specs | surefire reports (`src/api/announcement/`) | 0 | 2+4+6+7+2+3 = 24/24 PASS |
| New web specs | scoped `npx vitest run` 5 files (`src/web/`) | 0 | 26/26 PASS (3+10+2+3+8) |
| E2E matrix | `npx playwright test <5 specs> --list` (`src/web/`) | 0 | 144 listed (52+20+8+36+28), not executed — execution in T062 |
