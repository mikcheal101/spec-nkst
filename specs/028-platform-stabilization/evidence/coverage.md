# Coverage and Gate Evidence (T131)

Date: 2026-12-20 (final refresh after the PR-review fixes and the
Flyway-to-Liquibase conversion)
Scope: final branch coverage for every required layer, measured after the last
028 code change. Coverage was never skipped or disabled for these runs.

## Required layers

| Layer | Test command | Tests | Branch coverage | Gate result |
|---|---|---|---|---|
| api-service | `./mvnw verify` | 2476 | JaCoCo module gate | MET (module branch 3858/3918 = 98.47%) |
| auth | `./mvnw verify` | 778 | JaCoCo module gate | MET (not rerun this round - no auth code change; gate scope 900/930 = 96.77%, module-wide bundle 1327/1539 = 86.22%) |
| announcement | `./mvnw verify` | 287 | JaCoCo gate on 3 classes | MET (module branch 459/480 = 95.62%) |
| contributions-service | `mvn -B verify` | 749 | JaCoCo gate | MET (branch 96.58%, 1018/1054) |
| audit-ledger-service | `mvn -B verify` | 686 | 95% instruction/branch checks | MET (branch 96.42%, 862/894) |
| web | `npx vitest run --coverage` | 2516 | 96.91% | MET (min 95) |
| mobile | `npx jest --coverage` | 1163 | 98.03% | MET (min 95) |

Web also reports statements 98.40%, functions 98.58%, lines 98.87%.
Mobile also reports statements 98.92%, functions 98.78%, lines 99.49%.

These are the final numbers from the full-tree matrix run on the final tree
after the Odin round-7 fixes (2026-12-20). Each exact command ran on that tree
and exited 0 - the four backend `verify` runs affected this round, the web
gate, the mobile gate and the Helm gate (auth has no code change this round;
its row is the round-6 result) - and the percentages below are corroborated by
the retained JaCoCo/lcov/Istanbul reports (the branch figures in the table
were read from the regenerated reports, not from memory). (Surefire report
timestamps span several runs, so the exit codes, not artifact timestamps, are
the evidence for "on the final tree".) Earlier rounds saw load-induced flakes
(Kafka container startup race, 5s test timeouts); every one reproduced as a
pass on isolated reruns, and the runs behind this table were all green.

## Notes and residual risks

- The announcement JaCoCo `check` covers the configured service/controller
  classes with 95% instruction and branch minimums, and it passes. The
  module-wide bundle is branches 459/480 = 95.62% after the round-7 fixes
  (456/480 = 95.00% at round 6, 433/454 = 95.37% at round 5; it was 78.60%
  when the review first found it); the remaining uncovered branches sit in
  reflective error-path fallbacks.
- Auth's JaCoCo gate passes with the T102 baseline exclusions recorded in
  `specs/010-church-search-live-sync/coverage-baseline.md` (the threshold is
  not lowered). After the Odin round-5 fix, `Seeder.class` is no longer
  excluded. At that round-5 measurement its branch coverage had risen from
  71.15% (111/156) to 92.31% (144/156) with the new Seeder tests, and the
  round-5 gate scope was 898/928 = 96.77% (module-wide bundle branches
  1325/1537 = 86.21%). The current retained auth report (jacoco.csv,
  2026-12-20) gives `Seeder` 146/158 = 92.41% branch (line 205/216 = 94.9%),
  gate scope 900/930 = 96.77% and module-wide bundle 1327/1539 = 86.22%
  (the module figure in the table above). Three
  excluded classes were also modified on this branch - `AuditLogController`
  (branch 8/8), `PermissionServiceImpl` (22/32) and `CanonicalBaselineLoader`
  (56/84) - so the exclusions are NOT all pre-028 legacy classes; the
  remaining exclusion baseline is the T102 one and those three measurements
  are recorded here honestly.
- The mobile and web suites are timing-sensitive under heavy parallel host
  load. Every load-induced timeout reproduced as a pass when the file ran in
  isolation, and the recorded runs above are the clean full-suite runs. A
  mobile coverage run during five concurrent Maven jobs failed 7 suites by
  timeout; the same command on an idle machine passed the full suite, and
  both results are kept here on purpose. The same pattern repeated at round 6:
  the concurrent mobile run failed 5 tests in 4 suites (all "Exceeded timeout
  of 5000 ms") and the concurrent web run failed 14 tests in 9 files, while
  the isolated reruns passed 124/124 mobile suites (1158 tests) and 272/272
  web files (2498 tests). The contributions verify also hit one Kafka
  container-startup race under load (744 run, 1 error, "Text file busy"); the
  isolated class run passed 3/3 and the full rerun was green (746 tests).
- SC-003 (median contribution time) and the Detox E2E tasks are blocked by the
  environment (no Android emulator on this host; the iOS dev shell never
  idles). They are not coverage items, but they are the remaining unverified
  gates. See `us1.md`, `us2.md`, and the T069 section of `us2.md`.
- Gate logs are ephemeral: the matrix console logs live only in the session
  temp directory and are not retained, so a recorded number cannot always be
  re-audited against its log later. The authoritative record is this committed
  evidence plus the retained JaCoCo/lcov/Istanbul reports in each module's
  build output; the round-6 re-run is summarized in `gate-summaries.md`.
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
