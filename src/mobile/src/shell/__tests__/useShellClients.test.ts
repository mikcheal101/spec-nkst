/**
 * Shell client wiring: the shared gated client marks the shell limited on a
 * rotation denial, keeps the first gated state on repeat denials, and never
 * touches the network while limited. Also covers the latest-value ref.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { act, renderHook } from '@testing-library/react-native';
import type { SetStateAction } from 'react';

import type { ApiFetcher } from '../../api/client';
import type { AuthSession, SecurityState } from '../../api/types';
import { ROTATION_ROUTE } from '../routes';
import { useLatestRef, useShellClients } from '../useShellClients';

jest.mock('expo-secure-store', () => ({
  setItemAsync: jest.fn(),
  getItemAsync: jest.fn(),
  deleteItemAsync: jest.fn(),
}));

const GATED_STATE: SecurityState = {
  mustChangePassword: true,
  onboardingRequired: true,
  onboardingMissing: ['PASSWORD'],
  credentialState: 'TEMPORARY',
  credentialEpoch: 0,
};

function limitedSession(): AuthSession {
  return {
    accessToken: 'limited-access',
    refreshToken: 'limited-refresh',
    rotationRequired: true,
    credentialState: 'TEMPORARY',
  };
}

interface DenialHarness {
  fetcher: jest.Mock;
  setCurrentRoute: jest.Mock;
  setSecurityState: jest.Mock;
  deny: () => Promise<void>;
  gatedState: () => SecurityState | null;
}

/** Wires the hook with a state setter that applies updaters like React. */
function denialHarness(): DenialHarness {
  const fetcher = jest.fn();
  const setCurrentRoute = jest.fn();
  let state: SecurityState | null = null;
  const applyUpdate = (update: SetStateAction<SecurityState | null>): void => {
    state = typeof update === 'function' ? update(state) : update;
  };
  const setSecurityState = jest.fn(applyUpdate);
  const { result } = renderHook(() =>
    useShellClients({
      apiBaseUrl: 'http://api.example',
      authBaseUrl: 'http://auth.example',
      fetcher: fetcher as ApiFetcher,
      setCurrentRoute,
      setSecurityState,
    }),
  );
  result.current.apiClient.setSession(limitedSession());
  const deny = async (): Promise<void> => {
    await act(async () => {
      await result.current.apiClient.request('/api/v1/members/me/profile');
    });
  };
  return { fetcher, setCurrentRoute, setSecurityState, deny, gatedState: () => state };
}

describe('useLatestRef', () => {
  it('tracks the latest value across rerenders', () => {
    const { result, rerender } = renderHook(({ value }: { value: number }) => useLatestRef(value), {
      initialProps: { value: 1 },
    });
    expect(result.current.current).toBe(1);
    rerender({ value: 2 });
    expect(result.current.current).toBe(2);
  });
});

describe('useShellClients rotation denial', () => {
  it('marks the shell gated and stays off the network', async () => {
    const harness = denialHarness();
    await harness.deny();
    expect(harness.gatedState()).toEqual(GATED_STATE);
    expect(harness.setCurrentRoute).toHaveBeenCalledWith(ROTATION_ROUTE);
    expect(harness.fetcher).not.toHaveBeenCalled();
  });

  it('keeps the first gated state on a repeat denial', async () => {
    const harness = denialHarness();
    await harness.deny();
    const first = harness.gatedState();
    await harness.deny();
    expect(harness.setSecurityState).toHaveBeenCalledTimes(2);
    expect(harness.gatedState()).toBe(first);
    expect(harness.setCurrentRoute).toHaveBeenCalledTimes(2);
  });
});
