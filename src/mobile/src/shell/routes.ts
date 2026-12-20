// Shell route constants (028-platform-stabilization T009: extracted from
// App.tsx so the composition file stays inside the 180-line view ceiling;
// T112: verification routes resolve through the status feature entry point so
// the shell never imports feature internals).

import { isRestrictedRoute, RESTRICTED_ROUTES, STATUS_ROUTE } from '../features/status';

export { ROTATION_ROUTE } from '../api/client';
export { STATUS_ROUTE };
export { TIER_DENIAL_ROUTE } from '../security/tierGuard';

/**
 * Group B bottom tab bar (002-right/005): general announcements feed route.
 * Non-restricted, so the verification gate never bounces it to the status
 * route - Guests in the assigned church read general announcements per the
 * tier matrix.
 */
export const ANNOUNCEMENTS_ROUTE = '/announcements';

/** T144 default sign-in target: `handleSignIn` navigates here when no `onSignIn` is provided. */
export const SIGN_IN_ROUTE = '/sign-in';

/**
 * T162 onboarding target (FR-002): `StatusScreen onStartOnboarding` navigates
 * here, `handleAuthSuccess` navigates here when the post-rotation session
 * still misses the PROFILE requirement, and the shell renders the real
 * `OnboardingScreen` on the shared client here.
 */
export const ONBOARDING_ROUTE = '/onboarding';

/** Canonical restricted contributions route. */
export const [CONTRIBUTIONS_ROUTE = '/restricted/contributions'] = RESTRICTED_ROUTES;

/**
 * Member routes render inside the member experience (T112): the status,
 * announcements, and restricted contributions destinations compose through
 * `MemberNavigator` with feature views. Every other route keeps its legacy
 * guest screen.
 */
export function isMemberRoute(route: string): boolean {
  if (route === STATUS_ROUTE) return true;
  if (route === ANNOUNCEMENTS_ROUTE) return true;
  return isRestrictedRoute(route);
}
