/**
 * T062 mobile keystore tier session tests (member classification tiers, US4).
 *
 * Scope: the system never grants stale privilege after downgrade (FR-021).
 * Every refresh re-reads the tier from authoritative server-side data. A
 * downgraded, suspended, or revoked snapshot reports privilege lost and the
 * persisted snapshot moves to the fresh tier at once, so no stale tier stays
 * readable from the keystore.
 *
 * Runner: Jest per src/mobile/jest.config.js. Strict TS. `expo-secure-store`
 * is mocked with an in-memory Map per the CredentialStore test pattern.
 */

import * as SecureStore from 'expo-secure-store';

import {
  clearTierSnapshot,
  hasLostPrivilege,
  parseTierSnapshot,
  readTierSnapshot,
  refreshTierSession,
  saveTierSnapshot,
  TIER_SNAPSHOT_KEY,
  type TierSnapshot,
} from '../tierSession';

jest.mock('expo-secure-store', () => ({
  setItemAsync: jest.fn(),
  getItemAsync: jest.fn(),
  deleteItemAsync: jest.fn(),
}));
// NOTE: this mock is intentionally NON-virtual. `expo-secure-store` is a
// pinned resolvable dependency, so no virtual stand-in is needed. A virtual
// mock intermittently resolves to a *separate* module record for
// `../tierSession` in full serial runs (`npx jest src --runInBand`): the SUT
// then binds the real (or automocked) entry while the test holds the mock,
// writes go nowhere observable (`setItemAsync` records 0 calls) and
// read-backs return null even though the test-side mock is coherent. The
// non-virtual registration keys off the real resolved path, so the test and
// the SUT always share the single mock instance (verified: no real
// `expo-secure-store` entry in `require.cache`, green in isolation and in
// full serial context).

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;
const getItemMock = SecureStore.getItemAsync as unknown as jest.Mock;
const deleteItemMock = SecureStore.deleteItemAsync as unknown as jest.Mock;

const CHURCH_A = 'church-a';

/**
 * Per-test keystore reset: `mockReset` (not just `mockClear`) drops any
 * implementation possibly left by an earlier test, then fresh
 * implementations close over a fresh backing store, so no test can observe
 * another test's writes.
 */
function resetKeystore(): void {
  const backingStore = new Map<string, string>();
  setItemMock.mockReset();
  getItemMock.mockReset();
  deleteItemMock.mockReset();
  setItemMock.mockImplementation(async (key: string, value: string) => {
    backingStore.set(key, value);
  });
  getItemMock.mockImplementation(async (key: string) => backingStore.get(key) ?? null);
  deleteItemMock.mockImplementation(async (key: string) => {
    backingStore.delete(key);
  });
}

function verifiedSnapshot(): TierSnapshot {
  return { tier: 'VERIFIED_COMMUNICANT', churchId: CHURCH_A, version: 3, suspended: false, revoked: false };
}

function standardBody(): Record<string, unknown> {
  return { tier: 'STANDARD_MEMBER', churchId: CHURCH_A, version: 4, suspended: false };
}

function denialBody(): Record<string, unknown> {
  return {
    status: 403,
    error: 'Forbidden',
    code: 'AUTHZ_FORBIDDEN',
    message: 'Access denied',
    path: '/api/v1/members/me/tier',
    correlationId: 'corr-tier-1',
  };
}

describe('parseTierSnapshot', () => {
  it('parses a full snapshot and defaults version to zero', () => {
    expect(parseTierSnapshot({ tier: 'GUEST', churchId: CHURCH_A })).toEqual({
      tier: 'GUEST',
      churchId: CHURCH_A,
      version: 0,
      suspended: false,
      revoked: false,
    });
  });

  it('returns null fail-closed for unknown tiers and missing church scope', () => {
    expect(parseTierSnapshot({ tier: 'ADMIN', churchId: CHURCH_A })).toBeNull();
    expect(parseTierSnapshot({ tier: 'GUEST' })).toBeNull();
    expect(parseTierSnapshot(null)).toBeNull();
    expect(parseTierSnapshot('GUEST')).toBeNull();
  });
});

describe('TierSession keystore (US4, FR-021, FR-022)', () => {
  beforeEach(resetKeystore);

  it('round-trips the snapshot through the encrypted keystore only', async () => {
    await saveTierSnapshot(verifiedSnapshot());
    expect(setItemMock).toHaveBeenCalledWith(TIER_SNAPSHOT_KEY, expect.any(String));
    expect(await readTierSnapshot()).toEqual(verifiedSnapshot());
  });

  it('returns null after clear and for malformed blobs', async () => {
    await saveTierSnapshot(verifiedSnapshot());
    await clearTierSnapshot();
    expect(await readTierSnapshot()).toBeNull();
    await SecureStore.setItemAsync(TIER_SNAPSHOT_KEY, 'not-json{{{');
    expect(await readTierSnapshot()).toBeNull();
  });

  it('returns null when the keystore read fails', async () => {
    getItemMock.mockImplementationOnce(async () => {
      throw new Error('Store is locked.');
    });
    expect(await readTierSnapshot()).toBeNull();
  });

  it('never throws when the keystore write or delete fails', async () => {
    setItemMock.mockImplementationOnce(async () => {
      throw new Error('Store is locked.');
    });
    await expect(saveTierSnapshot(verifiedSnapshot())).resolves.toBeUndefined();
    deleteItemMock.mockImplementationOnce(async () => {
      throw new Error('Store is locked.');
    });
    await expect(clearTierSnapshot()).resolves.toBeUndefined();
  });

});

describe('TierSession refresh privilege (US4): downgrade and suspension', () => {
  beforeEach(resetKeystore);

  it('reports privilege lost on downgrade and persists the fresh tier', async () => {
    const previous = verifiedSnapshot();
    await saveTierSnapshot(previous);
    const client = { request: jest.fn(async () => standardBody()) };

    const result = await refreshTierSession(client, previous);

    expect(result.privilegeLost).toBe(true);
    expect(result.snapshot).toMatchObject({ tier: 'STANDARD_MEMBER', version: 4 });
    expect(await readTierSnapshot()).toMatchObject({ tier: 'STANDARD_MEMBER', version: 4 });
  });

  it('reports privilege lost on new suspension and on revocation denial', async () => {
    const previous = verifiedSnapshot();
    const suspendedClient = {
      request: jest.fn(async () => ({ tier: 'VERIFIED_COMMUNICANT', churchId: CHURCH_A, version: 4, suspended: true })),
    };
    const suspended = await refreshTierSession(suspendedClient, previous);
    expect(suspended.privilegeLost).toBe(true);

    const revokedClient = {
      request: jest.fn(async () => {
        throw denialBody();
      }),
    };
    const revoked = await refreshTierSession(revokedClient, previous);
    expect(revoked.privilegeLost).toBe(true);
    expect(revoked.snapshot).toBeNull();
    expect(await readTierSnapshot()).toBeNull();
  });

});

describe('TierSession refresh privilege (US4): keep and rethrow', () => {
  beforeEach(resetKeystore);

  it('keeps privilege on same-tier refresh and upgrades', async () => {
    const previous = verifiedSnapshot();
    const sameClient = { request: jest.fn(async () => ({ ...verifiedSnapshot(), version: 4 })) };
    const same = await refreshTierSession(sameClient, previous);
    expect(same.privilegeLost).toBe(false);
    expect(same.snapshot).toMatchObject({ tier: 'VERIFIED_COMMUNICANT' });
  });

  it('rethrows non-denial failures without persisting stale privilege', async () => {
    const previous = verifiedSnapshot();
    const offlineClient = {
      request: jest.fn(async () => {
        throw new Error('Network unavailable.');
      }),
    };
    await expect(refreshTierSession(offlineClient, previous)).rejects.toThrow('Network unavailable.');
    expect(await readTierSnapshot()).toBeNull();
  });

});

describe('TierSession refresh privilege (US4): cancellation contract', () => {
  beforeEach(resetKeystore);

  it('resolves the cancelled shape and never fires the callback when cancelled during the denial clear', async () => {
    const previous = verifiedSnapshot();
    await saveTierSnapshot(previous);
    const onPrivilegeLost = jest.fn();
    const client = {
      request: jest.fn(async () => {
        throw denialBody();
      }),
    };
    let cancelled = false;
    deleteItemMock.mockImplementation(async () => {
      cancelled = true;
    });

    const result = await refreshTierSession(client, previous, onPrivilegeLost, () => cancelled);

    expect(result).toEqual({ snapshot: null, privilegeLost: false });
    expect(onPrivilegeLost).not.toHaveBeenCalled();
  });

  it('resolves the cancelled shape and never fires the callback when cancelled during the privilege-loss save', async () => {
    const previous = verifiedSnapshot();
    await saveTierSnapshot(previous);
    const onPrivilegeLost = jest.fn();
    const client = { request: jest.fn(async () => standardBody()) };
    let cancelled = false;
    setItemMock.mockImplementation(async () => {
      cancelled = true;
    });

    const result = await refreshTierSession(client, previous, onPrivilegeLost, () => cancelled);

    expect(result).toEqual({ snapshot: null, privilegeLost: false });
    expect(onPrivilegeLost).not.toHaveBeenCalled();
  });
});

describe('TierSession refresh privilege (US4): cancellation on the keep path', () => {
  beforeEach(resetKeystore);

  it('resolves the cancelled shape when cancelled during the keep save', async () => {
    const previous = verifiedSnapshot();
    const client = { request: jest.fn(async () => ({ ...verifiedSnapshot(), version: 4 })) };
    let cancelled = false;
    setItemMock.mockImplementation(async () => {
      cancelled = true;
    });

    const result = await refreshTierSession(client, previous, undefined, () => cancelled);

    expect(result).toEqual({ snapshot: null, privilegeLost: false });
  });
});

describe('TierSession parsing edge shapes (US4)', () => {
  beforeEach(resetKeystore);

  it('parses numeric church ids and reports tier-null snapshots as lost', () => {
    expect(parseTierSnapshot({ tier: 'GUEST', churchId: 42 })).toMatchObject({ tier: 'GUEST', churchId: '42' });
    const previous = verifiedSnapshot();
    const revoked = { tier: null, churchId: CHURCH_A, version: 5, suspended: false, revoked: false } as const;
    expect(hasLostPrivilege(previous, { ...revoked, tier: null })).toBe(true);
  });

  it('detects church scope change as privilege lost', () => {
    expect(hasLostPrivilege(verifiedSnapshot(), { ...verifiedSnapshot(), churchId: 'church-b' })).toBe(true);
    expect(hasLostPrivilege(null, verifiedSnapshot())).toBe(false);
    expect(hasLostPrivilege(verifiedSnapshot(), null)).toBe(true);
  });

});

describe('TierSession refresh privilege (US4): revoked and malformed bodies', () => {
  beforeEach(resetKeystore);

  it('treats a revoked body as no tier and clears the stored snapshot', async () => {
    const previous = verifiedSnapshot();
    await saveTierSnapshot(previous);
    const revokedBody = { revoked: true, churchId: CHURCH_A, version: 5 };
    const client = { request: jest.fn(async () => revokedBody) };

    const result = await refreshTierSession(client, previous);

    expect(result.privilegeLost).toBe(true);
    expect(result.snapshot).toMatchObject({ tier: null, revoked: true });
    expect(parseTierSnapshot({ revoked: true })).toBeNull();
  });

  it('clears the snapshot when the server body is malformed', async () => {
    const previous = verifiedSnapshot();
    await saveTierSnapshot(previous);
    const client = { request: jest.fn(async () => ({})) };

    const result = await refreshTierSession(client, previous);

    expect(result.snapshot).toBeNull();
    expect(result.privilegeLost).toBe(true);
    expect(await readTierSnapshot()).toBeNull();
  });

});

describe('TierSession refresh privilege (US4): gated reads', () => {
  beforeEach(resetKeystore);

  it('fails closed on a gated (undefined) read: clears the snapshot and reports lost, never stale', async () => {
    // ASD-STE100 (020, N4): the rotation gate refused the read, so no
    // authoritative tier exists — keeping `previous` would surface a stale
    // tier (revoked reads as content, VERIFIED reads as denial).
    const previous = verifiedSnapshot();
    await saveTierSnapshot(previous);
    const onPrivilegeLost = jest.fn();
    const client = { request: jest.fn(async () => undefined) };

    const result = await refreshTierSession(client, previous, onPrivilegeLost);

    expect(result).toEqual({ snapshot: null, privilegeLost: true });
    expect(onPrivilegeLost).toHaveBeenCalledTimes(1);
    expect(await readTierSnapshot()).toBeNull();
  });

});

describe('TierSession refresh privilege (US4): first read', () => {
  beforeEach(resetKeystore);

  it('fails closed on a gated first read without reporting privilege lost', async () => {
    const client = { request: jest.fn(async () => undefined) };

    const result = await refreshTierSession(client, null);

    expect(result).toEqual({ snapshot: null, privilegeLost: false });
    expect(await readTierSnapshot()).toBeNull();
  });

  it('treats a first-read denial as no privilege without reporting privilege lost (stale-token)', async () => {
    const deniedClient = {
      request: jest.fn(async () => {
        throw denialBody();
      }),
    };

    const result = await refreshTierSession(deniedClient, null);

    expect(result).toEqual({ snapshot: null, privilegeLost: false });
    expect(await readTierSnapshot()).toBeNull();
  });
});
