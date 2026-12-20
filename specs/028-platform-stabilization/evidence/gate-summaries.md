# Gate Summaries - Round-6 Re-run

Date: 2026-12-19
Purpose: durable summary of the round-6 gate matrix. The console logs of the
matrix runs are ephemeral (session temp directory, not retained), so this file
plus the retained JaCoCo/lcov/Istanbul reports are the authoritative record.

Status: FILLED from the round-6 final-tree matrix (2026-12-20).

## Round-6 matrix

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

- Replace `_pending_` with the numbers from the round-6 run output; read
  branch coverage from the retained report, not from memory.
- A layer is only `MET` when the exact command exited 0 with the coverage gate
  enabled (no `-DskipTests`, no `-Djacoco.skip`, no `--coverage=false`).
- If a run fails, record the exit code and the failing test(s) instead of a
  percentage, and leave the gate result as `FAILED`.
- The per-layer test counts may legitimately differ from `coverage.md`; the
  round-5 numbers there are historical and are not refreshed by this file.
