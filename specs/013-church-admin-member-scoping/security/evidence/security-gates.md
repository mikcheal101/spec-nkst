# Security & Evidence Gates — `013-church-admin-member-scoping`

**Feature**: `013-church-admin-member-scoping` | **Tasks**: T084, T110–T116
**Last updated**: 2026-12-04
**CI source of truth**: `.github/workflows/security.yml`
**Environment**: macOS (darwin), branch `013-church-admin-member-scoping` (no push performed)

One row per release gate. A gate is **PASS** only when it ran in this environment and its artifact is
present. Anything not runnable here is recorded as a time-bound exception with an owner, rationale,
expiry, and remediation — never as a silent pass. The CI workflow runs the same gates on every pull
request and protected-branch push; because this branch has not been pushed, the local equivalents
below are the evidence for this change set.

## Gate results

| Gate | Status | Command / scope | Artifact | Exception owner + expiry |
| --- | --- | --- | --- | --- |
| Semgrep SAST | **PASS locally (0 findings)** | `semgrep scan --config=p/owasp-top-ten --config=p/secrets --config=p/java --config=p/typescript --config=p/react --exclude=src/api/auth/src/main/resources/seed/canonical-baseline.json --error src/api src/web src/mobile` in `semgrep/semgrep:1.187.0`; 216 rules, 725 tracked files | `security/evidence/semgrep.sarif` | — |
| Secret scan | **PASS (0 findings)** | `gitleaks detect --no-git --redact --source . --config .gitleaks.toml` | `security/evidence/gitleaks-report.json` (`[]`) | — |
| SCA — web `npm audit` | **PASS with accepted moderate** | `cd src/web && npm audit --audit-level=high --json` | `security/evidence/dependency-audit-web.json` | Web Maintainer — 2027-01-31 |
| SCA — mobile `npm audit` | **PASS with accepted high/moderate** | `cd src/mobile && npm audit --audit-level=high --json` | `security/evidence/dependency-audit-mobile.json` | Mobile Maintainer — 2027-01-31 |
| SCA — OWASP Dependency-Check (Java) | **NOT RUN locally — time-bound exception (no NVD key)** | `./mvnw org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7` in `api-service`, `announcement`, `auth`; CI records `dependency-check-exception.json` when `NVD_API_KEY` is absent and blocks on CVSS ≥ 7 when configured | CI `dependency-check-report.*` | DevSecOps — 2027-01-31 |
| Wiz container + IaC scan | **NOT RUN locally — CI gate wired** | CI job `wiz` builds the api-service, announcement, and web images and runs `wizcli docker scan` / `wizcli iac scan` | CI `wiz/*.json` | DevSecOps — 2027-01-31 |
| Checkstyle | **PASS** | `./mvnw verify` in `api-service` and `auth` | `src/api/*/target/checkstyle-result.xml` | — |
| SpotBugs + FindSecBugs | **PASS** | `./mvnw verify` in `api-service` and `auth` | `src/api/*/target/spotbugsXml.xml` | — |
| Backend coverage (JaCoCo) | **PASS** | `./mvnw verify`; touched-class baseline in `coverage-baseline.md` | `src/api/*/target/site/jacoco/` | Pre-existing legacy exclusions — API Maintainer, 2027-01-31 |
| Web ESLint + TypeScript | **PASS** | `cd src/web && npm run lint && npm run build` | — | — |
| Web coverage (Vitest) | **PASS** | `cd src/web && npx vitest run --coverage` | `src/web/coverage/` | Legacy files excluded with measured baseline in `coverage-baseline.md` |
| Live cross-stack E2E | **PASS** | `docker compose up -d --build`, then the live 013 script plus the `009`/`010`/`011` Playwright journeys | `live-evidence.json`, `quickstart-evidence.md` §4 | — |
| SC-012 security review | **PASS** | Threat-model walkthrough against the negative tests | `threat-model.md`, `quickstart-evidence.md` §5 | — |

## What passed locally

### Semgrep SAST (T116)

- Ran 2026-12-04 in the pinned `semgrep/semgrep:1.187.0` image with the same rule packs and
  exclusion as CI.
- **0 findings / 0 blocking** across 216 rules and 725 tracked files (370 Java, 211 TypeScript, 23
  JSON, 12 JavaScript, 4 YAML, 4 Dockerfile, 5 HTML, 3 shell).
- Ten in-source suppressed matches remain in the SARIF for review: the JSON error writers are
  annotated as JSON (never HTML), and the authenticated internal metrics/actuator exposure is
  annotated where configured. Suppressions do not hide unsuppressed findings.
- Two parser warnings were reported on `Members.dialog.test.tsx` and `Members.outcomes.test.tsx`
  (test-only TSX fixtures); neither file produced a finding and both parse under `tsc -b`.
- Artifact: `security/evidence/semgrep.sarif`.

### Secret scan (T116)

- gitleaks 8.x scanned 8.76 MB of the working tree with `--no-git` and the repository
  `.gitleaks.toml`.
- **0 leaks found**; `security/evidence/gitleaks-report.json` contains `[]`. Nothing to rotate.

### Dependency audits (T116)

| Tree | Total | Critical | High | Moderate | Low |
| --- | --- | --- | --- | --- | --- |
| Web (`src/web`) | 1 | 0 | 0 | 1 | 0 |
| Mobile (`src/mobile`) | 9 | 0 | 5 | 4 | 0 |

- **Web**: the single moderate advisory is the i18next `<26.3.4` entry; the only fix is a major
  `26.x` upgrade. Translation keys are developer-authored, not user-controlled. Accepted as a
  moderate trusted-input risk (owner: Web Maintainer, expiry 2027-01-31).
- **Mobile**: five high and four moderate advisories are transitive Expo/React Navigation
  dependencies (`@react-navigation/core`, `@react-navigation/native`, `query-string`,
  `decode-uri-component`, `ws`). Remediation needs breaking Expo/React Navigation majors and mobile
  is outside this feature's scope. Accepted as a time-bound risk (owner: Mobile Maintainer, expiry
  2027-01-31); the repository-wide SCA gate still runs.

### Static analysis and coverage

`./mvnw -q verify` runs Checkstyle, SpotBugs with FindSecBugs, the layered test suites, and the
JaCoCo `check` rule in both touched modules. Results for this change set are recorded in
`quickstart-evidence.md` §1.1.

### Live cross-stack evidence (T110)

The compose stack was started with `docker compose up -d --build` and exercised on
`http://127.0.0.1:3000` with real auth (`:81`) and api-service (`:82`) ports. The live script
`src/web/scripts/verify-013-live.mjs` seeded a disjoint hierarchy through public APIs, created a real
scoped `CHURCH_ADMIN` with a rotated credential, and asserted **44/44 checks** covering scoped
list/search, 404 parity, the deprecated route, the read-only directory, deacon scope and provenance,
the selector, out-of-scope create, self-target, dashboard, scope change, and the no-scope state.
Artifact: `live-evidence.json`. The `009`/`010`/`011` regression journeys were re-run against the same
stack; results are in `quickstart-evidence.md` §4.

## Time-bound exceptions

| Gate | Owner | Expiry | Rationale | Remediation |
| --- | --- | --- | --- | --- |
| Wiz container/IaC | DevSecOps | 2027-01-31 | No `wizcli`, `WIZ_CLIENT_ID`, or `WIZ_CLIENT_SECRET` on this host. CI records `wiz-exception.json` and marks the gate NOT RUN when credentials are absent; configured scans are blocking. | Provide Wiz credentials as CI secrets and review the uploaded image/IaC reports. |
| OWASP Dependency-Check | DevSecOps | 2027-01-31 | No `NVD_API_KEY` locally. CI records `dependency-check-exception.json` and skips when the key is absent; the job is blocking whenever it is configured. | Add `NVD_API_KEY` as a CI secret and review `dependency-check-report.*`. |
| Web i18next moderate | Web Maintainer | 2027-01-31 | Fix requires i18next major `26.x`; keys are developer-authored, not user input. | Plan the `26.x` upgrade and re-run `npm audit`. |
| Mobile Expo/React Navigation transitives | Mobile Maintainer | 2027-01-31 | Five high and four moderate advisories are transitive; remediation requires breaking Expo/React Navigation majors. | Schedule the Expo SDK upgrade, then re-run `npm audit` and mobile lint. |

## CI remediation mapping

| Gate | CI job (`security.yml`) |
| --- | --- |
| Semgrep | `sast-semgrep` |
| Secret scan | `secret-scan` |
| SCA (npm + OWASP DC) | `sca-dependencies` |
| Wiz | `wiz` |
| Checkstyle/SpotBugs/FindSecBugs/JaCoCo | `backend-verify` |
| Web ESLint/types/coverage | `frontend-quality` |
| Playwright live/a11y/latency | `e2e` |

The workflow fails the job on CRITICAL/HIGH findings, failing tests, static-analysis violations, or
coverage below the configured thresholds unless a time-bound acceptance with an owner, rationale, and
expiry is committed under `specs/*/security/`.
