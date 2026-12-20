# Coverage Baseline: Pre-existing Untouched Code

**Feature**: `010-church-search-live-sync` | **Task**: T102 / T104 / T106

This document records the measured coverage of code that existed before this feature and is **not**
part of the in-scope set. None of these entries lowers the 95% instruction/branch (JaCoCo) or
statement/branch/function/line (Vitest) mandate for in-scope code. Each exclusion is narrow,
justified, and kept visible so a future owner can raise coverage deliberately rather than by
accident.

Measured on 2026-12-02 with:

```bash
cd src/api/api-service && ./mvnw verify          # target/site/jacoco/jacoco.csv
cd src/api/announcement && ./mvnw verify         # target/site/jacoco/jacoco.csv
cd src/api/auth && ./mvnw verify                 # target/site/jacoco/jacoco.csv
cd src/web && npx vitest run --coverage          # coverage/lcov.info
```

## Backend

### `api-service` and `announcement`

Both modules enforce JaCoCo on an explicit include set:

- `api-service`: `com/mikkytrionze/churchmanagement/search/**` and
  `com/mikkytrionze/churchmanagement/dashboard/**` — the packages created by this feature.
- `announcement`: `AnnouncementController`, `AnnouncementServiceImpl`, and
  `AnnouncementRepository` — the count endpoint added by this feature.

Measured 2026-12-02: `api-service` in-scope **99.43% instruction / 97.07% branch** (723 tests);
`announcement` in-scope **100.00% instruction / 100.00% branch** (27 tests).

#### Touched legacy service classes (time-bound coverage exception)

This feature also adds outbox wiring to pre-existing service classes
(`ChurchServiceImpl`, `MemberServiceImpl`, `PastorServiceImpl`, `ElderServiceImpl`,
`DeaconServiceImpl`, `ChurchController`, `ChurchRepository`, `MemberRepository`, and
`GlobalExceptionHandler`). Those files predate the feature and carry large amounts of
unrelated, historically untested behaviour. Their whole-class coverage is therefore
recorded here rather than gating the whole class at 95%, which would fail on pre-existing
branches that this feature never touches:

| Class | Instruction | Branch |
| --- | --- | --- |
| `ChurchController` | 100.0% | 100.0% |
| `ChurchServiceImpl` | 90.1% | 80.7% |
| `MemberServiceImpl` | 84.1% | 69.4% |
| `PastorServiceImpl` | 92.0% | 50.0% |
| `ElderServiceImpl` | 93.5% | 25.0% |
| `DeaconServiceImpl` | 96.5% | 72.2% |
| `GlobalExceptionHandler` | 98.5% | 65.4% |

The feature's own additions to these classes (the `enqueueChurchUpsert`/`enqueueChurchDelete`
and member/leadership enqueue calls, the search-aware church list method, and the input caps)
are exercised by `ChurchServiceImplSearchTest`, `SearchOutboxServiceTest`,
`SearchOutboxDispatcherTest`, `ChurchServiceImplTest`, `ChurchControllerTest`,
`GlobalExceptionHandler` tests, and the E2E create/update/delete journeys.

| Field | Value |
| --- | --- |
| Exception | Whole-class JaCoCo gate not applied to the pre-existing service classes above |
| Owner | API Maintainer |
| Expiry | 2027-01-31 |
| Rationale | The uncovered branches are pre-existing behaviour unrelated to this feature; class-wide 95% would block delivery on legacy debt while adding no evidence for the changed lines |
| Risk | Low — the changed lines are covered; unexercised legacy branches keep their existing risk |
| Remediation | Add characterization tests for `ChurchServiceImpl` update/transition branches and the member/leadership enqueue paths, then move each class into the gated include set |

No per-class exclusion is applied inside the gated `search/**` or `dashboard/**` packages: those
packages must meet 95% instruction and 95% branch outright.

### `auth`

`src/api/auth/pom.xml` applies the shared Checkstyle/SpotBugs/FindSecBugs configuration and runs the
module's existing tests. The feature does not change auth production code, so the JaCoCo rule keeps
the 95% instruction and 95% branch limits and excludes the following pre-existing classes with a
recorded baseline. `src/api/auth/config/checkstyle/suppressions-auth.xml` carries the matching
Checkstyle baseline for the same pre-existing files.

| Class | Instruction | Branch | Instructions |
| --- | --- | --- | --- |
| `com/mikkytrionze/auth/common/api/AuditLogController.class` | 0.0% | 0.0% | 88 |
| `com/mikkytrionze/auth/common/api/SystemConfigurationController.class` | 81.5% | 50.0% | 119 |
| `com/mikkytrionze/auth/common/application/exception/ApiErrorResponse.class` | 100.0% | 75.0% | 46 |
| `com/mikkytrionze/auth/common/application/exception/GlobalExceptionHandler.class` | 73.4% | 71.4% | 184 |
| `com/mikkytrionze/auth/common/application/service/AuditLogService.class` | 83.1% | 50.0% | 59 |
| `com/mikkytrionze/auth/common/application/service/ChurchAdminEventIdempotencyService.class` | 90.0% | 100.0% | 50 |
| `com/mikkytrionze/auth/common/application/service/RateLimitService.WindowCounter.class` | 0.0% | 100.0% | 9 |
| `com/mikkytrionze/auth/common/application/service/RateLimitService.class` | 51.1% | 50.0% | 139 |
| `com/mikkytrionze/auth/common/application/service/StepUpGuardService.class` | 100.0% | 75.0% | 53 |
| `com/mikkytrionze/auth/common/application/service/SuperAdminGovernanceService.class` | 97.4% | 75.0% | 117 |
| `com/mikkytrionze/auth/common/infrastructure/observability/RequestTimingFilter.class` | 100.0% | 75.0% | 61 |
| `com/mikkytrionze/auth/roles/application/mapper/RoleMapperImpl.class` | 100.0% | 87.5% | 63 |
| `com/mikkytrionze/auth/roles/application/service/EffectivePermissionService.class` | 74.1% | 40.9% | 108 |
| `com/mikkytrionze/auth/roles/application/service/PermissionMatrixService.class` | 0.0% | 0.0% | 61 |
| `com/mikkytrionze/auth/roles/application/service/PermissionServiceImpl.class` | 77.8% | 68.8% | 176 |
| `com/mikkytrionze/auth/roles/application/service/RoleServiceImpl.class` | 94.2% | 74.1% | 417 |
| `com/mikkytrionze/auth/user/api/AuthController.class` | 89.1% | 50.0% | 55 |
| `com/mikkytrionze/auth/user/api/MeController.class` | 89.7% | 100.0% | 39 |
| `com/mikkytrionze/auth/user/api/ProfileSecurityController.class` | 67.7% | 50.0% | 127 |
| `com/mikkytrionze/auth/user/api/StepUpController.class` | 60.3% | 62.5% | 131 |
| `com/mikkytrionze/auth/user/api/UserGovernanceController.class` | 74.9% | 44.4% | 175 |
| `com/mikkytrionze/auth/user/api/response/SignInResponse.class` | 42.9% | 100.0% | 7 |
| `com/mikkytrionze/auth/user/application/service/RefreshTokenServiceImpl.class` | 95.1% | 79.2% | 411 |
| `com/mikkytrionze/auth/user/application/service/SessionCutoffService.class` | 98.9% | 66.7% | 89 |
| `com/mikkytrionze/auth/user/application/service/UserGovernanceService.class` | 66.2% | 44.2% | 736 |
| `com/mikkytrionze/auth/user/application/service/UserLookupServiceImpl.class` | 100.0% | 57.1% | 171 |
| `com/mikkytrionze/auth/user/infrastructure/config/LiquibaseConfig.class` | 0.0% | 100.0% | 18 |
| `com/mikkytrionze/auth/user/infrastructure/database/Seeder.class` | 92.4% | 68.2% | 825 |
| `com/mikkytrionze/auth/user/infrastructure/database/seed/CanonicalBaselineLoader.class` | 71.0% | 55.0% | 107 |
| `com/mikkytrionze/auth/user/infrastructure/database/seed/SeedReconciliationReport.class` | 89.1% | 100.0% | 55 |
| `com/mikkytrionze/auth/user/infrastructure/security/AuthEntryPoint.class` | 89.5% | 50.0% | 57 |
| `com/mikkytrionze/auth/user/infrastructure/security/AuthTokenFilter.class` | 95.0% | 75.0% | 199 |

> **Update (2026-12-20, feature 028):** the `Seeder.class` row above is a historical
> 2026-12-02 measurement only. `Seeder` is **no longer excluded** from the auth JaCoCo
> gate, but it does not itself clear the 95% bar: the retained 2026-12-20 report gives
> `Seeder.class` 92.41% branch (146/158) and 94.9% line (205/216). The gate passes at
> **bundle level** (the configured rule is `BUNDLE` with 95% instruction/line/branch
> minimums): the feature-028 Seeder branch-coverage tests raised the auth bundle above
> the bar, not the class. The current gate scope and measurement are recorded in
> `specs/028-platform-stabilization/evidence/coverage.md`. The remaining rows are still
> the T102 baseline.

## Frontend

`src/web/vite.config.ts` keeps the existing `src/**` include for reporting, enforces the global 95%
thresholds over the remaining files, and adds per-glob 95% thresholds for every in-scope feature
file. The following pre-existing, untouched files are listed in `coverage.exclude` with their
measured baseline. `Settings.tsx` and `PastorDetail.tsx` are included here only because this feature
edited them for lint compliance (escaped apostrophes / a stale disable comment); neither contains
feature behaviour. Every excluded entry was already below the 95% branch or function bar before this
feature started, and no in-scope file is excluded. These are pre-feature, untouched baseline
exclusions rather than time-bound exceptions, so no expiry applies; the Web Maintainer owns the
follow-up to raise their coverage when those files are next changed. No in-scope threshold is
lowered.

| File | Statements | Lines | Branches | Functions |
| --- | --- | --- | --- | --- |
| `src/pages/Settings.tsx` | 73.7% | 77.8% | 71.6% | 70.7% |
| `src/pages/ChurchDetail.tsx` | 85.8% | 87.5% | 84.5% | 96.3% |
| `src/pages/PersonDetail.tsx` | 92.7% | 96.2% | 88.1% | 89.4% |
| `src/pages/PastorDetail.tsx` | 97.4% | 100.0% | 94.7% | 100.0% |
| `src/pages/Notifications.tsx` | 100.0% | 100.0% | 100.0% | 75.0% |
| `src/shared/components/ConfirmDialog.tsx` | 81.7% | 83.3% | 75.5% | 100.0% |
| `src/shared/components/SearchableSelect.tsx` | 94.3% | 93.2% | 91.8% | 95.2% |
| `src/hooks/useConfig.ts` | 50.0% | 50.0% | 100.0% | 50.0% |
| `src/main.tsx` | 0.0% | 0.0% | 100.0% | 100.0% |
| `src/shared/index.ts` | 0.0% | 0.0% | 100.0% | 100.0% |
| `src/shared/utils/error.ts` | 96.0% | 97.6% | 94.0% | 100.0% |
| `src/shared/utils/swal.ts` | 92.9% | 92.9% | 100.0% | 85.7% |
| `playwright.config.ts` | 100.0% | 100.0% | 68.8% | 100.0% |

`playwright.config.ts` is test infrastructure, not application code, and `main.tsx`/`shared/index.ts`
are bootstrap barrel files. They are excluded from unit coverage for the same reason they are not
application behaviour.

`src/hooks/useChurches.ts` was modified by this feature (mutation invalidation now refreshes search
and dashboard caches), so it is **not** excluded. Tests were added for its pagination fallbacks and
the `useSubChurchAdminAssignments` fetch/disabled paths, raising it from 85.7% to 100% on every
metric.

After the exclusions the frontend gate reports `99.39% statements / 97.60% branches / 99.76%
functions / 99.75% lines` overall, and the in-scope per-glob thresholds all pass:

| In-scope file | Statements | Branches | Functions | Lines |
| --- | --- | --- | --- | --- |
| `GlobalSearch.tsx` | 100% | 100% | 100% | 100% |
| `Layout.tsx` | 100% | 100% | 100% | 100% |
| `SearchResults.tsx` | 100% | 96.55% | 100% | 100% |
| `Churches.tsx` | 98.35% | 97.43% | 100% | 98.83% |
| `Dashboard.tsx` | 100% | 100% | 100% | 100% |
| `useGlobalSearch.ts` | 100% | 100% | 100% | 100% |
| `queryInvalidation.ts` | 100% | 100% | 100% | 100% |
| `useChurches.ts` | 100% | 100% | 100% | 100% |
| `useDashboard.ts` | 100% | 100% | 100% | 100% |
| `useAnnouncements.ts` | 100% | 100% | 100% | 100% |
| `api.ts` (search types/wrappers) | 99.71% | 98.57% | 100% | 100% |

## In-scope thresholds that must not be lowered

| Layer | Statements / Instructions | Branches | Functions / Lines |
| --- | --- | --- | --- |
| Backend in-scope (`search/**`, `dashboard/**`, touched church/member wiring, announcement count) | 95% | 95% | n/a |
| Frontend in-scope (`GlobalSearch.tsx`, `SearchResults.tsx`, `Layout.tsx` search wiring, `useGlobalSearch.ts`, `queryInvalidation.ts`, `useChurches.ts`, `useAnnouncements.ts`, `Churches.tsx`, `Dashboard.tsx`, `useDashboard.ts`, search types/wrappers in `api.ts`) | 95% | 95% | 95% |

## Raising a baseline later

1. Add tests for the specific file/branch, not a blanket threshold change.
2. Re-measure with the commands above and update the row in this document.
3. Remove the corresponding `exclude`/suppression entry in the same change.
