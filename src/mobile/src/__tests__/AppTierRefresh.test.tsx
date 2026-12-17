/**
 * App shell tier refresh after sign-in and hydration (020, N4).
 *
 * Proven gap: the backend revoke (`403 AUTHZ_FORBIDDEN` on `GET /me/tier`)
 * is live, but the shell never re-read the tier post-sign-in
 * (`refreshTierSession` had no shell caller), so `tierPrincipal` stayed
 * `undefined`, the `??` fallback collapsed revoked-null to GUEST, and a
 * revoked user reached content instead of the announcements denial.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import App from '../../App';
import type { ApiFetcher, ApiFetcherResponse } from '../../src/api/client';
import { FIRST_LOGIN_PATH, SIGN_IN_PATH } from '../../src/features/sign-in';
import { TIER_STATUS_PATH } from '../../src/security/tierSession';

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

function tierDeniedBody(): Record<string, unknown> {
  return {
    status: 403,
    error: 'Forbidden',
    code: 'AUTHZ_FORBIDDEN',
    message: 'Access denied',
    path: '/api/v1/members/me/tier',
    correlationId: 'corr-n4-revoked',
  };
}

function fullSessionBody(): Record<string, unknown> {
  return {
    accessToken: 'n4-revoked-access',
    refreshToken: 'n4-revoked-refresh',
    rotationRequired: false,
    credentialState: 'ACTIVE',
    securityState: {
      mustChangePassword: false,
      onboardingRequired: false,
      onboardingMissing: [],
      credentialState: 'ACTIVE',
      credentialEpoch: 0,
    },
  };
}

/**
 * Revoked returning-user transport: A1 first-login rejects the rotated
 * password (`401 INVALID_CREDENTIALS`, so `SignInScreen` falls back to A3),
 * A3 succeeds without rotation, and the authoritative tier read denies with
 * the identical `403 AUTHZ_FORBIDDEN` a revoked member receives.
 */
function revokedSignInFetcher(): ApiFetcher {
  return async (url): Promise<ApiFetcherResponse> => {
    if (url.endsWith(FIRST_LOGIN_PATH)) {
      return {
        status: 401,
        body: {
          status: 401,
          error: 'Unauthorized',
          code: 'INVALID_CREDENTIALS',
          message: 'Sign-in failed.',
          path: FIRST_LOGIN_PATH,
          correlationId: 'corr-n4-a1-reject',
        },
      };
    }
    if (url.endsWith(SIGN_IN_PATH)) {
      return { status: 200, body: fullSessionBody() };
    }
    if (url.endsWith(TIER_STATUS_PATH)) {
      return { status: 403, body: tierDeniedBody() };
    }
    return { status: 200, body: {} };
  };
}

/**
 * Verified returning-user transport: A1 rejects, A3 succeeds, and the
 * authoritative tier read returns VERIFIED_COMMUNICANT — the shell snapshot
 * must surface it so member content renders, not denial.
 */
function verifiedSignInFetcher(): ApiFetcher {
  return async (url): Promise<ApiFetcherResponse> => {
    if (url.endsWith(FIRST_LOGIN_PATH)) {
      return {
        status: 401,
        body: {
          status: 401,
          error: 'Unauthorized',
          code: 'INVALID_CREDENTIALS',
          message: 'Sign-in failed.',
          path: FIRST_LOGIN_PATH,
          correlationId: 'corr-verified-a1-reject',
        },
      };
    }
    if (url.endsWith(SIGN_IN_PATH)) {
      return { status: 200, body: fullSessionBody() };
    }
    if (url.endsWith(TIER_STATUS_PATH)) {
      return {
        status: 200,
        body: { tier: 'VERIFIED_COMMUNICANT', churchId: 'church-a', version: 7, suspended: false },
      };
    }
    return { status: 200, body: {} };
  };
}

describe('App shell tier refresh (020, N4)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('denies a revoked sign-in: 403 on /me/tier after auth success renders announcements-denial', async () => {
    render(<App verificationStatus={null} fetcher={revokedSignInFetcher()} />);

    fireEvent.press(screen.getByTestId('sign-in-button'));
    await waitFor(() => {
      expect(screen.getByTestId('signin-username')).toBeTruthy();
    });
    fireEvent.changeText(screen.getByTestId('signin-username'), 'revoked-member');
    fireEvent.changeText(screen.getByTestId('signin-temporary-password'), 'TempPass123!');
    fireEvent.press(screen.getByTestId('signin-submit'));

    // Sign-in succeeds (A3), then the 403 tier read flips the shell-owned
    // snapshot to null: the guard denies to the denial route.
    await waitFor(() => {
      expect(screen.getByTestId('announcements-denial')).toBeTruthy();
    });
    expect(screen.queryByTestId('announcements-content')).toBeNull();
    expect(screen.queryByTestId('contributions-screen')).toBeNull();
  });
});

describe('App shell tier refresh: GUEST and revoked principals', () => {
  it('keeps the GUEST default for a fresh session: no redirect before any tier read', () => {
    render(<App verificationStatus={null} />);

    // Snapshot `undefined` (not yet loaded) fails closed to GUEST: the
    // status loading branch stays, and no denial renders.
    expect(screen.getByTestId('status-loading')).toBeTruthy();
    expect(screen.queryByTestId('announcements-denial')).toBeNull();
    expect(screen.queryByTestId('nav-contributions')).toBeNull();
  });

  it('keeps an explicit-null principal denied: revoked never collapses to GUEST', async () => {
    render(<App verificationStatus="verified" tierPrincipal={null} />);

    // The override path preserves null, so the lifecycle re-guard denies the
    // status route to the denial view instead of rendering member content.
    await waitFor(() => {
      expect(screen.getByTestId('announcements-denial')).toBeTruthy();
    });
    expect(screen.queryByTestId('nav-contributions')).toBeNull();
    expect(screen.queryByTestId('contributions-screen')).toBeNull();
  });
});

describe('App shell tier refresh: verified after sign-in', () => {
  it('surfaces VERIFIED member navigation after sign-in when /me/tier reads VERIFIED', async () => {
    render(<App verificationStatus={null} fetcher={verifiedSignInFetcher()} />);

    fireEvent.press(screen.getByTestId('sign-in-button'));
    await waitFor(() => {
      expect(screen.getByTestId('signin-username')).toBeTruthy();
    });
    fireEvent.changeText(screen.getByTestId('signin-username'), 'approved-member');
    fireEvent.changeText(screen.getByTestId('signin-temporary-password'), 'TempPass123!');
    fireEvent.press(screen.getByTestId('signin-submit'));

    // The post-sign-in refresh persists VERIFIED before routing: the
    // contributions tab (STANDARD/VERIFIED-only) proves the shell snapshot
    // upgraded, and the removed leadership tabs stay absent.
    await waitFor(() => {
      expect(screen.getByTestId('nav-contributions')).toBeTruthy();
    });
    expect(screen.queryByTestId('nav-tier-upgrade')).toBeNull();
    expect(screen.queryByTestId('nav-communicant-approval')).toBeNull();
    expect(screen.queryByTestId('nav-notifications')).toBeNull();
    expect(screen.queryByTestId('announcements-denial')).toBeNull();
  });
});
