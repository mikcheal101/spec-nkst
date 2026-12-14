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

Overall: no blocking security finding touches this branch. Two scanners record NOT RUN with reasons. No risk acceptance is required for the in-scope results.
