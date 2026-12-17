// Refresh-path privilege-loss coverage: `onPrivilegeLost` fires exactly
// once per loss (downgrade, denial, malformed body) and never on keep or
// first read, so the shell purges restricted cache at once. Asserts exact
// cache key removals through a stub store.
//
// Runner: Jest plus the TierSession keystore mock pattern. Strict TS.

import * as SecureStore from 'expo-secure-store';

import { purgeRestrictedCache, RESTRICTED_CACHE_KEYS, type TierCacheStore } from '../../api/tierPurge';
import { refreshTierSession, type TierSnapshot } from '../tierSession';

jest.mock('expo-secure-store', () => ({
  setItemAsync: jest.fn(),
  getItemAsync: jest.fn(),
  deleteItemAsync: jest.fn(),
}));

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;
const getItemMock = SecureStore.getItemAsync as unknown as jest.Mock;
const deleteItemMock = SecureStore.deleteItemAsync as unknown as jest.Mock;

const CHURCH_A = 'church-a';

function verifiedSnapshot(): TierSnapshot {
  return { tier: 'VERIFIED_COMMUNICANT', churchId: CHURCH_A, version: 3, suspended: false, revoked: false };
}

function installKeystore(): void {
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

function purgeHarness(): { store: TierCacheStore; removed: jest.Mock; onPrivilegeLost: jest.Mock } {
  const removed = jest.fn(async (_key: string) => undefined);
  const store: TierCacheStore = { removeItem: removed };
  const onPrivilegeLost = jest.fn(() => {
    void purgeRestrictedCache(store);
  });
  return { store, removed, onPrivilegeLost };
}

/** Flushes the fire-and-forget purge so removals land before assertions. */
async function flushPurge(): Promise<void> {
  await new Promise((resolve) => setTimeout(resolve, 0));
}

function denialBody(): Record<string, unknown> {  return {
    status: 403,
    error: 'Forbidden',
    code: 'AUTHZ_FORBIDDEN',
    message: 'Access denied',
    path: '/api/v1/members/me/tier',
    correlationId: 'corr-purge-1',
  };
}

describe('refreshTierSession privilege-loss purge wiring', () => {
  beforeEach(() => {
    installKeystore();
  });

  it('fires once and purges every restricted key on downgrade', async () => {
    const { removed, onPrivilegeLost } = purgeHarness();
    const client = {
      request: jest.fn(async () => ({ tier: 'STANDARD_MEMBER', churchId: CHURCH_A, version: 4, suspended: false })),
    };

    const result = await refreshTierSession(client, verifiedSnapshot(), onPrivilegeLost);

    expect(result.privilegeLost).toBe(true);
    expect(onPrivilegeLost).toHaveBeenCalledTimes(1);
    await flushPurge();
    expect(removed).toHaveBeenCalledTimes(RESTRICTED_CACHE_KEYS.length);
    expect(removed.mock.calls.map((call) => call[0]).sort()).toEqual([...RESTRICTED_CACHE_KEYS].sort());
  });

  it('fires once and purges on new suspension', async () => {
    const { removed, onPrivilegeLost } = purgeHarness();
    const client = {
      request: jest.fn(async () => ({ tier: 'VERIFIED_COMMUNICANT', churchId: CHURCH_A, version: 4, suspended: true })),
    };

    const result = await refreshTierSession(client, verifiedSnapshot(), onPrivilegeLost);

    expect(result.privilegeLost).toBe(true);
    expect(onPrivilegeLost).toHaveBeenCalledTimes(1);
    await flushPurge();
    expect(removed).toHaveBeenCalledTimes(RESTRICTED_CACHE_KEYS.length);
  });

});

describe('refreshTierSession privilege-loss purge: denials and malformed bodies', () => {
  beforeEach(() => {
    installKeystore();
  });

  it('fires once and purges on revocation denial with a previous snapshot', async () => {
    const { removed, onPrivilegeLost } = purgeHarness();
    const client = {
      request: jest.fn(async () => {
        throw denialBody();
      }),
    };

    const result = await refreshTierSession(client, verifiedSnapshot(), onPrivilegeLost);

    expect(result).toEqual({ snapshot: null, privilegeLost: true });
    expect(onPrivilegeLost).toHaveBeenCalledTimes(1);
    await flushPurge();
    expect(removed).toHaveBeenCalledTimes(RESTRICTED_CACHE_KEYS.length);
  });

  it('fires once and purges when the server body is malformed', async () => {
    const { removed, onPrivilegeLost } = purgeHarness();
    const client = { request: jest.fn(async () => ({})) };

    const result = await refreshTierSession(client, verifiedSnapshot(), onPrivilegeLost);

    expect(result).toEqual({ snapshot: null, privilegeLost: true });
    expect(onPrivilegeLost).toHaveBeenCalledTimes(1);
    await flushPurge();
    expect(removed).toHaveBeenCalledTimes(RESTRICTED_CACHE_KEYS.length);
  });

});

describe('refreshTierSession privilege-loss purge: no purge cases', () => {
  beforeEach(() => {
    installKeystore();
  });

  it('stays silent with no purge on same-tier refresh', async () => {
    const { removed, onPrivilegeLost } = purgeHarness();
    const client = { request: jest.fn(async () => ({ ...verifiedSnapshot(), version: 4 })) };

    const result = await refreshTierSession(client, verifiedSnapshot(), onPrivilegeLost);

    expect(result.privilegeLost).toBe(false);
    expect(onPrivilegeLost).not.toHaveBeenCalled();
    expect(removed).not.toHaveBeenCalled();
  });

  it('stays silent with no purge on first-read denial', async () => {
    const { removed, onPrivilegeLost } = purgeHarness();
    const client = {
      request: jest.fn(async () => {
        throw denialBody();
      }),
    };

    const result = await refreshTierSession(client, null, onPrivilegeLost);

    expect(result).toEqual({ snapshot: null, privilegeLost: false });
    expect(onPrivilegeLost).not.toHaveBeenCalled();
    expect(removed).not.toHaveBeenCalled();
  });
});
