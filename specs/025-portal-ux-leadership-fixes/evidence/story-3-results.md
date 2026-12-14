# Story 3 Results: Session-Safe Temporary Password Flow (US3)

**Feature**: specs/025-portal-ux-leadership-fixes/spec.md (FR-013, FR-014, FR-015)
**Tasks**: T026-T031 | **Date**: 2026-12-14 | **Branch**: 025-portal-ux-leadership-fixes
**Goal**: SC-010. Copy and close keep the creator signed in. Surface meets contrast. Password row keeps a clear gap.

## Independent Test

Create a member. Click "Copy password". Close with "I have saved it". Confirm the admin session stays active.

## TDD Fail-First Proof

Tests came first. New tests failed before the fix and pass after it.

- T026 Vitest before fix: 1 failed, 13 passed in `Members.create-outcomes-a.test.tsx`. The gap test failed. No `credential-password-row` test id existed.
- T026 Vitest after fix: all pass. No existing test broke.
- T027 Playwright before fix: the gap and contrast test failed against the old reveal (measured contrast 1.17 against the required 4.5 floor; no password-to-button gap existed).
- T027 Playwright after fix: 3 of 3 pass on Chromium against current source.
- Note: `userEvent.setup()` installs its own `navigator.clipboard` stub. Tests that need a missing clipboard must undefine it after setup, not before.

## Per-Task Outcome

- T026: Pass. Added 5 tests to `src/web/src/pages/Members.create-outcomes-a.test.tsx`. Tests cover token preservation through copy and close, no credential write to storage, the 12 to 16px gap, the clipboard fallback, and the session snapshot guard.
- T027: Pass. Created `src/web/e2e/portal-ux-temp-password.spec.ts` with 3 journeys. Journeys cover copy and close with session intact, contrast and gap measurement, and missing-clipboard fallback with session intact.
- T028: Pass. `src/web/src/hooks/useAuth.ts` now exports `readCreatorSession` and `isCreatorSessionIntact`. `useRegister` never writes tokens. The creator store only changes on login, refresh, and logout.
- T029: Pass. `src/web/src/components/CredentialReveal.tsx` copies through the clipboard only. A missing clipboard shows a manual-copy instruction. The panel never writes storage, logs, or URLs. Copy and close never touch the creator session.
- T030: Pass. `src/web/src/pages/members/MemberConfirmDialogs.tsx` stacks dialogs with a 16px gap. Each dialog renders on the light high-contrast surface.
- T031: Pass. Targeted runs are green. This file records SC-010.

## SC-010 Confirmation

- Contrast: password text `#0f172a` on surface `#ffffff` gives about 17.8 to 1. The e2e run asserts 4.5 to 1 or more and passes. The warning callout uses `#92400e` on `#ffffff` and also passes.
- Gap: the password row uses `gap-4` (16px) with wrap. The e2e run asserts 12px or more and passes. Long strings wrap without overlap at 375px width.
- Session: copy and close keep `accessToken` and `refreshToken` unchanged. No redirect to `/login` occurs. The Vitest and Playwright runs confirm this.

## Targeted Runs

Run from `src/web/`:

```bash
npx vitest run src/pages/Members.create-outcomes-a.test.tsx src/components/CredentialReveal.test.tsx src/hooks/useAuth.test.tsx src/pages/Members.outcomes-a.test.tsx src/pages/Members.outcomes-b.test.tsx src/pages/Members.create-outcomes-b.test.tsx src/pages/Members.delete-admin.test.tsx src/pages/Members.dialog-shell.test.tsx
```

Result: 8 files pass. 67 tests pass. Zero fail.

```bash
npx eslint src/pages/Members.create-outcomes-a.test.tsx src/components/CredentialReveal.tsx src/hooks/useAuth.ts src/pages/members/MemberConfirmDialogs.tsx e2e/portal-ux-temp-password.spec.ts
```

Result: clean. Zero warnings.

```bash
PLAYWRIGHT_BASE_URL=http://localhost:3101 npx playwright test e2e/portal-ux-temp-password.spec.ts --project=chromium
```

Result: 3 pass. Zero fail. The run used a local Vite dev server with mocked `/api/**` responses. The shared `:3000` preview serves a stale build and was not used.

## Size Conformance

- `src/web/src/components/CredentialReveal.tsx`: 98 lines. Limit is 180.
- `src/web/src/hooks/useAuth.ts`: 164 lines. Limit is 200.
- `src/web/src/pages/members/MemberConfirmDialogs.tsx`: 72 lines. Limit is 180.
- New functions stay at or below 35 lines.
