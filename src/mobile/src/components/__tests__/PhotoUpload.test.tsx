/**
 * T106 (P3 upload transport) + T110 (replay matcher) for `PhotoUpload`.
 *
 * T106 pins that the photo upload posts through the rotation-gated
 * `ApiClient` with the `Authorization` bearer header and that an
 * authoritative `401 UNAUTHENTICATED` fires expiry fail-closed with no
 * preview and no `onPhotoUploaded`.
 *
 * T110 pins that the idempotent-replay branch matches the canonical `code`
 * slot (`errorCodeOf(body) === 'UPLOAD_ALREADY_COMPLETED'`, server sends
 * `error: 'Conflict'`), keeps legacy tolerance (code in the `error` slot),
 * and treats near-miss codes as ordinary failures (error text, no replay).
 *
 * Red proof: `PhotoUpload` accepts no `client` prop and matches only the
 * legacy `body['error']` slot, so the gated-transport assertions see zero
 * stub calls and the canonical-slot replay never adopts — all fail until
 * T106/T110 land.
 */

import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import * as SecureStore from 'expo-secure-store';

import { ApiClient } from '../../api/client';
import type { ApiFetcher } from '../../api/client';
import { PHOTO_CONSENT_LABEL, PhotoUpload, validatePhotoFile } from '../PhotoUpload';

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

const GATED_SESSION = {
  accessToken: 'photo-access-token-t106',
  refreshToken: 'photo-refresh-token-t106',
  rotationRequired: false,
  credentialState: 'ACTIVE' as const,
};

function makeGatedClient(
  responses: Array<{ status: number; body: unknown }>,
  hooks: { onSessionExpired?: () => void; onRotationRequired?: (route: string) => void } = {},
): { client: ApiClient; calls: CapturedCall[] } {
  const { fetcher, calls } = makeStubFetcher(responses);
  const client = new ApiClient({
    baseUrl: 'https://api.test',
    fetcher,
    onRotationRequired: hooks.onRotationRequired ?? (() => undefined),
    onSessionExpired: hooks.onSessionExpired,
  });
  client.setSession({ ...GATED_SESSION });
  return { client, calls };
}

function successBody(): Record<string, unknown> {
  return {
    photoId: 'photo-t106-fresh',
    previewUrl: 'https://media.test/church-a/photo-t106-fresh',
  };
}

/** Canonical server shape (T110): machine code in `code`, HTTP phrase in `error`. */
function canonicalReplayBody(): Record<string, unknown> {
  return {
    status: 409,
    error: 'Conflict',
    code: 'UPLOAD_ALREADY_COMPLETED',
    message: 'This upload already completed.',
    photoId: 'photo-t110-first',
    previewUrl: 'https://media.test/church-a/photo-t110-first',
    correlationId: 'corr-t110-replay',
  };
}

/** Legacy shape: machine code carried in the `error` slot. */
function legacyReplayBody(): Record<string, unknown> {
  return {
    status: 409,
    error: 'UPLOAD_ALREADY_COMPLETED',
    message: 'This upload already completed.',
    requestId: 'req-t110-replay',
    photoId: 'photo-t110-first',
    previewUrl: 'https://media.test/church-a/photo-t110-first',
  };
}

function expiredEnvelope(): Record<string, unknown> {
  return {
    status: 401,
    error: 'Unauthorized',
    code: 'UNAUTHENTICATED',
    message: 'Session is missing, invalid, or expired.',
    path: '/api/v1/members/me/profile/photo',
    correlationId: 'corr-t110-expired',
  };
}

async function consentAndUpload(): Promise<void> {
  fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
  expect(screen.getByRole('checkbox', { name: /photo consent/i }).props.accessibilityState.checked).toBe(
    true,
  );
  fireEvent.press(screen.getByTestId('photo-upload-button'));
}

/** In-memory SecureStore so uploads can persist a session without a device. */
function resetGatedKeystore(): void {
  const backingStore = new Map<string, string>();
  jest.clearAllMocks();
  setItemMock.mockImplementation(async (key: string, value: string) => {
    backingStore.set(key, value);
  });
  getItemMock.mockImplementation(async (key: string) => backingStore.get(key) ?? null);
  deleteItemMock.mockImplementation(async (key: string) => {
    backingStore.delete(key);
  });
}

/** Replay tests start from an empty keystore. */
function resetReplayKeystore(): void {
  jest.clearAllMocks();
  getItemMock.mockImplementation(async () => null);
}

describe('PhotoUpload gated transport (T106, FR-113): bearer header', () => {
  beforeEach(resetGatedKeystore);

  it('posts through the gated client with the Authorization bearer header', async () => {
    const onPhotoUploaded = jest.fn();
    const { client, calls } = makeGatedClient([{ status: 201, body: successBody() }]);
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    await consentAndUpload();
    await waitFor(() => {
      expect(screen.getByTestId('photo-preview')).toBeTruthy();
    });
    expect(calls.length).toBe(1);
    expect(calls[0].url).toBe('https://api.test/api/v1/members/me/profile/photo');
    expect(calls[0].headers?.Authorization).toBe('Bearer photo-access-token-t106');
    expect(onPhotoUploaded).toHaveBeenCalledTimes(1);
    expect(onPhotoUploaded.mock.calls[0][0]).toEqual({
      photoId: 'photo-t106-fresh',
      previewUrl: 'https://media.test/church-a/photo-t106-fresh',
      replayed: false,
    });
  });
});

describe('PhotoUpload gated transport (T106, FR-113): expiry', () => {
  beforeEach(resetGatedKeystore);

  it('fires expiry fail-closed on 401 UNAUTHENTICATED with no preview and no callback', async () => {
    const onPhotoUploaded = jest.fn();
    const expiries: string[] = [];
    const { client } = makeGatedClient([{ status: 401, body: expiredEnvelope() }], {
      onSessionExpired: () => {
        expiries.push('expired');
      },
    });
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    await consentAndUpload();
    await waitFor(() => {
      expect(screen.getByText(/session is missing|expired/i)).toBeTruthy();
    });
    expect(expiries.length).toBe(1);
    expect(screen.queryByTestId('photo-preview')).toBeNull();
    expect(onPhotoUploaded).not.toHaveBeenCalled();
  });
});

describe('PhotoUpload idempotent replay matcher (T110, FR-116): canonical code', () => {
  beforeEach(resetReplayKeystore);

  it('adopts the first photoId when the canonical code slot carries UPLOAD_ALREADY_COMPLETED', async () => {
    const onPhotoUploaded = jest.fn();
    const { client } = makeGatedClient([{ status: 409, body: canonicalReplayBody() }]);
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    await consentAndUpload();
    await waitFor(() => {
      expect(screen.getByTestId('photo-preview')).toBeTruthy();
    });
    expect(onPhotoUploaded).toHaveBeenCalledTimes(1);
    expect(onPhotoUploaded.mock.calls[0][0]).toEqual({
      photoId: 'photo-t110-first',
      previewUrl: 'https://media.test/church-a/photo-t110-first',
      replayed: true,
    });
    expect(screen.getByLabelText(PHOTO_CONSENT_LABEL)).toBeTruthy();
  });
});

describe('PhotoUpload idempotent replay matcher (T110, FR-116): legacy and near-miss', () => {
  beforeEach(resetReplayKeystore);

  it('keeps legacy tolerance when the code arrives in the error slot', async () => {
    const onPhotoUploaded = jest.fn();
    const { client } = makeGatedClient([{ status: 409, body: legacyReplayBody() }]);
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    await consentAndUpload();
    await waitFor(() => {
      expect(screen.getByTestId('photo-preview')).toBeTruthy();
    });
    expect(onPhotoUploaded).toHaveBeenCalledTimes(1);
    expect(onPhotoUploaded.mock.calls[0][0].replayed).toBe(true);
    expect(onPhotoUploaded.mock.calls[0][0].photoId).toBe('photo-t110-first');
  });
});

describe('PhotoUpload idempotent replay matcher (T110, FR-116): near-miss', () => {
  it('treats a near-miss code as an ordinary failure with no replay', async () => {
    const onPhotoUploaded = jest.fn();
    const { client } = makeGatedClient([
      {
        status: 409,
        body: {
          status: 409,
          error: 'Conflict',
          code: 'UPLOAD_ALREADY_STARTED',
          message: 'Another upload is in progress.',
          correlationId: 'corr-t110-near-miss',
        },
      },
    ]);
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    await consentAndUpload();
    await waitFor(() => {
      expect(screen.getByText('Another upload is in progress.')).toBeTruthy();
    });
    expect(screen.queryByTestId('photo-preview')).toBeNull();
    expect(onPhotoUploaded).not.toHaveBeenCalled();
  });
});

describe('PhotoUpload idempotent replay matcher (T110, FR-116): prechecks', () => {
  beforeEach(resetReplayKeystore);

  it('T195 requires MIME AND extension both pass (text/plain named photo.jpg is rejected)', () => {
    expect(
      validatePhotoFile({ uri: 'file:///spoof.jpg', name: 'photo.jpg', mimeType: 'text/plain', sizeBytes: 240000 }),
    ).toBe('Accepted file types: JPG, JPEG, PNG, WEBP.');
  });

  it('treats a bare HTTP phrase in the error slot as an ordinary failure', async () => {
    const onPhotoUploaded = jest.fn();
    const { client } = makeGatedClient([
      {
        status: 409,
        body: {
          status: 409,
          error: 'Conflict',
          message: 'This upload already completed.',
          correlationId: 'corr-t110-phrase',
        },
      },
    ]);
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    await consentAndUpload();
    await waitFor(() => {
      expect(screen.getByText('This upload already completed.')).toBeTruthy();
    });
    expect(screen.queryByTestId('photo-preview')).toBeNull();
    expect(onPhotoUploaded).not.toHaveBeenCalled();
  });
});
