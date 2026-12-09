/**
 * Mobile tier route-table tests (member classification tiers, Decision 2).
 *
 * Scope: `tierGuardRoutes.ts` route decisions plus `stripRoutePath` query/hash
 * handling. `tierGuard.ts` stays the single public home and `tierGuard.test.ts`
 * stays untouched (module header contract); this file covers the extracted
 * table module directly: every blocked list, the null-tier fail-closed rule,
 * the VERIFIED open rule, and the bare-pathname normalization on both sides.
 *
 * Runner: Jest per src/mobile/jest.config.js. Strict TS.
 */

import {
  GUEST_BLOCKED_ROUTES,
  isPathBlockedForTier,
  STANDARD_BLOCKED_ROUTES,
  stripRoutePath,
  type RouteTier,
} from '../tierGuardRoutes';
import { TIER_DENIAL_ROUTE } from '../tierGuard';

describe('stripRoutePath', () => {
  it('leaves a bare pathname unchanged', () => {
    expect(stripRoutePath('/sermons/s-77')).toBe('/sermons/s-77');
    expect(stripRoutePath('/announcements')).toBe('/announcements');
  });

  it('strips a query string from the decision pathname', () => {
    expect(stripRoutePath('/sermons/s-77?churchId=a')).toBe('/sermons/s-77');
  });

  it('strips a hash fragment from the decision pathname', () => {
    expect(stripRoutePath('/communicant#queue')).toBe('/communicant');
  });

  it('strips a query and hash together, keeping the bare subpath', () => {
    expect(stripRoutePath('/sermons/s-77?churchId=a#player')).toBe('/sermons/s-77');
  });
});

describe('isPathBlockedForTier fail-closed core', () => {
  it('blocks every route for a null tier, including open and denial routes', () => {
    expect(isPathBlockedForTier(null, '/announcements')).toBe(true);
    expect(isPathBlockedForTier(null, '/sermons')).toBe(true);
    expect(isPathBlockedForTier(null, TIER_DENIAL_ROUTE)).toBe(true);
  });

  it('never blocks a Verified Communicant, even on communicant subpaths', () => {
    const verified: RouteTier = 'VERIFIED_COMMUNICANT';
    expect(isPathBlockedForTier(verified, '/communicant')).toBe(false);
    expect(isPathBlockedForTier(verified, '/communicant/queue')).toBe(false);
    expect(isPathBlockedForTier(verified, '/sermons/s-77')).toBe(false);
    expect(isPathBlockedForTier(verified, '/contributions')).toBe(false);
    expect(isPathBlockedForTier(verified, '/announcements/targeted')).toBe(false);
  });
});

describe('isPathBlockedForTier per-tier tables', () => {
  it('blocks every Guest entry exactly, plus subpaths and query variants', () => {
    for (const route of GUEST_BLOCKED_ROUTES) {
      expect(isPathBlockedForTier('GUEST', route)).toBe(true);
      expect(isPathBlockedForTier('GUEST', `${route}/s-77`)).toBe(true);
      expect(isPathBlockedForTier('GUEST', stripRoutePath(`${route}?churchId=a`))).toBe(true);
    }
    expect(isPathBlockedForTier('GUEST', '/announcements')).toBe(false);
    expect(isPathBlockedForTier('GUEST', '/tier-denied')).toBe(false);
  });

  it('matches blocked prefixes on segment boundaries, not string prefixes', () => {
    expect(isPathBlockedForTier('GUEST', '/sermons2')).toBe(false);
    expect(isPathBlockedForTier('GUEST', '/sermon')).toBe(false);
    expect(isPathBlockedForTier('GUEST', '/communicant-extra')).toBe(false);
  });

  it('blocks Standard Members only from the communicant table', () => {
    for (const route of STANDARD_BLOCKED_ROUTES) {
      expect(isPathBlockedForTier('STANDARD_MEMBER', route)).toBe(true);
      expect(isPathBlockedForTier('STANDARD_MEMBER', `${route}/queue`)).toBe(true);
    }
    expect(isPathBlockedForTier('STANDARD_MEMBER', '/sermons')).toBe(false);
    expect(isPathBlockedForTier('STANDARD_MEMBER', '/sermons/s-77')).toBe(false);
    expect(isPathBlockedForTier('STANDARD_MEMBER', '/contributions')).toBe(false);
    expect(isPathBlockedForTier('STANDARD_MEMBER', '/announcements/targeted')).toBe(false);
    expect(isPathBlockedForTier('STANDARD_MEMBER', '/announcements')).toBe(false);
  });
});
