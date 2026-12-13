# Scan summary - branch 023-portal-ux-layout-fixes

Date: 2026-12-13. Scope: T053 evidence for this branch.

## Commands run

- `docker run --rm -v "$PWD:/src" -w /src semgrep/semgrep:1.187.0 semgrep scan --config=p/owasp-top-ten --config=p/secrets --config=p/java --config=p/typescript --config=p/react --exclude=src/api/auth/src/main/resources/seed/canonical-baseline.json --sarif --output specs/023-portal-ux-layout-fixes/scans/semgrep.sarif --error src/api src/web src/mobile`
- `gitleaks detect --no-git --redact --source . --config .gitleaks.toml --report-format json --report-path specs/023-portal-ux-layout-fixes/scans/gitleaks-report.json --exit-code 1`
- `npm audit --audit-level=high --json` in `src/web`

## Reports

- `specs/023-portal-ux-layout-fixes/scans/semgrep.sarif`
- `specs/023-portal-ux-layout-fixes/scans/gitleaks-report.json`
- `specs/023-portal-ux-layout-fixes/scans/dependency-audit-web.json`
- `specs/023-portal-ux-layout-fixes/scans/dependency-check-exception.json`

## Results

- Semgrep: 218 rules on 1236 files. Blocking findings: 0. Exit status: pass.
- SARIF holds 13 information notes. All 13 are in pre-existing security filters and `application.properties` files. None overlap the 7 `src/api` files that this branch changes. Severity: information only, not blocking.
- `npm audit` for `src/web`: 0 vulnerabilities at all levels. Exit status: pass.
- Gitleaks: 5 matches. All 5 are in git-ignored paths (`src/mobile/artifacts/`, `src/mobile/ios/Pods/`). These paths are local build output, not tracked by git, and this branch does not touch them. No authored secret is present. Blocking findings in tracked files: 0.

## Scans not run

- OWASP Dependency-Check: not run. Reason: no `NVD_API_KEY` in this environment, and the Maven build is too heavy for a scoped run. `dependency-check-exception.json` records NOT_RUN. This matches the CI pattern.
- Mobile `npm audit`: not run. Reason: this branch changes no mobile files.
- Wiz container and IaC scan: not run. Reason: no Wiz credentials in this environment. CI records the same NOT_RUN exception.
- ESLint on evidence helpers: not applicable. No JavaScript helper was created.

## F2 closure

- Dependency-Check and Wiz did not run here. No secrets exist in this environment.
- Risk record: `specs/023-portal-ux-layout-fixes/scans/risk-acceptance-f2.md`.
- Owner: Hirekaan Micheal Hemen. Expiry: 2026-12-27.
- CI runs both jobs on push. CI gives the final verdict.
