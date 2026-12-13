# Contract: Locale Keys (Portal UX and Layout Fixes)

**Feature**: `023-portal-ux-layout-fixes`
**Date**: 2026-12-13
**Language rule**: ASD-STE100.
**Owner**: WS-A adds all keys. WS-B and WS-C consume keys only. Target files: `src/web/src/shared/i18n/*.json` (en, es, fr, ha, ig, tiv, yo).

## New keys

| Key | English copy | Notes |
|-----|--------------|-------|
| `firstLogin.signInAgainAction` | Sign in with new password | Button label in refresh-failure banner. All locales need translation. |
| `dashboard.fallbackUnavailable` | Unable to load | Default widget fallback. Replaces technical reason strings. |
| `dashboard.fallbackGuidance` | Please contact your technical team if this persists. | Guidance under fallback. All locales need translation. |
| `profile.accessDeniedTitle` | Access denied | Title of true-denial panel. |
| `profile.accessDeniedBody` | Contact your church administrator for access. | Body of true-denial panel. No Retry button pairs with this panel. |

## Existing keys (no change, for reference)

- `firstLogin.signInAgain`: "Your password changed, but the session could not be refreshed. Sign in with the new password."
- `dashboard.unavailable`: stays for logic only. UI must not render raw reason strings such as `dashboard.unavailableReasons.NO_PROVIDER_CONFIGURED`.
- `onboarding.steps.*`: step labels feed the stepper array.
