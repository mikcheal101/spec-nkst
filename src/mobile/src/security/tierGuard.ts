/**
 * Pure tier guard: fail-closed access math only. No lifecycle, network,
 * keystore, or navigation; lifecycle lives in `useTierGuard`, refresh in
 * `tierSession`, purge in `api/tierPurge`. Unknown tiers, audiences, church
 * scopes, and cross-church reads deny; revoked loses all access, suspended
 * reads as Guest. Contracts: guard-errors, announcement-filter,
 * tier-transitions, data-model section 9. The backend re-check is
 * authoritative; this never widens the server result set.
 *
 * One shared src/mobile/ codebase serves iOS and Android. Strict TS.
 */

import { errorCodeOf } from '../api/types';
import { isPathBlockedForTier, stripRoutePath } from './tierGuardRoutes';

export { GUEST_BLOCKED_ROUTES, STANDARD_BLOCKED_ROUTES } from './tierGuardRoutes';

/** Tiers from tier-transitions.md. Only these three values grant access. */
export type MemberTier = 'GUEST' | 'STANDARD_MEMBER' | 'VERIFIED_COMMUNICANT';

/** Audiences from announcement-filter.md. Server enums arrive either case. */
export type AnnouncementAudience = 'all' | 'targeted' | 'communicant-only';

/** Machine code of the identical tier denial (guard-errors.md). */
export const TIER_DENIAL_CODE = 'AUTHZ_FORBIDDEN';

/** Human message of the identical tier denial. Never varies per tier. */
export const TIER_DENIAL_MESSAGE = 'Access denied';

/** Navigation route for the denial view with upgrade guidance. */
export const TIER_DENIAL_ROUTE = '/tier-denied';

/** Tier principal carried by the session. Scope binds to one church (FR-002). */
export interface TierPrincipal {
  readonly tier: MemberTier | string | null | undefined;
  readonly churchId: string | number | null | undefined;
  readonly suspended?: boolean;
  readonly revoked?: boolean;
}

/** Resource scope for a church-bound read or deep link. */
export interface TierResourceScope {
  readonly churchId?: string | number | null | undefined;
}

/** Announcement item under the audience filter (announcement-filter.md). */
export interface TierAnnouncement {
  readonly audience: string | null | undefined;
  /** Absent scope never matches a church (fail-closed deny). */
  readonly churchId?: string | number | null | undefined;
  readonly eligibleStandard?: boolean;
}

function normalizeChurchId(value: string | number | null | undefined): string | null {
  if (typeof value === 'string' && value.length > 0) return value;
  if (typeof value === 'number' && Number.isFinite(value)) return String(value);
  return null;
}

/** Normalizes a tier string to the canonical value, or null when unknown. */
export function normalizeTier(value: unknown): MemberTier | null {
  if (value === 'GUEST' || value === 'STANDARD_MEMBER' || value === 'VERIFIED_COMMUNICANT') {
    return value;
  }
  return null;
}

/** Normalizes an audience string of either case to lowercase, or null. */
export function normalizeAudience(value: unknown): AnnouncementAudience | null {
  if (typeof value !== 'string') return null;
  const lowered = value.toLowerCase();
  if (lowered === 'all') return 'all';
  if (lowered === 'targeted') return 'targeted';
  if (lowered === 'communicant-only' || lowered === 'communicant_only') return 'communicant-only';
  return null;
}

/**
 * Effective tier after the control overlay (data-model.md section 9):
 * revoked members hold no tier, suspended members hold Guest-level access.
 */
export function effectiveTier(principal: TierPrincipal | null | undefined): MemberTier | null {
  if (principal === null || principal === undefined) return null;
  if (principal.revoked === true) return null;
  const tier = normalizeTier(principal.tier);
  if (tier === null) return null;
  if (principal.suspended === true) return 'GUEST';
  return tier;
}

/** Rank for downgrade comparison: higher rank means wider privilege. */
export function tierRank(tier: MemberTier | null): number {
  if (tier === 'VERIFIED_COMMUNICANT') return 2;
  if (tier === 'STANDARD_MEMBER') return 1;
  return 0;
}

/** True while the principal keeps at least the given tier after the overlay. */
export function hasTierAtLeast(principal: TierPrincipal | null | undefined, tier: MemberTier): boolean {
  return tierRank(effectiveTier(principal)) >= tierRank(tier);
}

/** True iff both sides resolve to the same non-empty church (FR-002). */
export function isSameChurch(
  principal: TierPrincipal | null | undefined,
  resource: TierResourceScope | null | undefined,
): boolean {
  if (principal === null || principal === undefined) return false;
  if (resource === null || resource === undefined) return false;
  const left = normalizeChurchId(principal.churchId);
  const right = normalizeChurchId(resource.churchId);
  return left !== null && left === right;
}

/** Guest opens only audience `all` in the assigned church (spec US1). */
export function canViewAnnouncement(
  principal: TierPrincipal | null | undefined,
  announcement: TierAnnouncement | null | undefined,
): boolean {
  if (announcement === null || announcement === undefined) return false;
  if (!isSameChurch(principal, announcement)) return false;
  const tier = effectiveTier(principal);
  if (tier === null) return false;
  const audience = normalizeAudience(announcement.audience);
  if (audience === null) return false;
  if (audience === 'all') return true;
  if (tier === 'GUEST') return false;
  if (audience === 'communicant-only') return tier === 'VERIFIED_COMMUNICANT';
  if (tier === 'VERIFIED_COMMUNICANT') return true;
  return announcement.eligibleStandard === true;
}

/** Sermons open only for eligible Standard Members and Communicants. */
export function canOpenSermons(
  principal: TierPrincipal | null | undefined,
  resource: TierResourceScope | null | undefined,
  eligibleStandard: boolean,
): boolean {
  if (!isSameChurch(principal, resource)) return false;
  const tier = effectiveTier(principal);
  if (tier === 'VERIFIED_COMMUNICANT') return true;
  return tier === 'STANDARD_MEMBER' && eligibleStandard;
}

/** Contributions mirror the sermon eligibility rule (privilege matrix). */
export function canOpenContributions(
  principal: TierPrincipal | null | undefined,
  resource: TierResourceScope | null | undefined,
  eligibleStandard: boolean,
): boolean {
  return canOpenSermons(principal, resource, eligibleStandard);
}

/** Communicant-only features open only for Verified Communicants. */
export function canOpenCommunicant(
  principal: TierPrincipal | null | undefined,
  resource: TierResourceScope | null | undefined,
): boolean {
  if (!isSameChurch(principal, resource)) return false;
  return effectiveTier(principal) === 'VERIFIED_COMMUNICANT';
}

/**
 * Matches ONLY the identical tier denial: numeric `status` 403 plus machine
 * code `AUTHZ_FORBIDDEN` in the server `code` slot (guard-errors.md). Legacy
 * bodies carrying the code in `error` are tolerated. Mirrors
 * `isRotationRequiredError` in `src/mobile/src/api/client.ts`.
 */
export function isTierDeniedError(value: unknown): boolean {
  if (typeof value !== 'object' || value === null) return false;
  const record = value as Record<string, unknown>;
  return record.status === 403 && errorCodeOf(record) === TIER_DENIAL_CODE;
}

/** Pure route decision: true iff the route is blocked for the principal tier. */
export function isRouteBlockedForTier(currentRoute: string, principal: TierPrincipal | null | undefined): boolean {
  return isPathBlockedForTier(effectiveTier(principal), stripRoutePath(currentRoute));
}

/** Pure redirect decision for the lifecycle hook: blocked routes redirect. */
export function shouldRedirectToDenial(
  principal: TierPrincipal | null | undefined,
  currentRoute: string,
): boolean {
  if (stripRoutePath(currentRoute) === TIER_DENIAL_ROUTE) return false;
  return isRouteBlockedForTier(currentRoute, principal);
}
