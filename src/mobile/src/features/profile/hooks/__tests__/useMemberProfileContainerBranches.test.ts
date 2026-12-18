/**
 * T133 member profile container branches: double-tap guard, save without a
 * transport, save failure copy, gate-denied save, upload without a transport,
 * and cancellation guards on unmount.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { act, renderHook, waitFor } from '@testing-library/react-native';

import { readSession } from '../../../../security/CredentialStore';
import { type MemberProfile, type ProfileRequest } from '../../api/profileApi';import { PROFILE_PHOTO_PATH } from '../../api/profilePhotoApi';
import {
  PHOTO_REQUIRED_MESSAGE,
  PROFILE_SAVE_FAILED_MESSAGE,
  ROTATION_REQUIRED_MESSAGE,
} from '../profileContainerModel';
import { useMemberProfileContainer } from '../useMemberProfileContainer';

jest.mock('../../../../security/CredentialStore', () => ({ readSession: jest.fn() }));

const readSessionMock = readSession as unknown as jest.Mock;

const PROFILE: MemberProfile = {
  id: 7,
  firstName: 'Ada',
  lastName: 'Okafor',
  memberClass: 'ADULT',
  role: 'MEMBER',
  churchId: 3,
  status: 'ACTIVE',
  phone: '2348012345678',
  email: 'ada@example.com',
  address: '12 Broad Street',
  photoId: null,
};

function clientOf(
  handler: (
    path: string,
    options?: { method?: string; body?: string | FormData },
  ) => Promise<unknown>,
): ProfileRequest {
  return { request: jest.fn(handler) as unknown as ProfileRequest['request'] };
}

function requestOf(client: ProfileRequest): jest.Mock {
  return client.request as unknown as jest.Mock;
}

function deferred<T>(): {
  promise: Promise<T>;
  resolve: (value: T) => void;
  reject: (error: Error) => void;
} {
  let resolve: (value: T) => void = () => undefined;
  let reject: (error: Error) => void = () => undefined;
  const promise = new Promise<T>((settle, fail) => {
    resolve = settle;
    reject = fail;
  });
  return { promise, resolve, reject };
}

async function hydrated(result: { current: { profile: MemberProfile } }): Promise<void> {
  await waitFor(() => expect(result.current.profile).toEqual(PROFILE));
}

beforeEach(() => {
  jest.clearAllMocks();
  // The photo adapter reads the picked URI through XHR. Jest's platform mock
  // never settles, so a minimal stub resolves with bytes synchronously.
  (globalThis as { XMLHttpRequest?: unknown }).XMLHttpRequest = class {
    response: ArrayBuffer | null = new Uint8Array([1, 2, 3]).buffer;
    responseType = '';
    onload: (() => void) | null = null;
    onerror: (() => void) | null = null;
    open(): void {}
    send(): void {
      this.onload?.();
    }
  };
});

describe('useMemberProfileContainer: save guards', () => {
  it('sends one PATCH for a double tap while the save is in flight', async () => {
    const pending = deferred<MemberProfile>();
    const client = clientOf((_path, options) =>
      options?.method === 'PATCH' ? pending.promise : Promise.resolve(PROFILE),
    );
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true, client }));
    await hydrated(result);
    act(() => {
      result.current.onSave();
      result.current.onSave();
    });
    await act(async () => {
      pending.resolve(PROFILE);
      await pending.promise;
    });
    const patches = requestOf(client).mock.calls.filter((call) => call[1]?.method === 'PATCH');
    expect(patches).toHaveLength(1);
  });

  it('ignores save while no transport is resolved', async () => {
    readSessionMock.mockResolvedValue(null);
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true }));
    await waitFor(() => expect(readSessionMock).toHaveBeenCalledTimes(1));
    act(() => {
      result.current.onSave();
    });
    expect(result.current.saving).toBe(false);
    expect(result.current.feedback).toBeNull();
  });
});

describe('useMemberProfileContainer: save failures', () => {
  it('shows the fallback message when the update fails without an envelope', async () => {
    const client = clientOf((_path, options) =>
      options?.method === 'PATCH' ? Promise.reject(new Error('offline')) : Promise.resolve(PROFILE),
    );
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true, client }));
    await hydrated(result);
    await act(async () => {
      result.current.onSave();
    });
    expect(result.current.feedback).toEqual({
      tone: 'error',
      message: PROFILE_SAVE_FAILED_MESSAGE,
    });
  });

  it('shows rotation guidance when the save is denied by the gate', async () => {
    const client = clientOf((_path, options) =>
      options?.method === 'PATCH'
        ? Promise.reject({
            status: 403,
            error: 'Forbidden',
            code: 'ROTATION_REQUIRED',
            message: 'Rotation required',
            correlationId: 'corr-3',
          })
        : Promise.resolve(PROFILE),
    );
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true, client }));
    await hydrated(result);
    await act(async () => {
      result.current.onSave();
    });
    expect(result.current.feedback?.message).toBe(ROTATION_REQUIRED_MESSAGE);
  });
});

describe('useMemberProfileContainer: upload guard', () => {
  it('rejects an unsupported picked file before any upload', async () => {
    const client = clientOf(() => Promise.resolve(PROFILE));
    const { result } = renderHook(() =>
      useMemberProfileContainer({
        enabled: true,
        client,
        picker: () => ({
          uri: 'file:///notes.txt',
          name: 'notes.txt',
          mimeType: 'text/plain',
          sizeBytes: 5,
        }),
      }),
    );
    await hydrated(result);
    act(() => {
      result.current.photo.onPick();
    });
    await act(async () => {
      result.current.photo.onUpload();
    });
    expect(result.current.photo.errorMessage).toBe('Accepted file types: JPG, JPEG, PNG, WEBP.');
    expect(
      requestOf(client).mock.calls.filter((call) => call[0] === PROFILE_PHOTO_PATH),
    ).toHaveLength(0);
  });
});

describe('useMemberProfileContainer: upload results', () => {
  it('keeps the picked preview when the upload returns no preview', async () => {
    const client = clientOf((path) =>
      path === PROFILE_PHOTO_PATH
        ? Promise.resolve({ photoId: 9, sizeBytes: null, mediaType: null, previewUrl: null })
        : Promise.resolve(PROFILE),
    );
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true, client }));
    await hydrated(result);
    act(() => {
      result.current.photo.onPick();
    });
    const pickedUri = result.current.photo.previewUri;
    await act(async () => {
      result.current.photo.onUpload();
    });
    expect(result.current.photo.previewUri).toBe(pickedUri);
    expect(result.current.photo.errorMessage).toBeNull();
  });
});

describe('useMemberProfileContainer: upload transport', () => {
  it('keeps the upload inert when no transport is resolved', async () => {
    readSessionMock.mockResolvedValue(null);
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true }));
    await waitFor(() => expect(readSessionMock).toHaveBeenCalledTimes(1));
    act(() => {
      result.current.photo.onPick();
    });
    await act(async () => {
      result.current.photo.onUpload();
    });
    expect(result.current.photo.uploading).toBe(false);
  });

  it('asks for a photo before anything is picked', async () => {
    const client = clientOf(() => Promise.resolve(PROFILE));
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true, client }));
    await hydrated(result);
    await act(async () => {
      result.current.photo.onUpload();
    });
    expect(result.current.photo.errorMessage).toBe(PHOTO_REQUIRED_MESSAGE);
    expect(
      requestOf(client).mock.calls.filter((call) => call[0] === PROFILE_PHOTO_PATH),
    ).toHaveLength(0);
  });
});

describe('useMemberProfileContainer: upload concurrency', () => {
  it('ignores a second upload while the first is in flight', async () => {
    const pending = deferred<{
      photoId: number;
      sizeBytes: number | null;
      mediaType: string | null;
      previewUrl: string | null;
    }>();
    const client = clientOf((path) =>
      path === PROFILE_PHOTO_PATH ? pending.promise : Promise.resolve(PROFILE),
    );
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true, client }));
    await hydrated(result);
    act(() => {
      result.current.photo.onPick();
    });
    act(() => {
      result.current.photo.onUpload();
      result.current.photo.onUpload();
    });
    await act(async () => {
      pending.resolve({ photoId: 9, sizeBytes: null, mediaType: null, previewUrl: null });
      await pending.promise;
    });
    expect(
      requestOf(client).mock.calls.filter((call) => call[0] === PROFILE_PHOTO_PATH),
    ).toHaveLength(1);
  });
});

describe('useMemberProfileContainer: defaults', () => {
  it('defaults to enabled when no options are given', async () => {
    readSessionMock.mockResolvedValue(null);
    const { result } = renderHook(() => useMemberProfileContainer());
    await waitFor(() => expect(readSessionMock).toHaveBeenCalledTimes(1));
    expect(result.current.profile.firstName).toBe('Member');
    expect(result.current.loading).toBe(false);
  });
});

describe('useMemberProfileContainer: cancellation', () => {
  it('drops a profile read that resolves after unmount', async () => {
    const pending = deferred<MemberProfile>();
    const client = clientOf(() => pending.promise);
    const { unmount } = renderHook(() => useMemberProfileContainer({ enabled: true, client }));
    unmount();
    await act(async () => {
      pending.resolve(PROFILE);
      await pending.promise;
    });
  });

  it('drops a profile read that fails after unmount', async () => {
    const pending = deferred<MemberProfile>();
    const client = clientOf(() => pending.promise);
    const { unmount } = renderHook(() => useMemberProfileContainer({ enabled: true, client }));
    unmount();
    await act(async () => {
      pending.reject(new Error('offline'));
      await expect(pending.promise).rejects.toThrow('offline');
    });
  });

  it('drops a stored-session resolution that arrives after unmount', async () => {
    const pending = deferred<null>();
    readSessionMock.mockReturnValue(pending.promise);
    const { unmount } = renderHook(() => useMemberProfileContainer({ enabled: true }));
    unmount();
    await act(async () => {
      pending.resolve(null);
      await pending.promise;
    });
  });
});
