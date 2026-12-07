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

describe('App shell status-route content (T132, FR-303/FR-306)', () => {
  it('renders the pending status screen on the status route', () => {
    render(<App verificationStatus="pending_verification" />);

    expect(screen.getByTestId('status-content')).toBeTruthy();
    expect(screen.getByTestId('status-pending-guidance')).toBeTruthy();
    expect(screen.queryByTestId('restricted-content')).toBeNull();
  });

  it('keeps a non-verified tap fail-closed on the status route', () => {
    render(<App verificationStatus="pending_verification" />);

    fireEvent.press(screen.getByTestId('nav-contributions'));

    expect(screen.getByTestId('status-content')).toBeTruthy();
    expect(screen.getByTestId('status-pending-guidance')).toBeTruthy();
    expect(screen.queryByTestId('restricted-content')).toBeNull();
  });

  it('lets a verified tap reach restricted content (US3/AC3)', () => {
    render(<App verificationStatus="verified" />);

    fireEvent.press(screen.getByTestId('nav-contributions'));

    expect(screen.getByTestId('restricted-content')).toBeTruthy();
    expect(screen.queryByTestId('status-pending-guidance')).toBeNull();
  });

  it('opens each restricted feature for verified members', () => {
    render(<App verificationStatus="verified" />);

    fireEvent.press(screen.getByTestId('nav-directory-restricted'));
    expect(screen.getByTestId('restricted-content')).toBeTruthy();

    fireEvent.press(screen.getByTestId('nav-workflows-restricted'));
    expect(screen.getByTestId('restricted-content')).toBeTruthy();
  });

  it('fails closed for a missing status: restricted taps stay on the status route', () => {
    render(<App verificationStatus={null} />);

    fireEvent.press(screen.getByTestId('nav-contributions'));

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
