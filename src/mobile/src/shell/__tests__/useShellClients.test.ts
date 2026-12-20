/**
 * Shell client wiring: the shared gated client marks the shell limited on a
 * rotation denial, keeps the first gated state on repeat denials, and never
 * touches the network while limited. Also covers the latest-value ref, origin
 * routing, and the sign-out/session-expiry hooks the clients call into.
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

interface ShellOptions {
  apiBaseUrl?: string;
  authBaseUrl?: string;
  announcementsBaseUrl?: string;
  fetcher?: jest.Mock;
}

function stubFetcher(): jest.Mock {
  return jest.fn(async () => ({ status: 200, body: { content: [] } }));
}

/** Renders the shell clients with a Jest transport stub. */
function renderShellClients(options: ShellOptions = {}) {
  const fetcher = options.fetcher ?? stubFetcher();
  const { result } = renderHook(() =>
    useShellClients({
      ...options,
      fetcher: fetcher as ApiFetcher,
      setCurrentRoute: jest.fn(),
      setSecurityState: jest.fn(),
    }),
  );
  return { fetcher, result };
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

describe('useShellClients origin wiring', () => {
  it('routes announcement reads through the injected announcements origin', async () => {
    const { fetcher, result } = renderShellClients({
      apiBaseUrl: 'http://api.example',
      authBaseUrl: 'http://auth.example',
      announcementsBaseUrl: 'http://announcements.example',
    });

    await act(async () => {
      await result.current.apiClient.request('/api/v1/announcements?page=0');
    });

    expect(fetcher).toHaveBeenCalledWith(
      'http://announcements.example/api/v1/announcements?page=0',
      expect.objectContaining({ method: 'GET' }),
    );
  });

  it('derives the announcements origin when none is injected', async () => {
    const { fetcher, result } = renderShellClients({ apiBaseUrl: 'http://localhost:82' });

    await act(async () => {
      await result.current.apiClient.request('/api/v1/announcements');
    });

    expect(fetcher).toHaveBeenCalledWith(
      'http://localhost:83/api/v1/announcements',
      expect.objectContaining({ method: 'GET' }),
    );
  });
});

describe('useShellClients session clearing', () => {
  it('drops both in-memory client sessions on explicit sign-out', async () => {
    const { result } = renderShellClients({ apiBaseUrl: 'http://api.example' });
    result.current.apiClient.setSession(limitedSession());
    result.current.signInClient.setSession(limitedSession());

    await act(async () => {
      await result.current.signOut();
    });

    expect(result.current.apiClient.requiresRotation()).toBe(false);
    expect(result.current.signInClient.requiresRotation()).toBe(false);
  });
});

describe('useShellClients transport defaults', () => {
  it('defaults the API origin to the configured env when no prop is given', async () => {
    const key = 'EXPO_PUBLIC_API_BASE_URL';
    const previous = process.env[key];
    process.env[key] = 'http://env.example';
    try {
      const { fetcher, result } = renderShellClients();

      await act(async () => {
        await result.current.apiClient.request('/api/v1/members/me');
      });

      expect(fetcher).toHaveBeenCalledWith(
        'http://env.example/api/v1/members/me',
        expect.objectContaining({ method: 'GET' }),
      );
    } finally {
      if (previous === undefined) {
        delete process.env[key];
      } else {
        process.env[key] = previous;
      }
    }
  });
});

describe('useShellClients expiry handling', () => {
  it('routes an authoritative session-expiry denial through the shell handler', async () => {
    const fetcher = jest.fn(async () => ({
      status: 401,
      body: { status: 401, error: 'Unauthorized', code: 'UNAUTHENTICATED', message: 'Expired.' },
    }));
    const { result } = renderShellClients({ apiBaseUrl: 'http://api.example', fetcher });

    await act(async () => {
      await expect(result.current.apiClient.request('/api/v1/members/me')).rejects.toMatchObject({
        code: 'UNAUTHENTICATED',
      });
    });
  });
});

describe('useShellClients platform fetcher', () => {
  it('falls back to the platform fetcher when none is injected', async () => {
    const slot = globalThis as unknown as { fetch?: unknown };
    const originalFetch = slot.fetch;
    const fetchMock = jest.fn(async () => ({
      status: 200,
      headers: {},
      json: async () => ({ ok: true }),
    }));
    slot.fetch = fetchMock;
    try {
      const { result } = renderHook(() =>
        useShellClients({
          apiBaseUrl: 'http://api.example',
          setCurrentRoute: jest.fn(),
          setSecurityState: jest.fn(),
        }),
      );

      await act(async () => {
        await result.current.apiClient.request('/api/v1/members/me');
      });

      expect(fetchMock).toHaveBeenCalledWith(
        'http://api.example/api/v1/members/me',
        expect.objectContaining({ method: 'GET' }),
      );
    } finally {
      slot.fetch = originalFetch;
    }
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
