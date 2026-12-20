/**
 * Odin round 5 session-scoped guards for the shell tier read:
 * - an in-flight tier read that resolves after an account switch must not
 *   re-apply the previous account's snapshot;
 * - the persisted snapshot is cleared with the session so the next account
 *   is not measured against the previous account's tier (false denial);
 * - a superseded read never routes to denial, purges, or writes the keystore.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { act, renderHook, waitFor } from '@testing-library/react-native';

import type { ApiClient, ApiFetcher, ApiFetcherResponse } from '../../api/client';
import type { AuthSession } from '../../api/types';
import { readSession } from '../../security/CredentialStore';
import {
  readTierSnapshot,
  TIER_SNAPSHOT_KEY,
  TIER_STATUS_PATH,
  type TierSnapshot,
} from '../../security/tierSession';
import { SIGN_IN_ROUTE, STATUS_ROUTE } from '../routes';
import { useShellState } from '../useShellState';
import { refreshShellTier } from '../tierRefresh';

jest.mock('expo-secure-store', () => ({
  getItemAsync: jest.fn(),
  setItemAsync: jest.fn(),
  deleteItemAsync: jest.fn(),
}));

jest.mock('../../security/CredentialStore', () => ({
  saveSession: jest.fn(async () => undefined),
  readSession: jest.fn(async () => null),
  clearSession: jest.fn(async () => undefined),
}));

const getItemMock = SecureStore.getItemAsync as unknown as jest.Mock;
const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;
const deleteItemMock = SecureStore.deleteItemAsync as unknown as jest.Mock;
const readSessionMock = readSession as unknown as jest.Mock;

let keystore: Map<string, string>;

beforeEach(() => {
  keystore = new Map();
  readSessionMock.mockReset();
  readSessionMock.mockResolvedValue(null);
  getItemMock.mockReset();
  setItemMock.mockReset();
  deleteItemMock.mockReset();
  getItemMock.mockImplementation(async (key: string) => keystore.get(key) ?? null);
  setItemMock.mockImplementation(async (key: string, value: string) => {
    keystore.set(key, value);
  });
  deleteItemMock.mockImplementation(async (key: string) => {
    keystore.delete(key);
  });
});

function jwt(claims: Record<string, unknown>): string {
  const encode = (value: object): string =>
    Buffer.from(JSON.stringify(value)).toString('base64url');
  return `${encode({ alg: 'none' })}.${encode(claims)}.signature`;
}

function memberSession(): AuthSession {
  return {
    accessToken: jwt({ authorities: ['ROLE_MEMBER'], sub: 'member-1' }),
    refreshToken: 'refresh',
    rotationRequired: false,
    credentialState: 'ACTIVE',
  };
}

function deferred<T>(): {
  promise: Promise<T>;
  resolve: (value: T) => void;
  reject: (error: unknown) => void;
} {
  let resolve: (value: T) => void = () => undefined;
  let reject: (error: unknown) => void = () => undefined;
  const promise = new Promise<T>((settle, fail) => {
    resolve = settle;
    reject = fail;
  });
  return { promise, resolve, reject };
}

const VERIFIED: TierSnapshot = {
  tier: 'VERIFIED_COMMUNICANT',
  churchId: 'church-a',
  version: 3,
  suspended: false,
  revoked: false,
};

function tierDenial(): Record<string, unknown> {
  return {
    status: 403,
    error: 'Forbidden',
    code: 'AUTHZ_FORBIDDEN',
    message: 'Access denied',
    path: TIER_STATUS_PATH,
    correlationId: 'corr-tier-cancel',
  };
}

describe('useShellState tier epoch (Odin round 5)', () => {
  it('drops a tier response that resolves after the account switch', async () => {
    const tierRead = deferred<ApiFetcherResponse>();
    let tierCalls = 0;
    const fetcher: ApiFetcher = jest.fn(async (url: string) => {
      if (url.endsWith(TIER_STATUS_PATH)) {
        tierCalls += 1;
        return tierRead.promise;
      }
      return { status: 200, body: {} };
    });
    const { result } = renderHook(() => useShellState({ fetcher }));

    act(() => result.current.handleAuthSuccess(memberSession()));
    await waitFor(() => expect(tierCalls).toBe(1));
    await act(async () => {
      await result.current.handleSwitchAccount();
    });
    await waitFor(() => expect(result.current.currentRoute).toBe(SIGN_IN_ROUTE));

    await act(async () => {
      tierRead.resolve({
        status: 200,
        body: { tier: 'VERIFIED_COMMUNICANT', churchId: 'church-a' },
      });
      await tierRead.promise;
    });

    expect(result.current.tierSnapshot).toBeUndefined();
    expect(result.current.canSeeContributionsTab).toBe(false);
    expect(keystore.size).toBe(0);
  });
});

describe('useShellState persisted tier reset (Odin round 5)', () => {
  it('clears the persisted snapshot on switch so the next account is not falsely denied', async () => {
    readSessionMock.mockResolvedValueOnce(memberSession());
    const fetcher = jest.fn(async (url: string) =>
      url.endsWith(TIER_STATUS_PATH)
        ? { status: 200, body: { tier: 'VERIFIED_COMMUNICANT', churchId: 'church-a' } }
        : { status: 200, body: {} },
    );
    const { result } = renderHook(() =>
      useShellState({ fetcher: fetcher as unknown as ApiFetcher }),
    );
    await waitFor(() => expect(result.current.tierSnapshot?.tier).toBe('VERIFIED_COMMUNICANT'));
    expect(await readTierSnapshot()).not.toBeNull();

    await act(async () => {
      await result.current.handleSwitchAccount();
    });
    expect(await readTierSnapshot()).toBeNull();

    fetcher.mockImplementation(async (url: string) =>
      url.endsWith(TIER_STATUS_PATH)
        ? { status: 200, body: { tier: 'GUEST', churchId: 'church-a' } }
        : { status: 200, body: {} },
    );
    act(() => result.current.handleAuthSuccess(memberSession()));
    await waitFor(() => expect(result.current.tierSnapshot?.tier).toBe('GUEST'));
    expect(result.current.currentRoute).toBe(STATUS_ROUTE);
  });
});

function stubClient(request: jest.Mock): ApiClient {
  return { request } as unknown as ApiClient;
}

describe('refreshShellTier cancellation: previous read', () => {
  it('does not request or apply when cancelled during the previous-snapshot read', async () => {
    const readGate = deferred<string | null>();
    getItemMock.mockImplementationOnce(() => readGate.promise);
    const request = jest.fn();
    const setSnapshot = jest.fn();
    const onRevoked = jest.fn();
    let cancelled = false;

    const running = refreshShellTier(stubClient(request), setSnapshot, onRevoked, () => cancelled);
    cancelled = true;
    readGate.resolve(null);
    await running;

    expect(request).not.toHaveBeenCalled();
    expect(setSnapshot).not.toHaveBeenCalled();
    expect(onRevoked).not.toHaveBeenCalled();
  });
});

describe('refreshShellTier cancellation: late response', () => {
  it('drops a denial that arrives after cancellation without purging or routing', async () => {
    keystore.set(TIER_SNAPSHOT_KEY, JSON.stringify(VERIFIED));
    const requestGate = deferred<unknown>();
    const request = jest.fn(() => requestGate.promise);
    const setSnapshot = jest.fn();
    const onRevoked = jest.fn();
    let cancelled = false;

    const running = refreshShellTier(stubClient(request), setSnapshot, onRevoked, () => cancelled);
    await waitFor(() => expect(request).toHaveBeenCalledTimes(1));
    cancelled = true;
    requestGate.reject(tierDenial());
    await running;

    expect(setSnapshot).not.toHaveBeenCalled();
    expect(onRevoked).not.toHaveBeenCalled();
    expect(keystore.has(TIER_SNAPSHOT_KEY)).toBe(true);
  });
});

describe('refreshShellTier cancellation: keystore writes', () => {
  it('drops a privilege loss cancelled during its keystore writes', async () => {
    keystore.set(TIER_SNAPSHOT_KEY, JSON.stringify(VERIFIED));
    const request = jest.fn(async () => ({ tier: 'GUEST', churchId: 'church-a', version: 4 }));
    const setSnapshot = jest.fn();
    const onRevoked = jest.fn();
    let cancelled = false;
    setItemMock.mockImplementation(async (key: string, value: string) => {
      keystore.set(key, value);
      cancelled = true;
    });

    await refreshShellTier(stubClient(request), setSnapshot, onRevoked, () => cancelled);

    expect(onRevoked).not.toHaveBeenCalled();
    expect(setSnapshot).not.toHaveBeenCalled();
    // The save was already queued when the switch landed; teardown's delete
    // queues after it, so this late write is self-healing. What must never
    // happen is a save queued AFTER the clear (next test).
    expect(JSON.parse(keystore.get(TIER_SNAPSHOT_KEY) ?? 'null')).toMatchObject({ tier: 'GUEST' });
  });

  it('does not re-persist a snapshot when cancelled during the clear', async () => {
    keystore.set(TIER_SNAPSHOT_KEY, JSON.stringify(VERIFIED));
    const request = jest.fn(async () => ({ tier: 'GUEST', churchId: 'church-a', version: 4 }));
    const setSnapshot = jest.fn();
    const onRevoked = jest.fn();
    let cancelled = false;
    deleteItemMock.mockImplementation(async (key: string) => {
      keystore.delete(key);
      cancelled = true;
    });

    await refreshShellTier(stubClient(request), setSnapshot, onRevoked, () => cancelled);

    // The switch superseded the read while the clear was awaiting: saving
    // after it would re-persist the previous account's snapshot on top of
    // the teardown delete.
    expect(keystore.has(TIER_SNAPSHOT_KEY)).toBe(false);
    expect(setItemMock).not.toHaveBeenCalled();
    expect(onRevoked).not.toHaveBeenCalled();
    expect(setSnapshot).not.toHaveBeenCalled();
  });
});

describe('refreshShellTier privilege loss', () => {
  it('routes and purges when the loss belongs to the current session', async () => {
    keystore.set(TIER_SNAPSHOT_KEY, JSON.stringify(VERIFIED));
    const request = jest.fn(async () => ({ tier: 'GUEST', churchId: 'church-a', version: 4 }));
    const setSnapshot = jest.fn();
    const onRevoked = jest.fn();

    await refreshShellTier(stubClient(request), setSnapshot, onRevoked, () => false);

    expect(onRevoked).toHaveBeenCalledTimes(1);
    expect(setSnapshot).toHaveBeenCalledWith(expect.objectContaining({ tier: 'GUEST' }));
  });
});
