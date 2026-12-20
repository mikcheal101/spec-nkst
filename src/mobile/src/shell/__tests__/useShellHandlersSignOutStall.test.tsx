/**
 * Odin round 8: a stalled server revoke must not latch the switch-account
 * in-flight guard. The bounded revoke in `useSignOut` settles the sign-out,
 * the local clear still runs, and a second tap is processed.
 *
 * Runner: Jest + React Native Testing Library. `expo-secure-store` is mocked
 * with an in-memory Map.
 */

import * as SecureStore from 'expo-secure-store';
import { act, renderHook } from '@testing-library/react-native';

import type { ApiClient, ApiFetcher, ApiFetcherResponse } from '../../api/client';
import { useSignOut } from '../../hooks/useSignOut';
import { readSession, saveSession } from '../../security/CredentialStore';
import { SIGN_IN_ROUTE } from '../routes';
import { useShellHandlers } from '../useShellHandlers';

jest.mock('expo-secure-store', () => ({
  setItemAsync: jest.fn(),
  getItemAsync: jest.fn(),
  deleteItemAsync: jest.fn(),
}));

jest.mock('../tierRefresh', () => ({ refreshShellTier: jest.fn() }));

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;
const getItemMock = SecureStore.getItemAsync as unknown as jest.Mock;
const deleteItemMock = SecureStore.deleteItemAsync as unknown as jest.Mock;

const SESSION = { accessToken: 'stalled-access', refreshToken: 'stalled-refresh' };

/** In-memory SecureStore so the local clear is observable. */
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

function client(): ApiClient {
  return { setSession: jest.fn() } as unknown as ApiClient;
}

/** Composes the real sign-out hook with the shell handlers, as the App does. */
function useHarness(fetcher: ApiFetcher, setCurrentRoute: (route: string) => void) {
  const signOutState = useSignOut({ baseUrl: 'https://api.test', fetcher });
  return useShellHandlers({
    verificationStatus: 'verified',
    setCurrentRoute,
    apiClient: client(),
    setSecurityState: jest.fn(),
    setTierSnapshot: jest.fn(),
    beginTierRead: () => () => false,
    setMemberDenied: jest.fn(),
    clearExpiry: signOutState.clearExpiry,
    signOut: signOutState.signOut,
  });
}

describe('switch-account guard vs a stalled revoke (Odin round 8)', () => {
  beforeEach(() => {
    resetKeystore();
    jest.useFakeTimers();
  });

  afterEach(() => {
    jest.useRealTimers();
  });

  it('releases the guard and clears locally when the revoke never settles', async () => {
    await saveSession(SESSION);
    // A transport that never settles: no abort support, no rejection.
    const fetcher = jest.fn(() => new Promise<ApiFetcherResponse>(() => undefined));
    const setCurrentRoute = jest.fn();
    const { result } = renderHook(() => useHarness(fetcher, setCurrentRoute));

    await act(async () => {
      result.current.handleSwitchAccount();
    });
    expect(fetcher).toHaveBeenCalledTimes(1);

    // The revoke deadline passes: the sign-out settles and clears locally.
    await act(async () => {
      jest.runOnlyPendingTimers();
    });

    expect(await readSession()).toBeNull();
    expect(setCurrentRoute).toHaveBeenCalledWith(SIGN_IN_ROUTE);
    expect(result.current.switchAccountFailed).toBe(false);

    // The guard is free: a second tap runs a fresh attempt.
    await saveSession(SESSION);
    await act(async () => {
      result.current.handleSwitchAccount();
    });
    expect(fetcher).toHaveBeenCalledTimes(2);
    await act(async () => {
      jest.runOnlyPendingTimers();
    });
    expect(await readSession()).toBeNull();
    expect(setCurrentRoute).toHaveBeenCalledTimes(2);
  });
});
