/**
 * T081-C mobile global-coverage slice for `useSignOut`.
 *
 * Closes the three uncovered lines reported by the coverage gate:
 *   - `revokeServerSession` early return when no fetch transport exists
 *     (no injected fetcher AND no platform `fetch`)
 *   - `signOutAndClear` fall-through when `readSession` itself throws
 *     (locked/failing keystore read still clears instead of rejecting)
 *   - `clearExpiry` resetting the expired render state after a fresh sign-in
 *
 * Runner: Jest + React Native Testing Library. Strict TS. `expo-secure-store`
 * is mocked with an in-memory Map (same pattern as `useSignOut.test.tsx`).
 */

import * as SecureStore from 'expo-secure-store';
import { act, renderHook } from '@testing-library/react-native';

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

const ACCESS_TOKEN = 'coverage-access-t081c';
const REFRESH_TOKEN = 'coverage-refresh-t081c';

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

describe('useSignOut branch coverage (T081-C): no fetch transport', () => {
  beforeEach(resetKeystore);

  it('resolves with a local clear when no fetch transport exists (best-effort revoke skips)', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });

    const slot = globalThis as unknown as { fetch?: unknown };
    const originalFetch = slot.fetch;
    slot.fetch = undefined;
    try {
      const { result } = renderHook(() => useSignOut());
      await act(async () => {
        await result.current.signOut();
      });
      expect(await readSession()).toBeNull();
      expect(result.current.sessionExpired).toBe(false);
    } finally {
      slot.fetch = originalFetch;
    }
  });
});

describe('useSignOut branch coverage (T081-C): locked read and clearExpiry', () => {
  beforeEach(resetKeystore);

  it('falls through to the local clear when the keystore read throws (revocation skipped, no reject)', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const fetcher = jest.fn(async () => ({ status: 200, body: { ok: true } }));
    getItemMock.mockRejectedValueOnce(new Error('keystore locked on read'));

    const { result } = renderHook(() => useSignOut({ baseUrl: 'https://api.test', fetcher }));
    await act(async () => {
      await result.current.signOut();
    });

    expect(fetcher).not.toHaveBeenCalled();
    expect(await readSession()).toBeNull();
    expect(result.current.sessionExpired).toBe(false);
  });

  it('clearExpiry resets the expired render state without touching the keystore', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const { result } = renderHook(() => useSignOut());

    await act(async () => {
      await result.current.handleSessionExpiry(ACCESS_TOKEN);
    });
    expect(result.current.sessionExpired).toBe(true);

    act(() => {
      result.current.clearExpiry();
    });
    expect(result.current.sessionExpired).toBe(false);
    expect(await readSession()).toBeNull();
  });
});
