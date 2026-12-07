# Security scan results — 018 multi-viewport responsiveness (T044)

Branch: `018-multi-viewport-responsiveness`.
Date (UTC): 2026-12-07.
Commands follow `.github/workflows/security.yml`, with report outputs redirected to `/tmp` so no other repo file is touched.

## Commands run

- SAST: `docker run --rm -v "$PWD:/src" -w /src semgrep/semgrep:1.187.0 semgrep scan --config=p/owasp-top-ten --config=p/secrets --config=p/java --config=p/typescript --config=p/react --exclude=src/api/auth/src/main/resources/seed/canonical-baseline.json --sarif --output /tmp/semgrep-018.sarif src/api src/web src/mobile`
- SCA web: `cd src/web && npm audit --audit-level=high --json` (no `npm ci`; `node_modules` already present).
- SCA mobile: `cd src/mobile && npm audit --audit-level=high --json` (no `npm ci`; `node_modules` already present).
- Secrets: `gitleaks detect --no-git --redact --source . --config .gitleaks.toml --report-format json --report-path /tmp/gitleaks-018.json --exit-code 1` (gitleaks 8.30.1, same version as the gate).
- OWASP Dependency-Check was not run. `NVD_API_KEY` is not configured. This matches the workflow's NOT_RUN exception path.

## Results

| Scan | Result |
| --- | --- |
| Semgrep SAST | Pass. 0 findings, 0 blocking. 218 rules on 808 git-tracked files. |
| npm audit web | Pass (exit 0). 0 high, 0 critical. 1 moderate total. |
| npm audit mobile | Pass (exit 0). 0 high, 0 critical. 4 moderate total. |
| Gitleaks secret scan | Fail (exit 1). 31 `generic-api-key` hits, all in pre-existing committed logs. |
| OWASP Dependency-Check | NOT_RUN. No `NVD_API_KEY` configured. |

## CRITICAL and HIGH findings

None. No CRITICAL or HIGH finding was reported by Semgrep or either npm audit.

- Web moderate (1): `i18next` deepExtend DoS (GHSA-6jcc-5g8w-32mx), severity moderate.
- Mobile moderate (4): `minimatch` and Expo transitive advisories, all severity moderate.
- Gitleaks hits are all rule `generic-api-key` in two pre-existing files: `specs/016-java25-node26-upgrade/backend-verification/announcement-build.log` and `specs/016-java25-node26-upgrade/backend-verification/api-service-build.log`.
- No gitleaks hit is in a file changed by this branch.
- The two log files are already committed and unmodified by this branch.

## Notes

- Semgrep reported it scanned only git-tracked files. New untracked branch files were outside its target set.
- The gitleaks failure is pre-existing and unrelated to this branch.
- Raw reports live only in `/tmp` (`semgrep-018.sarif`, `dep-web-018.json`, `dep-mobile-018.json`, `gitleaks-018.json`). They were not committed.
