# Security & Evidence Gates — `010-church-search-live-sync`

**Feature**: `010-church-search-live-sync` | **Tasks**: T109–T117
**Last updated**: 2026-12-04
**CI source of truth**: `.github/workflows/security.yml`
**Verified CI run**: https://github.com/mikcheal101/spec-nkst/actions/runs/46799236676 — 9/9 checks passed on head `a616574` (Playwright 33m11s; all other gates under 6m)

One row per release gate. A gate is **PASS** only when it ran in this environment and its
artifact is present. Anything not runnable here is recorded as a time-bound exception with
an owner, rationale, expiry, and remediation — never as a silent pass. The CI workflow runs
the same gates on every pull request and protected-branch push.

## Gate results

| Gate | Status | Command / scope | Artifact | Exception owner + expiry |
| --- | --- | --- | --- | --- |
| Semgrep SAST | **PASS locally (0 findings)** | `semgrep scan --config=p/owasp-top-ten --config=p/secrets --config=p/java --config=p/typescript --config=p/react --exclude=src/api/auth/src/main/resources/seed/canonical-baseline.json --error src/api src/web src/mobile` (CI job `sast-semgrep`; 216 rules on 612 files) | `security/evidence/semgrep-summary.json`, CI `semgrep.sarif` | — |
| Wiz container + IaC scan | **NOT RUN locally — CI gate wired** | Builds `api-service`, `announcement`, and `web` images, then `wizcli docker scan` and `wizcli iac scan --path .` (CI job `wiz`); missing credentials produce a recorded NOT RUN exception, configured scans are blocking | `wiz/*.json` uploaded by CI | DevSecOps — 2027-01-31 |
| SCA — web `npm audit` | **PASS with accepted moderate** | `cd src/web && npm audit --json` | `security/evidence/dependency-audit-web.json` | Web Maintainer — 2027-01-31 |
| SCA — mobile `npm audit` | **PASS with accepted high/moderate** | `cd src/mobile && npm audit --json` | `security/evidence/dependency-audit-mobile.json` | Mobile Maintainer — 2027-01-31 |
| SCA — OWASP Dependency-Check (Java) | **NOT RUN — time-bound exception (no NVD key)** | `./mvnw org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7` in `api-service`, `announcement`, `auth`; plugin pinned to `12.1.3`. CI records `dependency-check-exception.json` and skips when `NVD_API_KEY` is absent, and blocks on CVSS ≥ 7 when it is configured | `src/api/*/target/dependency-check-report.{html,json}`, `dependency-check-exception.json` | DevSecOps — 2027-01-31 |
| Secret scan | **PASS** | `gitleaks detect --no-git --redact --source . --config .gitleaks.toml` | `security/evidence/gitleaks-report.json` (empty array, 0 findings) | — |
| Checkstyle | **PASS** | `./mvnw verify` in all three modules | `src/api/*/target/checkstyle-result.xml` | — |
| SpotBugs + FindSecBugs | **PASS** | `./mvnw verify` in all three modules | `src/api/*/target/spotbugsXml.xml` | — |
| Backend coverage (JaCoCo) | **PASS** | `./mvnw verify`; in-scope `search/**` + `dashboard/**` (api-service) and announcement count classes | `src/api/*/target/site/jacoco/` | Touched legacy service classes — API Maintainer, 2027-01-31 (see `coverage-baseline.md`) |
| Web ESLint + `eslint-plugin-security` | **PASS** | `cd src/web && npx eslint src --max-warnings=0` | — | — |
| Mobile ESLint | **PASS** | `cd src/mobile && npm run lint` | — | — |
| Web TypeScript | **PASS** | `cd src/web && npx tsc -b` | — | — |
| Frontend coverage (Vitest) | **PASS** | `cd src/web && npx vitest run --coverage` | `src/web/coverage/` | Legacy files excluded with measured baseline in `coverage-baseline.md` |
| E2E + responsive/a11y + latency | **PASS (local + CI run 46799236676)** | `npx playwright test e2e/church-search-live-sync.spec.ts e2e/church-search-live-sync.accessibility.spec.ts e2e/search-latency.spec.ts --project=chromium --project=firefox --project=webkit --project=edge`; CI installs `msedge`, writes CI-only DB/JWT values, uses the canonical super-admin fixture (or `PROFILE_E2E_*` secrets), and runs all four projects | `src/web/e2e/evidence/`, Playwright report, CI JUnit artifact | Skipped scoped-principal legs — QA Maintainer, 2027-01-31 |
| Traceability (SC-008) | **PASS** | `traceability.md` matrix | `traceability.md` (37/37 = 100%) | — |
| Usability (SC-007) | **NOT EXECUTED — time-bound acceptance** | Moderated protocol v1.0 with ≥10 representative users | `usability/protocol.md`, `usability/results.md` | Product Design Lead — 2027-01-31 |

## What passed locally

### Semgrep SAST (T109)

- Tool: `semgrep/semgrep:1.187.0` container, run from a normal Ubuntu job with the checkout
  mounted at `/src` (the image refuses to run as a GitHub container job without that mount).
- Scope: `src/api`, `src/web`, and `src/mobile`; 216 rules across the OWASP Top Ten, secrets,
  Java, TypeScript, and React packs; 612 tracked files.
- Result: **0 findings** on 2026-12-02 (`security/evidence/semgrep-summary.json`). Two
  targeted annotations keep the gate meaningful rather than blanket-skipping it: the JSON
  error writers are annotated as JSON (never HTML), and the authenticated, internal-only
  actuator exposure is annotated where it is configured. The canonical seed fixture is
  excluded because its published bcrypt hash is test data, while gitleaks still scans it.

### Secret scan (T111)

- Tool: gitleaks 8.x (installed locally).
- Scope: working tree with `--no-git`, covering properties, YAML, compose, Dockerfiles, scripts,
  i18n bundles, and built web assets; `node_modules`, `target`, `dist`, `build`, `coverage`,
  Playwright output, and local `.env` files are allowlisted as non-authored content.
- Result: **0 findings** (`security/evidence/gitleaks-report.json` contains `[]`). No credential,
  token, private key, or connection string was found; nothing needed rotation.

### Static analysis (T102/T103)

`./mvnw verify` runs Checkstyle, SpotBugs with FindSecBugs, and JaCoCo in each module. The final
local run completed with **0 Checkstyle violations** and **0 SpotBugs/FindSecBugs findings**, and
all tests pass: `api-service` 723, `announcement` 27, `auth` 209. The api-service in-scope JaCoCo set
(`search/**`, `dashboard/**`) measured **99.43% instruction / 97.07% branch**; the announcement
count classes measured **100% instruction / 100% branch**; auth runs its pre-existing baseline.
Reports: `src/api/*/target/checkstyle-result.xml`, `src/api/*/target/spotbugsXml.xml`,
`src/api/*/target/site/jacoco/`. The api-service SpotBugs `onlyAnalyze` scope covers
`search/**`, `dashboard/**`, and the touched church/member/leadership wiring, so the new
enqueue calls and search-aware list method are analysed, not just the new packages.

`performance/SearchPerformanceTest` (T093) measures query-build/scope CPU time, not an
Elasticsearch round-trip; SC-003 is evidenced by the Playwright latency spec (T118).

The governed-mutation performance budget test is included in that run. It exposed the original
inline `refresh=wait_for` dispatch adding ~1 s to mutations; moving interactive dispatch to a
post-commit worker restored p95 to ~32 ms while keeping the durable outbox and the ≤2 s
discoverability target.

### Dependency audits (T110)

| Tree | Total | Critical | High | Moderate | Low |
| --- | --- | --- | --- | --- | --- |
| Web (`src/web`) | 1 | 0 | 0 | 1 | 0 |
| Mobile (`src/mobile`) | 7 | 0 | 4 | 3 | 0 |

- **Web**: the single moderate advisory is the i18next `<26.3.4` GHSA/OSV entry; the only
  available fix is a major `26.x` upgrade. The app passes only developer-authored translation
  data to i18next (no user-controlled keys), so the practical exposure is low. Accepted as a
  moderate, trusted-input risk with an owner and expiry rather than forcing an unrelated major
  upgrade in this feature.
- **Mobile**: the 4 high and 3 moderate advisories are transitive dependencies of Expo and
  React Navigation. Remediation requires a breaking Expo SDK / React Navigation major upgrade
  that is outside this feature's mobile scope. Accepted as a time-bound risk; mobile
  functionality is out of scope for this feature, but the repository-wide lint/SCA gate still
  runs.

### Web quality and coverage (T104)

`npx eslint src --max-warnings=0`, `npx tsc -b`, and `npx vitest run --coverage` all exit 0.
The final Vitest run executes **1,266 tests** and reports **99.39% statements / 97.60% branches /
99.76% functions / 99.75% lines** overall; `GlobalSearch.tsx` is at 100% on every metric. The
in-scope per-glob thresholds for `GlobalSearch.tsx`, `SearchResults.tsx`, `Churches.tsx`,
`Dashboard.tsx`, the search/dashboard hooks, and `queryInvalidation.ts` are met; legacy files
that predate the feature are listed with their measured baseline in `coverage-baseline.md`.

### E2E, accessibility, and latency (T105/T116/T118)

Executed 2026-12-02 across all four release-gate browsers, exit 0, **56 passed / 12 skipped**.
The same gate passed in CI on head `a616574` (run
[46799236676](https://github.com/mikcheal101/spec-nkst/actions/runs/46799236676), Playwright
job 33m11s, 9/9 checks green). This is a re-run after the page-envelope/lookup fix: Spring
Data's `VIA_DTO` page shape is now flattened at the web request boundary, and a newly created
church is inserted into the paginated hierarchy lookup so the parent selector no longer
depends on an in-flight page read. The functional and accessibility journeys now seed their
own searchable church and poll the search API for indexing before asserting a suggestion
listbox, so they no longer depend on demo fixtures being present in the CI database.

- `church-search-live-sync.spec.ts`: 10 passed / 3 skipped per browser on Chromium, Firefox,
  WebKit, and Edge. The three cross-principal tests stay skipped locally because no
  scoped-principal fixture is provisioned; service-layer coverage is provided by
  `CrossPrincipalScopeTest`, and the skip is covered by the time-bound exception below.
- `church-search-live-sync.accessibility.spec.ts`: 3 viewports (1920×1080, 768×1024, 375×812)
  with axe WCAG 2.1 AA, visible focus for every control, and no horizontal overflow — 0 blocking
  violations in every browser.
- `search-latency.spec.ts`: 35 measured corpus queries per browser (2 documented warm-ups
  excluded), 140/140 within the 2 s SLA with zero silent no-ops. Per-browser p95: Chromium
  446 ms suggestions / 183 ms results; Firefox 472 ms / 230 ms; WebKit 564 ms / 272 ms;
  Edge 450 ms / 196 ms. Pooled p50/p95: 443/554 ms suggestions, 168/240 ms results. Files:
  `src/web/e2e/evidence/search-latency-<browser>.json`.

### Deterministic browser pre-flight policy (T105/T116/T118)

Browser availability is a **prerequisite** of this gate, not part of it, and the prerequisite is
now made deterministic under Constitution X ("Dev/test tooling MUST degrade gracefully when
optional local binaries … are absent"; explicitly configured executable paths are honored):

- `src/web/scripts/playwright-browsers.mjs ensure` resolves the expected browser locations through
  `playwright install --dry-run` (so `PLAYWRIGHT_BROWSERS_PATH` is honored), installs only what is
  missing, reconciles OS packages with `playwright install-deps` on Linux cache hits, and launches
  every browser once.
- `… verify` repeats the launch check without installing. The CI job runs the tooling self-test,
  `ensure`, and `verify` before the stack starts and before the T105/T116/T118 spec step.
- The CI cache key is `{runner.os}-playwright-{playwright version}-{package-lock hash}` and covers
  `~/.cache/ms-playwright` on Linux. Edge is a system channel and is checked/installed separately.
- A cache hit is an optimization only: the gate still launches all four browsers. The gate remains
  Chromium + Firefox + WebKit + Edge; the pre-flight cannot pass by skipping a browser.

Render and build determinism (same gate):

- Projects set `contextOptions: { reducedMotion: 'reduce' }`; Playwright Test ignores a top-level
  `reducedMotion` key, so it must be forwarded through `contextOptions`. Reduced-motion mode also
  removes the dialog's full-screen `backdrop-filter`, because that layer drops headless WebKit to
  ~1 fps and makes Playwright's rAF stability check dominate the timing budgets.
- The create-visibility assertion starts at the accepted `POST /api/v1/churches` response rather
  than before the save click, so browser actionability time is not counted as application latency.
- `src/web/Dockerfile` uses `npm ci` with `package-lock.json`; `npm install` without the lockfile
  previously resolved `rollup@4.70.0` and failed the stack build with a registry 404.

Local entry point: `cd src/web && npm run test:e2e:release-gate` (pre-flight plus the three specs on
four browsers). The troubleshooting rows in `quickstart.md` §14 cover a failed pre-flight.

## Time-bound exceptions

| Gate | Owner | Expiry | Rationale | Remediation |
| --- | --- | --- | --- | --- |
| Wiz container/IaC | DevSecOps | 2027-01-31 | No Wiz credentials/CLI on this host. The CI job records `wiz/wiz-exception.json` and marks the gate NOT RUN when credentials are absent; when configured, it builds and scans the images and fails on policy findings. | Provide `WIZ_CLIENT_ID`/`WIZ_CLIENT_SECRET` as CI secrets and review the uploaded image/IaC reports. |
| OWASP Dependency-Check | DevSecOps | 2027-01-31 | No NVD API key is available locally or in this repository. A CI attempt without the key ran for 22 minutes and then failed with NVD HTTP 524 (`NoDataException`), so the job now records the exception instead of pretending to pass. | Add `NVD_API_KEY` as a CI secret and review `dependency-check-report.*`; the job is already blocking whenever the key is present. |
| Web i18next moderate | Web Maintainer | 2027-01-31 | Fix requires i18next major `26.x`; translation keys are developer-authored, not user input. | Plan the `26.x` upgrade and re-run `npm audit`. |
| Mobile Expo/React Navigation transitives | Mobile Maintainer | 2027-01-31 | 4 high + 3 moderate advisories are transitive; remediation requires breaking Expo/React Navigation majors and mobile is out of scope for this feature. | Schedule the Expo SDK upgrade, then re-run `npm audit` and `npm run lint`. |
| SC-007 moderated usability | Product Design Lead | 2027-01-31 | No representative non-delivery cohort or staging facilitation in this environment; fabricating results is prohibited. | Recruit ≥10 representative administrators, run protocol v1.0 unchanged, publish outcomes and pass rate. |
| Skipped cross-principal E2E legs | QA Maintainer | 2027-01-31 | The three scoped-principal legs per browser require `SCOPED_ADMIN_USERNAME`/`SCOPED_ADMIN_PASSWORD`, which are not provisioned in this environment. `CrossPrincipalScopeTest` covers own-scope-only, multi-page scoping, and fail-closed behavior with two principals. | Provision a scoped `CHURCH:VIEW` administrator fixture in CI/staging, remove the conditional `test.skip`, and re-run the four-browser gate. |

## CI remediation mapping

| Gate | CI job (`security.yml`) |
| --- | --- |
| Semgrep | `sast-semgrep` |
| Secret scan | `secret-scan` |
| SCA (npm + OWASP DC) | `sca-dependencies` |
| Wiz | `wiz` |
| Checkstyle/SpotBugs/FindSecBugs/JaCoCo | `backend-verify` |
| Web ESLint/types/coverage + mobile lint | `frontend-quality` |
| Playwright search/a11y/latency | `e2e` |
| Evidence-document presence (not freshness) | `evidence-docs` |

The workflow fails the job on CRITICAL/HIGH findings, failing tests, static-analysis violations,
or coverage below the configured thresholds unless a time-bound acceptance is committed.
