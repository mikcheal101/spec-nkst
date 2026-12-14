# Security Scans (T066)

Branch: `025-portal-ux-leadership-fixes`.
Scope: working-tree changes on this branch (`git status --short`, `git diff --stat`).
Date (UTC): 2026-12-14.
Style: ASD-STE100. Short sentences. Active voice.

## Scope

Changed files: 42 tracked modifications plus 17 new source files.
Touched areas: `src/web` pages, hooks, shared helpers, e2e specs; `src/api` member, pastor, auth modules; one Liquibase migration.
Untouched areas: `src/mobile` shows zero modifications.
Scanners match `.github/workflows/security.yml`: Semgrep, `npm audit` plus OWASP Dependency-Check, gitleaks.

## 1. Semgrep SAST — PASS

Command mirrors CI: `semgrep/semgrep:1.187.0` with `p/owasp-top-ten`, `p/secrets`, `p/java`, `p/typescript`, `p/react`.
Local `semgrep` binary lacks `semgrep-core` on Intel macOS. Docker image replaces it.
First run covers tracked files under `src/api` and `src/web`.
Result: 218 rules on 1179 files. Findings: 0. Exit code: 0.
Caveat: Semgrep limits the first run to git-tracked files. New branch files stay untracked.
Second run targets the 17 new files by explicit path.
Result: 173 rules on 17 files. Findings: 0. Exit code: 0.
Combined Semgrep verdict: PASS. Zero blocking findings in scope.

## 2. SCA — PARTIAL PASS

Repo SCA uses `npm audit` (web, mobile) plus OWASP Dependency-Check (Maven modules).

### 2a. `npm audit` web — PASS

Command: `npm audit --audit-level=high --json` in `src/web`.
Result: exit code 0. Vulnerabilities: 0 info, 0 low, 0 moderate, 0 high, 0 critical.
Dependencies audited: 497 (48 prod, 369 dev, 82 optional, 8 peer).
Verdict: PASS.

### 2b. `npm audit` mobile — NOT RUN

Reason: branch touches zero mobile files. Mobile audit belongs to CI.
Verdict: NOT RUN. Out of scope.

### 2c. OWASP Dependency-Check — NOT RUN

Reason: `NVD_API_KEY` is not configured in this environment. The NVD API update cannot complete.
CI records the same gap as a time-bound exception (owner: DevSecOps, expiry 2027-01-31).
No dependency files (`package.json`, `pom.xml`) change on this branch. SCA residual risk stays low.
Verdict: NOT RUN. Reason recorded plainly.

## 3. Secret scan — PASS (with out-of-scope notes)

### 3a. Gitleaks — PASS in scope

Command: `gitleaks detect --no-git --redact --source . --config .gitleaks.toml`.
Gitleaks version: 8.30.1. Scan covers the full working tree including untracked files.
Result: 5 leaks found. Zero leaks sit in branch-changed files.
The 5 findings live outside the diff:
- 2 `square-access-token` hits in a git-ignored iOS simulator log (`src/mobile/artifacts/.../device.log`).
- 3 `generic-api-key` hits in untracked vendored Pods xcframework `_CodeSignature/CodeResources` signature blobs. These read as false positives.
`git status --short -- src/mobile` shows no modifications.
Verdict: PASS for branch scope. The 5 out-of-scope hits need owner triage, not this task.

### 3b. Grep-based check on the diff — PASS

Method: case-insensitive pattern match over `git diff -U0` for key, token, private-key, and credential-assignment shapes.
Result: no hardcoded credentials. Matches resolve to test fixture strings (for example `creator-access-token`), `localStorage` key names, and code identifiers.
Verdict: PASS.

## Summary

| Scanner | Result |
| Semgrep (tracked files) | PASS, 0 findings |
| Semgrep (17 new files) | PASS, 0 findings |
| `npm audit` web | PASS, 0 vulnerabilities |
| `npm audit` mobile | NOT RUN, out of scope |
| OWASP Dependency-Check | NOT RUN, no `NVD_API_KEY` |
| Gitleaks | PASS in scope, 5 out-of-scope hits noted |
| Diff grep secret check | PASS, no hardcoded credentials |

Overall: no blocking security finding touches this branch. Two scanners record NOT RUN with reasons. Semgrep, `npm audit`, and the secret scans need no risk acceptance. OWASP Dependency-Check keeps a DRAFT-only risk acceptance (owner Hirekaan Micheal Hemen, expiry 2026-12-21); it is not approved.

## Addendum 2026-12-14 — Convergence F3 (T071) and F4 (T072)

### F3 — Dependency-Check live attempt: NOT RUN with exact blocker

A real run executed from `src/api/api-service/`: `./mvnw -B org.owasp:dependency-check-maven:12.1.3:check -DfailBuildOnCVSS=7`.
Result: BUILD FAILURE in 2m58s, exit 1. Chain: `NvdApiException: NVD Returned Status Code: 524` → `UpdateException: Error updating the NVD Data` → `NoDataException: No documents exist`.
Cause: no `NVD_API_KEY` exists in this environment and no cached NVD mirror exists. No findings were produced.
Full detail lives in `specs/025-portal-ux-leadership-fixes/evidence/convergence-f3f4.md`.
CI remediation (key exists there): loop `api-service announcement auth` with `(cd "src/api/$module" && ./mvnw -B org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7)`; exit 0 required; CVSS >= 7 blocks merge. Run it before merge.
Risk-acceptance note is DRAFT ONLY (owner Hirekaan Micheal Hemen, expiry 2026-12-21, rationale: zero 025-scope manifest changes, npm audit 0 vulns, Semgrep 0 findings). No approval is claimed.

### F4 — Playwright multi-browser: mocked specs pass on Firefox, WebKit, Edge

`portal-ux-profile-access`, `portal-ux-member-contact`, `portal-ux-temp-password`, `portal-ux-leadership` (3 tests each) plus `portal-ux-layout-polish` (8 tests) ran against Vite on port 3151.
Result: 20 of 20 pass on each of Firefox, WebKit, and Edge. Combined run: 60 passed, 0 failed.
`portal-ux-manage-users.spec.ts` (live stack) stays Chromium-only. Native Safari was not tested. CI owns both limits.
Full detail lives in `specs/025-portal-ux-leadership-fixes/evidence/convergence-f3f4.md`.
