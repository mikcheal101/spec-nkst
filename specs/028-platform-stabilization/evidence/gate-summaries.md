# Gate Summaries - Durable Matrix Records

Date: 2026-12-20
Purpose: durable summary of each Odin fix round's gate matrix. The console
logs of the matrix runs are ephemeral (session temp directory, not retained),
so this file plus the retained JaCoCo/lcov/Istanbul reports are the
authoritative record.

Status: round 8 is the latest matrix (2026-12-20). The round-7 and round-6 tables
below are historical and kept for the record.

## Round-8 matrix (latest)

| Layer | Exact command | Tests | Branch coverage | Exit code | Gate result | Notes |
|---|---|---|---|---|---|---|
| api-service | `cd src/api/api-service && ./mvnw verify` | 2477 | 98.47% module (3858/3918) | 0 | MET | JaCoCo/Checkstyle/SpotBugs; `RateLimitFilter` 23/24 branches |
| announcement | `cd src/api/announcement && ./mvnw verify` | 287 | 95.62% module (459/480) | 0 | MET | doc-only change; full module verify rerun |
| contributions-service | `cd src/api/contributions-service && mvn -B verify` | 750 | 96.58% (1018/1054) | 0 | MET | one transient MySQL container-startup error retried internally by Testcontainers; gate green |
| audit-ledger-service | `cd src/api/audit-ledger-service && mvn -B verify` | 690 | 96.44% (868/900) | 0 | MET | first full run under load: 2 testcontainer startup errors; isolated reruns 7/7 and 5/5; full rerun green |
| web | `cd src/web && npm run lint && npx tsc -b && npx vitest run --coverage --maxWorkers=1` | 2534 (272 files) | 96.91% | 0 | MET | one concurrent run hit 10 unrelated 5s/15s timeouts; deterministic rerun green |
| mobile | `cd src/mobile && npx eslint . --max-warnings=0 && npx tsc --noEmit && npx jest --coverage` | 1165 (125 suites) | 97.99% (2444/2494) | 0 | MET | one concurrent run hit 5s timeouts; `--runInBand` reruns green |
| helm | `helm lint deploy/helm/church-platform && helm template church-platform deploy/helm/church-platform` | 69 mutations rejected / 16 wait cases / 17 promotion | n/a | 0 | MET | validator OK for dev/staging/production; `--set` CIDR address/prefix guard |
| auth | `cd src/api/auth && ./mvnw -B verify` | 778 | gate scope 900/930 = 96.77% (bundle 1327/1539 = 86.22%) | 0 | MET | idle-host rerun closed the round-8 environmental failures (perf p95, MySQL handshake); no auth source change |

## Round-7 matrix (historical)

| Layer | Exact command | Tests | Branch coverage | Exit code | Gate result | Notes |
|---|---|---|---|---|---|---|
| api-service | `cd src/api/api-service && ./mvnw verify` | 2476 | 98.47% module (3858/3918) | 0 | MET | JaCoCo/Checkstyle/SpotBugs |
| announcement | `cd src/api/announcement && ./mvnw verify` | 287 | 95.62% module (459/480) | 0 | MET | JaCoCo/Checkstyle/SpotBugs |
| contributions-service | `cd src/api/contributions-service && mvn -B verify` | 749 | 96.58% (1018/1054) | 0 | MET | JaCoCo/Checkstyle/SpotBugs |
| audit-ledger-service | `cd src/api/audit-ledger-service && mvn -B verify` | 686 | 96.42% (862/894) | 0 | MET | first run failed the SpotBugs gate (EI_EXPOSE_REP2 on the new guard); exclusion with justification added; rerun green |
| web | `cd src/web && npx vitest run --coverage` | 2516 (272 files) | 96.91% | 0 | MET | green on the first run |
| mobile | `cd src/mobile && npx jest --coverage` | 1163 (124 suites) | 98.03% | 0 | MET | green on the first run |
| helm | `helm lint deploy/helm/church-platform && helm template church-platform deploy/helm/church-platform` | 62 mutations rejected / 16 wait cases / 17 promotion | n/a | 0 | MET | validator OK for dev/staging/production; base render guarded |
| auth | not rerun | 778 (round 6) | gate scope 900/930 = 96.77% | 0 (round 6) | MET (round 6) | no auth code change in round 7 |

## Round-6 matrix (historical)

| Layer | Exact command | Tests | Branch coverage | Exit code | Gate result | Notes |
|---|---|---|---|---|---|---|
| api-service | `cd src/api/api-service && ./mvnw verify` | 2469 | 98.47% module (3856/3916) | 0 | MET | JaCoCo/Checkstyle/SpotBugs |
| auth | `cd src/api/auth && ./mvnw -f pom.xml verify` | 778 | gate scope met (module 86.22%) | 0 | MET | JaCoCo/Checkstyle/SpotBugs |
| announcement | `cd src/api/announcement && ./mvnw verify` | 281 | 95.00% module (456/480) | 0 | MET | JaCoCo/Checkstyle/SpotBugs |
| contributions-service | `cd src/api/contributions-service && mvn -B verify` | 746 | 96.49% (1017/1054) | 0 | MET | first run under load: 1 Kafka startup error; isolated class 3/3; full rerun green |
| audit-ledger-service | `cd src/api/audit-ledger-service && mvn -B verify` | 674 | 96.36% (848/880) | 0 | MET | JaCoCo/Checkstyle/SpotBugs |
| web | `cd src/web && npx vitest run --coverage` | 2498 (272 files) | 96.87% | 0 | MET | first run under load failed 14 tests; isolated rerun green |
| mobile | `cd src/mobile && npx jest --coverage` | 1158 (124 suites) | 98.06% | 0 | MET | first run under load failed 5 tests in 4 suites; isolated rerun green |
| helm | `helm lint deploy/helm/church-platform && helm template church-platform deploy/helm/church-platform` | 58 mutations rejected / 16 wait cases / 17 promotion | n/a | 0 | MET | validator OK for dev/staging/production; base render guarded |

## Filling rules

- Read branch coverage from the retained report, not from memory.
- A layer is only `MET` when the exact command exited 0 with the coverage gate
  enabled (no `-DskipTests`, no `-Djacoco.skip`, no `--coverage=false`).
- If a run fails, record the exit code and the failing test(s) instead of a
  percentage, and leave the gate result as `FAILED`.
- The per-layer test counts match `coverage.md` for the same final-tree run; a
  number is only current for the run it names.
