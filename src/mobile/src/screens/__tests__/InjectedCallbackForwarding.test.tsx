/**
 * T144 [fail-first] — injected-client rotation/expiry callbacks are forwarded
 * (FR-002).
 *
 * Scope: `OnboardingScreen`/`PhotoUpload` document their
 * `onSessionExpired`/`onRotationRequired` props as "ignored when `client` is
 * injected" — an injected client whose own callbacks are no-ops swallows both
 * signals. The screens must forward the authoritative denials to their props:
 * `401 UNAUTHENTICATED` to `onSessionExpired`, client-side rotation redirect
 * (or `403 ROTATION_REQUIRED`) to `onRotationRequired`.
 *
 * Red proof: the props never fire with an injected client today, so every
 * forwarding assertion below fails until T144 lands.
 */

import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import * as SecureStore from 'expo-secure-store';

import { ApiClient, type ApiFetcher } from '../../api/client';
import { OnboardingScreen } from '../../features/onboarding';
import { PhotoUpload } from '../../components/PhotoUpload';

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

function makeFetcher(responses: Array<{ status: number; body: unknown }>): {
  fetcher: ApiFetcher;
  calls: string[];
} {
  const calls: string[] = [];
  let cursor = 0;
  const fetcher: ApiFetcher = async (url) => {
    calls.push(url);
    const next = responses[Math.min(cursor, responses.length - 1)];
    cursor += 1;
    return { status: next.status, body: next.body };
  };
  return { fetcher, calls };
}

function emptyDraftBody(): Record<string, unknown> {
  return { draft: null, completionState: 'incomplete', missingFields: [] };
}

function expiredEnvelope(path: string): Record<string, unknown> {
  return {
    status: 401,
    error: 'Unauthorized',
    code: 'UNAUTHENTICATED',
    message: 'Session is missing, invalid, or expired.',
    path,
    correlationId: 'corr-t144-forward',
  };
}

const GATED_SESSION = {
  accessToken: 'gated-access-t144',
  refreshToken: 'gated-refresh-t144',
  rotationRequired: false,
  credentialState: 'ACTIVE' as const,
};

const LIMITED_SESSION = {
  accessToken: 'limited-access-t144',
  refreshToken: 'limited-refresh-t144',
  rotationRequired: true,
  credentialState: 'TEMPORARY' as const,
};

/** Injected client whose OWN callbacks are no-ops: only the screen props may fire. */
function makeSilentClient(
  session: typeof GATED_SESSION | typeof LIMITED_SESSION,
  responses: Array<{ status: number; body: unknown }>,
): { client: ApiClient; calls: string[] } {
  const { fetcher, calls } = makeFetcher(responses);
  const client = new ApiClient({
    baseUrl: 'https://api.test',
    fetcher,
    onRotationRequired: () => undefined,
  });
  client.setSession({ ...session });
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

describe('injected-client callback forwarding (T144, FR-002)', () => {

  it('forwards 401 UNAUTHENTICATED on save to the screen onSessionExpired prop', async () => {
    const onSessionExpired = jest.fn();
    const { client } = makeSilentClient(GATED_SESSION, [
      { status: 200, body: emptyDraftBody() },
      { status: 401, body: expiredEnvelope('/api/v1/members/me/profile/draft') },
    ]);
    render(<OnboardingScreen client={client} onSessionExpired={onSessionExpired} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });

    fireEvent.press(screen.getByTestId('save-draft-button'));

    await waitFor(() => {
      expect(screen.getByTestId('onboarding-error')).toBeTruthy();
    });
    expect(onSessionExpired).toHaveBeenCalledTimes(1);
  });

  });

describe('injected-client callback forwarding 2', () => {
it('forwards the client-side rotation redirect on save to the screen onRotationRequired prop', async () => {
    const onRotationRequired = jest.fn();
    const { client, calls } = makeSilentClient(LIMITED_SESSION, []);
    render(<OnboardingScreen client={client} onRotationRequired={onRotationRequired} />);
    await waitFor(() => {
      expect(screen.getByText(/password rotation is required/i)).toBeTruthy();
    });

    expect(calls.length).toBe(0);
    expect(onRotationRequired).toHaveBeenCalledTimes(1);
    expect(onRotationRequired).toHaveBeenCalledWith('/rotation');
  });

  });

describe('injected-client callback forwarding 3', () => {
it('forwards 401 UNAUTHENTICATED on upload to the PhotoUpload onSessionExpired prop', async () => {
    const onSessionExpired = jest.fn();
    const onPhotoUploaded = jest.fn();
    const { client } = makeSilentClient(GATED_SESSION, [
      { status: 401, body: expiredEnvelope('/api/v1/members/me/profile/photo') },
    ]);
    render(
      <PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} onSessionExpired={onSessionExpired} />,
    );

    fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
    fireEvent.press(screen.getByTestId('photo-upload-button'));

    await waitFor(() => {
      expect(screen.getByText(/session is missing|expired/i)).toBeTruthy();
    });
    expect(onPhotoUploaded).not.toHaveBeenCalled();
    expect(onSessionExpired).toHaveBeenCalledTimes(1);
  });

  });

describe('injected-client callback forwarding 4', () => {
it('forwards the client-side rotation redirect on upload to the PhotoUpload onRotationRequired prop', async () => {
    const onRotationRequired = jest.fn();
    const onPhotoUploaded = jest.fn();
    const { client, calls } = makeSilentClient(LIMITED_SESSION, []);
    render(
      <PhotoUpload
        client={client}
        onPhotoUploaded={onPhotoUploaded}
        onRotationRequired={onRotationRequired}
      />,
    );

    fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
    fireEvent.press(screen.getByTestId('photo-upload-button'));

    await waitFor(() => {
      expect(screen.getByText(/password rotation is required/i)).toBeTruthy();
    });
    expect(calls.length).toBe(0);
    expect(onPhotoUploaded).not.toHaveBeenCalled();
    expect(onRotationRequired).toHaveBeenCalledTimes(1);
    expect(onRotationRequired).toHaveBeenCalledWith('/rotation');
  });
});
