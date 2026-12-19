# Coverage and Gate Evidence (T131)

Date: 2026-12-19 (final refresh after the PR-review fixes and the
Flyway-to-Liquibase conversion)
Scope: final branch coverage for every required layer, measured after the last
028 code change. Coverage was never skipped or disabled for these runs.

## Required layers

| Layer | Test command | Tests | Branch coverage | Gate result |
|---|---|---|---|---|
| api-service | `./mvnw verify` | 2467 | JaCoCo module gate | MET |
| auth | `./mvnw verify` | 776 | JaCoCo module gate | MET |
| announcement | `./mvnw verify` | 269 | JaCoCo gate on 3 classes | MET (module branch 431/452 = 95.35%) |
| contributions-service | `mvn -B verify` | 734 | JaCoCo gate | MET (branch 96.60%, 1024/1060 at the round-4 run; gate met again at round 5) |
| audit-ledger-service | `mvn -B verify` | 669 | 95% instruction/branch checks | MET (branch 96.36%, 848/880 at the round-4 run; gate met again at round 5) |
| web | `npx vitest run --coverage` | 2485 | 96.87% | MET (min 95) |
| mobile | `npx jest --coverage` | 1153 | 98.13% | MET (min 95) |

Web also reports statements 98.39%, functions 98.58%, lines 98.87%.
Mobile also reports statements 98.94%, functions 98.77%, lines 99.49%.

These are the final numbers from the full-tree matrix run on the final tree
after the Odin round-4 fixes (2026-12-19). Each exact command ran on that tree
and exited 0 - the five backend `verify` runs, the web gate, the mobile gate
and the Helm gate - and the percentages below are corroborated by the retained
JaCoCo/lcov/Istanbul reports. (Surefire report timestamps span several runs, so
the exit codes, not artifact timestamps, are the evidence for "on the final
tree".)

## Notes and residual risks

- The announcement JaCoCo `check` covers the configured service/controller
  classes with 95% instruction and branch minimums, and it passes. The
  module-wide bundle is branches 431/452 = 95.35% and lines 85%+ after the
  final branch-coverage push (it was 78.60% when the review found it); the
  remaining uncovered branches sit in reflective error-path fallbacks.
- Auth's JaCoCo gate passes with the T102 baseline exclusions recorded in
  `specs/010-church-search-live-sync/coverage-baseline.md` (the threshold is
  not lowered). After the Odin round-5 fix, `Seeder.class` is no longer
  excluded: its branch coverage rose from 71.15% (111/156) to 92.31%
  (144/156) with the new Seeder tests, and the gate scope is now
  898/928 = 96.77% (module-wide bundle branches 1325/1537 = 86.21%). Three
  excluded classes were also modified on this branch - `AuditLogController`
  (branch 8/8), `PermissionServiceImpl` (22/32) and `CanonicalBaselineLoader`
  (56/84) - so the exclusions are NOT all pre-028 legacy classes; the
  remaining exclusion baseline is the T102 one and those three measurements
  are recorded here honestly.
- The mobile and web suites are timing-sensitive under heavy parallel host
  load. Every load-induced timeout reproduced as a pass when the file ran in
  isolation, and the recorded runs above are the clean full-suite runs. A
  mobile coverage run during five concurrent Maven jobs failed 7 suites by
  timeout; the same command on an idle machine passed the full suite (122
  suites at the final count), and
  both results are kept here on purpose.
- SC-003 (median contribution time) and the Detox E2E tasks are blocked by the
  environment (no Android emulator on this host; the iOS dev shell never
  idles). They are not coverage items, but they are the remaining unverified
  gates. See `us1.md`, `us2.md`, and the T069 section of `us2.md`.
- No threshold was lowered, and no coverage skip flag was used in these runs.

## Exact commands

```bash
cd src/api/auth && ./mvnw -f pom.xml verify
cd src/api/announcement && ./mvnw verify
cd src/api/api-service && ./mvnw verify
cd src/api/contributions-service && mvn -B verify
cd src/api/audit-ledger-service && mvn -B verify
cd src/web && npx vitest run --coverage
cd src/mobile && npx jest --coverage
```
