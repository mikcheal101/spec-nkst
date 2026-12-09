/**
 * T132 [fail-first] — App shell renders STATUS_ROUTE content (FR-303/FR-306).
 *
 * Scope: the shell never renders status-route content — the nav loop flips
 * unseen state. The shell must map `currentRoute`/`verificationStatus` to the
 * real `StatusScreen` plus restricted placeholders, so `verified` actually
 * enables features (US3/AC3 taps reach content) while every non-verified
 * status stays fail-closed on the status route.
 *
 * Red proof: the shell renders no `status-content` and no
 * `restricted-content` today, so every content assertion below fails until
 * T132 lands.
 */

import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import App from '../../App';
import type { ApiClient, ApiFetcher, ApiFetcherResponse } from '../../src/api/client';
import type { TierPrincipal } from '../../src/security/tierGuard';

jest.mock('../../global.css', () => ({}), { virtual: true });

jest.mock('react-native-safe-area-context', () => ({
  SafeAreaProvider: ({ children }: { children: unknown }) => children,
  SafeAreaView: ({ children }: { children: unknown }) => children,
}));

jest.mock('@react-navigation/native', () => ({
  NavigationContainer: ({ children }: { children: unknown }) => children,
}));

function stubFetcher(response: ApiFetcherResponse): ApiFetcher {
  return async () => response;
}

// A real verified member carries a member tier — `App` hides the
// Contributions tab for tier-absent/Guest sessions (T086 run6), so verified
// tap tests must carry this fixture rather than relying on status alone.
const STANDARD_MEMBER: TierPrincipal = { tier: 'STANDARD_MEMBER', churchId: 'church-a' };

describe('App shell status-route content (T132, FR-303/FR-306)', () => {
  it('renders the pending status screen on the status route', () => {
    render(<App verificationStatus="pending_verification" />);

    expect(screen.getByTestId('status-content')).toBeTruthy();
    expect(screen.getByTestId('status-pending-guidance')).toBeTruthy();
    expect(screen.queryByTestId('restricted-content')).toBeNull();
  });

  it('keeps non-verified sessions fail-closed with no contributions tab (T086 run6)', () => {
    render(<App verificationStatus="pending_verification" />);

    // Guests must not even know contributions exist: no tab to tap.
    expect(screen.queryByTestId('nav-contributions')).toBeNull();

    expect(screen.getByTestId('status-content')).toBeTruthy();
    expect(screen.getByTestId('status-pending-guidance')).toBeTruthy();
    expect(screen.queryByTestId('restricted-content')).toBeNull();
  });

  it('lets a verified tap reach restricted content (US3/AC3)', () => {
    render(<App verificationStatus="verified" tierPrincipal={STANDARD_MEMBER} />);

    fireEvent.press(screen.getByTestId('nav-contributions'));

    expect(screen.getByTestId('restricted-content')).toBeTruthy();
    expect(screen.queryByTestId('status-pending-guidance')).toBeNull();
  });

  it('exposes no directory/workflow tabs under strict scope — verified members keep contributions only', () => {
    render(<App verificationStatus="verified" tierPrincipal={STANDARD_MEMBER} />);

    // Strict user scope (020): directory_restricted/workflows_restricted tabs
    // and routes are removed entirely, so the tab buttons must be absent.
    expect(screen.queryByTestId('nav-directory-restricted')).toBeNull();
    expect(screen.queryByTestId('nav-workflows-restricted')).toBeNull();

    // Verification-gate behavior is unchanged: a verified tap still reaches
    // the contributions restricted content (US3/AC3).
    fireEvent.press(screen.getByTestId('nav-contributions'));
    expect(screen.getByTestId('restricted-content')).toBeTruthy();
  });

  it('fails closed for a missing status: no contributions tab, stays on the status route', () => {
    render(<App verificationStatus={null} />);

    // Tier-absent sessions see no contributions tab at all (T086 run6).
    expect(screen.queryByTestId('nav-contributions')).toBeNull();

    expect(screen.queryByTestId('restricted-content')).toBeNull();
    expect(screen.getByTestId('status-loading')).toBeTruthy();
  });

  it('defaults sign-in navigation to the sign-in route when no onSignIn is provided (T144)', async () => {
    const expired: ApiFetcherResponse = {
      status: 401,
      body: {
        status: 401,
        error: 'Unauthorized',
        code: 'UNAUTHENTICATED',
        message: 'Session is missing, invalid, or expired.',
        path: '/api/v1/members/restricted',
        correlationId: 'corr-t144-default-signin',
      },
    };
    let shared: ApiClient | null = null;
    render(
      <App
        verificationStatus="verified"
        fetcher={stubFetcher(expired)}
        onClientReady={(client) => {
          shared = client;
        }}
      />,
    );
    if (shared === null) {
      throw new Error('App exposes no shared ApiClient (onClientReady never fired).');
    }
    const client: ApiClient = shared;
    await waitFor(async () => {
      await client.request('/restricted/contributions');
    }).catch(() => undefined);
    await waitFor(() => {
      expect(screen.getByTestId('session-expired')).toBeTruthy();
    });

    fireEvent.press(screen.getByTestId('sign-in-button'));

    expect(screen.getByTestId('sign-in-route')).toBeTruthy();
  });

  it('still calls a provided onSignIn instead of the default route (T144)', async () => {
    const expired: ApiFetcherResponse = {
      status: 401,
      body: {
        status: 401,
        error: 'Unauthorized',
        code: 'UNAUTHENTICATED',
        message: 'Session is missing, invalid, or expired.',
        path: '/api/v1/members/restricted',
        correlationId: 'corr-t144-provided-signin',
      },
    };
    const onSignIn = jest.fn();
    let shared: ApiClient | null = null;
    render(
      <App
        verificationStatus="verified"
        fetcher={stubFetcher(expired)}
        onClientReady={(client) => {
          shared = client;
        }}
        onSignIn={onSignIn}
      />,
    );
    if (shared === null) {
      throw new Error('App exposes no shared ApiClient (onClientReady never fired).');
    }
    const client: ApiClient = shared;
    await waitFor(async () => {
      await client.request('/restricted/contributions');
    }).catch(() => undefined);
    await waitFor(() => {
      expect(screen.getByTestId('session-expired')).toBeTruthy();
    });

    fireEvent.press(screen.getByTestId('sign-in-button'));

    expect(onSignIn).toHaveBeenCalledTimes(1);
  });
});
