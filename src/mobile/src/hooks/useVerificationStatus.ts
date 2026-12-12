// Mobile verification gate hook for feature 019 (member mobile onboarding).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.
//
// Scope: FR-306 (enable restricted features only for `verified`), FR-307 (block
// navigation to restricted features for all other statuses), research R-06
// (four-value verification machine with navigation plus backend gates).
//
// Contract authority:
// `specs/019-member-mobile-onboarding/contracts/verification-contract.md`
//   - Section 2.1: exactly four status values (`onboarding_incomplete`,
//     `pending_verification`, `verified`, `rejected`); `rejected` carries at
//     least one reason.
//   - Section 4 (V2): contributions, the restricted member directory, and
//     restricted workflows grant access only to `verified` members within
//     their own church. Missing or unknown status denies with `STATUS_GATED`.
//     Strict user scope (020): the mobile shell keeps contributions only —
//     directory_restricted/workflows_restricted tabs and routes are removed.
//   - Section 4.3: the app enables restricted navigation only for `verified`;
//     the server decision is authoritative for direct calls too.
//
// Two-layer gate (mirrors the `useRotationGuard` pattern from FR-002/FR-003):
// this guard is a convenience only — the backend `403 STATUS_GATED` denial
// (see `MemberRestrictedController`) is authoritative and fail-closed.

import { useEffect } from 'react';
import { errorCodeOf, type VerificationStatusValue } from '../api/types';

/** Navigation route for the verification status screen. */
export const STATUS_ROUTE = '/status';

/**
 * Canonical restricted route: contributions only (strict user scope:
 * auth + contributions + announcements + notifications).
 * directory_restricted/workflows_restricted tabs and routes are removed
 * entirely. Only `verified` members may open it (FR-306); every other
 * status redirects to {@link STATUS_ROUTE} (FR-307). Matching is
 * exact-path (query string stripped), so an adjacent route never opens
 * by accident.
 */
export const RESTRICTED_ROUTES: readonly string[] = ['/restricted/contributions'];

/**
 * Status input accepted by the gate. `VerificationStatusValue` covers the four
 * stored values; a plain `string` covers unknown stored values (fail closed);
 * `null`/`undefined` covers missing status (V1 read in flight or absent row),
 * which also fails closed per verification-contract section 4.4.
 */
export type VerificationGateStatus = VerificationStatusValue | string | null | undefined;

/**
 * E2E-only verification override. The Detox shell has no verification-status
 * source wired into `App` (the prop defaults to null), so the giving spec sets
 * `EXPO_PUBLIC_E2E_VERIFICATION_STATUS=verified` in the Metro environment.
 * The value is inlined by the Expo bundler; unset (or any non-dev build, via
 * the `__DEV__` gate below) fails closed, where {@link canAccessRestricted}
 * keeps its exact contract. Client-side only: the server `STATUS_GATED`
 * denial stays authoritative.
 */
function e2eVerificationOverrideActive(): boolean {
  const devSlot = globalThis as unknown as { __DEV__?: unknown };
  if (devSlot.__DEV__ !== true) return false;
  return process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS === 'verified';
}

/**
 * Pure access decision: `true` iff `status` is exactly `verified`. Every other
 * input — `onboarding_incomplete`, `pending_verification`, `rejected`,
 * missing (`null`/`undefined`), or unknown — returns `false` (fail closed).
 * The dev-only E2E override above is the single exception and never ships set.
 */
export function canAccessRestricted(status: VerificationGateStatus): boolean {
  return status === 'verified' || e2eVerificationOverrideActive();
}

/**
 * Pure route decision: `true` iff `currentRoute` is a restricted route
 * (exact pathname match, query string stripped) AND `status` is not
 * `verified`. Non-restricted routes (including {@link STATUS_ROUTE} itself,
 * so there is no redirect loop) never redirect.
 */
export function isRestrictedRoute(currentRoute: string): boolean {
  // T196: strip the #fragment as well as the query string, so
  // `/restricted/contributions#x` still counts as restricted.
  const pathname = currentRoute.split('?')[0]?.split('#')[0];
  return pathname !== undefined && RESTRICTED_ROUTES.includes(pathname);
}

/**
 * Pure redirect decision used by {@link useVerificationStatus}: `true` iff
 * the current route is restricted and the member must not open it. An absent
 * or unknown status redirects because the backend gate is authoritative and
 * fail-closed.
 */
export function shouldRedirectToStatus(
  status: VerificationGateStatus,
  currentRoute: string,
): boolean {
  // T196: strip the #fragment as well as the query string, so `/status#done`
  // counts as the status route (no redirect loop).
  const pathname = currentRoute.split('?')[0]?.split('#')[0];
  if (pathname === STATUS_ROUTE) return false;
  return isRestrictedRoute(currentRoute) && !canAccessRestricted(status);
}

/**
 * Matches ONLY the exact authoritative V2 denial: numeric `status` 403 plus
 * the machine code `STATUS_GATED` read from the server `code` slot (legacy
 * bodies carrying the code in `error` are tolerated). Other 403 codes (e.g.
 * `ROTATION_REQUIRED`), other statuses carrying the same code, and near-miss
 * codes all return `false`. Mirrors `isRotationRequiredError` in
 * `src/mobile/src/api/client.ts`.
 */
export function isVerificationGatedError(value: unknown): boolean {
  if (typeof value !== 'object' || value === null) return false;
  const record = value as Record<string, unknown>;
  return record.status === 403 && errorCodeOf(record) === 'STATUS_GATED';
}

/**
 * Route-guard hook: navigates to {@link STATUS_ROUTE} exactly when
 * {@link shouldRedirectToStatus} is true, and never navigates while already
 * on the status route (no redirect loop). Convenience only — the backend V2
 * gate denies every bypass attempt (deep link, cached screen, direct API
 * call) with authoritative `403 STATUS_GATED`.
 */
export function useVerificationStatus(
  status: VerificationGateStatus,
  currentRoute: string,
  navigate: (route: string) => void,
): void {
  useEffect(() => {
    if (shouldRedirectToStatus(status, currentRoute)) {
      navigate(STATUS_ROUTE);
    }
  }, [status, currentRoute, navigate]);
}
