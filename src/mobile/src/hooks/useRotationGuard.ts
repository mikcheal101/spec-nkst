// Mobile rotation guard hook for feature 019 (member mobile onboarding).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.
//
// Scope: FR-002 (force rotation before any onboarding route), FR-003 (force
// rotation before any authenticated route), research R-01 (two-layer gate:
// this guard is a convenience only; the backend `403 ROTATION_REQUIRED`
// denial is authoritative).
//
// Contract: `ROTATION_ROUTE` is exactly `'/rotation'`, matching the API-client
// gate (`ROTATION_ROUTE` in `src/mobile/src/api/client.ts`).

import { useEffect } from 'react';
import type { SecurityState } from '../api/types';

/** Navigation route for the forced-rotation screen. */
export const ROTATION_ROUTE = '/rotation';

/**
 * Pure redirect decision used by {@link useRotationGuard}: `true` iff
 * `securityState?.mustChangePassword === true` AND the route's pathname
 * (query string stripped) is not {@link ROTATION_ROUTE}. An absent security
 * state never redirects here because the backend gate is authoritative.
 */
export function shouldRedirectToRotation(
  securityState: SecurityState | null | undefined,
  currentRoute: string,
): boolean {
  if (securityState?.mustChangePassword !== true) return false;
  // T196: strip the #fragment as well as the query string, so `/rotation#reason`
  // counts as the rotation route (no redirect loop).
  const pathname = currentRoute.split('?')[0]?.split('#')[0];
  return pathname !== ROTATION_ROUTE;
}

/**
 * Route-guard hook: navigates to {@link ROTATION_ROUTE} exactly when
 * {@link shouldRedirectToRotation} is true, and never navigates while already
 * on the rotation route (no redirect loop).
 */
export function useRotationGuard(
  securityState: SecurityState | null | undefined,
  currentRoute: string,
  navigate: (route: string) => void,
): void {
  useEffect(() => {
    if (shouldRedirectToRotation(securityState, currentRoute)) {
      navigate(ROTATION_ROUTE);
    }
  }, [securityState, currentRoute, navigate]);
}
