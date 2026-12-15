# T051 — Security scans evidence: member verification review (026)

**Scope**: all 026 touchpoints — modified tracked files
(`MemberVerificationController.java`, `MemberVerificationService.java`,
`MemberVerificationStatus.java`, `MemberVerificationStatusRepository.java`,
`GlobalExceptionHandler.java`, `db.changelog-master.xml`,
`CovPushMemberApiBranchTest.java`, `src/web/eslint.config.js`) plus 30 new
untracked files (review idempotency support + exceptions, `021-*.xml`
changelog, 16 `Verification*` backend tests, `MemberVerificationServiceTest`,
`MemberVerificationStatus.{tsx,test.tsx}`, `member-verification-review.spec.ts`,
`MemberRestrictedNotice.tsx`, `VerificationReview{Queue,Guards,Dialogs}.tsx` +
tests, `scripts/seed-verification-review.sh`).
**Requirement**: T051 (Semgrep + SCA + secret scans; CRITICAL/HIGH block
unless risk-accepted).
**Date**: 2026-12-15 (UTC). **Personas**: red-team + defensive.
**Decision-maker**: Hirekaan Micheal Hemen (disposition of observations below).
**Environment**: macOS Intel (darwin x86_64); native `semgrep` binary has no
Intel build on this host, so both SAST runs used the pinned CI image
`semgrep/semgrep:1.187.0` via Docker (same image + rule packs as
`.github/workflows/security.yml` `sast-semgrep`).

## 1. Gate results

| Gate | Status | Command / scope |
| --- | --- | --- |
| Semgrep SAST (tracked tree) | **PASS — 0 findings** | `docker run --rm -v "$PWD:/src" -w /src semgrep/semgrep:1.187.0 semgrep scan --config=p/owasp-top-ten --config=p/secrets --config=p/java --config=p/typescript --config=p/react --exclude=src/api/auth/src/main/resources/seed/canonical-baseline.json --error src/api src/web src/mobile` → 218 rules, 1343 targets, 0 findings, exit 0 |
| Semgrep SAST (30 new untracked 026 files, explicit paths) | **PASS — 0 findings** | Same image/configs, explicit 30-file target list (controller-adjacent support, changelog XML, backend tests, web/mobile surfaces, e2e spec, seed script) → 174 rules, 30 targets, ~100% parsed, 0 findings, exit 0 |
| Secret scan (gitleaks 8.30.1) | **PASS in scope — 0 leaks in 026 files** (5 out-of-scope false positives, see §3) | `gitleaks detect --no-git --redact --source . --config .gitleaks.toml` → 447.48 MB scanned |
| SCA — web `npm audit` | **PASS — 0 vulnerabilities** | `cd src/web && npm audit --audit-level=high` → exit 0, `{info:0, low:0, moderate:0, high:0, critical:0}` |
| SCA — mobile `npm audit` | **PASS — 0 high/critical** (34 moderate dev-toolchain transitives, accepted, see §4) | `cd src/mobile && npm audit --audit-level=high` → exit 0, 0 high / 0 critical / 34 moderate |
| SCA — OWASP Dependency-Check (Java) | **NOT RUN — time-bound exception** | No `NVD_API_KEY` on this host; CI records `dependency-check-exception.json` and blocks on CVSS ≥ 7 when configured. Owner: DevSecOps, expiry 2027-01-31 |
| Wiz container + IaC | **NOT RUN — CI gate wired** | No `WIZ_CLIENT_ID`/`WIZ_CLIENT_SECRET` on this host; CI `wiz` job scans images/IaC when configured. Owner: DevSecOps, expiry 2027-01-31 |

No CRITICAL or HIGH finding in any executed gate. Nothing is blocked by this
evidence; the two NOT RUN gates and the moderate-only mobile notes are
time-bound exceptions with owners and expiries, not silent passes.

Note on artifacts: `--sarif --output /tmp/*.sarif` inside the container wrote
to the container's ephemeral `/tmp` (only `$PWD` is bind-mounted), so no SARIF
file was persisted. The recorded evidence is the command line, the
`--error` exit code (0 in both runs), and the printed summaries (0 findings).
Re-running the commands above reproduces the result.

## 2. Semgrep detail

- Full-tree run mirrors CI exactly (rule packs `p/owasp-top-ten`,
  `p/secrets`, `p/java`, `p/typescript`, `p/react`, same
  `canonical-baseline.json` exclusion): **218 rules / 1343 files / 0 findings**.
  Parse rate ~99.9%; skips were 1 `--exclude`, 2 files > 1 MB, 622
  `.semgrepignore` matches (build output, vendored trees).
- The full-tree run is limited to git-tracked files, which excludes the 30 new
  026 files, so a second run targeted exactly those 30 explicit paths:
  **174 rules / 30 files / 0 findings / ~100% parsed**. This closes the
  coverage gap for the new queue endpoints, revoke path, idempotency store,
  changelog, tests, web/mobile surfaces, and the seed script.
- Modified tracked 026 files (controller, service, exception handler) were
  inside the full-tree run: 0 findings.

## 3. Secret scan detail

- gitleaks 8.30.1, `--no-git --redact` with the repo `.gitleaks.toml`,
  447.48 MB scanned, 5 reported matches — **all outside 026 scope, all
  assessed as false positives in gitignored local files** (untracked, not part
  of this change set; absent from a fresh CI checkout, so CI is unaffected):
  - 2× `square-access-token` in
    `src/mobile/artifacts/ios.sim.debug.2026-12-08*/device.log:355,378` —
    matched text is a simulator UUID (`uuid: 4EC1371B-…`), not a credential.
  - 3× `generic-api-key` in `src/mobile/ios/Pods/*/…xcframework/_CodeSignature/CodeResources`
    (`React-Core-prebuilt`, `ReactNativeDependencies`) — vendored Apple code-
    signature hashes, not keys.
- **0 matches in any 026 feature file** (backend, web, mobile, changelog,
  seed script, specs). No rotation required. No allowlist change made (out of
  scope for T051); the findings above are recorded, not suppressed.

## 4. SCA detail

| Tree | Total | Critical | High | Moderate | Low |
| --- | --- | --- | --- | --- | --- |
| Web (`src/web`) | 0 | 0 | 0 | 0 | 0 |
| Mobile (`src/mobile`) | 34 | 0 | 0 | 34 | 0 |

- **Web**: clean at `--audit-level=high` (exit 0, zero advisories at any level).
- **Mobile**: 34 moderate-only advisories, all dev/test toolchain transitives
  (`jest`/`@jest/*`, `babel-jest`, `babel-plugin-istanbul`, `expo` ←
  `@expo/fingerprint` ← `minimatch`, `glob`, `rimraf` ← `mv`, `stream-json`,
  `terser` sourcemap, `test-exclude`, `detox`, `jest-expo`, `react-native`
  preset chains). No production-path high/critical. Remediation needs upstream
  toolchain majors; accepted as a time-bound moderate risk (owner: Mobile
  Maintainer, expiry 2027-01-31). The 026 mobile surface
  (`MemberVerificationStatus.tsx`) adds no dependency.
- **Java**: not runnable here without `NVD_API_KEY` (see §1 exception). No new
  backend dependency is introduced by 026 (no `pom.xml` change in scope).

## 5. Manual red-team + defensive review (026 files read in full)

- **AuthZ / scope** (`MemberVerificationController` queue, single-read,
  revoke): church scope comes from the server-side principal
  (`securityUtils.hasChurchScope`) before any data access; cross-church reads
  return 404-shaped `ResourceNotFoundException` (no existence leak); denied
  scope returns fixed-vocabulary `AUTHZ_FORBIDDEN` without echoing the path.
  Self-decision, cross-church, and gated transitions fail closed with no state
  change. Revoke is admin-only (clerk → 403, zero state change), requires
  `Idempotency-Key`, a 10–500-char reason, optimistic `version` (stale → 409),
  and `verified`-only status (else 422).
- **Injection**: every `JdbcTemplate` call is parameterized (`?` bindings);
  DDL retry strings are static. Queue filters are allowlist/coercion-checked
  (`state` allowlist, ISO datetimes, page ≥ 1, 1 ≤ size ≤ 100). Web builds URLs
  with `encodeURIComponent`/`URLSearchParams`; React/JSX auto-escapes member
  names/reasons (no `dangerouslySetInnerHTML`, no `eval`). No dynamic SQL,
  no string-concatenated queries in 026 code.
- **Secrets handling**: seed script takes `SEED_ADMIN_PASSWORD`/`DB_PASSWORD`
  from env or local files only (never a fixed default), passes the DB password
  via `MYSQL_PWD` env (not argv), writes credentials to a `chmod 600`
  gitignored file marked "do not commit". E2e spec reads credentials from that
  file; no hardcoded secret found in any 026 file.
- **Audit/PII**: queue-view and revoke audit logs carry actor/roles/church/
  submission/correlation only — no tokens, passwords, or profile PII.
  `GlobalExceptionHandler` additions (T021/T023) use fixed vocabulary; parser
  detail stays in server-side warn logs.
- **Observations (non-blocking, no CRITICAL/HIGH)**:
  1. *(Medium hardening, owner: API Maintainer)* `isRevokeAdmin()` matches
     `authority.contains("ADMIN") || contains("PASTOR")` on the uppercased
     authority string — a hypothetical `*_ADMIN_VIEWER`-style read-only grant
     would over-grant revoke. Recommend exact-match against the canonical
     role set.
  2. *(Low, E2E-only)* `seed-verification-review.sh` interpolates
     server-returned numeric IDs into `mysql -e` without a numeric assert;
     acceptable for a local E2E helper (IDs originate from the API just
     created them), but a `^[0-9]+$` guard would remove the class entirely.
  3. *(Low)* `jsonEscape` in the queue-audit detail builder escapes
     backslash/quote but not control characters; the value lands in a
     `reason_text` column, not in executed output — defense-in-depth only.
  4. *(Adjacent, pre-existing, out of 026 scope)*
     `GlobalExceptionHandler.handleIllegalArgument` echoes `ex.getMessage()`
     to the client; 026 handlers do not follow this pattern. Flagged for the
     owning team, not changed here.

## 6. Threat notes (squad sign-off)

- Red-team: IDOR/privilege-escalation paths (cross-church read, clerk revoke,
  unauthenticated resubmit, version-replay, key-reuse) are covered by
  `VerificationReviewSecurityIT`, `VerificationReviewIsolationIT`,
  `VerificationReviewConflictIT`, and `VerificationRevocationIT`; error
  vocabulary gives no oracle beyond what the caller already knows.
- Defensive: parameterized persistence, unique idempotency-key constraint
  (`uq_member_verification_review_key`, first-writer-wins), additive-only
  reversible migration (`021-*.xml` with preconditions + rollbacks), and
  mode-600 credential handling satisfy the 026 security posture.
- Gate verdict: **PASS with recorded time-bound exceptions**; no
  CRITICAL/HIGH open. Final merge decision rests with Hirekaan Micheal Hemen.
