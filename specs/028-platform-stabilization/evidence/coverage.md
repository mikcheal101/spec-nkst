# Coverage and Gate Evidence (T131)

Date: 2026-12-19 (final refresh after the PR-review fixes and the
Flyway-to-Liquibase conversion)
Scope: final branch coverage for every required layer, measured after the last
028 code change. Coverage was never skipped or disabled for these runs.

## Required layers

| Layer | Test command | Tests | Branch coverage | Gate result |
|---|---|---|---|---|
| api-service | `./mvnw verify` | 2404 | JaCoCo module gate | MET |
| auth | `./mvnw verify` | 741 | JaCoCo module gate | MET |
| announcement | `./mvnw verify` | 264 | JaCoCo gate on 3 classes | MET |
| contributions-service | `mvn -B verify` | 661 | JaCoCo gate | MET |
| audit-ledger-service | `mvn -B verify` | 637 | 95% instruction/branch checks | MET |
| web | `npx vitest run --coverage` | 2452 | 96.69% | MET (min 95) |
| mobile | `npx jest --coverage` | 1083 | 98.05% | MET (min 95) |

Web also reports statements 98.32%, functions 98.57%, lines 98.86%.
Mobile also reports statements 98.58%, functions 98.13%, lines 99.15%.

## Notes and residual risks

- The announcement JaCoCo `check` covers the configured service/controller
  classes with 95% instruction and branch minimums, and it passes. The
  module-wide bundle is branches 437/458 = 95.41% and lines 85%+ after the
  final branch-coverage push (it was 78.60% when the review found it); the
  remaining uncovered branches sit in reflective error-path fallbacks.
- Auth's JaCoCo gate passes with the T102 baseline exclusions recorded in
  `specs/010-church-search-live-sync/coverage-baseline.md` (the threshold is
  not lowered). The module-wide bundle is branches 1227/1449 = 84.68%; the
  gate scope after the documented exclusions is 97.67%. The exclusions are
  pre-028 legacy classes.
- The mobile and web suites are timing-sensitive under heavy parallel host
  load. Every load-induced timeout reproduced as a pass when the file ran in
  isolation, and the recorded runs above are the clean full-suite runs. A
  mobile coverage run during five concurrent Maven jobs failed 7 suites by
  timeout; the same command on an idle machine passed all 117 suites, and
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
