# Baseline Backend Tests (T003)

**Date**: 2026-12-14
**Branch**: `025-portal-ux-leadership-fixes`
**Scope**: `src/api/api-service/`

## Command

```bash
cd src/api/api-service
./mvnw -q \
  -Dtest='com.mikkytrionze.churchmanagement.member.**,com.mikkytrionze.churchmanagement.pastor.**,com.mikkytrionze.churchmanagement.elder.**,com.mikkytrionze.churchmanagement.deacon.**,com.mikkytrionze.churchmanagement.churchAdmin.**' \
  -DfailIfNoTests=false \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

## Modules Covered

- `member` (includes `member.tier`, `member.api`, `member.application`)
- `pastor`
- `elder`
- `deacon`
- `churchAdmin`

## Results

| Module | Tests | Failures | Errors | Skipped |
|---|---|---|---|---|
| member | 885 | 1 | 0 | 0 |
| pastor | 47 | 0 | 0 | 0 |
| elder | 30 | 0 | 0 | 0 |
| deacon | 46 | 0 | 0 | 0 |
| churchAdmin | 128 | 0 | 0 | 0 |
| **Total** | **1136** | **1** | **0** | **0** |

Build result: FAIL (1 failure). Surefire reports: `src/api/api-service/target/surefire-reports/`.

## Pre-existing Failure

- Test: `com.mikkytrionze.churchmanagement.member.tier.TierAuditLedgerIT.ledger_forFreshMember_holdsExactlyFiveCompleteRows`
- Symptom: test expects HTTP 200 from a tier transition, but MockMvc returns 403 (`TierAuditLedgerIT.java:130`, via `:86`).
- Status: pre-existing. No source or test file changed during this run. Test file last touched by commit `32bc086` (member classification tiers).
- Action: future tier work must fix or update this test first. Do not treat the baseline as green.

## Notes

- No Testcontainers skip was needed. The filter matched only Surefire unit and slice tests. No Docker-based IT ran in scope.
- `integration`, `contract`, `performance`, and other packages stayed out of scope. They need a separate run.
- Working tree stayed clean. This task modified no source or test file.
