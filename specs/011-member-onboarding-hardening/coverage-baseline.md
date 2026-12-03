# Coverage Evidence — T131

**Feature**: `011-member-onboarding-hardening`
**Measured**: 2026-12-03
**Toolchain requirement**: the pinned SpotBugs `4.8.6.6` parses up to Java 23 class files.
CI pins Java 21; run the release gate with a JDK 21/23 `JAVA_HOME` (the local default JDK 25
fails with `Unsupported class file major version 69` before any analysis runs).

## Commands

```bash
cd src/api
JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-23.jdk/Contents/Home \
  mvn -f auth/pom.xml verify -Pcontract
JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-23.jdk/Contents/Home \
  mvn -f api-service/pom.xml verify -Pcontract
```

Both modules must be built independently: the repository has no aggregator POM and no `mvnw`.

## Release-gate result

| Module | Tests | Contract suite | Checkstyle | SpotBugs | JaCoCo gate |
| --- | --- | --- | --- | --- | --- |
| `auth` | 463 / 0 failures | 62 / 0 failures | clean | 0 findings | PASS |
| `api-service` | 809 / 0 failures | 54 / 0 failures | clean | 0 findings | PASS |

The `auth` re-run that closed T132 executed **463 unit tests + 62 contract tests** with
`BUILD SUCCESS` and `All coverage checks have been met.` The JaCoCo counters below are the recorded
bundle summary from that gated unit execution; the later contract-only report is not used for the
bundle numbers.

### PR #8 review-hardening re-run (Phase 13)

Both modules were re-run with JDK 23 after the T154–T160 fixes:

| Module | `mvn test` result |
| --- | --- |
| `auth` | 484 tests / 0 failures / 0 errors |
| `api-service` | 813 tests / 0 failures / 0 errors |

The web suite is unchanged at **105 files / 1 401 tests / 0 failures**, with statements 98.25%,
branches 95.17%, functions 99.59%, and lines 98.97%; `npm run lint` and `npm run build` are clean.
Playwright remains a compose-stack gate and is re-run by the CI `e2e` job after T154.

## JaCoCo results

### `auth` — configured bundle gate (95% instruction/line/branch, exclusions from the 010 baseline)

| Counter | Covered | Coverage |
| --- | --- | --- |
| Instructions | 4 763 / 4 805 | **99.13%** |
| Lines | 991 / 1 000 | **99.10%** |
| Branches | 425 / 442 | **96.15%** |

The gap that T125–T131 closed was concentrated in the new onboarding/credential classes; the
final run adds direct coverage for `CredentialMetrics`, `MemberEventIdempotencyService`,
`MemberLinkService`, `CredentialAuditService`, `CanonicalUsernameResolver`,
`InternalCredentialController`, and the failure/edge branches of `ExistingCredentialBackfill`,
`OnboardingService`, `CredentialLifecycleService`, `PasswordPolicyService`,
`FirstLoginController`, `OnboardingController`, `SecurityStateFilter`, `SecurityServiceTokenFilter`,
and `AuthServiceImpl`.

### `api-service` — configured gate (95% instruction/branch, `search/**` + `dashboard/**`)

| Counter | Coverage |
| --- | --- |
| Instructions | **99.43%** |
| Lines | **99.28%** |
| Branches | **96.70%** |

### `api-service` — spec-011 new/modified units (time-bound exception)

Measured over `SecurityStateReader`, `JwtAuthFilter`, `CredentialProvisioningClient`,
`MemberEventOutbox`, `MemberOutboxLease`, `MemberOutboxDispatcher`,
`MemberCredentialReconciliationJob`, `PhoneNumberNormalizer`, and `ProfileServiceImpl`:

| Counter | Coverage |
| --- | --- |
| Instructions | **92.63%** |
| Lines | **91.86%** |
| Branches | **82.00%** |

| Field | Value |
| --- | --- |
| Exception | The 95% per-unit JaCoCo threshold is not applied to the spec-011 api-service units above; the module's configured gate remains `search/**` + `dashboard/**` |
| Owner | API Maintainer |
| Expiry | 2027-03-31 |
| Rationale | The feature's behavior is exercised end-to-end by the 809-test api-service suite, including `MemberOnboardingContractTest` (20 contract cases across every documented path/status), the gated-token matrix, `SubChurchAdminAssignmentIntegrationTest`, `TokenRevocationIntegrationTest`, `ProfileIntegrationTest`, and the latency budget suite. The remaining uncovered branches are defensive transport/error-mapping and reconciliation-lease paths (timeout, malformed body, concurrent-lease contention) that require fault-injection harnesses rather than unit assertions. `MemberServiceImpl` and `SecurityUtils` are pre-existing classes already covered by the 010 time-bound exception; they are not lowered again here. |
| Risk | Low — every changed line is exercised by contract/integration tests; unexercised branches are failure-handling paths whose failure mode is a stable denial code, not a credential or authorization bypass. |
| Remediation | Add fault-injecting tests for `CredentialProvisioningClient` transport failures, `MemberEventOutbox` enqueue/lease contention, and the remaining `JwtAuthFilter` malformed-claim paths; then move the units into the gated include set and remove this exception. |

## Contract/status coverage

The release gate re-runs the contract suites via the `contract` Maven profile:

- `auth`: `IdentityCredentialsContractTest` (38), `GatedTokenContractTest` (20),
  `OpenApiContractDriftTest` (4).
- `api-service`: `MemberOnboardingContractTest` (20), `OpenApiContractDriftTest` (4),
  and the pre-existing api-service contract tests.

`OpenApiContractDriftTest` fails when an implemented path/status is undocumented or a documented
status has no test, so a new undocumented status cannot reach `verify`.

## Web unit gate — T132

```bash
cd src/web
npm run lint
npm run test -- --coverage
npm run build
```

| Gate | Result |
| --- | --- |
| ESLint | clean (0 errors, 0 warnings) |
| Vitest + RTL | **1 401 passed** (1 401) |
| Coverage — statements | **98.25%** |
| Coverage — branches | **95.17%** |
| Coverage — functions | **99.59%** |
| Coverage — lines | **98.97%** |
| Production build | succeeded |

The final re-run adds the T150 church end-of-results assertions and the Phase 12 convergence
selector assertions (truthful totals, empty/error announcements, no-results guidance); the original
T132 measurement was 1 398 tests at 95.14% branch coverage.

No per-file coverage threshold failed. Coverage is measured over the in-scope web modules for this
feature: onboarding/first-login/profile gates, member dialog and church selector, notification and
credential-reveal surfaces, auth context/security-state hooks, and the API wrappers.

## Cross-stack E2E gate — T132/T145

`npm run prepare:e2e`, `npm run seed:churches:25`, then:

```bash
npx playwright test e2e/church-selector-performance.spec.ts e2e/member-onboarding-hardening.spec.ts
```

| Project | Tests | Result |
| --- | --- | --- |
| chromium | 19 | passed |
| firefox | 19 | passed |
| webkit | 19 | passed |
| edge | 19 | passed |
| **Total** | **76** | **76 passed, 0 failed, 0 skipped** |

Retained artefacts: `src/web/test-results/junit.xml`, `src/web/playwright-report/index.html`,
`src/web/test-results/timing.json`, `src/web/test-results/church-selector-timing.json`.
The per-criterion mapping is `specs/011-member-onboarding-hardening/e2e-coverage-matrix.md` (T145).
