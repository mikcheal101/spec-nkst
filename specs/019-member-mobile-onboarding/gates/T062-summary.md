# T062 — Zero-Unaccepted-Findings Gate Evidence (SC-013)

- Feature: 019-member-mobile-onboarding
- Task: T062 (Phase 6)
- Date (UTC): 2026-12-07
- Branch: `019-member-mobile-onboarding`
- Owner scope: this file only (`specs/019-member-mobile-onboarding/gates/T062-summary.md`).
  No `src/main`, `src/mobile`, test, or `tasks.md` edits were made for this gate run.
- Local toolchain notes: Node v20.19.5 / npm 11.19.1 (CI pins Node 26.14.0);
  Temurin JDK 25.0.5.1+2 (matches CI `JAVA_VERSION`); Semgrep via the exact CI
  image `semgrep/semgrep:1.187.0`; gitleaks 8.30.1 (matches CI 8.30.1).

## Verdicts

| # | Gate | Command / source | Result |
|---|------|------------------|--------|
| 1 | Mobile ESLint | `npm run lint` (`eslint . --max-warnings=0`) in `src/mobile/` | **PASS** — exit 0, no warnings/errors |
| 2 | Mobile types | `npx tsc --noEmit` in `src/mobile/` | **PASS** — exit 0, no output |
| 3 | Backend Checkstyle (auth) | `./mvnw -o checkstyle:check spotbugs:check` in `src/api/auth` | **PASS** — `You have 0 Checkstyle violations`, `BUILD SUCCESS` |
| 4 | Backend SpotBugs (auth) | same run | **PASS** — `BugInstance size is 0`, `Error size is 0`, `No errors/warnings found` |
| 5 | Backend Checkstyle (api-service) | `./mvnw -o checkstyle:check spotbugs:check` in `src/api/api-service` | **PASS** — `You have 0 Checkstyle violations`, `BUILD SUCCESS` |
| 6 | Backend SpotBugs (api-service) | same run | **PASS** — `BugInstance size is 0`, `Error size is 0`, `No errors/warnings found` |
| 7 | Semgrep SAST (tracked files) | CI-equivalent docker scan over `src/api/auth/src/main`, `src/api/api-service/src/main`, `src/mobile/src` | **PASS** — 456 files, 202 rules, `Findings: 0 (0 blocking)` |
| 8 | Semgrep SAST (019-new untracked files) | Same image/configs, 35 untracked-in-scope paths passed explicitly (38 targets resolved: 19 java + 17 ts + multilang) | **PASS** — 173 rules, `Findings: 0 (0 blocking)`, exit 0 |
| 9 | SCA — mobile `npm audit` | `npm audit --audit-level=high` in `src/mobile/` (same threshold as CI) | **PASS** — 0 high / 0 critical (34 moderate, below gate threshold) |
| 10 | SCA — OWASP Dependency-Check (API) | Requires `NVD_API_KEY` | **DEFERRED-TO-CI** — key unset locally; CI records a NOT_RUN time-bound exception (owner DevSecOps, expiry 2027-01-31) when the key is absent |
| 11 | Secret scan (gitleaks) | `gitleaks detect --no-git --redact --source . --config .gitleaks.toml` (repo root, same flags as CI) | **FAIL repo-wide, PASS in 019 scope** — 31 findings, ALL pre-existing `specs/016-java25-node26-upgrade/backend-verification/*.log` `generic-api-key` hits (Spring per-JVM dev passwords in old build logs); **0 hits** in `src/api*`, `src/mobile*`, or `specs/019-*`. See §Gitleaks detail |
| 12 | CI Wiz job (`.github/workflows/security.yml`, job `wiz`) | Static read of workflow file | **DEFERRED-TO-CI** — cannot run Wiz locally (needs `WIZ_CLIENT_ID`/`WIZ_CLIENT_SECRET`); job confirmed present and well-formed; CI records a NOT_RUN exception file when creds are absent |

## Raw output excerpts

### 1–2. Mobile lint + types

```text
> church-management-mobile@1.0.0 lint
> eslint . --max-warnings=0
(node:7037) [MODULE_TYPELESS_PACKAGE_JSON] Warning: Module type of file:///.../src/mobile/eslint.config.js?mtime=... is not specified ...
---LINT_EXIT:0
```

```text
---TSC_EXIT:0        (npx tsc --noEmit produced no output)
```

### 3–4. `src/api/auth` — `./mvnw -o checkstyle:check spotbugs:check`

```text
[INFO] --- checkstyle:3.6.0:check (default-cli) @ church ---
[INFO] Starting audit...
Audit done.
[INFO] You have 0 Checkstyle violations.
[INFO] --- spotbugs:4.9.8.5:check (default-cli) @ church ---
[INFO] BugInstance size is 0
[INFO] Error size is 0
[INFO] No errors/warnings found
[INFO] BUILD SUCCESS
[INFO] Total time:  30.687 s
```

### 5–6. `src/api/api-service` — `./mvnw -o checkstyle:check spotbugs:check`

```text
[INFO] --- checkstyle:3.6.0:check (default-cli) @ church ---
[INFO] Starting audit...
Audit done.
[INFO] You have 0 Checkstyle violations.
[INFO] --- spotbugs:4.9.8.5:check (default-cli) @ church ---
[INFO] BugInstance size is 0
[INFO] Error size is 0
[INFO] No errors/warnings found
[INFO] BUILD SUCCESS
[INFO] Total time:  38.225 s
```

(Note: `announcement/` module was not run locally — T062 names `auth` and
`api-service`; full three-module `verify` runs in CI `backend-verify`.)

### 7–8. Semgrep (CI-equivalent configs)

Run A (in-scope source trees):

```text
Scanning 456 files tracked by git with 598 Code rules:
  Language      Rules   Files          Origin      Rules
  <multilang>      41     456          Community     598
  java             60     376
  ts               74      26
  yaml             24       2
  json              3       2
✅ Scan completed successfully.
 • Findings: 0 (0 blocking)
 • Rules run: 202
 • Targets scanned: 456
 • Parsed lines: ~100.0%
Ran 202 rules on 456 files: 0 findings.
```

Run B (35 untracked 019-new paths passed explicitly — the first run's CLI
reported a git-tracked-only file set, so new files got a dedicated pass):

```text
 • Findings: 0 (0 blocking)
 • Rules run: 173
 • Targets scanned: 38
 • Parsed lines: ~100.0%
Ran 173 rules on 38 files: 0 findings.
EXIT:0
```

Configs used (identical to CI `sast-semgrep`): `p/owasp-top-ten`,
`p/secrets`, `p/java`, `p/typescript`, `p/react`, excluding
`src/api/auth/src/main/resources/seed/canonical-baseline.json`, with `--error`.

### 9. Mobile SCA

`npm audit --audit-level=high --json`: 34 vulnerabilities, all `moderate`
severity; metadata `high: 0, critical: 0` → exit 0 at the CI threshold.
(Consistent with the CI-noted time-bound acceptance for Expo/React-Navigation
transitives, owner Mobile Maintainer, expiry 2027-01-31.)

### 11. Gitleaks detail

- Report: 31 findings, rule `generic-api-key` throughout.
- File distribution: 28 ×
  `specs/016-java25-node26-upgrade/backend-verification/api-service-build.log`,
  3 × `.../announcement-build.log`. All are `... generated security password: ...`
  lines (Spring's random per-JVM development password in archived build logs).
- Zero findings in `src/api/**`, `src/mobile/**`, or `specs/019-**`
  (programmatically verified from the JSON report).
- `.gitleaks.toml` allowlists `specs/007-*/artifacts/test-runs/` but has **no**
  entry for the `specs/016-*` logs, so the repo-wide command exits 1.
- Relation to T070: `tasks.md` marks T070 [X] as dispositioning the
  `approve-intent-001` dummy plus these 31 hits, but no `approve-intent-001`
  string exists anywhere in the repo and no 016-log allowlist/acceptance entry
  exists in `.gitleaks.toml`. **Fix/allowlist is out of scope for T062**
  (record-only); closing the repo-wide exit-1 requires a follow-up
  allowlist-or-cleanup change with owner sign-off.

### 12. Wiz job confirmation (`.github/workflows/security.yml`)

- Job `wiz` (`Wiz container and IaC scan (T115)`) is present (lines 226–257):
  builds `api-service`, `announcement`, `web` images, runs `wizcli docker scan`
  + `iac scan`, uploads `wiz/` artifacts (30-day retention).
- Not runnable locally (no Wiz credentials on this machine); when
  `WIZ_CLIENT_ID`/`WIZ_CLIENT_SECRET` are absent CI writes
  `wiz/wiz-exception.json` (`NOT_RUN`) and passes with a warning instead of
  failing. No IaC files for 019 were added (scope is app code + specs), so
  there is nothing new for the IaC scan to flag from this feature.

## Follow-ups required (NOT fixed here — separate tasks)

1. Gitleaks repo-wide exit 1 from the 31 pre-existing `016-*` log hits —
   needs allowlist entry or log cleanup + acceptance record (revisits T070's
   [X] claim).
2. CI-side confirmation: Wiz scan, OWASP Dependency-Check, and full
   three-module `backend-verify` on the PR run.
