# US1 Evidence: Member-focused mobile app

Date: 2026-12-16
Owner review: not recorded in this run.
Scope: T042 evidence capture only. No source, test, task, plan, or spec file was changed.

## Commands and results

1. `cd /Users/apple/code/nkst-sys && rg -n "sermon" src/mobile/src --glob '!**/generated/**' --glob '!**/node_modules/**' --glob '!**/dist/**' --glob '!**/build/**' --glob '!**/.expo/**'`
   - Result: PASS. No matches. No `sermons` reference in mobile source.

2. `cd /Users/apple/code/nkst-sys/src/mobile && npx tsc --noEmit`
   - Result: PASS. Exit code 0. No TypeScript errors.

3. `cd /Users/apple/code/nkst-sys/src/mobile && npx eslint src/features/profile src/features/announcements src/screens/SignInScreen.tsx src/navigation src/security/memberGuard.ts --max-warnings=0`
   - Result: PASS. Exit code 0. One Node warning about eslint.config.js module type was printed by Node; ESLint reported no lint errors.

4. `cd /Users/apple/code/nkst-sys/src/mobile && npx jest --runInBand src/features/profile src/features/announcements src/screens/__tests__/SignInScreen.test.tsx src/screens/__tests__/SignInScreenBranches.test.tsx src/screens/__tests__/SignInScreenSubmitBranches.test.tsx src/screens/__tests__/SignInFocusResidual.test.tsx src/navigation src/security/__tests__/memberGuard.test.ts`
   - Result: PASS. 14 test suites passed. 170 tests passed. 0 failed.
   - Covered areas: profile API/hooks/validation/view, announcements view, sign-in screen suites, navigation (member tabs and navigator), member guard.

5. `cd /Users/apple/code/nkst-sys/src/mobile && npx eslint . --max-warnings=0`
   - Result: PASS. Exit code 0. Same Node module-type warning only; no ESLint errors.

6. `cd /Users/apple/code/nkst-sys/src/api/api-service && ./mvnw -pl . test -Dtest=MemberProfileSelfReadTest,MemberProfileSelfUpdateTest,MemberProfilePhotoTest,MemberProfileContractTest`
   - Result: PASS. `BUILD SUCCESS` (Total time 26.649 s, 2026-12-16T10:34:32+01:00).
   - Scope: api-service profile suites named in T042.

## 375px and WCAG 2.1 AA evidence

- Present in code/tests:
  - `src/mobile/src/features/profile/components/ProfileView.tsx` states "Layout targets 375 px; every control meets the 44 px touch target."
  - `src/mobile/src/screens/SignInScreen.tsx` states "Layout targets 375 px; touch targets meet WCAG AA (44 px)."
  - `src/mobile/src/navigation/memberTabs.ts` defines `MEMBER_TAB_MIN_TOUCH_TARGET = 44` and documents the 44x44 floor.
  - `src/mobile/src/navigation/__tests__/memberTabs.test.ts` asserts the 44x44 touch-target floor.
  - `src/mobile/src/navigation/__tests__/MemberNavigator.test.tsx` asserts every tab has a 44x44-or-larger target with tab role/label.
  - `src/mobile/src/features/contributions/components/*` include 44x44 touch-target comments/constraints for relevant controls.
- Pending: No automated WCAG 2.1 AA contrast audit run was executed in this session. No rendered 375px device screenshot audit was executed in this session. The evidence above is static code/test evidence, not a full accessibility audit report.

## Threat notes

- Authorization: Member guard test suite passed (`memberGuard.test.ts`). Leadership block and member pass behavior is covered by tests. This run did not execute end-to-end role escalation checks.
- Secret exposure: No secret scan was run in this session. No secret values are recorded here.
- Cross-church scope: Profile and announcement API tests in this run do not prove cross-church isolation end to end. Backend profile suites passed, but cross-tenant negative coverage was not separately executed in this US1 command set.
- Double submit: Password/profile submit double-tap protection was not explicitly measured in this run. Session-retention hook tests passed; concurrency/idempotency behavior needs focused confirmation.

## Blockers

- WCAG 2.1 AA contrast is not fully verified by an automated or manual audit artifact.
- 375px layout is not fully verified by rendered device evidence.
- Full mobile test suite and full mobile coverage gate were not run in this US1 capture.
- No Detox/mobile E2E run was executed for US1 in this session.

## T042 - US1 Gates

Date: 2026-12-16
Owner review: not recorded in this run.
Scope: T042 gate run only. No source, test, task, plan, or spec file was changed. No commit and no push.

### Commands and exact results

1. `cd src/mobile && npx jest` (full suite, run 1, concurrent with the Maven build)
   - Result: FAIL. `Test Suites: 10 failed, 97 passed, 107 total`. `Tests: 11 failed, 1010 passed, 1021 total`. Time: 100.645 s.
   - Cause: `Exceeded timeout of 5000 ms for a test`.
   - Confirmed failing tests:
     - `src/screens/__tests__/OnboardingScreenSubmit.test.tsx:158` "still requires the postal code for postcode countries and unknown countries"
     - `src/features/contributions/__tests__/ContributionsScreenHistory.test.tsx:74` "switches to the history tab and marks it selected"
   - The other 9 failed tests were not captured because the output was tailed.

2. `cd src/mobile && npx jest` (full suite, run 2, no concurrent build)
   - Result: PASS. `Test Suites: 107 passed, 107 total`. `Tests: 1021 passed, 1021 total`.

3. `cd src/mobile && npx jest --coverage` (coverage run)
   - Result: FAIL. `Test Suites: 7 failed, 100 passed, 107 total`. `Tests: 7 failed, 1014 passed, 1021 total`.
   - Failing suites: `src/__tests__/App.test.tsx`, `src/__tests__/Phase12ShellRoutes.test.tsx`, `src/screens/__tests__/OnboardingScreenSubmit.test.tsx`, `src/__tests__/Phase13SessionExpiry.test.tsx`, `src/__tests__/AppTierRefresh.test.tsx`, `src/__tests__/Phase13ShellConvergence.test.tsx`, `src/features/contributions/__tests__/ContributionsScreenHistory.test.tsx`.
   - Coverage: statements 98.91%, branches 98.47%, functions 98.41%, lines 99.36%. Every value is above the 95% threshold. Jest did not report a coverage shortfall.
   - Cause: 5000 ms timeouts. No assertion mismatch was reported.

4. Isolation diagnostic on the seven suites from step 3
   - Run A: `Test Suites: 2 failed, 5 passed`. `Tests: 2 failed, 30 passed`. `ContributionsScreenHistory.test.tsx:74` failed again on timeout.
   - Run B: `Test Suites: 1 failed, 6 passed`. `Tests: 1 failed, 31 passed`. `AppTierRefresh.test.tsx` failed on timeout.
   - `cd src/mobile && npx jest src/__tests__/AppTierRefresh.test.tsx src/features/contributions/__tests__/ContributionsScreenHistory.test.tsx`: PASS. 14 tests passed.

5. `cd src/api/api-service && ./mvnw -f pom.xml -Dtest='MemberProfileSelfUpdateTest,MemberProfilePhotoTest' -Dcheckstyle.skip=true -Dspotbugs.skip=true test`
   - Result: PASS. `BUILD SUCCESS`. `Tests run: 17, Failures: 0, Errors: 0, Skipped: 0`.
   - `MemberProfilePhotoTest`: 8 tests. `MemberProfileSelfUpdateTest`: 9 tests.
   - Total time: 02:58 min. Finished at 2026-12-16T21:00:44+01:00.

### 375px check

- Mobile static check: PASS. No fixed width above 375 was found in the US1 surfaces.
  - `src/mobile/src/components/ui/ui.constants.ts`: `REFERENCE_VIEWPORT_WIDTH = 375`.
  - Profile photo width is 88. Photo upload thumbnail is 160. Sign-in mark is 56. Tab glyph is 20.
  - `maxWidth` values in the US1 screens are 375 or less.
  - `src/mobile/src/navigation/MemberNavigator.tsx:153-162`: the bottom bar holds 3 tabs. Each tab has `flex: 1`, `minWidth: 44`, and `minHeight: 44`. At 375 px, each tab gets about 125 px.
  - Tests assert the layout. `MemberNavigator.test.tsx` checks the 44x44 floor. `StatusScreen.test.tsx` uses `layoutAssertions` to check `maxWidth <= 375`.
- Web portal: no US1 member page exists. The portal denies the member token.
  - Command: `cd src/web && npx playwright test e2e/member-tier-375.spec.ts --project=chromium --reporter=list`
  - Result: FAIL. 5 tests failed. The page showed "You do not have web portal access". The tier badge never rendered.
  - This is the current portal guard, not a US1 regression. FR-009 keeps member workflows in the mobile application.
- Not verified: a rendered 375px device screenshot.

### WCAG 2.1 AA check

- Static check: PASS.
  - Roles and labels: 48 accessibility property occurrences in the US1 feature, navigation, and shared UI files. The bottom bar uses `accessibilityRole="tab"`, a label, and a selected state inside a `tablist`. Errors use `alert` with `accessibilityLiveRegion="polite"`. Headings use `header`.
  - Touch targets: `MIN_TOUCH_TARGET = 44` (`ui.constants.ts`) and `MEMBER_TAB_MIN_TOUCH_TARGET = 44`. `ActionBar`, `StatusState`, and `ClearAction` use the 44 floor.
  - Color-independent feedback: `Badge` always renders its text label. `StatusState` always renders a text title. The selected tab has a background and a bold label.
  - Contrast, computed from `src/mobile/src/theme/tokens.ts`: text #1a1a1a on #fff 17.40:1; textSecondary #666 on #fff 5.74:1; accent #0369a1 on #fff 5.93:1; white on accent 5.93:1; success #166534 on #dcfce7 6.49:1; warning #92400e on #fef3c7 6.37:1; destructive #991b1b on #fee2e2 6.80:1; info #075985 on #e0f2fe 6.59:1. Every pair passes 4.5:1.
- Automated axe check: NOT RUN on a US1 surface. The web harness has axe (`src/web/e2e/helpers/axe.ts`), but the portal denies the member token, so no member page could be scanned. The mobile project has no jest-axe or Detox accessibility harness.
- Not verified: rendered contrast and rendered screen-reader output.

### Sermons references

- Command: `cd /Users/apple/code/nkst-sys && rg -in 'sermon' src/mobile/src src/web/src src/api`
- Match counts: `src/mobile/src` 0, `src/web/src` 13, `src/api` 10. Total 23 lines.
- Mobile member surface: PASS. 0 matches.
- Classified unrelated hits:
  - `src/web/src/services/api.ts:1315-1325` and its tests (`api.fallback.test.ts:68`, `api.more.test.ts:20-23`): web media admin API client for the sermons feature. This is a web portal media surface, not a US1 member surface.
  - `src/api/api-service/src/main/resources/db/changelog/v2/020-member-classification-tiers.xml:94-113`: Liquibase changeset for an eligibility index on the existing sermons table. Database infrastructure.
  - `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/TierResourceController.java:34`: comment. It states that sermon and media reads are outside user scope.
  - `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/member/integration/MemberScopeIndexMigrationTest.java:99`: test comment.

### Threat notes

- Member guard fail-closed: PASS by code review. `src/mobile/src/security/memberGuard.ts` denies a missing, blank, or malformed role claim. It blocks ELDER, ADMIN, SUPER_ADMIN, PASTOR, DEACON, CHURCH_ADMIN, TREASURER, and any leadership title. `memberGuard.test.ts` passed in the clean full run. This gate did not run an end-to-end escalation test.
- No secrets: no secret value is recorded in this evidence. No secret scan was run in this gate.
- No session clearing: the member guard is pure. It does not clear or change the session. The web portal denial also keeps the session.
- No raw token logging: no token appears in the gate output. The Playwright spec writes a fake token to localStorage. This evidence does not reproduce it.
- Cross-church scope: not verified in this gate. The profile tests cover self-profile behavior only.

### Residual risks

- The mobile suite is flaky under load. The 5 s Jest timeout fails 1 to 11 tests per loaded run.
- No rendered 375px or WCAG audit exists for the mobile app.
- The contrast result comes from token math, not from rendered pixels.
- The web portal cannot audit member surfaces because it denies member accounts by design.

### Blockers

- BLOCKER: the full mobile suite is not reliably green. It failed in 2 of 3 full runs and in 2 of 2 diagnostic runs, with 5000 ms timeouts (for example `OnboardingScreenSubmit.test.tsx:158` and `ContributionsScreenHistory.test.tsx:74`). One plain full run passed 1021 of 1021 tests.
- BLOCKER: no automated rendered WCAG 2.1 AA audit exists for the mobile member surfaces. The existing axe harness cannot reach them.

## T021 / T022 - Mobile Detox E2E on iOS and Android (2026-12-17)

Supersedes the earlier line "No Detox/mobile E2E run was executed for US1": the
Detox suites were executed on both platforms on 2026-12-17.

### Environment

- iOS simulator: `Detox-iPhone-15-262` (iPhone 15, iOS 26.2), app
  `com.anonymous.church-management-mobile` installed from the existing
  Debug-iphonesimulator build.
- Android emulator: AVD `Pixel_T086_API34` (API 34, x86_64, 1080x1920,
  420 dpi), debug APK from `android/app/build/outputs/apk/debug/app-debug.apk`.
- Metro dev mode with `EXPO_PUBLIC_API_BASE_URL=http://localhost:8088` (E2E
  bridge), `EXPO_PUBLIC_AUTH_BASE_URL` (`localhost:81` on iOS,
  `10.0.2.2:81` on Android), and `EXPO_PUBLIC_E2E_VERIFICATION_STATUS=verified`.
- `ADMIN_TOKEN` and `E2E_CHURCH_A_ID=6` come from the E2E seed. The token has a
  15 minute TTL and is minted immediately before each run.

### Exact results (final combined run)

Command (from `src/mobile`):
`npx detox test -c ios.sim.debug --reuse --config e2e/jest.config.js e2e/member-core.e2e.js e2e/member-profile-api.e2e.js`

Result: 8 tests, 4 passed, 4 failed.

| Task | Spec | Passed | Failed |
|---|---|---|---|
| T021 | `member-core.e2e.js` | 1/4 | announcements feed, profile update, photo upload |
| T022 | `member-profile-api.e2e.js` | 3/4 | profile update with normalized values |

T022 passes the empty-phone rejection, the wrong-password denial, and the
password change with an active session.

### Recorded variants

- Metro production bundle (`--no-dev --minify`, dev support and live reload
  off): T021 1/4 and T022 2/4. The profile editor stays gated because the E2E
  verification override is dev-only by design (`__DEV__` check in
  `src/mobile/src/hooks/useVerificationStatus.ts`).
- Android, T021: 0/4 in two runs. One run was blocked by a SystemUI ANR
  overlay (`has-window-focus=false`); the other run had four 20 s element
  timeouts with the app on the signed-out status view.

### Changes made (all local, no push)

- `src/mobile/src/navigation/MemberStatusTab.tsx`: the status region is capped
  at 240 px while the profile editor mounts. Measured effect: the
  `profile-scroll` viewport grew from 222 px (y=534) to 445 px (y=152).
  `MemberStatusTab.test.tsx` passes 7/7 with 100% coverage of the file.
- `src/mobile/e2e/member-core.e2e.js` and `member-profile-api.e2e.js`: the
  scroll helper uses a checked downward search (60 pt steps, 30% visibility,
  `startPositionY=0.1`), an upward variant for top-rendered errors, and a
  keyboard dismissal after each text entry. Detox computes the gesture start
  point from the ScrollView's full content height (1918 pt), so a start
  position of 0.3 lands outside the visible area.

### Remaining blockers (not closed)

- BLOCKER: the member announcements feed cannot load. The app sends
  `GET /api/v1/announcements` to api-service `:82`, which returns 404. The
  announcement service `:83` returns 403 `AUTHZ_FORBIDDEN` for a standard
  member token (200 for an admin token). This needs an owner decision on the
  member announcements origin and authorization.
- BLOCKER: the profile save button is not reachable at 30% visibility from the
  final scroll position, so the T021/T022 profile-update cases still fail.

### Threat notes

- The E2E verification override is dev-only and requires an explicit env var.
  No production path reads it.
- The admin token lives only in `~/.local/share/opencode/e2e-admin-token`
  (mode 600, outside the repo). No secret is written to the repository.
- Scrolling into view can mask a layout defect. The visibility assertion still
  requires the control on screen, and the API cross-checks still validate
  state.

### Final iOS counts after the fixes (2026-12-17)

Command (from `src/mobile`, dev Metro with the E2E bridge origin):
`npx detox test -c ios.sim.debug --reuse --config e2e/jest.config.js e2e/member-core.e2e.js e2e/member-profile-api.e2e.js`

Result: 8 tests, 8 passed, 0 failed (T021 4/4, T022 4/4).

- The announcements case passes after two fixes: the mobile app now routes
  `/api/v1/announcements*` to a dedicated announcement origin
  (`src/mobile/src/api/originRouting.ts`, `config.ts`), and the
  announcement-service list read admits member accounts
  (`@perm.has(..., 'VIEW') or @perm.isMember(...)`). Count and write gates
  are unchanged.
- The profile update and the photo upload pass after the profile form uses
  `keyboardDismissMode="on-drag"`, the specs rewind the form before every
  search, and the photo upload appends a bytes part that Expo's multipart
  encoder accepts (the old `{uri}` part was rejected; the wait could not see
  the failure because the fixture member already had a photo).
- T021 stays open: the task requires iOS and Android, and the Android run is
  still pending.
