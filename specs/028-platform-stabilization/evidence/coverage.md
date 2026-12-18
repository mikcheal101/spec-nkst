# Coverage and Gate Evidence (T131)

Date: 2026-12-18 (final refresh after the PR-review fixes and the
Flyway-to-Liquibase conversion)
Scope: final branch coverage for every required layer, measured after the last
028 code change. Coverage was never skipped or disabled for these runs.

## Required layers

| Layer | Test command | Tests | Branch coverage | Gate result |
|---|---|---|---|---|
| api-service | `./mvnw verify` | 2403 | JaCoCo module gate | MET |
| auth | `./mvnw verify` | 742 | JaCoCo module gate | MET |
| announcement | `./mvnw verify` | 221 | JaCoCo gate on 3 classes | MET |
| contributions-service | `../api-service/mvnw -f pom.xml verify` | 661 | JaCoCo gate | MET |
| audit-ledger-service | `mvn -B verify` | 637 | 95% instruction/branch checks | MET |
| web | `npx vitest run --coverage` | 2451 | 96.72% | MET (min 95) |
| mobile | `npx jest --coverage` | 1078 | 98.24% | MET (min 95) |

Web also reports statements 98.31%, functions 98.57%, lines 98.86%.
Mobile also reports statements 98.84%, functions 98.35%, lines 99.35%.

## Notes and residual risks

- The announcement JaCoCo `check` covers `AnnouncementController`,
  `AnnouncementServiceImpl`, and `AnnouncementRepository` with 95% instruction
  and branch minimums, and it passes. The module-wide bundle is lower
  (branches 342/436 = 78.44%, lines 599/703 = 85.21%); the uncovered code is
  outside the configured gate. This is a gate-coverage note for the owner, not
  a failing gate.
- The mobile and web suites are timing-sensitive under heavy parallel host
  load. Every load-induced timeout reproduced as a pass when the file ran in
  isolation, and the recorded runs above are the clean full-suite runs.
- SC-003 (median contribution time) and the Detox E2E tasks are blocked by the
  environment (no Android emulator on this host; the iOS dev shell never
  idles). They are not coverage items, but they are the remaining unverified
  gates. See `us1.md`, `us2.md`, and the T069 section of `us2.md`.
- No threshold was lowered, and no coverage skip flag was used in these runs.

## Exact commands

```bash
cd src/api/auth && ./mvnw -f pom.xml verify
cd src/api/announcement && ./mvnw verify
cd src/web && npx vitest run --coverage
cd src/mobile && npx jest --coverage
```
