/**
 * T024 [fail-first] — Mobile unit tests for the rotation guard hook
 * (redirects every non-rotation route while `mustChangePassword` is true).
 *
 * Scope: FR-002 (force rotation before any onboarding route), FR-003 (force
 * rotation before any authenticated route), research R-01 (two-layer gate:
 * the mobile guard is a convenience only; the backend `403 ROTATION_REQUIRED`
 * denial is authoritative).
 *
 * Fail-first contract: `../useRotationGuard` (T034) does not exist yet, so this
 * suite MUST FAIL with a module-resolution error for `../useRotationGuard`
 * (TS2307 under `tsc --noEmit`, "cannot find module" under Jest) until T034
 * lands. No other new module is imported, so the failure signal stays focused
 * on the missing hook module.
 *
 * Contract this suite pins for T034 (`src/mobile/src/hooks/useRotationGuard.ts`):
 *   - `ROTATION_ROUTE` is exactly `'/rotation'`, matching the API-client gate
 *     (`ROTATION_ROUTE` in `src/mobile/src/api/client.ts`).
 *   - `shouldRedirectToRotation(securityState, currentRoute)` is the pure
 *     redirect decision the hook must use: `true` iff
 *     `securityState?.mustChangePassword === true` AND the route's pathname
 *     (query string stripped) is not `ROTATION_ROUTE`.
 *   - `useRotationGuard(securityState, currentRoute, navigate)` is the hook
 *     itself: it navigates to `ROTATION_ROUTE` exactly when
 *     `shouldRedirectToRotation` is true and never navigates while already on
 *     the rotation route (no redirect loop). Effect-level navigation is covered
 *     by this decision matrix plus Detox T036; an absent/unknown security state
 *     never redirects here because the backend gate is authoritative (R-01).
 *
 * Runner: Jest + React Native Testing Library per plan.md (R-08). The minimal
 * module-scoped `describe`/`it`/`expect` declarations below are a type-only
 * stand-in until the Jest devDeps land; they are erased at compile time, so at
 * runtime the identifiers resolve to the real Jest globals. Being
 * module-scoped, they shadow — and never clash with — a future `@types/jest`
 * install.
 */

import type { SecurityState } from '../../api/types';
import { ROTATION_ROUTE as CLIENT_ROTATION_ROUTE } from '../../api/client';
import {
  ROTATION_ROUTE,
  shouldRedirectToRotation,
  useRotationGuard,
} from '../useRotationGuard';

// --- Minimal Jest ambient stand-in (type-only, erased at compile; see header). ---
declare function describe(name: string, body: () => void): void;
declare function it(name: string, body: () => void | Promise<void>): void;
declare function expect<T>(received: T): {
  toBe(expected: T): void;
  toEqual(expected: unknown): void;
};

// --- Fixtures. ---

/** Limited session state straight after A1 first login (rotation still due). */
function gatedState(): SecurityState {
  return {
    mustChangePassword: true,
    onboardingRequired: true,
    onboardingMissing: ['PASSWORD', 'PROFILE'],
    credentialState: 'TEMPORARY',
    credentialEpoch: 3,
  };
}

/** Full session state after A2 rotation success (gate cleared). */
function clearedState(): SecurityState {
  return {
    mustChangePassword: false,
    onboardingRequired: true,
    onboardingMissing: ['PROFILE'],
    credentialState: 'ACTIVE',
    credentialEpoch: 4,
  };
}

/**
 * Every route the guard must intercept while rotation is due: onboarding
 * routes (FR-002), authenticated routes (FR-003), entry points, deep links,
 * and unknown/empty routes (fail-closed redirect; the backend stays
 * authoritative).
 */
const NON_ROTATION_ROUTES: readonly string[] = [
  '/signin',
  '/',
  '/home',
  '/onboarding',
  '/onboarding/profile',
  '/profile',
  '/status',
  '/members/profile',
  '/members/restricted',
  '/members/directory',
  'myapp://onboarding?member=1',
  '',
];

// --- Tests. ---
describe('rotation guard hook (T024; FR-002/FR-003)', () => {
  it('exposes the single rotation route /rotation, matching the API-client gate', () => {
    expect(ROTATION_ROUTE).toBe('/rotation');
    expect(ROTATION_ROUTE).toBe(CLIENT_ROTATION_ROUTE);
  });

  it('exports useRotationGuard as the route-guard hook', () => {
    expect(typeof useRotationGuard).toBe('function');
  });

  it('redirects every non-rotation route while mustChangePassword is true', () => {
    const state = gatedState();
    for (const route of NON_ROTATION_ROUTES) {
      expect(shouldRedirectToRotation(state, route)).toBe(true);
    }
  });

  it('stays on the rotation route while mustChangePassword is true (no redirect loop)', () => {
    const state = gatedState();
    expect(shouldRedirectToRotation(state, ROTATION_ROUTE)).toBe(false);
    expect(shouldRedirectToRotation(state, `${ROTATION_ROUTE}?fresh=1`)).toBe(false);
  });

  it('redirects no route once rotation completes (mustChangePassword is false)', () => {
    const state = clearedState();
    const routes: readonly string[] = [...NON_ROTATION_ROUTES, ROTATION_ROUTE];
    for (const route of routes) {
      expect(shouldRedirectToRotation(state, route)).toBe(false);
    }
  });
});

describe('rotation guard hook edge shapes (T196, absent state)', () => {
  it('T196 strips #fragment: /rotation#reason is no-redirect', () => {
    const state = gatedState();
    expect(shouldRedirectToRotation(state, '/rotation#reason')).toBe(false);
    expect(shouldRedirectToRotation(state, '/rotation#reason?fresh=1')).toBe(false);
  });

  it('never redirects on an absent security state (convenience-only guard; backend is authoritative)', () => {
    expect(shouldRedirectToRotation(null, '/onboarding')).toBe(false);
    expect(shouldRedirectToRotation(undefined, '/members/restricted')).toBe(false);
    expect(shouldRedirectToRotation(null, ROTATION_ROUTE)).toBe(false);
  });
});
