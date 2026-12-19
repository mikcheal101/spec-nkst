/**
 * App shell strict user scope (feature 020).
 *
 * Scope: auth + contributions + announcements. The shell exposes no
 * leadership or approval tabs; the only tier denial surface is the
 * `TIER_DENIAL_ROUTE` announcements denial view for
 * contributions/announcements reads that the pure `tierGuard` matrix blocks
 * for Guests. Auth paths route through the derived auth origin so sign-in
 * reaches the auth service (mobile-matrix §10.3).
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import App from '../../App';
import type { ApiClient, ApiFetcher, ApiFetcherResponse } from '../../src/api/client';
import { FIRST_LOGIN_PATH } from '../../src/features/sign-in';
import { isRouteBlockedForTier, type TierPrincipal } from '../../src/security/tierGuard';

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

function limitedA1(): Record<string, unknown> {
  return {
    accessToken: 'tier-nav-a1-access',
    refreshToken: 'tier-nav-a1-refresh',
    rotationRequired: true,
    credentialState: 'TEMPORARY',
  };
}

const GUEST: TierPrincipal = { tier: 'GUEST', churchId: 'church-a' };
const STANDARD: TierPrincipal = { tier: 'STANDARD_MEMBER', churchId: 'church-a' };
const COMMUNICANT: TierPrincipal = { tier: 'VERIFIED_COMMUNICANT', churchId: 'church-a' };
// Suspended members fold to Guest-level access per `effectiveTier`, so the
// Contributions tab must stay hidden for them too (T086 run6 fail-closed).
const SUSPENDED: TierPrincipal = { tier: 'VERIFIED_COMMUNICANT', churchId: 'church-a', suspended: true };

function authOriginFetcher(calls: string[]): ApiFetcher {
  return async (url) => {
    calls.push(url);
    if (url.endsWith(FIRST_LOGIN_PATH)) {
      return { status: 200, body: limitedA1() } as ApiFetcherResponse;
    }
    return { status: 200, body: {} } as ApiFetcherResponse;
  };
}

async function openSignInAndSubmit(): Promise<void> {
  fireEvent.press(screen.getByTestId('sign-in-button'));
  await waitFor(() => {
    expect(screen.getByTestId('signin-username')).toBeTruthy();
  });
  fireEvent.changeText(screen.getByTestId('signin-username'), 'member-001');
  fireEvent.changeText(screen.getByTestId('signin-temporary-password'), 'TempPass123!');
  fireEvent.press(screen.getByTestId('signin-submit'));
  await waitFor(() => {
    expect(screen.getByTestId('rotation-current-password')).toBeTruthy();
  });
}

describe('App shell strict user scope', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('hides contributions from tier-absent sessions — Guests must not know it exists (T086 run6)', () => {
    render(<App verificationStatus={null} />);
    // Tier-absent defaults to Guest-level access, so the tab is absent.
    expect(screen.queryByTestId('nav-contributions')).toBeNull();
    expect(screen.queryByTestId('nav-communicant')).toBeNull();
    // Strict scope: directory_restricted/workflows_restricted tabs removed.
    expect(screen.queryByTestId('nav-directory-restricted')).toBeNull();
    expect(screen.queryByTestId('nav-workflows-restricted')).toBeNull();
  });

  it('shows contributions to Standard Members and Communicants, tappable to restricted content', () => {
    const first = render(<App verificationStatus="verified" tierPrincipal={STANDARD} />);
    expect(screen.getByTestId('nav-contributions')).toBeTruthy();
    fireEvent.press(screen.getByTestId('nav-contributions'));
    expect(screen.getByTestId('contributions-screen')).toBeTruthy();
    first.unmount();

    render(<App verificationStatus="verified" tierPrincipal={COMMUNICANT} />);
    expect(screen.getByTestId('nav-contributions')).toBeTruthy();
    fireEvent.press(screen.getByTestId('nav-contributions'));
    expect(screen.getByTestId('contributions-screen')).toBeTruthy();
  });
});

describe('App shell strict user scope: Guests and suspended principals', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('keeps Guests fail-closed on contributions without any tier tab', () => {
    render(<App verificationStatus={null} tierPrincipal={GUEST} />);
    // T086 run6: no tab to press — Guests never see contributions.
    expect(screen.queryByTestId('nav-contributions')).toBeNull();
    // Unverified Guests stay on the status route, never on tier content.
    expect(screen.getByTestId('status-loading')).toBeTruthy();
    expect(screen.queryByTestId('tier-content')).toBeNull();
    expect(screen.queryByTestId('nav-communicant')).toBeNull();
    expect(screen.queryByTestId('nav-directory-restricted')).toBeNull();
    expect(screen.queryByTestId('nav-workflows-restricted')).toBeNull();
  });

  it('hides contributions from suspended principals (fail-closed to Guest-level)', () => {
    render(<App verificationStatus="verified" tierPrincipal={SUSPENDED} />);
    expect(screen.queryByTestId('nav-contributions')).toBeNull();
    expect(screen.queryByTestId('contributions-screen')).toBeNull();
  });
});

describe('App shell strict user scope: pure tier matrix', () => {
  it('denies Guests on contributions/announcements reads only (pure matrix)', () => {
    expect(isRouteBlockedForTier('/contributions', GUEST)).toBe(true);
    expect(isRouteBlockedForTier('/announcements/targeted', GUEST)).toBe(true);
    // General announcements stay open to Guests in the assigned church.
    expect(isRouteBlockedForTier('/announcements', GUEST)).toBe(false);
  });

  it('opens contributions for Standard Members and everything for Communicants', () => {
    expect(isRouteBlockedForTier('/contributions', STANDARD)).toBe(false);
    expect(isRouteBlockedForTier('/communicant', STANDARD)).toBe(true);
    expect(isRouteBlockedForTier('/contributions', COMMUNICANT)).toBe(false);
    expect(isRouteBlockedForTier('/announcements/targeted', COMMUNICANT)).toBe(false);
  });

  it('routes the sign-in path through the derived auth origin (§10.3)', async () => {
    const calls: string[] = [];
    let shared: ApiClient | null = null;
    render(
      <App
        verificationStatus={null}
        apiBaseUrl="http://localhost:82"
        fetcher={authOriginFetcher(calls)}
        onClientReady={(client) => {
          shared = client;
        }}
      />,
    );
    expect(shared).not.toBeNull();
    await openSignInAndSubmit();
    const a1 = calls.find((url) => url.endsWith(FIRST_LOGIN_PATH));
    // `:82` API origin derives the `:81` auth origin for `/api/v1/auth/*`.
    expect(a1).toBe(`http://localhost:81${FIRST_LOGIN_PATH}`);
  });
});
