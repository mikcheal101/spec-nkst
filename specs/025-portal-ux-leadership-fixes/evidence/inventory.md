# Inventory: Portal UX Leadership Fixes

Branch: `025-portal-ux-leadership-fixes`. Date: 2026-12-14.
All paths below are relative to repo root. Status: EXISTS unless noted.

## Web: Profile and access (US1)

- `src/web/src/pages/Profile.tsx`
- `src/web/src/pages/Profile.accountSection.tsx`
- `src/web/src/pages/Profile.personalForm.tsx`
- `src/web/src/pages/Profile.accessDenied.tsx`
- `src/web/src/pages/Profile.coverage.test.tsx` (test, add if missing)
- `src/web/src/pages/Profile.accessDenied.test.tsx` (test, add if missing)

## Web: Member contact (US2)

- `src/web/src/pages/members/MemberIdentityFields.tsx`
- `src/web/src/pages/members/useMemberSubmit.ts`
- `src/web/src/shared/phoneValidation.ts` (new, Phase 2)
- `src/web/src/shared/emailNormalize.ts` (new, Phase 2)
- `src/web/src/pages/Members.create-validation.test.tsx`

## Web: Session-safe password (US3)

- `src/web/src/hooks/useAuth.ts`
- `src/web/src/components/CredentialReveal.tsx`
- `src/web/src/pages/members/MemberConfirmDialogs.tsx`
- `src/web/src/pages/Members.create-outcomes-a.test.tsx` (test, add if missing)

## Web: Leadership (US4)

- `src/web/src/components/LayoutNav.tsx`
- `src/web/src/pages/Pastors.tsx`
- `src/web/src/pages/Elders.tsx`
- `src/web/src/pages/Deacons.tsx`
- `src/web/src/pages/Pastors.test.tsx` (test, add if missing)

## Web: Manage Users (US5, US7)

- `src/web/src/pages/Settings.tsx`
- `src/web/src/pages/Settings.test.tsx`

## Web: Layout polish (US6)

- `src/web/src/components/Layout.test.tsx` (test, add if missing)
- `src/web/src/styles/utilities.css`
- `src/web/src/pages/Profile.fields.tsx`
- `src/web/src/pages/Churches.tsx`
- `src/web/src/components/ChurchCombobox.tsx`
- `src/web/src/pages/ChurchDetail.tsx`
- `src/web/src/pages/ChurchDetailAssignModal.tsx`
- `src/web/src/pages/ChurchDetailAdminTable.tsx`
- `src/web/src/components/LayoutSidebar.tsx`

## E2E (new specs, Phases 3-8)

- `src/web/e2e/portal-ux-profile-access.spec.ts`
- `src/web/e2e/portal-ux-member-contact.spec.ts`
- `src/web/e2e/portal-ux-temp-password.spec.ts`
- `src/web/e2e/portal-ux-leadership.spec.ts`
- `src/web/e2e/portal-ux-manage-users.spec.ts`
- `src/web/e2e/portal-ux-layout-polish.spec.ts`

## API main (US2, US4)

- `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/application/service/MemberServiceImpl.java`
- `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/MemberController.java`
- `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/pastor/application/service/PastorServiceImpl.java`
- `src/api/api-service/src/main/resources/db/changelog/migrations/005-member-email-null.xml` (new, Phase 4)
- `src/api/api-service/src/main/resources/db/changelog/db.changelog-master.xml` (register include)

## API tests (new, Phases 2-7)

- `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/application/validation/MemberContactValidatorTest.java`
- `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/api/MemberContactContractTest.java`
- `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/pastor/api/PastorAssignmentContractTest.java`
- `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/churchAdmin/api/ManageUsersContractTest.java`

## Notes

- No `user/api` backend module exists. Manage Users backend tests target `churchAdmin/api`.
- No `db/migration/*.sql` path exists. Migrations use Liquibase XML under `db/changelog/migrations/`.
- US7 cleanup scope is limited to files listed above.
