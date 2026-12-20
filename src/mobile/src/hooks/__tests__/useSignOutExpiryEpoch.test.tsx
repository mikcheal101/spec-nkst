/**
 * M2: a late session-expiry callback must not wipe a session that was
 * created after it started. The auth epoch advances on clearExpiry (auth
 * success) and on signOut; a changed stored token also invalidates it.
 *
 * Runner: Jest + React Native Testing Library. `expo-secure-store` is mocked
 * with an in-memory Map.
 */

import * as SecureStore from 'expo-secure-store';
import { act, renderHook, waitFor } from '@testing-library/react-native';

import type { ApiFetcherResponse } from '../../api/client';
import { readSession, saveSession } from '../../security/CredentialStore';
import { useSignOut } from '../useSignOut';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  })
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;
const getItemMock = SecureStore.getItemAsync as unknown as jest.Mock;
const deleteItemMock = SecureStore.deleteItemAsync as unknown as jest.Mock;

// Module scope so a test can interleave a save with a slow clear.
let backingStore = new Map<string, string>();

function resetKeystore(): void {
  backingStore = new Map<string, string>();
  jest.clearAllMocks();
  setItemMock.mockImplementation(async (key: string, value: string) => {
    backingStore.set(key, value);
  });
  getItemMock.mockImplementation(async (key: string) => backingStore.get(key) ?? null);
  deleteItemMock.mockImplementation(async (key: string) => {
    backingStore.delete(key);
  });
}

function deferred(): { promise: Promise<ApiFetcherResponse>; resolve: (value: ApiFetcherResponse) => void } {
  let resolve: (value: ApiFetcherResponse) => void = () => undefined;
  const promise = new Promise<ApiFetcherResponse>((settle) => {
    resolve = settle;
  });
  return { promise, resolve };
}

const OLD_SESSION = { accessToken: 'old-access', refreshToken: 'old-refresh' };
const NEW_SESSION = { accessToken: 'new-access', refreshToken: 'new-refresh' };

/** Holds the next keystore delete until the returned release runs. */
function holdNextDelete(): () => void {
  let release: () => void = () => undefined;
  const gate = new Promise<void>((resolve) => {
    release = resolve;
  });
  const realDelete = deleteItemMock.getMockImplementation() as (key: string) => Promise<void>;
  deleteItemMock.mockImplementationOnce(async (key: string) => {
    await gate;
    await realDelete(key);
  });
  return release;
}

describe('useSignOut expiry epoch (M2)', () => {
  beforeEach(resetKeystore);

  it('does not clear a newer session when clearExpiry ran during the expiry call', async () => {
    await saveSession(OLD_SESSION);
    const gate = deferred();
    const fetcher = jest.fn(() => gate.promise);
    const { result } = renderHook(() => useSignOut({ baseUrl: 'https://api.test', fetcher }));

    let expiry: Promise<void> = Promise.resolve();
    act(() => {
      expiry = result.current.handleSessionExpiry(OLD_SESSION.accessToken);
    });
    await waitFor(() => expect(fetcher).toHaveBeenCalledTimes(1));

    act(() => result.current.clearExpiry());
    await saveSession(NEW_SESSION);
    await act(async () => {
      gate.resolve({ status: 200, body: { ok: true } });
      await expiry;
    });

    expect(result.current.sessionExpired).toBe(false);
    expect((await readSession())?.accessToken).toBe(NEW_SESSION.accessToken);
  });

});

describe('useSignOut slow clear (Odin round 8)', () => {
  beforeEach(resetKeystore);

  it('keeps a session saved during a slow clear and never fires onCleared', async () => {
    await saveSession(OLD_SESSION);
    const onCleared = jest.fn();
    const fetcher = jest.fn(async (): Promise<ApiFetcherResponse> => ({ status: 200, body: {} }));
    const { result } = renderHook(() =>
      useSignOut({ baseUrl: 'https://api.test', fetcher, onCleared }),
    );

    // Hold the first keystore delete until the new session is saved, so the
    // save lands exactly inside the clear window (auth success does this).
    const releaseClear = holdNextDelete();

    let expiry: Promise<void> = Promise.resolve();
    act(() => {
      expiry = result.current.handleSessionExpiry(OLD_SESSION.accessToken);
    });
    await waitFor(() => expect(deleteItemMock).toHaveBeenCalled());

    act(() => {
      result.current.clearExpiry();
      void saveSession(NEW_SESSION);
    });

    await act(async () => {
      releaseClear();
      await expiry;
    });

    expect(onCleared).not.toHaveBeenCalled();
    expect(result.current.sessionExpired).toBe(false);
    expect((await readSession())?.accessToken).toBe(NEW_SESSION.accessToken);
  });
});

describe('useSignOut expiry token identity (M2)', () => {
  beforeEach(resetKeystore);

  it('does not clear when only the stored token changed', async () => {
    await saveSession(OLD_SESSION);
    const gate = deferred();
    const fetcher = jest.fn(() => gate.promise);
    const { result } = renderHook(() => useSignOut({ baseUrl: 'https://api.test', fetcher }));

    let expiry: Promise<void> = Promise.resolve();
    act(() => {
      expiry = result.current.handleSessionExpiry(OLD_SESSION.accessToken);
    });
    await waitFor(() => expect(fetcher).toHaveBeenCalledTimes(1));

    await saveSession(NEW_SESSION);
    await act(async () => {
      gate.resolve({ status: 200, body: { ok: true } });
      await expiry;
    });

    expect(result.current.sessionExpired).toBe(false);
    expect((await readSession())?.accessToken).toBe(NEW_SESSION.accessToken);
  });

  it('still clears and marks expired when nothing changed meanwhile', async () => {
    await saveSession(OLD_SESSION);
    const fetcher = jest.fn(async (): Promise<ApiFetcherResponse> => ({ status: 200, body: {} }));
    const { result } = renderHook(() => useSignOut({ baseUrl: 'https://api.test', fetcher }));

    await act(async () => {
      await result.current.handleSessionExpiry(OLD_SESSION.accessToken);
    });

    expect(result.current.sessionExpired).toBe(true);
    expect(await readSession()).toBeNull();
  });
});

describe('useSignOut expiry sending-session correlation (M2)', () => {
  beforeEach(resetKeystore);

  it('skips revocation and clearing when the 401 was sent by an older session', async () => {
    // The late 401 starts AFTER re-auth: the new epoch/token are current, but
    // the request that failed was sent with the old token.
    await saveSession(NEW_SESSION);
    const fetcher = jest.fn(async (): Promise<ApiFetcherResponse> => ({ status: 200, body: {} }));
    const { result } = renderHook(() => useSignOut({ baseUrl: 'https://api.test', fetcher }));

    await act(async () => {
      await result.current.handleSessionExpiry(OLD_SESSION.accessToken);
    });

    expect(fetcher).not.toHaveBeenCalled();
    expect(result.current.sessionExpired).toBe(false);
    expect((await readSession())?.accessToken).toBe(NEW_SESSION.accessToken);
  });

  it('still revokes and clears when the 401 belongs to the stored session', async () => {
    await saveSession(NEW_SESSION);
    const fetcher = jest.fn(async (): Promise<ApiFetcherResponse> => ({ status: 200, body: {} }));
    const { result } = renderHook(() => useSignOut({ baseUrl: 'https://api.test', fetcher }));

    await act(async () => {
      await result.current.handleSessionExpiry(NEW_SESSION.accessToken);
    });

    expect(fetcher).toHaveBeenCalledTimes(1);
    expect(result.current.sessionExpired).toBe(true);
    expect(await readSession()).toBeNull();
  });
});

describe('useSignOut expiry without token correlation (M2)', () => {
  beforeEach(resetKeystore);

  it('never revokes or clears a stored session for a session-less 401', async () => {
    // No sent token means no correlation is possible: the 401 cannot prove
    // the stored session expired, and clearing it could kill a session that
    // was stored after the request started.
    await saveSession(NEW_SESSION);
    const fetcher = jest.fn(async (): Promise<ApiFetcherResponse> => ({ status: 200, body: {} }));
    const { result } = renderHook(() => useSignOut({ baseUrl: 'https://api.test', fetcher }));

    await act(async () => {
      await result.current.handleSessionExpiry(null);
    });

    expect(fetcher).not.toHaveBeenCalled();
    expect(result.current.sessionExpired).toBe(false);
    expect((await readSession())?.accessToken).toBe(NEW_SESSION.accessToken);
  });

  it('still runs the empty-store expiry path when no session exists', async () => {
    const { result } = renderHook(() => useSignOut({ baseUrl: 'https://api.test', fetcher: jest.fn() }));

    await act(async () => {
      await result.current.handleSessionExpiry(null);
    });

    expect(result.current.sessionExpired).toBe(true);
  });
});
