/**
 * Phase 13 shell convergence (T162–T167, fail-first).
 *
 * - T162 (FR-002, missing): the shell renders `OnboardingScreen` on an
 *   onboarding route; `StatusScreen onStartOnboarding` navigates there; and
 *   post-rotation success (`handleAuthSuccess`) navigates to onboarding when
 *   the session still misses PROFILE, else to the status route.
 * - T163 (FR-006, missing): session expiry clears the shared client session
 *   (`ApiClient.clearSession` via `useSignOut onCleared`), and the
 *   SignInScreen first-login runs on a fresh unauthenticated client so a
 *   stale LIMITED session never blocks A1 (A1 is outside the LIMITED
 *   allow-list) and no stale `Authorization` header leaks.
 * - T164 (FR-010, partial): sign-out/expiry revocation uses the injected API
 *   origin (`apiBaseUrl`, else `getApiBaseUrl()`), not a hard-coded `''`.
 * - T166 (FR-303, partial): the shell `StatusScreen` renders wire
 *   `onResubmit` (rejected→onboarding for correction + P4 submit) and
 *   `onStartOnboarding` (onboarding_incomplete→onboarding).
 * - T167 (Edge/session-expiry, partial): the session-expiry branch keeps
 *   precedence over the sign-in route shell — restricted nav stays hidden
 *   even on `SIGN_IN_ROUTE` while `sessionExpired`, while the sign-in form
 *   itself stays reachable (T144 navigation stays observable).
 *
 * Fail-closed pins (unchanged): guard direction, LIMITED allow-list excludes
 * FIRST_LOGIN, 403/401 single-callback throw, expiry replaces shell chrome.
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
  }),
  { virtual: true },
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

function expired(path: string): ApiFetcherResponse {
  return {
    status: 401,
    body: {
      status: 401,
      error: 'Unauthorized',
      code: 'UNAUTHENTICATED',
      message: 'Session is missing, invalid, or expired.',
      path,
      correlationId: 'corr-phase13-expired',
    },
  };
}

function emptyDraft(): ApiFetcherResponse {
  return {
    status: 200,
    body: { draft: null, completionState: 'incomplete', missingFields: [] },
  };
}

function limitedA1Success(): Record<string, unknown> {
  return {
    accessToken: 'a1-access-phase13',
    refreshToken: 'a1-refresh-phase13',
    rotationRequired: true,
    credentialState: 'TEMPORARY',
  };
}

function a2Success(missing: string[]): Record<string, unknown> {
  return {
    accessToken: 'a2-access-phase13',
    refreshToken: 'a2-refresh-phase13',
    rotationRequired: false,
    credentialState: 'ACTIVE',
    securityState: {
      mustChangePassword: false,
      onboardingRequired: missing.length > 0,
      onboardingMissing: missing as Array<'PASSWORD' | 'PROFILE'>,
      credentialState: 'ACTIVE',
      credentialEpoch: 0,
    },
  };
}

const LIMITED_STORED = {
  accessToken: 'limited-access-phase13',
  refreshToken: 'limited-refresh-phase13',
  rotationRequired: true,
  credentialState: 'TEMPORARY' as const,
};

interface CapturedCall {
  url: string;
  headers?: Record<string, string>;
}

function routeFetcher(
  routes: Record<string, ApiFetcherResponse | Record<string, unknown>>,
  calls: CapturedCall[],
): ApiFetcher {
  return async (url, init) => {
    calls.push({ url, headers: init?.headers });
    for (const [suffix, body] of Object.entries(routes)) {
      if (url.endsWith(suffix)) {
        const response = body as ApiFetcherResponse | Record<string, unknown>;
        if (typeof (response as ApiFetcherResponse).status === 'number') {
          return response as ApiFetcherResponse;
        }
        return { status: 200, body: response };
      }
    }
    return { status: 200, body: {} };
  };
}

function fillRotation(): void {
  fireEvent.changeText(screen.getByTestId('rotation-current-password'), 'TempPass123!');
  fireEvent.changeText(screen.getByTestId('rotation-new-password'), 'NewSecurePass1!');
  fireEvent.changeText(screen.getByTestId('rotation-confirm-password'), 'NewSecurePass1!');
  fireEvent.press(screen.getByTestId('rotation-submit'));
}

function fillSignIn(): void {
  fireEvent.changeText(screen.getByTestId('signin-username'), 'member-001');
  fireEvent.changeText(screen.getByTestId('signin-temporary-password'), 'TempPass123!');
  fireEvent.press(screen.getByTestId('signin-submit'));
}

describe('Phase 13 shell convergence (T162–T167)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('T162/T166: start-onboarding on onboarding_incomplete renders the shell onboarding route', async () => {
    const calls: CapturedCall[] = [];
    render(
      <App
        verificationStatus="onboarding_incomplete"
        fetcher={routeFetcher({ '/api/v1/members/me/profile/draft': emptyDraft() }, calls)}
      />,
    );

    fireEvent.press(screen.getByTestId('start-onboarding-button'));

    await waitFor(() => {
      expect(screen.getByTestId('onboarding-route')).toBeTruthy();
    });
    expect(screen.getByTestId('onboarding-form')).toBeTruthy();
  });

  it('T162: post-rotation success with PROFILE missing navigates to onboarding', async () => {
    await saveSession({ ...LIMITED_STORED });
    const calls: CapturedCall[] = [];
    render(
      <App
        verificationStatus="pending_verification"
        fetcher={routeFetcher(
          {
            '/api/v1/auth/first-login/change-password': a2Success(['PROFILE']),
            '/api/v1/members/me/profile/draft': emptyDraft(),
          },
          calls,
        )}
      />,
    );
    await waitFor(() => {
      expect(screen.getByTestId('rotation-current-password')).toBeTruthy();
    });

    fillRotation();

    await waitFor(() => {
      expect(screen.getByTestId('onboarding-route')).toBeTruthy();
    });
    expect(screen.getByTestId('onboarding-form')).toBeTruthy();
  });

  it('T162: post-rotation success without PROFILE missing navigates to the status route', async () => {
    await saveSession({ ...LIMITED_STORED });
    const calls: CapturedCall[] = [];
    render(
      <App
        verificationStatus="pending_verification"
        fetcher={routeFetcher(
          {
            '/api/v1/auth/first-login/change-password': a2Success([]),
            '/api/v1/members/me/profile/draft': emptyDraft(),
          },
          calls,
        )}
      />,
    );
    await waitFor(() => {
      expect(screen.getByTestId('rotation-current-password')).toBeTruthy();
    });

    fillRotation();

    await waitFor(() => {
      expect(screen.getByTestId('status-pending-guidance')).toBeTruthy();
    });
    expect(screen.queryByTestId('onboarding-route')).toBeNull();
  });

  it('T163: session expiry clears the shared client session', async () => {
    const calls: CapturedCall[] = [];
    let shared: ApiClient | null = null;
    render(
      <App
        verificationStatus="verified"
        fetcher={routeFetcher({ '/api/v1/auth/onboarding/status': expired('/s') }, calls)}
        onClientReady={(client) => {
          shared = client;
        }}
      />,
    );
    if (shared === null) {
      throw new Error('App exposes no shared ApiClient (onClientReady never fired).');
    }
    const client: ApiClient = shared;
    client.setSession({ ...LIMITED_STORED });
    expect(client.requiresRotation()).toBe(true);

    await act(async () => {
      await expect(client.request('/api/v1/auth/onboarding/status')).rejects.toBeDefined();
    });

    expect(client.requiresRotation()).toBe(false);
    await waitFor(() => {
      expect(screen.getByTestId('session-expired')).toBeTruthy();
    });
  });

  it('T163: A1 first-login works post-expiry through the fresh client with no stale Authorization', async () => {
    const calls: CapturedCall[] = [];
    let shared: ApiClient | null = null;
    render(
      <App
        verificationStatus="verified"
        fetcher={routeFetcher(
          {
            '/api/v1/auth/first-login/change-password': expired('/change-password'),
            '/api/v1/auth/first-login': limitedA1Success(),
            '/api/v1/auth/onboarding/status': expired('/status'),
            '/api/v1/members/me/profile/draft': emptyDraft(),
          },
          calls,
        )}
        onClientReady={(client) => {
          shared = client;
        }}
      />,
    );
    if (shared === null) {
      throw new Error('App exposes no shared ApiClient (onClientReady never fired).');
    }
    const client: ApiClient = shared;
    // A stale LIMITED session (e.g. hydrated before expiry) must not block A1.
    client.setSession({ ...LIMITED_STORED });

    await act(async () => {
      await expect(client.request('/api/v1/auth/onboarding/status')).rejects.toBeDefined();
    });
    await waitFor(() => {
      expect(screen.getByTestId('session-expired')).toBeTruthy();
    });

    fireEvent.press(screen.getByTestId('sign-in-button'));
    await waitFor(() => {
      expect(screen.getByTestId('signin-username')).toBeTruthy();
    });
    fillSignIn();

    await waitFor(() => {
      expect(screen.getByTestId('rotation-current-password')).toBeTruthy();
    });
    const a1 = calls.find(({ url }) => url.endsWith('/api/v1/auth/first-login'));
    expect(a1).toBeDefined();
    expect(a1?.headers?.Authorization).toBeUndefined();
  });

  it('T164: sign-out revocation uses the injected apiBaseUrl origin', async () => {
    await saveSession({
      accessToken: 'phase13-access',
      refreshToken: 'phase13-refresh',
      rotationRequired: false,
      credentialState: 'ACTIVE',
    });
    const calls: CapturedCall[] = [];
    let shared: ApiClient | null = null;
    render(
      <App
        verificationStatus="verified"
        apiBaseUrl="https://api.test"
        fetcher={routeFetcher({ '/restricted/contributions': expired('/restricted') }, calls)}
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

    const revocation = calls.find(({ url }) => url.endsWith(SIGN_OUT_PATH));
    expect(revocation?.url).toBe(`https://api.test${SIGN_OUT_PATH}`);
  });

  it('T166: resubmit on rejected navigates into onboarding', async () => {
    const calls: CapturedCall[] = [];
    render(
      <App
        verificationStatus="rejected"
        fetcher={routeFetcher({ '/api/v1/members/me/profile/draft': emptyDraft() }, calls)}
      />,
    );

    fireEvent.press(screen.getByTestId('resubmit-button'));

    await waitFor(() => {
      expect(screen.getByTestId('onboarding-route')).toBeTruthy();
    });
    expect(screen.getByTestId('onboarding-form')).toBeTruthy();
  });

  it('T167: expiry keeps precedence over the sign-in route shell (no restricted nav)', async () => {
    const calls: CapturedCall[] = [];
    let shared: ApiClient | null = null;
    render(
      <App
        verificationStatus="verified"
        fetcher={routeFetcher({ '/restricted/contributions': expired('/restricted') }, calls)}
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
      expect(screen.getByTestId('sign-in-route')).toBeTruthy();
    });
    expect(screen.getByTestId('signin-username')).toBeTruthy();
    // Fail-closed: the shell chrome (restricted nav) stays hidden while expired.
    expect(screen.queryByTestId('nav-contributions')).toBeNull();
    expect(screen.queryByTestId('nav-directory-restricted')).toBeNull();
    expect(screen.queryByTestId('nav-workflows-restricted')).toBeNull();
    expect(screen.queryByTestId('verified-access')).toBeNull();
  });
});
