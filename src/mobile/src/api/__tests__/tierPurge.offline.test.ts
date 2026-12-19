/**
 * T066 mobile offline purge tests (member classification tiers, US4).
 *
 * Scope: downgrade or revocation purges cached restricted data (FR-022).
 * An offline open of purged communicant content shows tier guidance and no
 * restricted data stays readable (spec N4, quickstart section 8 N4).
 *
 * Runner: Jest per src/mobile/jest.config.js. Strict TS. The store is an
 * in-memory stub: no device storage, no network.
 */

import {
  isRestrictedCacheKey,
  purgeRestrictedCache,
  RESTRICTED_CACHE_KEYS,
  visibleAnnouncements,
  type TierCacheStore,
} from '../tierPurge';

const CHURCH_A = 'church-a';

function makeStore(keys: readonly string[], failing: readonly string[] = []): {
  store: TierCacheStore;
  remaining: () => string[];
} {
  const backing = new Set<string>(keys);
  const store: TierCacheStore = {
    removeItem: (key: string) => {
      if (failing.includes(key)) throw new Error('Store is locked offline.');
      backing.delete(key);
    },
  };
  return { store, remaining: () => [...backing] };
}

describe('isRestrictedCacheKey', () => {
  it('marks every restricted key and spares general keys', () => {
    for (const key of RESTRICTED_CACHE_KEYS) {
      expect(isRestrictedCacheKey(key)).toBe(true);
    }
    expect(isRestrictedCacheKey('nkst.tier.announcements.general')).toBe(false);
    expect(isRestrictedCacheKey('')).toBe(false);
  });
});

describe('purgeRestrictedCache (US4, FR-022)', () => {
  it('purges restricted keys and keeps general keys', async () => {
    const { store, remaining } = makeStore([
      ...RESTRICTED_CACHE_KEYS,
      'nkst.tier.announcements.general',
      'nkst.member.session.v2',
    ]);

    const removed = await purgeRestrictedCache(store);

    expect(removed).toBe(RESTRICTED_CACHE_KEYS.length);
    expect(remaining()).toEqual(['nkst.tier.announcements.general', 'nkst.member.session.v2']);
  });

  it('is idempotent: a second purge removes the same keys again safely', async () => {
    const { store, remaining } = makeStore([...RESTRICTED_CACHE_KEYS]);
    expect(await purgeRestrictedCache(store)).toBe(RESTRICTED_CACHE_KEYS.length);
    expect(await purgeRestrictedCache(store)).toBe(RESTRICTED_CACHE_KEYS.length);
    expect(remaining()).toEqual([]);
  });

  it('purges the legacy sermons cache left by older builds', async () => {
    const removeItem = jest.fn();
    await purgeRestrictedCache({ removeItem });
    expect(removeItem).toHaveBeenCalledWith('nkst.tier.sermons');
  });

  it('never throws on a locked offline store and still purges the rest', async () => {
    const { store, remaining } = makeStore([...RESTRICTED_CACHE_KEYS], ['nkst.tier.contributions']);
    await expect(purgeRestrictedCache(store)).resolves.toBe(RESTRICTED_CACHE_KEYS.length - 1);
    expect(remaining()).toEqual(['nkst.tier.contributions']);
  });
});

describe('visibleAnnouncements offline filter (spec N4)', () => {
  const cached = [
    { audience: 'all', churchId: CHURCH_A },
    { audience: 'targeted', churchId: CHURCH_A, eligibleStandard: true },
    { audience: 'communicant-only', churchId: CHURCH_A },
  ];

  it('shows only general rows to a downgraded member with guidance upstream', () => {
    const downgraded = { tier: 'STANDARD_MEMBER' as const, churchId: CHURCH_A };
    const visible = visibleAnnouncements(downgraded, cached);
    expect(visible).toHaveLength(2);
    expect(visible.every((item) => item.audience !== 'communicant-only')).toBe(true);
  });

  it('shows no restricted data to a revoked member offline', () => {
    const revoked = { tier: 'GUEST' as const, churchId: CHURCH_A, revoked: true };
    expect(visibleAnnouncements(revoked, cached)).toEqual([]);
  });

  it('shows general rows to a Guest and nothing cross-church', () => {
    const guest = { tier: 'GUEST' as const, churchId: CHURCH_A };
    expect(visibleAnnouncements(guest, cached)).toHaveLength(1);
    const verifiedElsewhere = { tier: 'VERIFIED_COMMUNICANT' as const, churchId: 'church-b' };
    expect(visibleAnnouncements(verifiedElsewhere, cached)).toEqual([]);
  });
});
