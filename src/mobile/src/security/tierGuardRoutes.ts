/**
 * Route-decision tables for the mobile pure tier guard (feature 020).
 *
 * Scope: extracted from `tierGuard.ts` to hold the 200-line logic ceiling
 * without behavior change. Pure data + pure path matching only: no
 * lifecycle, no network, no navigation side effects. `tierGuard.ts` remains
 * the single public home and re-exports the tables, so existing imports keep
 * working and `tierGuard.test.ts` stays untouched.
 *
 * Contract authority: specs/020-member-classification-tiers privilege matrix
 * (spec US1/US2). Fail-closed: unknown tiers deny every route.
 */

/** Resolved tier input for route decisions; null means no access. */
export type RouteTier = 'GUEST' | 'STANDARD_MEMBER' | 'VERIFIED_COMMUNICANT' | null;

/** Restricted routes that Guests never open (spec US1, privilege matrix). */
export const GUEST_BLOCKED_ROUTES: readonly string[] = [
  '/sermons',
  '/contributions',
  '/announcements/targeted',
  '/communicant',
];

/** Restricted routes that Standard Members never open (spec US2). */
export const STANDARD_BLOCKED_ROUTES: readonly string[] = ['/communicant'];

/** Strips query and hash so decisions match the bare pathname. */
export function stripRoutePath(currentRoute: string): string {
  const queryAt = currentRoute.indexOf('?');
  const withoutQuery = queryAt === -1 ? currentRoute : currentRoute.slice(0, queryAt);
  const hashAt = withoutQuery.indexOf('#');
  return hashAt === -1 ? withoutQuery : withoutQuery.slice(0, hashAt);
}

function isBlockedByList(pathname: string, blocked: readonly string[]): boolean {
  return blocked.some((route) => pathname === route || pathname.startsWith(`${route}/`));
}

/** True iff the resolved tier is blocked from the bare pathname. */
export function isPathBlockedForTier(tier: RouteTier, pathname: string): boolean {
  if (tier === null) return true;
  if (tier === 'GUEST') return isBlockedByList(pathname, GUEST_BLOCKED_ROUTES);
  if (tier === 'STANDARD_MEMBER') return isBlockedByList(pathname, STANDARD_BLOCKED_ROUTES);
  return false;
}
