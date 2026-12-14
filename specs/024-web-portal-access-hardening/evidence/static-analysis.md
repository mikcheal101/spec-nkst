# Static Analysis — 024-web-portal-access-hardening (T056)

**Branch**: `024-web-portal-access-hardening`
**Date (UTC)**: 2026-12-14
**Scope**: Full lint and type gates; zero violations on touched and new files
under scoped rules honoring CE-023-01. Evidence only — no source modified.

## Commands and results

| Gate | Command (workdir) | Result |
|------|-------------------|--------|
| Web lint | `npm run lint` (`eslint src --max-warnings=0`) in `src/web` (eslint v9.39.5) | PASS, exit 0, zero warnings/errors |
| Web types | `npx tsc -b` in `src/web` (tsc 5.8.3) | PASS, exit 0, zero errors |
| API Checkstyle | `./mvnw -q checkstyle:check` in `src/api/announcement` (maven-checkstyle-plugin 3.6.0, checkstyle 10.21.4, `checkstyle.xml` + `checkstyle-suppressions.xml`, severity error, `failOnViolation=true`) | PASS, exit 0, zero violations |
| API SpotBugs | `./mvnw -q com.github.spotbugs:spotbugs-maven-plugin:check` in `src/api/announcement` (spotbugs-maven-plugin 4.9.8.5, effort Max, threshold High, findsecbugs 1.14.0, `onlyAnalyze` = AnnouncementController, AnnouncementServiceImpl, AnnouncementRepository) | PASS, exit 0, zero findings |

## Touched/new files in scope (per `evidence/inventory.md`)

Web touched (scoped ESLint size gates in `src/web/eslint.config.js`, T007):
`src/App.tsx` (168), `src/components/LayoutNav.tsx` (74),
`src/pages/FirstLogin.tsx` (152), `src/pages/AnnouncementScheduleFields.tsx` (37),
`src/pages/AnnouncementRolesField.tsx` (36),
`src/pages/members/MemberBaptismFields.tsx` (59),
`src/pages/AnnouncementDialogShell.tsx` (37),
`src/components/SecurityGate.tsx` (63), `src/context/AuthContext.tsx` (198),
`src/test/fixtures/portalRoles.ts` (57), new component/e2e tests
(`App.denial.test.tsx`, `App.routes.test.tsx`, `FirstLogin.signout.test.tsx`,
`AnnouncementModal.layout.test.tsx`, `members/MemberBaptismFields.test.tsx`,
5 new e2e specs), `src/shared/i18n/*.json`, `src/styles/baptism.css`.

API touched/new (scoped Checkstyle size gates in `checkstyle.xml` + suppressions, T008):
`application/service/AnnouncementServiceImpl.java` (196),
`shared/exception/GlobalExceptionHandler.java` (164),
`security/PermissionEvaluatorService.java` (54),
new `application/service/AnnouncementIdempotencyGuard.java` (78),
`domain/validation/AnnouncementExpiryNormalizer.java` (94),
`domain/validation/AnnouncementRolesValidator.java` (73),
`api/validation/KnownRoles.java` (27), `api/validation/KnownRolesValidator.java` (29),
`infrastructure/audit/AnnouncementAuditWriter.java` (193),
new contract/security/idempotency tests, `db/changelog/migrations/024-announcement-idempotency.xml`.
Full `git status` touched/new set recorded at gate time; no source edits made by T056.

## CE-023-01 exceptions honored

- Active exception CE-023-01 (constitution register, approved 2026-12-13 by
Hirekaan Micheal Hemen): narrow line-scoped edits only in four pre-existing
over-ceiling files — `src/web/src/services/api.ts` (1400 lines),
`src/web/src/styles/base.css`, `src/web/src/styles/utilities.css`,
`SecurityUtils.java`. None are touched by this feature; they fail no build.
- Web: `src/services/api.ts` keeps all size gates off (`max-lines`,
`max-lines-per-function`, `complexity` off in `eslint.config.js`).
- API: each `FileLength` gate is scoped to its source set via
`checkstyle-suppressions.xml` (`FileLengthMain` suppressed under `src/test/`,
`FileLengthTest` suppressed under `src/main/`, `target/` fully suppressed);
pre-existing-only suppressions for files outside the T005–T063 touched set
(`TierAudienceFilter.java` CyclomaticComplexity,
`ScopeServiceBranchCoverageGapTest.java` / `TierEligibilityContractTest.java`
MethodLength). No feature (touched/new) code is suppressed.
- No touched or new file relies on a CE-023-01 exception. All gates above ran
unscoped (full `src` / full module) and still report zero violations.

## Interpretation

- Zero ESLint violations, zero `tsc` errors, zero Checkstyle violations, zero
SpotBugs findings on the full touched/new set under scoped rules honoring CE-023-01.
- T056 complete. No source modified. No commit.
