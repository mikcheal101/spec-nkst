# Inventory — all files touched by T005–T063 (T004)

**Branch**: `024-web-portal-access-hardening`
**Date (UTC)**: 2026-12-14
**Method**: `wc -l` + existence check (background worker T004) + `git ls-files` case check

## Web — touched/new

| File | Lines | Status |
|------|-------|--------|
| src/web/src/App.tsx | 143 | exists, PORTAL_ROLES incl CHURCH_ADMIN, PortalDenied + PortalGuard present |
| src/web/src/components/LayoutNav.tsx | 75 | exists |
| src/web/src/pages/FirstLogin.tsx | 145 | exists |
| src/web/src/pages/AnnouncementScheduleFields.tsx | 37 | exists |
| src/web/src/pages/AnnouncementRolesField.tsx | 36 | exists |
| src/web/src/pages/members/MemberBaptismFields.tsx | 60 | exists, tracked (git blob 34b5551); `Members/` uppercase path is same inode alias, NOT tracked |
| src/web/src/pages/AnnouncementDialogShell.tsx | 37 | exists |
| src/web/src/components/SecurityGate.tsx | 36 | exists, fail-closed |
| src/web/src/context/AuthContext.tsx | 173 | exists |
| src/web/src/shared/i18n/en.json | 436 | exists (19 top keys) |
| src/web/src/shared/i18n/fr.json | 364 | exists |
| src/web/src/shared/i18n/ha.json | 341 | exists |
| src/web/src/shared/i18n/tiv.json | 341 | exists |
| src/web/src/styles/baptism.css | ? | to verify in Phase 7 (new/scoped) |
| src/web/src/test/fixtures/portalRoles.ts | — | MISSING (T005 creates) |
| src/web/src/App.denial.test.tsx | — | new (T011) |
| src/web/e2e/portal-denial.spec.ts | — | new (T012) |
| src/web/e2e/announcement-modal.spec.ts | — | new (T024) |
| src/web/e2e/first-login-signout.spec.ts | — | new (T037) |
| src/web/e2e/admins-removal.spec.ts | — | new (T042) |
| src/web/e2e/member-baptism.spec.ts | — | new (T050) |
| src/web/src/pages/AnnouncementModal.layout.test.tsx | — | new (T023) |
| src/web/src/pages/FirstLogin.signout.test.tsx | — | new (T036) |
| src/web/src/pages/members/MemberBaptismFields.test.tsx | — | new (T049) |
| src/web/eslint.config.js | 74 | exists, scoped rules go here (T007) |

## API — touched/new

| File | Lines | Status |
|------|-------|--------|
| src/api/announcement/.../application/service/AnnouncementServiceImpl.java | 194 | exists, pre-T034 wiring |
| src/api/announcement/.../shared/exception/GlobalExceptionHandler.java | 77 | exists, pre-T028 mapping |
| src/api/announcement/.../security/PermissionEvaluatorService.java | 19 | exists, pre-T018 hardening |
| src/api/announcement/.../security/... RolePrincipals.java (support) | — | check pending (T006 creates if missing) |
| src/api/announcement/.../contract/PortalDenialContractTest.java | — | new (T010) |
| src/api/announcement/.../security/PortalIsolationTest.java | — | new (T013) |
| src/api/announcement/.../contract/AnnouncementCreateValidationTest.java | — | new (T020) |
| src/api/announcement/.../application/service/AnnouncementIdempotencyTest.java | — | new (T021) |
| src/api/announcement/.../api/AnnouncementFailureMappingTest.java | — | new (T022) |
| src/api/announcement/.../domain/validation/AnnouncementRolesValidator.java | — | new (T029) |
| src/api/announcement/.../domain/validation/AnnouncementExpiryNormalizer.java | — | new (T030) |
| src/api/announcement/.../application/service/AnnouncementIdempotencyGuard.java | — | new (T031) |
| src/api/announcement/.../db/changelog/migrations/024-announcement-idempotency.xml | — | new (T032) |
| src/api/announcement/.../infrastructure/audit/AnnouncementAuditWriter.java | — | new (T033) |
| src/api/announcement/.../checkstyle.xml | — | MISSING in announcement module; reference configs exist in audit-ledger/contributions (T008) |

## Mobile

| File | Lines | Status |
|------|-------|--------|
| src/mobile/src/auth/mobileRoleGuard.ts | — | MISSING; `src/mobile/src/auth/` does not exist; role logic lives in `src/mobile/src/security/tierGuard*.ts` (T063 conditional) |

## Notes

- Total e2e specs in repo: 47 existing; 5 new specs for this feature (T012/T024/T037/T042/T050), 5-spec matrix in T062.
- API tests: 38 files existing; contract/security/idempotency tests are new.
- Case-sensitivity: macOS shows `members/` and `Members/` as same inode; git tracks only lowercase. T051/T052 canonical-file merge must keep lowercase and remove phantom reference.
- T002/T003 baselines pending from background workers; this inventory covers the T005–T063 file set.
