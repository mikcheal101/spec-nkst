/**
 * Phase 12 shell routes (T151/T156/T157, fail-first).
 *
 * - T151: a gate denial (`403 ROTATION_REQUIRED` through the shared client)
 *   renders `ForcedRotationScreen` with the rotation message, not the
 *   fallback `StatusScreen`.
 * - T156: the shell sign-in route renders the real `SignInScreen` (shared
 *   client + onSuccess), not the placeholder text.
 * - T157: sign-out/expiry revocation routes through the App-level injected
 *   fetcher (POST to `SIGN_OUT_PATH`).
 */

import * as SecureStore from 'expo-secure-store';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import App from '../../App';
import type { ApiClient, ApiFetcher, ApiFetcherResponse } from '../../src/api/client';
import { SIGN_OUT_PATH } from '../../src/hooks/useSignOut';
import { saveSession } from '../../src/security/CredentialStore';

jest.mock('../../global.css', () => ({}), { virtual: true });

jest.mock('react-native-safe-area-context', () => ({
  SafeAreaProvider: ({ children }: { children: unknown }) => children,
  SafeAreaView: ({ children }: { children: unknown }) => children,
}));

jest.mock('@react-navigation/native', () => ({
  NavigationContainer: ({ children }: { children: unknown }) => children,
}));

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

function installKeystore(): void {
  const backingStore = new Map<string, string>();
  setItemMock.mockImplementation(async (key: string, value: string) => {
    backingStore.set(key, value);
  });
  getItemMock.mockImplementation(async (key: string) => backingStore.get(key) ?? null);
  deleteItemMock.mockImplementation(async (key: string) => {
    backingStore.delete(key);
  });
}

function rotationDenied(): ApiFetcherResponse {
  return {
    status: 403,
    body: {
      status: 403,
      error: 'Forbidden',
      code: 'ROTATION_REQUIRED',
      message: 'Password rotation is required before continuing.',
      path: '/api/v1/members/profile',
      correlationId: 'corr-phase12-rotation',
    },
  };
}

function expired(): ApiFetcherResponse {
  return {
    status: 401,
    body: {
      status: 401,
      error: 'Unauthorized',
      code: 'UNAUTHENTICATED',
      message: 'Session is missing, invalid, or expired.',
      path: '/api/v1/members/restricted',
      correlationId: 'corr-phase12-expired',
    },
  };
}

describe('Phase 12 shell routes (T151/T156/T157)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('T151: a rotation-gate denial renders the rotation screen with the rotation message', async () => {
    const fetcher: ApiFetcher = async () => rotationDenied();
    let shared: ApiClient | null = null;
    render(
      <App
        verificationStatus="pending_verification"
        fetcher={fetcher}
        onClientReady={(client) => {
          shared = client;
        }}
      />,
    );
    if (shared === null) {
      throw new Error('App exposes no shared ApiClient (onClientReady never fired).');
    }
    const client: ApiClient = shared;
    await act(async () => {
      await expect(client.request('/members/profile')).rejects.toBeDefined();
    });
    await waitFor(() => {
      expect(screen.getByTestId('rotation-current-password')).toBeTruthy();
    });
    expect(screen.getByText(/temporary password must be replaced/i)).toBeTruthy();
  });
});

const STORED_SESSION = { accessToken: 'phase12-access', refreshToken: 'phase12-refresh' };

/** Renders App and returns the shared client carrying the stored session. */
function renderWithSession(fetcher: ApiFetcher): ApiClient {
  let shared: ApiClient | null = null;
  render(
    <App
      verificationStatus="verified"
      fetcher={fetcher}
      onClientReady={(client) => {
        shared = client;
      }}
    />,
  );
  if (shared === null) {
    throw new Error('App exposes no shared ApiClient (onClientReady never fired).');
  }
  const client: ApiClient = shared;
  // The request that receives the 401 must have carried the stored session:
  // a session-less 401 never correlates with (or clears) a stored session.
  client.setSession({ ...STORED_SESSION, rotationRequired: false, credentialState: 'ACTIVE' });
  return client;
}

async function expireWithRecordedCalls(): Promise<Array<{ url: string; init?: unknown }>> {
  await saveSession({ ...STORED_SESSION, rotationRequired: false, credentialState: 'ACTIVE' });
  const calls: Array<{ url: string; init?: unknown }> = [];
  const fetcher: ApiFetcher = async (url, init) => {
    calls.push({ url, init });
    return expired();
  };
  const client = renderWithSession(fetcher);
  await act(async () => {
    await expect(client.request('/restricted/contributions')).rejects.toBeDefined();
  });
  await waitFor(() => {
    expect(screen.getByTestId('session-expired')).toBeTruthy();
  });
  return calls;
}

describe('Phase 12 shell sign-in route (T156)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('T156: the shell sign-in route renders the real SignInScreen', async () => {
    const fetcher: ApiFetcher = async () => expired();
    let shared: ApiClient | null = null;
    render(
      <App
        verificationStatus="verified"
        fetcher={fetcher}
        onClientReady={(client) => {
          shared = client;
        }}
      />,
    );
    if (shared === null) {
      throw new Error('App exposes no shared ApiClient (onClientReady never fired).');
    }
    const client: ApiClient = shared;
    await act(async () => {
      await expect(client.request('/restricted/contributions')).rejects.toBeDefined();
    });
    await waitFor(() => {
      expect(screen.getByTestId('session-expired')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('sign-in-button'));
    await waitFor(() => {
      expect(screen.getByTestId('signin-username')).toBeTruthy();
    });
    expect(screen.getByTestId('signin-submit')).toBeTruthy();
  });
});

describe('Phase 12 shell expiry revocation (T157)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('T157: session-expiry revocation posts through the App injected fetcher', async () => {
    const calls = await expireWithRecordedCalls();
    const revocation = calls.find(({ url }) => url.endsWith(SIGN_OUT_PATH));
    expect(revocation).toBeDefined();
    const body = (revocation?.init as { body?: string } | undefined)?.body ?? '';
    expect(body).toContain('phase12-access');
    expect(body).toContain('phase12-refresh');
  });
});
