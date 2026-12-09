/**
 * T081 slice B — PhotoUpload global-coverage slice (auth scope only).
 *
 * Covers the branches the focused suites miss on `PhotoUpload`: consent and
 * disabled guards, rotation redirect plus gate-denial forwarding through an
 * injected client, numeric ids with alternate preview keys, token-less and
 * non-record success bodies, unparseable idempotent replays, keystore-lock
 * tolerance, double-upload guard, late resume adoption without clobbering,
 * error clearing, and the `validatePhotoFile` / `describePhotoUploadError`
 * unit branches (both-slots type check, case normalization, size bounds,
 * non-envelope failures).
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import type { ApiClient } from '../../api/client';
import { ROTATION_ROUTE } from '../../api/client';
import {
  CONSENT_REQUIRED_MESSAGE,
  PhotoUpload,
  UPLOAD_RETRY_MESSAGE,
  describePhotoUploadError,
  validatePhotoFile,
  type PendingPhoto,
} from '../PhotoUpload';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  }),
  { virtual: true },
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;

type RequestStub = Pick<ApiClient, 'request'>;

function stubRequest(handler: (path: string) => Promise<unknown>): RequestStub {
  const request = jest.fn(<T,>(path: string): Promise<T> => handler(path) as unknown as Promise<T>);
  return { request } as RequestStub;
}

function expiredEnvelope(path: string): Record<string, unknown> {
  return {
    status: 401,
    error: 'Unauthorized',
    code: 'UNAUTHENTICATED',
    message: 'Session is missing, invalid, or expired.',
    path,
    correlationId: 'corr-photo-branches',
  };
}

function rotationEnvelope(path: string): Record<string, unknown> {
  return {
    status: 403,
    error: 'Forbidden',
    code: 'ROTATION_REQUIRED',
    message: 'Rotation is required.',
    path,
    correlationId: 'corr-photo-branches',
  };
}

function consentAndUpload(): void {
  fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
  fireEvent.press(screen.getByTestId('photo-upload-button'));
}

describe('validatePhotoFile branches', () => {
  const base: PendingPhoto = { uri: 'file:///p.jpg', name: 'p.jpg', mimeType: 'image/jpeg', sizeBytes: 240000 };

  it('accepts upper-case mime and extension spellings', () => {
    expect(
      validatePhotoFile({ ...base, name: 'PHOTO.JPG', mimeType: 'IMAGE/JPEG' }),
    ).toBeNull();
  });

  it('accepts webp within bounds', () => {
    expect(validatePhotoFile({ ...base, name: 'p.webp', mimeType: 'image/webp' })).toBeNull();
  });

  it('rejects a dotless filename on the extension slot', () => {
    expect(
      validatePhotoFile({ ...base, name: 'passportphoto', mimeType: 'image/jpeg' }),
    ).toBe('Accepted file types: JPG, JPEG, PNG, WEBP.');
  });

  it('rejects a valid mime paired with a foreign extension', () => {
    expect(validatePhotoFile({ ...base, name: 'photo.gif', mimeType: 'image/png' })).toBe(
      'Accepted file types: JPG, JPEG, PNG, WEBP.',
    );
  });

  it('rejects an unknown type on both slots', () => {
    expect(validatePhotoFile({ ...base, name: 'photo.bmp', mimeType: 'image/bmp' })).toBe(
      'Accepted file types: JPG, JPEG, PNG, WEBP.',
    );
  });

  it('rejects files above the 5 MB maximum', () => {
    expect(validatePhotoFile({ ...base, sizeBytes: 6 * 1024 * 1024 })).toBe(
      'File exceeds the 5 MB limit. Choose a photo of 5 MB or less.',
    );
  });

  it('rejects files below the 10 KB minimum', () => {
    expect(validatePhotoFile({ ...base, sizeBytes: 1024 })).toBe(
      'Photo is smaller than the 10 KB minimum. Choose a clearer photo of at least 10 KB.',
    );
  });
});

describe('describePhotoUploadError branches', () => {
  it('renders the server envelope verbatim', () => {
    expect(
      describePhotoUploadError({
        status: 413,
        error: 'Payload Too Large',
        code: 'PHOTO_TOO_LARGE',
        message: 'File exceeds the 5 MB limit.',
        path: '/p',
        correlationId: 'c',
      }),
    ).toBe('File exceeds the 5 MB limit.');
  });

  it('falls back for network failures and unusable bodies', () => {
    expect(describePhotoUploadError(new Error('boom'))).toBe(UPLOAD_RETRY_MESSAGE);
    expect(describePhotoUploadError('boom')).toBe(UPLOAD_RETRY_MESSAGE);
    expect(describePhotoUploadError(undefined)).toBe(UPLOAD_RETRY_MESSAGE);
  });
});

describe('PhotoUpload guards and gate forwarding', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
  });

  it('rejects an upload without consent and without a network call', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    render(<PhotoUpload client={{ request } as RequestStub} />);
    fireEvent.press(screen.getByTestId('photo-upload-button'));
    expect(screen.getByText(CONSENT_REQUIRED_MESSAGE)).toBeTruthy();
    expect(request).not.toHaveBeenCalled();
  });

  it('keeps every control inert while disabled', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    render(<PhotoUpload client={{ request } as RequestStub} disabled />);
    fireEvent.press(screen.getByTestId('photo-pick-button'));
    fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
    fireEvent.press(screen.getByTestId('photo-upload-button'));
    expect(screen.getByRole('checkbox', { name: /photo consent/i }).props.accessibilityState.checked).toBe(
      false,
    );
    expect(screen.queryByTestId('photo-preview')).toBeNull();
    expect(request).not.toHaveBeenCalled();
  });

  it('stays blocked after consent is unchecked again', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    render(<PhotoUpload client={{ request } as RequestStub} />);
    const checkbox = screen.getByRole('checkbox', { name: /photo consent/i });
    fireEvent.press(checkbox);
    fireEvent.press(checkbox);
    expect(checkbox.props.accessibilityState.checked).toBe(false);
    fireEvent.press(screen.getByTestId('photo-upload-button'));
    expect(screen.getByText(CONSENT_REQUIRED_MESSAGE)).toBeTruthy();
    expect(request).not.toHaveBeenCalled();
  });

  it('clears the previous error when a new photo is picked', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    render(<PhotoUpload client={{ request } as RequestStub} />);
    fireEvent.press(screen.getByTestId('photo-upload-button'));
    expect(screen.getByText(CONSENT_REQUIRED_MESSAGE)).toBeTruthy();
    fireEvent.press(screen.getByTestId('photo-pick-button'));
    expect(screen.queryByText(CONSENT_REQUIRED_MESSAGE)).toBeNull();
    expect(screen.getByTestId('photo-preview')).toBeTruthy();
  });

  it('reports the client-side rotation redirect and forwards it to the prop', async () => {
    const onRotationRequired = jest.fn();
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve(undefined as unknown as T));
    render(<PhotoUpload client={{ request } as RequestStub} onRotationRequired={onRotationRequired} />);
    consentAndUpload();
    await waitFor(() => {
      expect(screen.getByText(/rotation is required/i)).toBeTruthy();
    });
    expect(onRotationRequired).toHaveBeenCalledWith(ROTATION_ROUTE);
  });

  it('forwards a 403 ROTATION_REQUIRED denial to the prop fail-closed', async () => {
    const onRotationRequired = jest.fn();
    const onPhotoUploaded = jest.fn();
    const client = stubRequest(async (path) => Promise.reject(rotationEnvelope(path)));
    render(
      <PhotoUpload client={client} onRotationRequired={onRotationRequired} onPhotoUploaded={onPhotoUploaded} />,
    );
    consentAndUpload();
    await waitFor(() => {
      expect(screen.getByText('Rotation is required.')).toBeTruthy();
    });
    expect(onRotationRequired).toHaveBeenCalledWith(ROTATION_ROUTE);
    expect(onPhotoUploaded).not.toHaveBeenCalled();
    expect(screen.queryByTestId('photo-preview')).toBeNull();
  });

  it('forwards a 401 UNAUTHENTICATED denial to the expiry prop fail-closed', async () => {
    const onSessionExpired = jest.fn();
    const onPhotoUploaded = jest.fn();
    const client = stubRequest(async (path) => Promise.reject(expiredEnvelope(path)));
    render(
      <PhotoUpload client={client} onSessionExpired={onSessionExpired} onPhotoUploaded={onPhotoUploaded} />,
    );
    consentAndUpload();
    await waitFor(() => {
      expect(screen.getByText(/session is missing/i)).toBeTruthy();
    });
    expect(onSessionExpired).toHaveBeenCalledTimes(1);
    expect(onPhotoUploaded).not.toHaveBeenCalled();
    expect(screen.queryByTestId('photo-preview')).toBeNull();
  });

  it('ignores a second upload press while the upload is in flight', async () => {
    let resolveRequest!: (value: unknown) => void;
    const request = jest.fn(
      <T,>(_path: string): Promise<T> =>
        new Promise<T>((resolve) => {
          resolveRequest = resolve as (value: unknown) => void;
        }),
    );
    const onPhotoUploaded = jest.fn();
    render(<PhotoUpload client={{ request } as RequestStub} onPhotoUploaded={onPhotoUploaded} />);
    consentAndUpload();
    fireEvent.press(screen.getByTestId('photo-upload-button'));
    resolveRequest({ photoId: 'p-1', previewUrl: 'https://media.test/p-1' });
    await waitFor(() => {
      expect(onPhotoUploaded).toHaveBeenCalledTimes(1);
    });
    expect(request).toHaveBeenCalledTimes(1);
  });
});

describe('PhotoUpload success and replay bodies', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
  });

  it('adopts a numeric photo id with an alternate preview key', async () => {
    const onPhotoUploaded = jest.fn();
    const client = stubRequest(async () => ({ photoId: 123, storageReference: 'https://media.test/p123' }));
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    consentAndUpload();
    await waitFor(() => {
      expect(screen.getByTestId('photo-preview')).toBeTruthy();
    });
    expect(onPhotoUploaded).toHaveBeenCalledWith({
      photoId: '123',
      previewUrl: 'https://media.test/p123',
      replayed: false,
    });
  });

  it('prefers previewUrl over the storage references', async () => {
    const onPhotoUploaded = jest.fn();
    const client = stubRequest(async () => ({
      photoId: 'p-2',
      previewUrl: 'https://media.test/preview',
      storageReference: 'https://media.test/storage',
    }));
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    consentAndUpload();
    await waitFor(() => {
      expect(onPhotoUploaded).toHaveBeenCalledTimes(1);
    });
    expect(onPhotoUploaded.mock.calls[0][0].previewUrl).toBe('https://media.test/preview');
  });

  it('fails closed when the success body carries no usable photo reference', async () => {
    const onPhotoUploaded = jest.fn();
    const client = stubRequest(async () => ({}));
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    consentAndUpload();
    await waitFor(() => {
      expect(screen.getByText(UPLOAD_RETRY_MESSAGE)).toBeTruthy();
    });
    expect(onPhotoUploaded).not.toHaveBeenCalled();
    expect(screen.queryByTestId('photo-preview')).toBeNull();
  });

  it('fails closed when the success body is not a record', async () => {
    const onPhotoUploaded = jest.fn();
    const client = stubRequest(async () => 'oops');
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    consentAndUpload();
    await waitFor(() => {
      expect(screen.getByText(UPLOAD_RETRY_MESSAGE)).toBeTruthy();
    });
    expect(onPhotoUploaded).not.toHaveBeenCalled();
  });

  it('keeps the picked preview when the server returns no preview reference', async () => {
    const onPhotoUploaded = jest.fn();
    const client = stubRequest(async () => ({ photoId: 'p-9' }));
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    fireEvent.press(screen.getByTestId('photo-pick-button'));
    consentAndUpload();
    await waitFor(() => {
      expect(onPhotoUploaded).toHaveBeenCalledTimes(1);
    });
    expect(onPhotoUploaded.mock.calls[0][0]).toEqual({ photoId: 'p-9', previewUrl: null, replayed: false });
    expect(screen.getByTestId('photo-preview')).toBeTruthy();
  });

  it('treats an idempotent replay without a photo id as an ordinary failure', async () => {
    const onPhotoUploaded = jest.fn();
    const client = stubRequest(async () => Promise.reject({
      status: 409,
      error: 'Conflict',
      code: 'UPLOAD_ALREADY_COMPLETED',
      message: 'This upload already completed.',
      correlationId: 'corr-photo-branches',
    }));
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    consentAndUpload();
    await waitFor(() => {
      expect(screen.getByText('This upload already completed.')).toBeTruthy();
    });
    expect(onPhotoUploaded).not.toHaveBeenCalled();
    expect(screen.queryByTestId('photo-preview')).toBeNull();
  });

  it('keeps the upload green when the keystore is locked', async () => {
    setItemMock.mockRejectedValueOnce(new Error('locked store'));
    const onPhotoUploaded = jest.fn();
    const client = stubRequest(async () => ({ photoId: 'p-1', previewUrl: 'https://media.test/p-1' }));
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    consentAndUpload();
    await waitFor(() => {
      expect(onPhotoUploaded).toHaveBeenCalledTimes(1);
    });
    expect(screen.getByTestId('photo-preview')).toBeTruthy();
  });
});

describe('PhotoUpload resume adoption', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
  });

  it('renders a numeric resumed id with its preview without interaction', () => {
    const client = stubRequest(async () => ({}));
    render(
      <PhotoUpload client={client} initialPhotoId={7} initialPreviewUrl="https://media.test/p7" />,
    );
    expect(screen.getByTestId('photo-preview')).toBeTruthy();
  });

  it('adopts a numeric resumed id without a preview reference', () => {
    const client = stubRequest(async () => ({}));
    const rendered = render(<PhotoUpload client={client} />);
    expect(screen.queryByTestId('photo-preview')).toBeNull();
    rendered.rerender(<PhotoUpload client={client} initialPhotoId={7} />);
    expect(screen.queryByTestId('photo-preview')).toBeNull();
    fireEvent.press(screen.getByTestId('photo-pick-button'));
    expect(screen.getByTestId('photo-preview')).toBeTruthy();
  });

  it('adopts late resume data without clobbering a fresh upload', async () => {
    const onPhotoUploaded = jest.fn();
    const client = stubRequest(async () => ({ photoId: 'p-fresh', previewUrl: 'https://media.test/fresh' }));
    const rendered = render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    rendered.rerender(
      <PhotoUpload
        client={client}
        initialPhotoId="p-resumed"
        initialPreviewUrl="https://media.test/resumed"
        onPhotoUploaded={onPhotoUploaded}
      />,
    );
    await waitFor(() => {
      expect(screen.getByTestId('photo-preview')).toBeTruthy();
    });
    consentAndUpload();
    await waitFor(() => {
      expect(onPhotoUploaded).toHaveBeenCalledTimes(1);
    });
    expect(onPhotoUploaded.mock.calls[0][0].photoId).toBe('p-fresh');
    rendered.rerender(
      <PhotoUpload
        client={client}
        initialPhotoId="p-other"
        initialPreviewUrl="https://media.test/other"
        onPhotoUploaded={onPhotoUploaded}
      />,
    );
    expect(onPhotoUploaded).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('photo-preview')).toBeTruthy();
  });
});

describe('PhotoUpload token-carrying success and callback-free paths', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
  });

  it('succeeds without the optional callback', async () => {
    const client = stubRequest(async () => ({ photoId: 'p-1', previewUrl: 'https://media.test/p-1' }));
    render(<PhotoUpload client={client} />);
    consentAndUpload();
    await waitFor(() => {
      expect(screen.getByTestId('photo-preview')).toBeTruthy();
    });
  });

  it('adopts a preview-less replay without a callback and without a preview', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.reject({
      status: 409,
      error: 'Conflict',
      code: 'UPLOAD_ALREADY_COMPLETED',
      message: 'This upload already completed.',
      photoId: 'p-first',
      correlationId: 'corr-photo-branches',
    } as unknown as T));
    render(<PhotoUpload client={{ request } as RequestStub} />);
    consentAndUpload();
    await waitFor(() => {
      expect(request).toHaveBeenCalledTimes(1);
    });
    expect(screen.queryByTestId('photo-preview')).toBeNull();
    expect(screen.queryByText(UPLOAD_RETRY_MESSAGE)).toBeNull();
  });

  it('keeps the upload green when a token-carrying body meets a locked keystore', async () => {
    setItemMock.mockRejectedValueOnce(new Error('locked store'));
    const onPhotoUploaded = jest.fn();
    const client = stubRequest(async () => ({
      photoId: 'p-1',
      previewUrl: 'https://media.test/p-1',
      accessToken: 'photo-access-token-locked',
      refreshToken: 'photo-refresh-token-locked',
      rotationRequired: false,
      credentialState: 'ACTIVE',
    }));
    render(<PhotoUpload client={client} onPhotoUploaded={onPhotoUploaded} />);
    consentAndUpload();
    await waitFor(() => {
      expect(onPhotoUploaded).toHaveBeenCalledTimes(1);
    });
    expect(screen.getByTestId('photo-preview')).toBeTruthy();
  });
});
