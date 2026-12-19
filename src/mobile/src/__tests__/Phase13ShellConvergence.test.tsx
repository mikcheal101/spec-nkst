/**
 * Phase 13 shell convergence (T162, T166): shell routing.
 *
 * - T162 (FR-002, missing): the shell renders `OnboardingScreen` on an
 *   onboarding route; `StatusScreen onStartOnboarding` navigates there; and
 *   post-rotation success (`handleAuthSuccess`) navigates to onboarding when
 *   the session still misses PROFILE, else to the status route.
 * - T166 (FR-303, partial): the shell `StatusScreen` renders wire
 *   `onResubmit` (rejected→onboarding for correction + P4 submit) and
 *   `onStartOnboarding` (onboarding_incomplete→onboarding).
 *
 * Auth success also triggers the shell tier refresh, so post-rotation
 * fixtures stub a valid authoritative tier read: a malformed body fails
 * closed to the denial route and would hide the routing under test.
 *
 * Session-expiry convergence (T163/T164/T167) lives in
 * `Phase13SessionExpiry.test.tsx`.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import App from '../../App';
import type { ApiFetcher, ApiFetcherResponse } from '../../src/api/client';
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

function emptyDraft(): ApiFetcherResponse {
  return {
    status: 200,
    body: { draft: null, completionState: 'incomplete', missingFields: [] },
  };
}

/** Valid authoritative tier read, keeping the post-rotation route on screen. */
function guestTier(): Record<string, unknown> {
  return { tier: 'GUEST', churchId: 'church-a', version: 1, suspended: false, revoked: false };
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

function routeFetcher(
  routes: Record<string, ApiFetcherResponse | Record<string, unknown>>,
): ApiFetcher {
  return async (url) => {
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

describe('Phase 13 shell convergence (T162, T166)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('T162/T166: start-onboarding on onboarding_incomplete renders the shell onboarding route', async () => {
    render(
      <App
        verificationStatus="onboarding_incomplete"
        fetcher={routeFetcher({ '/api/v1/members/me/profile/draft': emptyDraft() })}
      />,
    );

    fireEvent.press(screen.getByTestId('start-onboarding-button'));

    await waitFor(() => {
      expect(screen.getByTestId('onboarding-route')).toBeTruthy();
    });
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
  });
});

describe('Phase 13 post-rotation with PROFILE missing (T162)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('T162: post-rotation success with PROFILE missing navigates to onboarding', async () => {
    await saveSession({ ...LIMITED_STORED });
    render(
      <App
        verificationStatus="pending_verification"
        fetcher={routeFetcher({
          '/api/v1/auth/first-login/change-password': a2Success(['PROFILE']),
          '/api/v1/members/me/profile/draft': emptyDraft(),
          '/api/v1/members/me/tier': guestTier(),
        })}
      />,
    );
    await waitFor(() => {
      expect(screen.getByTestId('rotation-current-password')).toBeTruthy();
    });

    fillRotation();

    await waitFor(() => {
      expect(screen.getByTestId('onboarding-route')).toBeTruthy();
    });
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
  });
});

describe('Phase 13 post-rotation without PROFILE missing (T162)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('T162: post-rotation success without PROFILE missing navigates to the status route', async () => {
    await saveSession({ ...LIMITED_STORED });
    render(
      <App
        verificationStatus="pending_verification"
        fetcher={routeFetcher({
          '/api/v1/auth/first-login/change-password': a2Success([]),
          '/api/v1/members/me/profile/draft': emptyDraft(),
          '/api/v1/members/me/tier': guestTier(),
        })}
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
});

describe('Phase 13 resubmit route (T166)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    installKeystore();
  });

  it('T166: resubmit on rejected navigates into onboarding', async () => {
    render(
      <App
        verificationStatus="rejected"
        fetcher={routeFetcher({ '/api/v1/members/me/profile/draft': emptyDraft() })}
      />,
    );

    fireEvent.press(screen.getByTestId('resubmit-button'));

    await waitFor(() => {
      expect(screen.getByTestId('onboarding-route')).toBeTruthy();
    });
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
  });
});
