# Quickstart: Web Portal Access Hardening

**Feature**: `specs/024-web-portal-access-hardening/spec.md`
**Date**: 2026-12-13

## Prerequisites

- Web stack builds (`npm ci`, production build, Vitest, Playwright browsers ready).
- API services run with Testcontainers-backed integration where touched.
- Test users exist for each role: plain baptised member, plain non-baptised member, `ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, and one explicitly assigned leadership title.

## Validate mutual client separation (User Story 1)

1. Sign in as a plain baptised member. Open each protected web route.
2. Expect the inline unauthorized-access page. Expect the session to stay active. Expect no auto-redirect.
3. Call a protected API as the same user. Expect `403 Forbidden` and zero state change.
4. Repeat steps 1–3 as a plain non-baptised member.
5. Sign in as each authorized role (`ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, assigned leadership title). Expect access to permitted pages and APIs.
6. Open member self-service on the mobile application on iOS as a plain member. Expect normal function.
7. Repeat step 6 on Android as a plain member. Expect normal function.
8. Sign in on the mobile application on iOS and Android as each leadership and admin role. Expect denial with a standard error and zero state change.

## Validate first-login sign-out (User Story 2)

1. Open `/first-login` with a rotation-required user.
2. Select sign-out.
3. Expect cleared tokens and state plus redirect to `/login` within 2 seconds.
4. Use back navigation. Expect a fresh sign-in request with no restored session.

## Validate admins removal (User Story 3)

1. Inspect navigation as each role, including `CHURCH_ADMIN`. Expect zero admins page links and zero invite-admin controls.
2. Open the old admins route directly. Expect the standard not-found page with a next action.
3. Call a removed invite-admin endpoint. Expect standard not-found with zero side effects.
4. Run an existing church administrator assignment flow end to end as an authorized role. Expect success. Confirm existing tests for church administrator assignment stay green.

## Validate announcement modal and creation (User Story 4)

1. Open the new announcement modal at 1920px, 768px, and 375px widths.
2. Expect all Priority options (`LOW`, `MEDIUM`, `HIGH`, `URGENT`) fully visible with zero clipping.
3. Expect clear spacing between Priority and `Expires At`.
4. Select visible roles. Expect dark readable text meeting WCAG 2.1 AA contrast.
5. Submit the reference valid payload from `contracts/announcement-create.md`. Expect `201` or `200` and never `500`.
6. Submit each invalid variant (blank title, blank content, bad priority, bad timestamp, unknown role). Expect `400` or `422` with field errors and zero state change.
7. Submit the same valid payload twice with the same idempotency key. Expect one record and the same id on retry.
8. Submit two identical payloads at the same time without a shared idempotency key. Expect one record. Expect `409 Conflict` for the losing submission.

## Validate Baptism control (User Story 5)

1. Open the add-member form at 375px, 768px, and desktop widths.
2. Expect exactly one toggle switch in the Baptism section with clean label alignment.
3. Operate the switch by pointer, touch, and keyboard. Expect reliable toggling and zero clipped text.
4. Expect a 44px minimum touch target, WCAG 2.1 AA contrast, and zero raw Unicode emojis.

## Run gates

- Targeted Vitest, integration, contract, and Playwright suites for each touched flow (see `plan.md` Technical Context).
- Full in-scope suites at release gate with 95% per-layer coverage evidence.
- ESLint, TypeScript strict, Checkstyle, SpotBugs, Semgrep SAST, SCA scans, secret scans with zero blocking findings.
- Playwright across Chrome, Firefox, Safari, Edge, including 375px width and negative security journeys.
- Run all five new specs (`portal-denial.spec.ts`, `announcement-modal.spec.ts`, `first-login-signout.spec.ts`, `admins-removal.spec.ts`, `member-baptism.spec.ts`) across the required browsers and viewports. Extend `test:e2e:ci` or run an explicit matrix command so no new spec stays outside the CI gate.
