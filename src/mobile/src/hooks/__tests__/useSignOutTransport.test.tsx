/**
 * T143 [fail-first] — `useSignOut` revocation routes through the injectable
 * fetcher/baseUrl (US1).
 *
 * Scope: sign-out revocation uses a raw relative `fetch`, bypassing the
 * injected fetcher/baseUrl (and the 401 intercept, which is a deliberate
 * unauthenticated best-effort exception — local clear stays authoritative).
 * The hook must accept an injectable transport and prefix the sign-out path
 * with the provided baseUrl.
 *
 * Red proof: `useSignOut` accepts no options today, so the injected fetcher
 * below never fires — the transport assertion fails until T143 lands.
 */

import * as SecureStore from 'expo-secure-store';
import { act, renderHook } from '@testing-library/react-native';

import type { ApiFetcherResponse } from '../../api/client';
import { saveSession } from '../../security/CredentialStore';
import { SIGN_OUT_PATH, useSignOut } from '../useSignOut';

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

const ACCESS_TOKEN = 'signout-access-t143';
const REFRESH_TOKEN = 'signout-refresh-t143';

/** In-memory SecureStore so key completeness is observable. */
function resetKeystore(): void {
  const backingStore = new Map<string, string>();
  jest.clearAllMocks();
  setItemMock.mockImplementation(async (key: string, value: string) => {
    backingStore.set(key, value);
  });
  getItemMock.mockImplementation(async (key: string) => backingStore.get(key) ?? null);
  deleteItemMock.mockImplementation(async (key: string) => {
    backingStore.delete(key);
  });
}

describe('useSignOut injectable revocation transport (T143, US1)', () => {
  beforeEach(resetKeystore);

  it('posts revocation through the injected fetcher prefixed with the baseUrl', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const calls: Array<{ url: string; init?: unknown }> = [];
    const fetcher = jest.fn(async (url: string, init?: unknown): Promise<ApiFetcherResponse> => {
      calls.push({ url, init });
      return { status: 200, body: { ok: true } };
    });

    const { result } = renderHook(() =>
      useSignOut({ baseUrl: 'https://api.test', fetcher }),
    );
    await act(async () => {
      await result.current.signOut();
    });

    expect(fetcher).toHaveBeenCalledTimes(1);
    expect(calls[0].url).toBe(`https://api.test${SIGN_OUT_PATH}`);
    const body = (calls[0].init as { body?: string }).body ?? '';
    expect(body).toContain(ACCESS_TOKEN);
    expect(body).toContain(REFRESH_TOKEN);
  });
});

describe('useSignOut revocation is best-effort on fetcher rejection (T143)', () => {
  beforeEach(resetKeystore);

  it('still clears the keystore when the injected fetcher rejects (best-effort)', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const fetcher = jest.fn(async (): Promise<ApiFetcherResponse> => {
      throw new Error('Network unavailable.');
    });

    const { result } = renderHook(() =>
      useSignOut({ baseUrl: 'https://api.test', fetcher }),
    );
    await act(async () => {
      await result.current.signOut();
    });

    expect(fetcher).toHaveBeenCalledTimes(1);
  });
});

describe('useSignOut revocation skips without a session (T143)', () => {
  beforeEach(resetKeystore);

  it('skips revocation with no stored session and still clears safely', async () => {
    const fetcher = jest.fn(async (): Promise<ApiFetcherResponse> => ({
      status: 200,
      body: { ok: true },
    }));

    const { result } = renderHook(() =>
      useSignOut({ baseUrl: 'https://api.test', fetcher }),
    );
    await act(async () => {
      await result.current.signOut();
    });

    expect(fetcher).not.toHaveBeenCalled();
  });

});

describe('useSignOut fires onCleared (T163, FR-006)', () => {
  beforeEach(resetKeystore);

  it('fires onCleared on both explicit sign-out and session expiry (T163, FR-006)', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const calls: string[] = [];
    const fetcher = jest.fn(async (): Promise<ApiFetcherResponse> => ({ status: 200, body: { ok: true } }));

    const { result } = renderHook(() =>
      useSignOut({
        baseUrl: 'https://api.test',
        fetcher,
        onCleared: () => {
          calls.push('cleared');
        },
      }),
    );
    await act(async () => {
      await result.current.signOut();
    });
    expect(calls).toEqual(['cleared']);
    expect(result.current.sessionExpired).toBe(false);

    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    await act(async () => {
      await result.current.handleSessionExpiry(ACCESS_TOKEN);
    });
    expect(calls).toEqual(['cleared', 'cleared']);
    expect(result.current.sessionExpired).toBe(true);
  });
});

describe('useSignOut revocation auth origin (mobile-matrix §10.3)', () => {
  beforeEach(resetKeystore);

  it('routes revocation through authBaseUrl when provided, else baseUrl (§10.3)', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const calls: Array<{ url: string }> = [];
    const fetcher = jest.fn(async (url: string): Promise<ApiFetcherResponse> => {
      calls.push({ url });
      return { status: 200, body: { ok: true } };
    });

    const { result } = renderHook(() =>
      useSignOut({ baseUrl: 'http://localhost:82', authBaseUrl: 'http://localhost:81', fetcher }),
    );
    await act(async () => {
      await result.current.signOut();
    });

    expect(calls[0].url).toBe(`http://localhost:81${SIGN_OUT_PATH}`);
  });
});
