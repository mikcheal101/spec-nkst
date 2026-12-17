/**
 * T106 — Onboarding P1/P2/P4 route through the rotation-gated `ApiClient`
 * (FR-113, partial). Pins that the draft save (P1), resume (P2), and submit
 * (P4) paths send the `Authorization` bearer header from the gated session
 * and that an authoritative `401 UNAUTHENTICATED` fires the expiry callback
 * fail-closed, plus that an auth-success body carrying a token pair is
 * persisted via `saveSession`.
 *
 * Red proof: `OnboardingScreen` accepts no `client` prop, so the injected
 * rotation-gated client is ignored and the stub fetcher below sees zero
 * calls — every assertion on gated transport fails until T106 lands.
 */

import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import * as SecureStore from 'expo-secure-store';

import { ApiClient } from '../../api/client';
import type { ApiFetcher } from '../../api/client';
import { OnboardingScreen } from '../../features/onboarding';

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

interface CapturedCall {
  url: string;
  headers?: Record<string, string>;
}

function makeStubFetcher(responses: Array<{ status: number; body: unknown }>): {
  fetcher: ApiFetcher;
  calls: CapturedCall[];
} {
  const calls: CapturedCall[] = [];
  let cursor = 0;
  const fetcher: ApiFetcher = async (url, init) => {
    calls.push({ url, headers: init?.headers });
    const next = responses[Math.min(cursor, responses.length - 1)];
    cursor += 1;
    return { status: next.status, body: next.body };
  };
  return { fetcher, calls };
}

const LIMITED_SESSION = {
  accessToken: 'limited-access-token-t106',
  refreshToken: 'limited-refresh-token-t106',
  rotationRequired: false,
  credentialState: 'ACTIVE' as const,
};

function emptyDraftBody(): Record<string, unknown> {
  return { draft: null, completionState: 'incomplete', missingFields: [] };
}

function expiredEnvelope(): Record<string, unknown> {
  return {
    status: 401,
    error: 'Unauthorized',
    code: 'UNAUTHENTICATED',
    message: 'Session is missing, invalid, or expired.',
    path: '/api/v1/members/me/profile/draft',
    correlationId: 'corr-t106-expired',
  };
}

function makeGatedClient(
  responses: Array<{ status: number; body: unknown }>,
  onSessionExpired: () => void,
): { client: ApiClient; calls: CapturedCall[] } {
  const { fetcher, calls } = makeStubFetcher(responses);
  const expiries: unknown[] = [];
  const client = new ApiClient({
    baseUrl: 'https://api.test',
    fetcher,
    onRotationRequired: () => undefined,
    onSessionExpired: () => {
      expiries.push('expired');
      onSessionExpired();
    },
  });
  client.setSession({ ...LIMITED_SESSION });
  return { client, calls };
}

beforeEach(() => {
  const backingStore = new Map<string, string>();
  jest.clearAllMocks();
  setItemMock.mockImplementation(async (key: string, value: string) => {
    backingStore.set(key, value);
  });
  getItemMock.mockImplementation(async (key: string) => backingStore.get(key) ?? null);
  deleteItemMock.mockImplementation(async (key: string) => {
    backingStore.delete(key);
  });
});

async function renderSaveWithFreshTokens(): Promise<{ calls: unknown[] }> {
    const { fetcher, calls } = makeStubFetcher([
      { status: 200, body: emptyDraftBody() },
      {
        status: 200,
        body: {
          draft: null,
          saved: true,
          accessToken: 'fresh-access-token-t106',
          refreshToken: 'fresh-refresh-token-t106',
        },
      },
    ]);
    const client = new ApiClient({
      baseUrl: 'https://api.test',
      fetcher,
      onRotationRequired: () => undefined,
    });
    client.setSession({ ...LIMITED_SESSION });
    render(<OnboardingScreen client={client} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
  return { calls };
}

describe('OnboardingScreen gated transport (T106, FR-113)', () => {

  it('sends the Authorization bearer header on resume (P2) and save (P1) through the gated client', async () => {
    const { fetcher, calls } = makeStubFetcher([
      { status: 200, body: emptyDraftBody() },
      { status: 200, body: { draft: null, saved: true } },
    ]);
    const client = new ApiClient({
      baseUrl: 'https://api.test',
      fetcher,
      onRotationRequired: () => undefined,
    });
    client.setSession({ ...LIMITED_SESSION });
    render(<OnboardingScreen client={client} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('save-draft-button'));
    await waitFor(() => {
      expect(screen.getByText('Draft saved.')).toBeTruthy();
    });
    expect(calls.length).toBe(2);
    expect(calls[0].headers?.Authorization).toBe('Bearer limited-access-token-t106');
    expect(calls[1].headers?.Authorization).toBe('Bearer limited-access-token-t106');
  });

  });

describe('OnboardingScreen gated transport 2', () => {
it('fires expiry fail-closed on 401 UNAUTHENTICATED with no success state', async () => {
    const expiries: string[] = [];
    const { client } = makeGatedClient(
      [
        { status: 200, body: emptyDraftBody() },
        { status: 401, body: expiredEnvelope() },
      ],
      () => {
        expiries.push('expired');
      },
    );
    render(<OnboardingScreen client={client} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('save-draft-button'));
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-error')).toBeTruthy();
    });
    expect(expiries.length).toBe(1);
    expect(screen.queryByText('Draft saved.')).toBeNull();
    expect(screen.queryByText(/verification has started/i)).toBeNull();
  });

  });

describe('OnboardingScreen gated transport 3', () => {
it('persists the token pair via saveSession when a success body carries an auth session', async () => {
    const { calls } = await renderSaveWithFreshTokens();
    fireEvent.press(screen.getByTestId('save-draft-button'));
    await waitFor(() => {
      expect(screen.getByText('Draft saved.')).toBeTruthy();
    });
    expect(calls.length).toBe(2);
    const writes = setItemMock.mock.calls as Array<[string, string]>;
    expect(writes.length).toBeGreaterThan(0);
    const blobs = writes.map(([, value]) => value);
    expect(blobs.some((raw) => raw.includes('fresh-access-token-t106'))).toBe(true);
    expect(blobs.some((raw) => raw.includes('fresh-refresh-token-t106'))).toBe(true);
    expect(blobs.some((raw) => raw.includes('password'))).toBe(false);
  });
});
