# Baseline viewport coverage (T004)

Date: 2026-12-07.
Source: `src/web/e2e/helpers/viewport-matrix.ts`.
Matrix today has three widths only.
Covered widths: 375, 768, 1920.
Gap widths: 320, 1280, 1440, 3840.

## Covered

- 375 px is covered. Matrix `mobile` entry is 375 x 667.
- 768 px is covered. Matrix `tablet` entry is 768 x 1024.
- 1920 px is covered. Matrix `desktop` entry is 1920 x 1080.
- Playwright config defaults to 1920 x 1080 for all four browsers.
- Playwright adds `chromium-tablet` at 768 x 1024 and `chromium-mobile` at 375 x 812.
- Responsive specs assert overflow and clipping at these three widths.
- Specs using the matrix: `ui-polish-contrast-responsive-audit.spec.ts`, `ui-polish-locale-audit.spec.ts`, `ui-polish-profile.spec.ts`, `ui-polish-members.spec.ts`, `ui-polish-buttons.spec.ts`, `ui-polish-church-detail.spec.ts`, `ui-polish-admins.spec.ts`.
- Smoke specs also set 375, 768, 1920 directly: `accessibility-responsive.spec.ts`, `auth-ux.spec.ts`.

## Gaps

- 320 px is a gap. No e2e spec sets a 320 px viewport.
- 1280 px is a gap for responsive checks. One journey uses 1280 x 900 without overflow or clipping asserts.
- 1440 px is a gap. No e2e spec sets a 1440 px viewport.
- 3840 px is a gap. No e2e spec sets a 3840 px viewport.
- The 320 px matches in the repo are email length and CSS card minimum, not viewport coverage.
- The 1440 px matches are manual probe scripts, not e2e specs.

## Evidence

- `VIEWPORT_MATRIX` defines `desktop` 1920, `tablet` 768, `mobile` 375.
- `runViewportMatrix` asserts horizontal overflow and clipped controls at each matrix width.
- `member-onboarding-hardening.spec.ts` line 348 uses 1280 x 900 for the mocked journey only.
- Grep for 320, 1280, 1440, 3840 in `src/web/e2e` finds no responsive coverage for those widths.
