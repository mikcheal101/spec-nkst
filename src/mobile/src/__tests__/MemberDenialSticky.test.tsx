/**
 * H2 sticky leadership denial: a leader-shaped JWT keeps the member app
 * closed even when the member navigation (Status/Announcements) or the
 * denial retry changes the requested route.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import App from '../../App';
import type { ApiFetcher, ApiFetcherResponse } from '../../src/api/client';
import { FIRST_LOGIN_PATH } from '../../src/features/sign-in';
import { readSession } from '../../src/security/CredentialStore';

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

/** Real JWT shape: base64url header, payload, signature. */
function jwt(claims: Record<string, unknown>): string {
  const encode = (value: object): string =>
    Buffer.from(JSON.stringify(value)).toString('base64url');
  return `${encode({ alg: 'none' })}.${encode(claims)}.signature`;
}

/** Payload as the auth service issues it for a leadership account. */
function leaderToken(): string {
  return jwt({
    sub: 'leader-1',
    authorities: ['ROLE_ELDER'],
    iat: 1_700_000_000,
    exp: 4_000_000_000,
  });
}

function leaderSession(): Record<string, unknown> {
  return {
    accessToken: leaderToken(),
    refreshToken: 'leader-refresh',
    rotationRequired: false,
    credentialState: 'ACTIVE',
  };
}

function leaderFetcher(): ApiFetcher {
  return async (url): Promise<ApiFetcherResponse> => {
    if (url.endsWith(FIRST_LOGIN_PATH)) {
      return { status: 200, body: leaderSession() };
    }
    return { status: 200, body: {} };
  };
}

async function signInAsLeader(): Promise<void> {
  fireEvent.press(screen.getByTestId('sign-in-button'));
  await waitFor(() => {
    expect(screen.getByTestId('signin-username')).toBeTruthy();
  });
  fireEvent.changeText(screen.getByTestId('signin-username'), 'leader-001');
  fireEvent.changeText(screen.getByTestId('signin-temporary-password'), 'TempPass123!');
  fireEvent.press(screen.getByTestId('signin-submit'));
  await waitFor(() => {
    expect(screen.getByTestId('announcements-denial')).toBeTruthy();
  });
}

function expectDenialStillShown(): void {
  expect(screen.getByTestId('announcements-denial')).toBeTruthy();
  expect(screen.queryByTestId('profile-phone-input')).toBeNull();
}

describe('sticky leadership denial (H2)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('keeps the denial view through member nav and the denial retry', async () => {
    render(<App verificationStatus={null} fetcher={leaderFetcher()} />);
    await signInAsLeader();
    expectDenialStillShown();

    fireEvent.press(screen.getByTestId('nav-status'));
    expectDenialStillShown();

    fireEvent.press(screen.getByTestId('nav-announcements'));
    expectDenialStillShown();

    fireEvent.press(screen.getByTestId('denial-retry-button'));
    expectDenialStillShown();
  });

  it('lets a leader leave the denial by switching account', async () => {
    render(<App verificationStatus={null} fetcher={leaderFetcher()} />);
    await signInAsLeader();
    expectDenialStillShown();

    fireEvent.press(screen.getByTestId('denial-switch-account-button'));

    await waitFor(() => {
      expect(screen.getByTestId('signin-username')).toBeTruthy();
    });
    expect(screen.queryByTestId('announcements-denial')).toBeNull();
    // The stored session is gone, so hydration cannot re-apply the denial.
    expect(await readSession()).toBeNull();
  });
});
