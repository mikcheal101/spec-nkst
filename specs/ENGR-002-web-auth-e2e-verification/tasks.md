# ENGR-002 — Tasks

**Spec:** `ENGR-002-web-auth-e2e-verification.md`
**Plan:** `ENGR-002-web-auth-e2e-verification-plan.md`
**Constitution:** Principle VII requires automated UX & QA tests in Playwright for ALL web user-facing features
**Status:** Verified 2026-11-30 for the pass/fail gates supported by fresh evidence; remaining gaps documented below
**Last Updated:** 2026-11-30

> **Reconciliation (2026-11-28):** The earlier constraint that ENGR-002 files remain untouched was lifted by explicit user direction. Task deliverables are present in the repository, but the acceptance items that require passing E2E/UX runs remain open until a fresh report is captured and retained.

> **Verification (2026-11-30):** Fresh Chromium runs now exist for the auth lifecycle (40 passed), auth UX/QA (18 passed), the full `e2e` directory through the npm script (87 passed), the legacy `tests/auth.spec.ts` suite (9 passed), and the colocated auth unit tests (53 passed). Exact commands, log paths, path deviations, and unresolved gaps are recorded under **Verification Evidence (2026-11-30)** below. Only checkboxes supported by that evidence were checked; missing deliverables and reviewer-owned/branch-wide constraints remain open.

---

## Task 1 — Create `src/web/e2e/auth-lifecycle.spec.ts`

**Owner:** Developer
**Estimate:** 1d
**Dependencies:** None
**Status:** done — 40 generated cases passed in the fresh Chromium run

Create Playwright E2E tests in `src/web/e2e/` covering the complete authentication lifecycle. Follow existing `e2e/login-debug.spec.ts` patterns.

### Subtasks

| ID | Task | Files |
|---|---|---|
| 1.1 | Import Playwright test, loginAsSuperAdmin, uniqueMixed, SUPER_ADMIN | `src/web/e2e/auth-lifecycle.spec.ts` |
| 1.2 | Write `test.describe('No Public Registration')` — REQ-NOREG-001 → 003 | `src/web/e2e/auth-lifecycle.spec.ts` |
| 1.3 | Write `test.describe('Admin-Created Account Sign-In')` — REQ-ADMIN-001, 002 | `src/web/e2e/auth-lifecycle.spec.ts` |
| 1.4 | Write `test.describe('Login')` — REQ-LOGIN-001 → 005 | `src/web/e2e/auth-lifecycle.spec.ts` |
| 1.5 | Write `test.describe('Password Recovery')` — REQ-PWD-001 → 006 | `src/web/e2e/auth-lifecycle.spec.ts` |
| 1.6 | Write `test.describe('Session Persistence')` — REQ-SESSION-001, 002 | `src/web/e2e/auth-lifecycle.spec.ts` |
| 1.7 | Write `test.describe('Token Refresh')` — REQ-REFRESH-001 → 004 | `src/web/e2e/auth-lifecycle.spec.ts` |
| 1.8 | Write `test.describe('Protected Route Enforcement')` — REQ-ROUTE-001 → 003 | `src/web/e2e/auth-lifecycle.spec.ts` |
| 1.9 | Write `test.describe('Logout and Session Invalidation')` — REQ-LOGOUT-001 → 004 | `src/web/e2e/auth-lifecycle.spec.ts` |
| 1.10 | Run `npm run test:e2e:e2e` and verify all 32+ cases pass | — |

---

## Task 2 — Create `src/web/e2e/auth-ux.spec.ts`

**Owner:** Developer
**Estimate:** 0.5d
**Dependencies:** Task 1 (tests may run independently)
**Status:** done — 18 cases passed in the fresh Chromium run

Create Playwright UX/QA tests in `src/web/e2e/` for all authentication UI workflows.

### Subtasks

| ID | Task | Files |
|---|---|---|
| 2.1 | Write `test.describe('UX: Form Focus & Keyboard Nav')` — REQ-UX-001, 002, 006 | `src/web/e2e/auth-ux.spec.ts` |
| 2.2 | Write `test.describe('UX: Error States & Loading')` — REQ-UX-003, 004, 005 | `src/web/e2e/auth-ux.spec.ts` |
| 2.3 | Write `test.describe('UX: Responsive Layouts')` — REQ-UX-007, 010 | `src/web/e2e/auth-ux.spec.ts` |
| 2.4 | Write `test.describe('UX: Accessibility')` — REQ-UX-008, 009 | `src/web/e2e/auth-ux.spec.ts` |
| 2.5 | Run `npm run test:e2e:e2e` and verify all UX cases pass | — |

**Coverage requirements (Constitution Principle VII):**
- All input fields have visible focus indicators
- All buttons/links have hover/click states
- Error messages are visually distinct and accessible
- Form validation errors appear inline next to fields
- Loading states appear during async operations
- Keyboard navigation works (Tab, Shift+Tab, Enter, Escape)
- Color contrast meets WCAG AA (≥ 4.5:1 for normal text)
- All interactive elements have descriptive aria-labels
- Password visibility toggle functions correctly
- Mobile viewport (375px) renders auth forms legibly

---

## Task 3 — Create unit tests (Vitest)

**Owner:** Developer
**Estimate:** 0.5d
**Dependencies:** None
**Status:** done with path reconciliation — equivalent colocated tests exist and pass; the planned `src/__tests__/unit/auth/` directory was not created

Create unit tests for auth hooks, context, and helpers using Vitest.

### Subtasks

| ID | Task | Files |
|---|---|---|
| 3.1 | Write `src/web/src/__tests__/unit/auth/AuthContext.test.tsx` | reconciled to `src/web/src/context/AuthContext.test.tsx` |
| 3.2 | Write `src/web/src/__tests__/unit/auth/useAuth.test.ts` | reconciled to `src/web/src/hooks/useAuth.test.tsx` |
| 3.3 | Write `src/web/src/__tests__/unit/auth/apiClient.test.ts` | reconciled to `src/web/src/shared/api/apiClient.test.ts` |

Verified 2026-11-30: the three reconciled files pass together (`3 files, 53 tests`). The originally prescribed directory does not exist, so this task is complete by equivalent coverage rather than exact path.

---

## Task 4 — Create integration tests (Playwright API fixture)

**Owner:** Developer
**Estimate:** 0.3d
**Dependencies:** Task 1
**Status:** partial — `src/web/e2e/auth-api-integration.spec.ts` does not exist; refresh/blacklist/invalidation behavior is covered by `e2e/auth-lifecycle.spec.ts` and `src/services/api.request.test.ts`

Create integration tests for auth API client using Playwright's `page.request` fixture.

### Subtasks

| ID | Task | Files |
|---|---|---|
| 4.1 | Write `src/web/e2e/auth-api-integration.spec.ts` — 401→refresh→retry flow, blacklist, token refresh | `src/web/e2e/auth-api-integration.spec.ts` |

---

## Task 5 — Update `src/web/package.json`

**Owner:** Developer
**Estimate:** 0.1d
**Dependencies:** Tasks 1-4
**Status:** done — required scripts verified; optional `test:e2e:unit` script intentionally not added

- [X] Add `test:e2e:e2e` script: `"test:e2e:e2e": "playwright test e2e"`
- [ ] Optionally create `test:e2e:unit` script for Vitest tests (optional; not added)
- [X] Add `test:all` script: `"test:all": "npm run test && npm run test:e2e:e2e"`

---

## Task 6 — Update `src/web/tests/README.md`

**Owner:** Developer
**Estimate:** 0.1d
**Dependencies:** Task 1-5
**Status:** partial — lifecycle and UX coverage entries are present; the prescribed unit-test and auth-API-integration coverage entries are still absent

Add to the **Coverage** section:

```
- **Auth lifecycle** (`e2e/auth-lifecycle.spec.ts`): no public registration on auth pages,
  admin-created account sign-in, login token storage, already-authenticated redirect,
  forgot/reset password flows (OTP stubbed), session persistence across reloads,
  transparent token refresh on 401, concurrent refresh serialisation, expired/missing
  token handling, protected-route and permission gating, logout localStorage clearing,
  post-logout token blacklist, invalidated refresh token, offline logout.

- **Auth UX/QA** (`e2e/auth-ux.spec.ts`): form focus indicators, hover/click states,
  accessible error messages, inline validation errors, loading states, keyboard
  navigation, WCAG AA color contrast, ARIA labels, password visibility toggle,
  mobile viewport rendering (375px). Covers Principle VII requirement for automated
  UX & QA tests on all web user-facing features.

- **Auth unit tests** (`src/__tests__/unit/auth/*.test.ts`): AuthContext, useAuth hook,
  API client request/response normalization.

- **Auth API integration** (`e2e/auth-api-integration.spec.ts`): 401→refresh→retry,
  blacklist enforcement, concurrent refresh serialization.
```

---

## Task 7 — CI Integration Verification

**Owner:** Developer
**Estimate:** 0.2d
**Dependencies:** Tasks 1-6
**Status:** partial — 2 of 4 checks pass; report path and prescribed unit-test directory do not match the current config/repository

- [X] Confirm `npm run test:e2e:e2e` picks up `e2e/*.spec.ts` automatically — 87 passed via the npm script on 2026-11-30
- [ ] Verify Playwright HTML report is generated at `src/web/test-results/e2e/` — actual report is `src/web/playwright-report/index.html`; no `test-results/e2e/` directory exists
- [X] Confirm existing `tests/auth.spec.ts` suite still passes — 9 passed on 2026-11-30
- [ ] Confirm `npm run test` (Vitest) picks up `src/__tests__/unit/` files — that directory does not exist; the equivalent colocated unit tests are picked up instead

---

## Verification Evidence (2026-11-30)

All commands were run from `src/web` against the live local Docker stack while the existing Chromium browser was available. Logs are retained under `/private/var/folders/wp/3087_ybx3m11q540r3cpqq940000gn/T/`.

| Check | Command | Exact result | Log |
|---|---|---|---|
| Auth lifecycle + UX fresh run | `npx playwright test e2e/auth-lifecycle.spec.ts e2e/auth-ux.spec.ts --project=chromium --reporter=line` | **EXIT 0 — 58 passed** (test 1–40 lifecycle, 41–58 UX), 0 failures, 0 skipped | `nkst-engr002-e2e-fresh.log` |
| Exact npm e2e script | `npm run test:e2e:e2e -- --project=chromium --reporter=line` | **EXIT 0 — 87 passed**, confirming the script discovers all `e2e/*.spec.ts` files | `nkst-engr002-npm-script.log` |
| Legacy auth suite | `npx playwright test tests/auth.spec.ts --project=chromium --reporter=line` | **EXIT 0 — 9 passed** | `nkst-engr002-legacy-auth.log` |
| Auth unit tests | `npx vitest run src/context/AuthContext.test.tsx src/hooks/useAuth.test.tsx src/shared/api/apiClient.test.ts --no-file-parallelism` | **EXIT 0 — 3 files, 53 tests passed** | `nkst-engr002-auth-unit.log` |

Additional verified facts:

- `src/web/package.json` contains `test:e2e:e2e`, `test:all`, and `test`; the optional `test:e2e:unit` script was not added.
- `src/web/tests/README.md` includes the auth lifecycle and auth UX/QA coverage paragraphs required by Task 6. It does not yet include the task's prescribed separate unit-test or auth-API-integration coverage paragraphs.
- `src/web/playwright-report/index.html` is generated; `src/web/test-results/` contains only `.last-run.json`. There is no `src/web/test-results/e2e/` directory, so that Task 7 checkbox remains open.
- The prescribed unit-test directory `src/web/src/__tests__/unit/auth/` does not exist. Equivalent colocated tests were verified instead (Task 3).
- The prescribed Playwright API fixture file `src/web/e2e/auth-api-integration.spec.ts` does not exist. 401→refresh→retry, blacklist, and invalidated-refresh behavior is covered by the passing lifecycle suite and `src/services/api.request.test.ts` (Task 4 remains partial).
- Objective traceability gap: objective 14 is only partly exercised. `auth-lifecycle.spec.ts:101` verifies an authenticated redirect from `/login`; no passing test verifies the same redirect for authenticated visits to `/forgot-password` and `/reset-password`.
- Branch-wide constraints "no changes to `src/web/src`" and "no changes to `src/api`" cannot be checked from the current branch: later specs intentionally changed both trees, and the reconciled unit tests are colocated under `src/web/src/`. Those acceptance boxes remain open.

## Acceptance Criteria

- [X] All 32+ E2E lifecycle cases pass with 0 failures and 0 skipped — 40 passed
- [X] All 10+ UX/QA cases pass with 0 failures and 0 skipped — 18 passed
- [ ] All 14 objectives from Section 3 of spec.md are traceable to at least one passing test case — objective 14 is only covered for `/login`; `/forgot-password` and `/reset-password` authenticated redirects are not tested
- [X] Constitution Principle VII compliance verified: all web auth workflows have automated UX/QA tests — 18 auth UX/QA cases pass, covering the Task 2 coverage list
- [X] No test asserts existence of web registration page, link, or self-serve flow — auth suites assert absence of registration entry points and `/register`, `/signup`, `/sign-up` routes
- [X] `e2e/auth-lifecycle.spec.ts` and `e2e/auth-ux.spec.ts` exist and run successfully
- [X] `src/web/tests/README.md` reflects the new coverage area
- [ ] No changes to `src/web/src/` source files (unit tests only in `src/__tests__/`) — false for this branch; reconciled unit tests are colocated under `src/web/src/`
- [ ] No changes to `src/api/` source files — false for this branch; later specs intentionally changed backend sources