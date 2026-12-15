# Convergence Evidence F3 (T071) + F4 (T072)

Branch: `025-portal-ux-leadership-fixes`. Date (UTC): 2026-12-14.
Language: ASD-STE100. Short sentences. Active voice.
Scope: close F3 (Dependency-Check NOT RUN) and F4 (single-browser Playwright) with commands plus verdicts.

## F3 — OWASP Dependency-Check (T071)

### Configuration check

- Plugin exists in all three modules. Artifact: `org.owasp:dependency-check-maven:12.1.3`.
- Config sets `failBuildOnCVSS` to 7. Suppression file points at `specs/010-church-search-live-sync/security/dependency-check-suppressions.xml`.
- Files: `src/api/api-service/pom.xml` (line 400), `src/api/auth/pom.xml` (line 347), `src/api/announcement/pom.xml` (line 323).
- Environment holds no `NVD_API_KEY`. No prior report exists under `src/api/*/target/`. No cached NVD mirror exists.

### Live run attempt

Command from `src/api/api-service/`:

```bash
./mvnw -B org.owasp:dependency-check-maven:12.1.3:check -DfailBuildOnCVSS=7
```

Result: BUILD FAILURE after 2 minutes 58 seconds. Exit code: 1.
Failure chain (exact):

- `NvdApiException: NVD Returned Status Code: 524`.
- `UpdateException: Error updating the NVD Data`.
- `NoDataException: No documents exist`.
- `Unable to continue dependency-check analysis.`

The run reached the CISA KEV feed update and the database defrag. It failed only on the NVD CVE data update.
No vulnerability findings were produced. No CRITICAL or HIGH verdict is possible from this run.
Blocker: the NVD API 2.0 update cannot complete without a key, and no local NVD mirror exists.
Verdict: NOT RUN. Blocker recorded exactly. Time spent stays inside the 10-minute budget.

### Remediation command for CI (key exists there)

CI exports `NVD_API_KEY` from secrets. CI runs this per module:

```bash
for module in api-service announcement auth; do
  (cd "src/api/$module" && ./mvnw -B org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7)
done
```

Gate rule: exit code must be 0. Any CRITICAL or HIGH finding (CVSS >= 7) blocks the merge.
Run Dependency-Check in CI before merge. F3 stays open until CI attaches a Dependency-Check report.

### Risk-acceptance note (DRAFT ONLY — not approved)

- Owner: Hirekaan Micheal Hemen.
- Status: DRAFT. No approval is claimed.
- Rationale: 025-scope commits touch zero dependency manifests (`git diff 4592f689..HEAD` shows no `package.json`, `package-lock.json`, or `pom.xml` change); `npm audit` in `src/web` reports 0 vulnerabilities; Semgrep reports 0 findings.
- Risk: unpatched transitive CVEs in Maven modules stay invisible until CI runs Dependency-Check. Residual risk stays low because manifests did not change.
- Expiry: 2026-12-21 (7 days).
- Remediation: run the CI command above before merge. Record the report under `src/api/*/target/dependency-check-report.json`.

## F4 — Playwright browsers (T072)

### Installed browsers

`npx playwright install --dry-run` from `src/web/` lists: chromium-1223, chromium_headless_shell-1223, firefox-1522, webkit-2287. All four directories exist under `~/Library/Caches/ms-playwright/`.
Microsoft Edge is installed at `/Applications/Microsoft Edge.app`. Playwright drives it through `channel: 'msedge'`.
Native Safari has no Playwright project. It was not tested.

### Live runs

Mocked specs ran against a local Vite dev server on unique high port 3151. Command form:

```bash
npx vite --port 3151 --strictPort --host 127.0.0.1   # started for the runs, stopped afterward
PLAYWRIGHT_BASE_URL=http://127.0.0.1:3151 npx playwright test <specs> --project=<browser>
```

| Spec | Tests | Firefox | WebKit | Edge |
| --- | ---: | --- | --- | --- |
| `portal-ux-profile-access.spec.ts` | 3 | 3 pass | 3 pass | 3 pass |
| `portal-ux-member-contact.spec.ts` | 3 | 3 pass | 3 pass | 3 pass |
| `portal-ux-temp-password.spec.ts` | 3 | 3 pass | 3 pass | 3 pass |
| `portal-ux-leadership.spec.ts` | 3 | 3 pass | 3 pass | 3 pass |
| `portal-ux-layout-polish.spec.ts` | 8 | 8 pass | 8 pass | 8 pass |
| **Mocked total** | **20** | **20 pass** | **20 pass** | **20 pass** |

Combined broader run: 60 passed (20 tests × 3 browsers) in 3.1 minutes. Zero failures. Zero flakes.
Chromium results stand from prior evidence (`quickstart-results.md`, `coverage.md`): 25 of 25 across six specs.
The shared docker stack stayed up. No teardown ran. The Vite server stopped after the runs.

### Remaining limits

- `portal-ux-manage-users.spec.ts` (live stack, fixture-mutating) ran on Chromium only. It was not repeated on Firefox, WebKit, or Edge. CI runs the release-gate set on all four projects.
- Native Safari was not tested. The WebKit project is the proxy.
- Viewport matrix beyond in-spec widths belongs to CI and story evidence.

### Verdicts

- F3: NOT RUN with exact blocker. CI remediation command recorded. Risk-acceptance note drafted only.
- F4: CLOSED for mocked specs on Firefox, WebKit, and Edge (20 of 20 each, plus 3 of 3 each on the smallest spec counted inside that total). Live-stack multi-browser and native Safari remain CI-owned limits.
