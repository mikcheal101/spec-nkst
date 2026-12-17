/**
 * T081 slice B - PhotoUpload global-coverage slice, part 2 (auth scope only):
 * success and replay bodies, resume adoption, and token-carrying paths.
 *
 * Covers numeric ids with alternate preview keys, token-less and non-record
 * success bodies, unparseable idempotent replays, keystore-lock tolerance,
 * and late resume adoption without clobbering. The pure helper branches and
 * consent/gate guards live in PhotoUploadBranches.test.tsx
 * (028-platform-stabilization T009: split to keep every file under 300 lines
 * and every function under 35).
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import type { ApiClient } from '../../api/client';
import { PhotoUpload, UPLOAD_RETRY_MESSAGE } from '../PhotoUpload';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  })
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;

type RequestStub = Pick<ApiClient, 'request'>;

function stubRequest(handler: (path: string) => Promise<unknown>): RequestStub {
  const request = jest.fn(<T,>(path: string): Promise<T> => handler(path) as unknown as Promise<T>);
  return { request } as RequestStub;
}

function consentAndUpload(): void {
  fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
  fireEvent.press(screen.getByTestId('photo-upload-button'));
}

function resetUploadMocks(): void {
  jest.clearAllMocks();
  setItemMock.mockImplementation(async () => undefined);
}

describe('PhotoUpload success bodies: photo reference', () => {
  beforeEach(resetUploadMocks);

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
});

describe('PhotoUpload success bodies: fail-closed', () => {
  beforeEach(resetUploadMocks);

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
});

describe('PhotoUpload success bodies: picked preview retained', () => {
  beforeEach(resetUploadMocks);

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
});

describe('PhotoUpload replay bodies: failure and locked keystore', () => {
  beforeEach(resetUploadMocks);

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

describe('PhotoUpload resume adoption: initial data', () => {
  beforeEach(resetUploadMocks);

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
});

describe('PhotoUpload resume adoption: late data', () => {
  beforeEach(resetUploadMocks);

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

describe('PhotoUpload callback-free success', () => {
  beforeEach(resetUploadMocks);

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
});

describe('PhotoUpload token-carrying body with a locked keystore', () => {
  beforeEach(resetUploadMocks);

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
