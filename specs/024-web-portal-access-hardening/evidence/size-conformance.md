# Size Conformance — 024-web-portal-access-hardening (T059)

**Branch**: `024-web-portal-access-hardening`
**Date (UTC)**: 2026-12-14
**Method**: `wc -l` on every touched/new source file (union of `evidence/inventory.md` T004 list and `git status` working-tree set), effective-line computation (raw minus imports/types/blanks/comments) for borderline files, manual function-span review for files without a scoped function gate, plus T056 gate results (`evidence/static-analysis.md`: eslint/checkstyle exit 0). Evidence only — no source modified, no commit.

## Ceilings applied

Constitution Article VIII / spec FR-020 / SC-010 (spec requests no exception; SC-010 requires a time-bound owner-approved entry before merge for any breach):

| Kind | Ceiling |
|------|---------|
| UI component/screen `*.tsx` | 180 lines, excluding imports and type declarations |
| Logic/hook/service/utility/controller/backend `*.ts`, `*.java` | 200 lines |
| Functions/methods (API, mobile, web) | 35 lines each |
| Test files (`*.test.ts`, `*.spec.ts` incl. e2e, `*Test.java`) | 300 lines each |

Scoped gates: T007 eslint (`max-lines` 180 on listed tsx / 200 on `portalRoles.ts` / 300 on tests, `skipBlankLines`+`skipComments`; `max-lines-per-function` 35 ON except 4 listed files where it is OFF; e2e/ excluded) and T008 checkstyle (`FileLengthMain` 200 / `FileLengthTest` 300, `MethodLength` 35 `countEmpty=false`, complexity 10). Active CE-023-01 covers exactly four pre-existing files (`src/web/src/services/api.ts`, `src/web/src/styles/base.css`, `src/web/src/styles/utilities.css`, `SecurityUtils.java`) for narrow line-scoped edits only.

## Web sources (`*.tsx` ≤ 180, `*.ts` ≤ 200)

| File | Raw lines | Effective* | Verdict | Gate / notes |
|------|-----------|------------|---------|--------------|
| src/web/src/App.tsx | 168 | < 168 | PASS | eslint 180 ON, T056 exit 0 |
| src/web/src/components/LayoutNav.tsx | 74 | < 74 | PASS | eslint 180 ON, T056 exit 0 |
| src/web/src/pages/FirstLogin.tsx | 152 | < 152 | PASS (file) | eslint `max-lines` ON; `max-lines-per-function` OFF (see function table) |
| src/web/src/pages/AnnouncementScheduleFields.tsx | 37 | < 37 | PASS | eslint 180 ON, T056 exit 0 |
| src/web/src/pages/AnnouncementRolesField.tsx | 36 | < 36 | PASS | eslint 180 ON, T056 exit 0 |
| src/web/src/pages/members/MemberBaptismFields.tsx | 59 | < 59 | PASS (file) | eslint `max-lines` ON; `max-lines-per-function` OFF (see function table) |
| src/web/src/pages/AnnouncementDialogShell.tsx | 37 | < 37 | PASS | eslint 180 ON, T056 exit 0 |
| src/web/src/components/SecurityGate.tsx | 63 | < 63 | PASS | eslint 180 ON, T056 exit 0 |
| src/web/src/context/AuthContext.tsx | 198 | ~155 (6 import/type + 17 blank + 20 comment-only) | PASS (file) | eslint `max-lines` ON (skip blanks/comments) T056 exit 0; `max-lines-per-function` OFF (see function table) |
| src/web/src/context/AuthContextSession.ts | 108 | < 108 | PASS (file) | ≤ 200; NO scoped function gate (see function table) |
| src/web/src/test/fixtures/portalRoles.ts | 57 | < 57 | PASS | eslint 200 ON, T056 exit 0 |

\* Effective = raw minus import lines, type/interface declarations, blank and comment-only lines.

## Web tests (`*.test.ts` ≤ 300)

| File | Lines | Verdict |
|------|-------|---------|
| src/web/src/App.denial.test.tsx | 102 | PASS |
| src/web/src/App.routes.test.tsx | 127 | PASS |
| src/web/src/pages/FirstLogin.signout.test.tsx | 91 | PASS |
| src/web/src/pages/AnnouncementModal.layout.test.tsx | 60 | PASS |
| src/web/src/pages/members/MemberBaptismFields.test.tsx | 101 | PASS |
| src/web/src/components/Layout.test.tsx | 272 | PASS |
| src/web/src/pages/AnnouncementsDialogsHost.test.tsx | 108 | PASS |
| src/web/src/pages/Members.admin-flows.test.tsx | 232 | PASS |
| src/web/src/pages/Members.baptism-form.test.tsx | 211 | PASS |
| src/web/src/pages/Members.baptism.test.tsx | 112 | PASS |
| src/web/src/pages/Members.create-outcomes-a.test.tsx | 294 | PASS |
| src/web/src/pages/Members.create-validation.test.tsx | 169 | PASS |
| src/web/src/pages/Members.member-form-b.test.tsx | 273 | PASS |
| src/web/src/pages/Members.permissions.test.tsx | 223 | PASS |
| src/web/src/pages/Members.sort-pagination.test.tsx | 218 | PASS |

All gated by eslint `max-lines` 300 + `max-lines-per-function` 35; T056 `npm run lint` exit 0.

## Web e2e (`*.spec.ts` ≤ 300; excluded from scoped eslint gates)

| File | Lines | Verdict |
|------|-------|---------|
| src/web/e2e/portal-denial.spec.ts | 177 | PASS (file) |
| src/web/e2e/announcement-modal.spec.ts | 281 | PASS (file) |
| src/web/e2e/first-login-signout.spec.ts | 108 | PASS (file) |
| src/web/e2e/admins-removal.spec.ts | 181 | PASS (file) |
| src/web/e2e/member-baptism.spec.ts | 322 | **FAIL** — exceeds 300-line test ceiling by 22 lines; no scoped gate covers e2e and no CE-023-01 entry covers it |

## API main (`*.java` ≤ 200; checkstyle `FileLengthMain`, T056 exit 0)

| File | Lines | Verdict |
|------|-------|---------|
| …/application/service/AnnouncementServiceImpl.java | 196 | PASS |
| …/shared/exception/GlobalExceptionHandler.java | 164 | PASS |
| …/security/PermissionEvaluatorService.java | 54 | PASS |
| …/application/service/AnnouncementIdempotencyGuard.java (new) | 78 | PASS |
| …/domain/validation/AnnouncementRolesValidator.java (new) | 73 | PASS |
| …/domain/validation/AnnouncementExpiryNormalizer.java (new) | 94 | PASS |
| …/infrastructure/audit/AnnouncementAuditWriter.java (new) | 193 | PASS |
| …/api/validation/KnownRoles.java (new) | 27 | PASS |
| …/api/validation/KnownRolesValidator.java (new) | 29 | PASS |
| …/api/request/CreateAnnouncementRequest.java | 120 | PASS |
| …/api/request/UpdateAnnouncementRequest.java | 120 | PASS |

## API tests (`*Test.java` ≤ 300; checkstyle `FileLengthTest`, T056 exit 0)

| File | Lines | Verdict |
|------|-------|---------|
| contract/PortalDenialContractTest.java (new) | 67 | PASS |
| contract/AnnouncementCreateValidationTest.java (new) | 152 | PASS |
| api/AnnouncementFailureMappingTest.java (new) | 95 | PASS |
| application/service/AnnouncementIdempotencyTest.java (new) | 200 | PASS |
| security/PortalIsolationTest.java (new) | 101 | PASS |
| support/RolePrincipals.java (new, test source) | 152 | PASS (300 test-source ceiling) |
| api/AnnouncementCreateHttpContractTest.java | 152 | PASS |
| api/AnnouncementRolesContractTest.java | 154 | PASS |
| api/AnnouncementTierContractTest.java | 203 | PASS |
| api/TierDenialContractTest.java | 140 | PASS |
| api/TierEligibilityContractTest.java | 300 | PASS (boundary: "MUST NOT exceed 300") |
| application/service/AnnouncementCountServiceTest.java | 82 | PASS |
| application/service/AnnouncementCreatePersistenceTest.java | 142 | PASS |
| application/service/AnnouncementServiceImplTest.java | 276 | PASS |
| application/service/AnnouncementServiceLoggingTest.java | 106 | PASS |
| application/service/AnnouncementServiceScopeTest.java | 120 | PASS |
| application/service/AnnouncementServiceTierFilterTest.java | 142 | PASS |

## Mobile (`*.ts` ≤ 200, tests ≤ 300)

| File | Lines | Verdict |
|------|-------|---------|
| src/mobile/src/auth/mobileRoleGuard.ts (new, T063) | 77 | PASS |
| src/mobile/src/auth/__tests__/mobileRoleGuard.test.ts (new) | 78 | PASS |

## Function / method level (≤ 35 lines)

| Function / method | Span (raw lines) | Effective | Verdict |
|------|------|------|------|
| All web functions in files with eslint `max-lines-per-function` ON (App, LayoutNav, ScheduleFields, RolesField, DialogShell, SecurityGate, portalRoles, all `*.test.tsx`) | — | ≤ 35 | PASS (T056 `npm run lint` exit 0) |
| All Java methods (main + test) | — | ≤ 35 (`countEmpty=false`) | PASS (T056 `checkstyle:check` exit 0), except rows below |
| `FirstLogin` component (`FirstLogin.tsx` 15–152) | 138 | > 35 | **FAIL** — scoped function gate OFF for this file; refactor deferred by T038 note |
| `AuthProvider` (`AuthContext.tsx` 23–192) | 170 | > 35 | **FAIL** — scoped function gate OFF for this file; refactor deferred by T039 note |
| `MemberBaptismFields` (`MemberBaptismFields.tsx` 13–59) | 47 | > 35 | **FAIL** — scoped function gate OFF for this file; refactor deferred by T051 note |
| `parseToken` (`AuthContextSession.ts` 30–70; feature added +5 lines + `User` fields) | 41 (39 excl. comments) | 39 | **FAIL** — file has NO scoped function gate; already long pre-existing, extended by this feature |
| Other fns in the four files above (`handleSignOut` 9, `handleSubmit` ~21, `performRefresh` 20, `refreshPermissions` 22, `login` 18, `logout` 26, `clearSession` 4, `readUser` 15, etc.) | — | ≤ 35 | PASS (manual review) |
| e2e test blocks (no scoped gate): `member-baptism` 50 (L247–296); `portal-denial` 49 (L129–177); `announcement-modal` 48 (L117–164), 38 (L189–226); `admins-removal` 43 (L139–181) | — | raw spans | **FAIL (raw)** — e2e excluded from scoped gates; counts include blanks; recorded for the decision-maker |
| `TierEligibilityContractTest.java` long method | — | > 35 | Suppressed `MethodLength` (pre-existing method; feature touch = constructor wiring only, +12/−5). PASS with noted pre-existing suppression |
| `ScopeServiceBranchCoverageGapTest.java` / `TierAudienceFilter.java` suppressions | — | — | Untouched by this feature; out of scope |

## Files with no Article VIII ceiling (N/A — recorded for completeness)

| File | Lines | Notes |
|------|-------|-------|
| src/web/src/shared/i18n/en.json | 442 (+6 feature) | JSON data, no ceiling |
| src/web/src/shared/i18n/fr.json | 364 | JSON data, no ceiling |
| src/web/src/shared/i18n/ha.json | 341 | JSON data, no ceiling |
| src/web/src/shared/i18n/tiv.json | 341 | JSON data, no ceiling |
| src/web/src/styles/baptism.css (new, T053) | 236 | CSS, no ceiling |
| src/web/src/styles/base.css | 244 (+10 feature: `select.mf-input` height fix) | CSS, no ceiling — BUT named CE-023-01 file and touched; edit is narrow/line-scoped with concise comment, consistent with the exception pattern. No new exception recorded for branch 024 — flag for Hirekaan Micheal Hemen |
| src/web/eslint.config.js | 143 | Build config, no ceiling |
| src/api/announcement/checkstyle.xml (new, T008) | 42 | Build config, no ceiling |
| src/api/announcement/checkstyle-suppressions.xml (new, T008) | 19 | Build config, no ceiling |
| src/api/announcement/pom.xml | 335 | Build config, no ceiling |
| …/resources/db/changelog/db.changelog-master.xml | 14 | Changelog wiring, no ceiling |
| …/resources/db/changelog/migrations/024-announcement-idempotency.xml (new) | 59 | Migration, no ceiling |

## CE-023-01 reconciliation

- The four CE-023-01 files: `services/api.ts` untouched (1400 lines, gates off — honored); `utilities.css` and `SecurityUtils.java` untouched; `base.css` touched (+10 narrow lines, see above).
- T056 claim "No touched or new file relies on a CE-023-01 exception" holds for size gates (all scoped file gates pass unscoped), with the `base.css` touch flagged above.
- `TierEligibilityContractTest.java` is touched (constructor wiring) and carries a pre-existing `MethodLength` suppression on an unmodified long method; the touch itself adds no method length.

## Overall verdict

- **File level: 1 breach** — `src/web/e2e/member-baptism.spec.ts` (322 > 300). Remediation: split by journey (e.g. extract touch/pointer block) or record a time-bound exception per SC-010 before merge.
- **Function level: breaches in ungated files** — `FirstLogin` (138), `AuthProvider` (170), `MemberBaptismFields` (47), `parseToken` (39, extended +5 by this feature), plus raw >35 e2e blocks. Scoped gates deliberately leave these 4 files/e2e ungated at function level; each needs a split or an SC-010 exception entry (owner, rationale, risk, expiry, remediation plan) approved by Hirekaan Micheal Hemen before merge.
- Everything else in the T005–T063 touched/new set conforms to Article VIII ceilings under both raw counts and scoped gates (T056 exit 0).
- T059 complete. No source modified. No commit.
