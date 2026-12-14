# Quickstart Validation Results (T064)

**Branch**: `025-portal-ux-leadership-fixes` | **Date**: 2026-12-14 | **Owner**: T064 worker
**Method**: Reuse story evidence (story-1 through story-7 results) where a step already passed. Run live checks for the rest. Record pass or fail per quickstart step.
**Language**: ASD-STE100. Short sentences. Active voice.

## Live runs by this task

Run from `src/web/` unless noted.

### Vitest (targeted, 2 batches)

- Batch 1: `Profile.accessDenied`, `Profile.coverage`, `Profile`, `Settings`, `Pastors`, `Elders`, `Deacons` test files. Result: 7 files, 278 tests, all pass.
- Batch 2: `Members.create-validation`, `Members.create-outcomes-a`, `CredentialReveal`, `useAuth`, `Layout`, `Churches`, `ChurchCombobox`, `LayoutSidebar` test files. Result: 8 files, 178 tests, all pass.

### Playwright on Chromium (live checks)

- Mocked specs ran against a local Vite dev server on port 3131 (unique high port, stopped afterward).
- Live-stack spec ran against the shared docker stack at `http://127.0.0.1:3000`. The stack stayed up. No teardown ran.

| Spec | Tests | Result |
| --- | ---: | --- |
| `e2e/portal-ux-profile-access.spec.ts` | 3 | PASS |
| `e2e/portal-ux-member-contact.spec.ts` | 3 | PASS |
| `e2e/portal-ux-temp-password.spec.ts` | 3 | PASS |
| `e2e/portal-ux-leadership.spec.ts` | 3 | PASS after one test-code fix (see note) |
| `e2e/portal-ux-layout-polish.spec.ts` | 8 | PASS |
| `e2e/portal-ux-manage-users.spec.ts` (live stack) | 5 | PASS |
| **Total** | **25** | **PASS** |

Note: `portal-ux-leadership.spec.ts` line 167 called `page.getByPlaceholderText`, which does not exist in Playwright 1.60. The run failed with `TypeError: page.getByPlaceholderText is not a function`. The story-4 run listed the spec but never executed it, so the typo survived. This task changed one word to `page.getByPlaceholder` (no app code changed). The spec then passed 3 of 3. The fix keeps the original assertion intent (zero first-name placeholders on the assign form).

### Backend (Maven, from `src/api/api-service`)

`MemberContactContractTest` (11), `MemberContactValidatorTest` (14), `PastorAssignmentContractTest` (6), `ManageUsersContractTest` (4), `MemberControllerTest` (15), `PastorServiceImplTest` (13). Result: 63 tests, zero failures, BUILD SUCCESS.

### Static gates

- `rg -i governance` across touched non-test web files (`Settings`, `Profile`, `Members`, `Pastors`, `Elders`, `Deacons`, `Churches`, `ChurchDetail`, `LayoutSidebar`, `LayoutNav`): zero matches.
- `npx tsc --noEmit` from `src/web/`: exit 0.
- `npx eslint --max-warnings=0` on touched web files plus the fixed spec: exit 0.

## Per-step verdict

### Step 1: Profile access and loaders (SC-001) — PASS

- Story-1 evidence proves 10 clean loads with zero false denial and zero stuck loaders.
- This task re-ran the Vitest files (17 tests across `accessDenied` and `coverage` suites, inside batch 1) and the Playwright spec (3 of 3 on Chromium). All pass.
- Fail-closed stays: true main 403 keeps the exact-copy panel with no form inputs.

### Step 2: Card focus and spacing (SC-002, SC-003) — PASS

- Story-6 evidence proves the `card-no-ring` guard and the 24px tab gap on desktop and 375px width.
- This task re-ran `Layout.test.tsx` (32 tests, inside batch 2) and the layout sweep on Chromium (8 of 8). All pass.

### Step 3: Inline clear buttons (SC-004) — PASS

- Story-6 close-out proves page-level adoption in `Profile.accountSection.tsx` and `Profile.personalForm.tsx`. Zero centered Clear links remain.
- This task re-ran the layout sweep on Chromium, which asserts trailing position, hit size, and no overlap at desktop and 375px width. All pass.

### Step 4: Create Church modal (SC-005, SC-006) — PASS

- Story-6 evidence proves zero Facebook icons and the opaque `z-50` Parent Church menu.
- This task re-ran the layout sweep on Chromium (covers the modal at desktop and 375px width). All pass.

### Step 5: Church detail and search (SC-007, SC-008, SC-009) — PASS

- Story-6 evidence proves the one-line breadcrumb, the inside-input search icon, and the 672px assign modal.
- This task re-ran the layout sweep on Chromium (covers all three at desktop and 375px width). All pass.

### Step 6: Member contact and session safety (SC-010, SC-011) — PASS

- Story-2 evidence proves phone-required plus email-optional rules, 422 field errors, and null-email repeats (unit, contract, migration, and Testcontainers integration runs).
- Story-3 evidence proves contrast near 17.8 to 1, the 16px password-to-button gap, and session survival across copy and close.
- This task re-ran member-contact (3 of 3) and temp-password (3 of 3) specs on Chromium, the member validation and outcome Vitest files (inside batch 2), and the backend contract plus validator suites (25 tests). All pass.
- Live-stack member row inserts were not repeated by this task. Persistence proof rests on story-2 integration runs. The live-stack path itself works (see Step 9).

### Step 7: Tables and sidebar (SC-012, SC-013) — PASS

- Story-6 evidence proves ACTIONS alignment, zero Admins entries, and legacy route redirect.
- This task re-ran the layout sweep on Chromium (covers tables and sidebar at desktop and 375px width). All pass.

### Step 8: Leadership flow (SC-014) — PASS

- Story-4 evidence proves assign, view, update, and remove at unit and contract level.
- This task executed the leadership spec on Chromium for the first time: 3 of 3 pass after the one-word test-code fix noted above. Pastors, Elders, and Deacons Vitest files (161 tests) and backend contract plus service suites (19 tests) also pass.
- Result: authorized assign on existing members only, member-kept removal, zero dead links.

### Step 9: Manage Users (SC-015) — PASS

- Story-5 evidence proves helper text, role save, Disable, Enable, Reset Credentials, and zero Direct Permissions controls (91 Vitest, 5 live Playwright, 4 contract guard).
- This task re-ran all three live: Settings Vitest 91 of 91 (inside batch 1), manage-users spec 5 of 5 on Chromium against the live stack, backend guard 4 of 4. All pass.

### Step 10: Governance and gates (SC-016) — PASS

- Search: zero governance labels in touched non-test files (this task, above).
- Lint: ESLint clean with zero warnings (this task, above).
- Types: `tsc --noEmit` exit 0 (this task, above).
- Unit, integration, contract, Playwright: zero failures in every suite this task ran (456 Vitest, 63 backend, 25 Playwright Chromium).
- Coverage at or above 95 percent per layer: owned by T067 (`coverage.md`). Story files record 100 percent on the new validator and contract paths. This task ran no coverage gate.

## Limits (not run by this task)

- Browsers: Chromium only for live runs. Firefox ran in story-2 (member contact, 12 of 12) and story-6 (layout sweep, 8 of 8). Webkit and Edge projects did not run. Native Safari was not tested.
- Viewports: projects use 1920 by 1080 desktop. 375px width runs in-spec for the layout sweep and the temp-password wrap check only. No manual walk at 768px width.
- Repetition: story files hold the 5-times rerun proof. This task ran each suite once (all green).
- Full suites and coverage gates belong to T065, T066, and T067. This task ran targeted suites only.

## Overall

Steps 1 through 10 pass. One test-code typo was fixed (one word, spec file only, no app change). No dev servers remain running from this task. The shared docker stack was left up.

Honesty note (appended post-review): the PASS above is Chromium-led for live runs. The Firefox, WebKit, and Edge matrix lives in `convergence-f3f4.md` (F4: 20 of 20 mocked specs on each browser; Chromium ran 25 of 25 here, which is those same 20 mocked specs plus 5 live-stack manage-users journeys — the two sets overlap and must not be added). Excluded from the multi-browser matrix: `portal-ux-manage-users.spec.ts` (live stack, Chromium-only). Native Safari was not tested, and no manual walk at 768px width ran.
