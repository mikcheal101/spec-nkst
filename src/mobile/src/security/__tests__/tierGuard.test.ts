/**
 * T014 mobile pure tier guard tests (member classification tiers).
 *
 * Contract authority: `specs/020-member-classification-tiers/contracts/`
 * guard-errors.md (identical 403 `AUTHZ_FORBIDDEN`), announcement-filter.md
 * (visibility per tier), tier-transitions.md (tier values; suspension equals
 * Guest-level; revocation removes all access).
 *
 * Runner: Jest per src/mobile/jest.config.js. Strict TS.
 */

import {
  canOpenCommunicant,
  canOpenContributions,
  canOpenSermons,
  canViewAnnouncement,
  effectiveTier,
  hasTierAtLeast,
  isRouteBlockedForTier,
  isSameChurch,
  isTierDeniedError,
  normalizeAudience,
  normalizeTier,
  shouldRedirectToDenial,
  TIER_DENIAL_CODE,
  TIER_DENIAL_ROUTE,
} from '../tierGuard';

const CHURCH_A = 'church-a';
const CHURCH_B = 'church-b';

describe('normalizeTier', () => {
  it('accepts exactly the three tier values', () => {
    expect(normalizeTier('GUEST')).toBe('GUEST');
    expect(normalizeTier('STANDARD_MEMBER')).toBe('STANDARD_MEMBER');
    expect(normalizeTier('VERIFIED_COMMUNICANT')).toBe('VERIFIED_COMMUNICANT');
  });

  it('rejects unknown, lowercase, missing, and non-string tiers fail-closed', () => {
    expect(normalizeTier('guest')).toBeNull();
    expect(normalizeTier('ADMIN')).toBeNull();
    expect(normalizeTier(null)).toBeNull();
    expect(normalizeTier(undefined)).toBeNull();
    expect(normalizeTier(42)).toBeNull();
  });
});

describe('normalizeAudience', () => {
  it('accepts all audiences in either case', () => {
    expect(normalizeAudience('all')).toBe('all');
    expect(normalizeAudience('ALL')).toBe('all');
    expect(normalizeAudience('targeted')).toBe('targeted');
    expect(normalizeAudience('communicant-only')).toBe('communicant-only');
  });

  it('rejects unknown audiences fail-closed', () => {
    expect(normalizeAudience('general')).toBeNull();
    expect(normalizeAudience(null)).toBeNull();
    expect(normalizeAudience('')).toBeNull();
  });
});

describe('effectiveTier', () => {
  it('keeps the stored tier for active members', () => {
    expect(effectiveTier({ tier: 'GUEST', churchId: CHURCH_A })).toBe('GUEST');
    expect(effectiveTier({ tier: 'VERIFIED_COMMUNICANT', churchId: CHURCH_A })).toBe('VERIFIED_COMMUNICANT');
  });

  it('treats suspended members as Guest-level access', () => {
    expect(effectiveTier({ tier: 'VERIFIED_COMMUNICANT', churchId: CHURCH_A, suspended: true })).toBe('GUEST');
  });

  it('treats revoked members and missing principals as no tier', () => {
    expect(effectiveTier({ tier: 'VERIFIED_COMMUNICANT', churchId: CHURCH_A, revoked: true })).toBeNull();
    expect(effectiveTier(null)).toBeNull();
    expect(effectiveTier(undefined)).toBeNull();
    expect(effectiveTier({ tier: 'LEGACY', churchId: CHURCH_A })).toBeNull();
  });
});

describe('isSameChurch', () => {
  it('matches identical church ids of either type', () => {
    expect(isSameChurch({ tier: 'GUEST', churchId: CHURCH_A }, { churchId: CHURCH_A })).toBe(true);
    expect(isSameChurch({ tier: 'GUEST', churchId: 42 }, { churchId: '42' })).toBe(true);
  });

  it('denies cross-church and missing scope fail-closed', () => {
    expect(isSameChurch({ tier: 'GUEST', churchId: CHURCH_A }, { churchId: CHURCH_B })).toBe(false);
    expect(isSameChurch({ tier: 'GUEST', churchId: null }, { churchId: CHURCH_A })).toBe(false);
    expect(isSameChurch(null, { churchId: CHURCH_A })).toBe(false);
    expect(isSameChurch({ tier: 'GUEST', churchId: CHURCH_A }, null)).toBe(false);
  });
});

describe('canViewAnnouncement', () => {
  it('shows audience all to every tier in the assigned church', () => {
    for (const tier of ['GUEST', 'STANDARD_MEMBER', 'VERIFIED_COMMUNICANT'] as const) {
      expect(canViewAnnouncement({ tier, churchId: CHURCH_A }, { audience: 'all', churchId: CHURCH_A })).toBe(true);
    }
  });

  it('denies Guests every targeted and communicant-only item', () => {
    const guest = { tier: 'GUEST' as const, churchId: CHURCH_A };
    expect(canViewAnnouncement(guest, { audience: 'targeted', churchId: CHURCH_A, eligibleStandard: true })).toBe(false);
    expect(canViewAnnouncement(guest, { audience: 'communicant-only', churchId: CHURCH_A })).toBe(false);
  });

  it('grants targeted only to eligible Standard Members and Communicants', () => {
    const eligible = { audience: 'targeted', churchId: CHURCH_A, eligibleStandard: true };
    const ineligible = { audience: 'targeted', churchId: CHURCH_A, eligibleStandard: false };
    expect(canViewAnnouncement({ tier: 'STANDARD_MEMBER', churchId: CHURCH_A }, eligible)).toBe(true);
    expect(canViewAnnouncement({ tier: 'STANDARD_MEMBER', churchId: CHURCH_A }, ineligible)).toBe(false);
    expect(canViewAnnouncement({ tier: 'VERIFIED_COMMUNICANT', churchId: CHURCH_A }, ineligible)).toBe(true);
  });

  it('denies cross-church, suspended excess, revoked, and unknown audiences', () => {
    expect(canViewAnnouncement({ tier: 'GUEST', churchId: CHURCH_A }, { audience: 'all', churchId: CHURCH_B })).toBe(false);
    const suspended = { tier: 'VERIFIED_COMMUNICANT' as const, churchId: CHURCH_A, suspended: true };
    expect(canViewAnnouncement(suspended, { audience: 'communicant-only', churchId: CHURCH_A })).toBe(false);
    expect(canViewAnnouncement(suspended, { audience: 'all', churchId: CHURCH_A })).toBe(true);
    const revoked = { tier: 'GUEST' as const, churchId: CHURCH_A, revoked: true };
    expect(canViewAnnouncement(revoked, { audience: 'all', churchId: CHURCH_A })).toBe(false);
    expect(canViewAnnouncement({ tier: 'GUEST', churchId: CHURCH_A }, { audience: 'general', churchId: CHURCH_A })).toBe(false);
    expect(canViewAnnouncement({ tier: 'GUEST', churchId: CHURCH_A }, null)).toBe(false);
  });
});

describe('sermon, contribution, and communicant gates', () => {
  it('denies Guests all sermons and contributions', () => {
    const guest = { tier: 'GUEST' as const, churchId: CHURCH_A };
    expect(canOpenSermons(guest, { churchId: CHURCH_A }, true)).toBe(false);
    expect(canOpenContributions(guest, { churchId: CHURCH_A }, true)).toBe(false);
    expect(canOpenCommunicant(guest, { churchId: CHURCH_A })).toBe(false);
  });

  it('grants Standard Members only eligible items and never communicant-only', () => {
    const standard = { tier: 'STANDARD_MEMBER' as const, churchId: CHURCH_A };
    expect(canOpenSermons(standard, { churchId: CHURCH_A }, true)).toBe(true);
    expect(canOpenContributions(standard, { churchId: CHURCH_A }, false)).toBe(false);
    expect(canOpenCommunicant(standard, { churchId: CHURCH_A })).toBe(false);
  });

  it('grants Verified Communicants every same-church restricted feature', () => {
    const verified = { tier: 'VERIFIED_COMMUNICANT' as const, churchId: CHURCH_A };
    expect(canOpenSermons(verified, { churchId: CHURCH_A }, false)).toBe(true);
    expect(canOpenContributions(verified, { churchId: CHURCH_A }, false)).toBe(true);
    expect(canOpenCommunicant(verified, { churchId: CHURCH_A })).toBe(true);
  });

  it('denies cross-church restricted reads for every tier', () => {
    const verified = { tier: 'VERIFIED_COMMUNICANT' as const, churchId: CHURCH_A };
    expect(canOpenSermons(verified, { churchId: CHURCH_B }, true)).toBe(false);
    expect(canOpenContributions(verified, { churchId: CHURCH_B }, true)).toBe(false);
    expect(canOpenCommunicant(verified, { churchId: CHURCH_B })).toBe(false);
  });

  it('ranks tiers so hooks detect privilege loss', () => {
    expect(hasTierAtLeast({ tier: 'STANDARD_MEMBER', churchId: CHURCH_A }, 'GUEST')).toBe(true);
    expect(hasTierAtLeast({ tier: 'GUEST', churchId: CHURCH_A }, 'STANDARD_MEMBER')).toBe(false);
  });
});

describe('isTierDeniedError', () => {
  it('matches only 403 carrying AUTHZ_FORBIDDEN', () => {
    expect(
      isTierDeniedError({ status: 403, error: 'Forbidden', code: TIER_DENIAL_CODE, message: 'Access denied' }),
    ).toBe(true);
    expect(isTierDeniedError({ status: 403, error: TIER_DENIAL_CODE, message: 'Access denied' })).toBe(true);
  });

  it('rejects other statuses, codes, and near misses', () => {
    expect(isTierDeniedError({ status: 401, error: 'Unauthorized', code: TIER_DENIAL_CODE })).toBe(false);
    expect(isTierDeniedError({ status: 403, error: 'Forbidden', code: 'STATUS_GATED' })).toBe(false);
    expect(isTierDeniedError({ status: 403, error: 'Forbidden', code: 'AUTHZ_FORBIDDE' })).toBe(false);
    expect(isTierDeniedError(null)).toBe(false);
    expect(isTierDeniedError('denied')).toBe(false);
  });
});

describe('route guard decisions', () => {
  it('blocks Guests from sermons, contributions, and communicant screens', () => {
    const guest = { tier: 'GUEST' as const, churchId: CHURCH_A };
    expect(isRouteBlockedForTier('/sermons/s-77', guest)).toBe(true);
    expect(isRouteBlockedForTier('/contributions', guest)).toBe(true);
    expect(isRouteBlockedForTier('/communicant', guest)).toBe(true);
    expect(isRouteBlockedForTier('/announcements', guest)).toBe(false);
  });

  it('blocks Standard Members only from communicant screens', () => {
    const standard = { tier: 'STANDARD_MEMBER' as const, churchId: CHURCH_A };
    expect(isRouteBlockedForTier('/communicant/queue', standard)).toBe(true);
    expect(isRouteBlockedForTier('/sermons', standard)).toBe(false);
  });

  it('redirects blocked routes but never loops on the denial route', () => {
    const guest = { tier: 'GUEST' as const, churchId: CHURCH_A };
    expect(shouldRedirectToDenial(guest, '/sermons/s-77')).toBe(true);
    expect(shouldRedirectToDenial(guest, '/announcements')).toBe(false);
    expect(shouldRedirectToDenial(guest, TIER_DENIAL_ROUTE)).toBe(false);
    expect(shouldRedirectToDenial(guest, '/sermons?churchId=a')).toBe(true);
    const verified = { tier: 'VERIFIED_COMMUNICANT' as const, churchId: CHURCH_A };
    expect(shouldRedirectToDenial(verified, '/communicant')).toBe(false);
  });
});
