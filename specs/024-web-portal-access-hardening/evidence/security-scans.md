# Security scans (T057) — Web portal access hardening

- Date (UTC): 2026-12-14T01:30:31Z
- Branch: `024-web-portal-access-hardening` (commit `fe3e6c1`, short SHA at run time)
- Scope: T057 only. No source files modified by this run; this evidence file is the only write.
- Verdict: GREEN — zero blocking findings across SAST, SCA, and secret scans.
- Repo-configured commands: taken from `.github/workflows/security.yml` (jobs `sast-semgrep`, `sca-dependencies`, `secret-scan`).

## Commands run

- SAST (CI `sast-semgrep` job, same image / ruleset / scope):
  `docker run --rm -v "$PWD:/src" -w /src semgrep/semgrep:1.187.0 semgrep scan --config=p/owasp-top-ten --config=p/secrets --config=p/java --config=p/typescript --config=p/react --exclude=src/api/auth/src/main/resources/seed/canonical-baseline.json --sarif --output <tmp>/semgrep-024.sarif --error src/api src/web src/mobile`
  (SARIF written outside the repo to keep this run evidence-only; native `semgrep` on this host cannot run — Intel macOS ships no `semgrep-core` since 1.183.0 — so the CI-pinned Docker image is the repo-configured path.)
- SCA web (CI `sca-dependencies` web step): `npm audit --audit-level=high --json` in `src/web/`
- SCA mobile (CI `sca-dependencies` mobile step): `npm audit --audit-level=high --json` in `src/mobile/`
- Secrets (CI `secret-scan` job, same config): `gitleaks detect --no-git --redact --source . --config .gitleaks.toml --report-format json --report-path <tmp>/gitleaks-024.json --exit-code 1` (gitleaks 8.30.1, matching the CI pin)

## Results

- Semgrep SAST: 218 rules on 1304 files. **Blocking findings: 0.** Exit status: pass (`Scan completed successfully. Findings: 0 (0 blocking)`).
- SARIF holds 13 informational notes (no severity level; CLI-blocking count 0): 10× `java.lang.security.audit.xss.no-direct-response-writer` in pre-existing security filters/entry points and 3× `java.spring.security.audit.spring-actuator-dangerous-endpoints-enabled` in pre-existing `application.properties`. None overlap the 40 tracked files this branch modifies — all 11 note files are untouched (`git diff --name-only` confirms zero overlap). Severity: information only, not blocking. Several carry in-source `nosemgrep` suppressions.
- `npm audit` for `src/web`: **0 vulnerabilities** at all levels. Exit status: pass.
- `npm audit` for `src/mobile`: **0 high / 0 critical** (34 moderate only). Exit status: pass (`--audit-level=high`). Non-blocking per the CI gate, which blocks on high and above; this branch changes no mobile files.
- Gitleaks: 5 matches, exit 1 from the scanner but **blocking findings in tracked files: 0**. All 5 are in git-ignored, untracked local build output, verified via `git check-ignore` (`src/mobile/.gitignore`) and `git ls-files` (zero tracked files under those paths): 2× `square-access-token` in a `src/mobile/artifacts/` simulator log, 3× `generic-api-key` in vendored `src/mobile/ios/Pods/` `.xcframework` code signatures. No authored secret is present.

## Scans not run (recorded, not silent)

- OWASP Dependency-Check: not run. Reason: no `NVD_API_KEY` in this environment, so the NVD update cannot complete; the plugin is pinned in `src/api/announcement/pom.xml`. CI records the same time-bound NOT_RUN exception (owner: DevSecOps, expiry 2027-01-31).
- Wiz container/IaC scan: not in T057 scope; not run. Reason: no `WIZ_CLIENT_ID`/`WIZ_CLIENT_SECRET` in this environment. CI records the same NOT_RUN exception.

## Summary table

| Scan | Command (cwd) | Exit | Blocking / non-blocking |
|---|---|---|---|
| Semgrep SAST | docker `semgrep/semgrep:1.187.0` scan, 5 configs (`/` repo root) | pass | Blocking: 0; non-blocking: 13 info notes in pre-existing files |
| SCA web | `npm audit --audit-level=high` (`src/web/`) | 0 | Blocking: 0 (0 vulns at all levels) |
| SCA mobile | `npm audit --audit-level=high` (`src/mobile/`) | 0 | Blocking: 0 (34 moderate only, gate blocks on high+) |
| Secrets | `gitleaks detect --no-git` (repo root, `.gitleaks.toml`) | 1 (matches found) | Blocking in tracked files: 0; non-blocking: 5 in git-ignored build output |
| Dependency-Check | `org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7` | not run | NOT_RUN — no `NVD_API_KEY` (CI time-bound exception) |
