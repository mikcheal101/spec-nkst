# SAST + SCA Notes — 020 Member Classification Tiers

**Date:** 2026-12-08. All commands below ran on branch
`020-member-classification-tiers`. Raw artifacts retained in this directory:
`semgrep.sarif` (full-repo run), `semgrep-tier-console.log` (tier-scoped rerun
with exit code).

## Semgrep SAST (T082) — RAN, gate RED

Semgrep is not installed locally, so the run used the exact CI image from
`.github/workflows/security.yml` (`sast-semgrep` job, image pinned):

```sh
docker run --rm -v "$PWD:/src" -w /src semgrep/semgrep:1.187.0 \
  semgrep scan \
  --config=p/owasp-top-ten \
  --config=p/secrets \
  --config=p/java \
  --config=p/typescript \
  --config=p/react \
  --exclude=src/api/auth/src/main/resources/seed/canonical-baseline.json \
  --sarif --output specs/020-member-classification-tiers/scans/semgrep.sarif \
  --error \
  src/api src/web src/mobile
```

- Full-repo result: 218 rules on 941 files; console summary reports
  **2 findings (2 blocking)**; SARIF retains 13 results, all at `warning`
  rule level (10 × `no-direct-response-writer`, 3 × actuator-surface notes),
  zero `p/secrets` findings, zero tainted-SQL findings.
- Tier-scoped rerun (same image and configs, `src/api` plus every tier
  web/mobile file) exits **1**: the 2 blocking findings both sit in tier
  scope — `TierSecurityEntryPoint.java` lines 64 and 77
  (`java.lang.security.audit.xss.no-direct-response-writer`).
  Console output retained in `semgrep-tier-console.log`.
- The flagged pattern writes an `ObjectMapper`-serialized fixed-schema JSON
  error body (`MemberProfileErrorEnvelope`, status `401`, code
  `UNAUTHENTICATED`, static message, correlation ID) directly to the response
  writer. The only request-derived value is the correlation ID (server-generated
  UUID or echoed header). Triage recommendation for implementers: treat as a
  likely false positive and either suppress with a justification comment or
  refactor to the shared denial-body writer, then re-run to green.
- Coverage gap: the scan reports "limited to files tracked by git", so new
  **untracked** 020 files (e.g. `MemberTier.java`, `TierAudienceFilter.java`,
  `CommunicantAudienceGuard.java`, tier audit classes) were **not** scanned.
  Re-run after staging, or pass `--include-untracked`, before claiming full
  tier-scope SAST coverage.

**Verdict: RED** — 2 blocking findings in tier scope, exit 1 under the CI
`--error` flag. No green claimed.

## SCA dependency scans (T083) — PARTIAL

Native scanners are not installed (`trivy`, `osv-scanner`, and `snyk` binaries
absent; `semgrep --version` → command not found outside Docker). What ran:

- `npm audit --omit=dev --audit-level=high` (npm 11.19.1, node v20.19.5):
  - `src/web`: **0 high, 0 critical**; 1 moderate (i18next chain, breaking-fix
    only). Exit 0.
  - `src/mobile`: **0 high, 0 critical**; 12 moderate (transitive
    minimatch/glob/terser/babel dev-chain packages surfacing in the prod
    tree via expo/react-native). Exit 0.
  - Gate reference: the spec requires zero unresolved **critical or high**
    findings, so both surfaces meet the gate at moderate-only; moderates are
    recorded here, not waived.
- Backend `org.owasp:dependency-check-maven:12.1.3` is configured in
  `src/api/api-service/pom.xml` and `src/api/announcement/pom.xml`
  (`failBuildOnCVSS 7`, suppressions in
  `specs/010-church-search-live-sync/security/dependency-check-suppressions.xml`),
  but `mvn dependency-check:check` was **not** run locally in this pass
  (requires the NVD data feed and a long first download; CI-owned). Exact
  command for the record:

```sh
mvn -pl src/api/api-service, \
  src/api/announcement dependency-check:check
```

**Verdict: web/mobile GREEN at the critical/high gate with noted moderates;
backend SCA OPEN (tool configured, run deferred to CI).** No green claimed
for the backend layer.
