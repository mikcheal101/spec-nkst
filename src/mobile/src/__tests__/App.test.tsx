/**
 * T105 — App shell session-expiry wiring (FR-303, missing).
 *
 * The shell owns one shared rotation-gated `ApiClient` whose
 * `onSessionExpired` is `useSignOut.handleSessionExpiry`, and passes
 * `sessionExpired` into `StatusScreen`. Fail-closed: the expiry branch
 * replaces the shell and exposes no restricted content.
 *
 * Red proof: `App` accepts no `fetcher`/`onClientReady`, so no shared client
 * exists for the test to fire a 401 through — `shared` stays null and the
 * test fails until T105 lands.
 */

import { act, render, screen, waitFor } from '@testing-library/react-native';

import App from '../../App';
import type { ApiClient, ApiFetcher, ApiFetcherResponse, ApiRequestInit } from '../../src/api/client';
import type { TierPrincipal } from '../../src/security/tierGuard';

// `App.tsx` pulls in the NativeWind stylesheet for the real app; under Jest
// the CSS file is not parseable, so it is stubbed out (virtual: the real
// file exists but must never be transformed in this runner).
jest.mock('../../global.css', () => ({}), { virtual: true });

// `SafeAreaProvider` withholds children until native insets arrive (never in
// Jest); the insets are irrelevant to expiry wiring, so both provider and
// view render children directly.
jest.mock('react-native-safe-area-context', () => ({
  SafeAreaProvider: ({ children }: { children: unknown }) => children,
  SafeAreaView: ({ children }: { children: unknown }) => children,
}));

// `@react-navigation/native` drags an ESM-only transitive dep
// (`decode-uri-component`) that this repo's Jest transform does not cover;
// the container is irrelevant to expiry wiring, so it renders children only.
jest.mock('@react-navigation/native', () => ({
  NavigationContainer: ({ children }: { children: unknown }) => children,
}));

function expiredEnvelope(): Record<string, unknown> {
  return {
    status: 401,
    error: 'Unauthorized',
    code: 'UNAUTHENTICATED',
    message: 'Session is missing, invalid, or expired.',
    path: '/api/v1/members/restricted',
    correlationId: 'corr-t105-expired',
  };
}

function rotationRequiredEnvelope(): Record<string, unknown> {
  return {
    status: 403,
    error: 'Forbidden',
    code: 'ROTATION_REQUIRED',
    message: 'Password rotation is required before continuing.',
    path: '/api/v1/members/profile',
    correlationId: 'corr-t105-rotation',
  };
}

function stubFetcherFor(response: ApiFetcherResponse): {
  fetcher: ApiFetcher;
  calls: Array<{ url: string; init?: ApiRequestInit }>;
} {
  const calls: Array<{ url: string; init?: ApiRequestInit }> = [];
  const fetcher: ApiFetcher = async (url, init) => {
    calls.push({ url, init });
    return response;
  };
  return { fetcher, calls };
}

describe('App shell session-expiry wiring (T105, FR-303)', () => {
  it('fires a 401 UNAUTHENTICATED through the shared client into the session-expired branch with no restricted content', async () => {
    const { fetcher } = stubFetcherFor({ status: 401, body: expiredEnvelope() });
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
      throw new Error('T105: App exposes no shared ApiClient (onClientReady never fired).');
    }
    const client: ApiClient = shared;
    await act(async () => {
      await expect(client.request('/restricted/contributions')).rejects.toBeDefined();
    });
    await waitFor(() => {
      expect(screen.getByTestId('session-expired')).toBeTruthy();
    });
    expect(screen.getByTestId('sign-in-button')).toBeTruthy();
    expect(screen.getByText(/your session has expired/i)).toBeTruthy();
    // Fail-closed: a verified status would normally unlock restricted
    // features, but expiry must expose none of them.
    expect(screen.queryByTestId('verified-access')).toBeNull();
    expect(screen.queryByTestId('rejection-reasons')).toBeNull();
    expect(screen.queryByTestId('nav-contributions')).toBeNull();
    expect(screen.queryByTestId('nav-directory-restricted')).toBeNull();
    expect(screen.queryByTestId('nav-workflows-restricted')).toBeNull();
  });
});

describe('App shell non-expiry denial (T105)', () => {
  it('does not show the expiry branch for a non-expiry denial', async () => {
    const { fetcher } = stubFetcherFor({ status: 403, body: rotationRequiredEnvelope() });
    let shared: ApiClient | null = null;
    // T086 run6: the Contributions tab renders only for STANDARD_MEMBER /
    // VERIFIED_COMMUNICANT tiers, so this non-expiry shell assertion carries
    // a real member tier (what a verified member actually holds).
    const memberPrincipal: TierPrincipal = { tier: 'STANDARD_MEMBER', churchId: 'church-a' };
    render(
      <App
        verificationStatus="verified"
        tierPrincipal={memberPrincipal}
        fetcher={fetcher}
        onClientReady={(client) => {
          shared = client;
        }}
      />,
    );
    if (shared === null) {
      throw new Error('T105: App exposes no shared ApiClient (onClientReady never fired).');
    }
    const client: ApiClient = shared;
    await act(async () => {
      await expect(client.request('/members/profile')).rejects.toBeDefined();
    });
    expect(screen.queryByTestId('session-expired')).toBeNull();
    expect(screen.queryByTestId('sign-in-button')).toBeNull();
    // The shell itself stays up (nav still tappable, no expiry branch).
    expect(screen.getByTestId('nav-contributions')).toBeTruthy();
  });
});
