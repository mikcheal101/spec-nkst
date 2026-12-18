/**
 * T133 member profile photo control: pick, explicit consent (never assumed),
 * upload, and failure copy. Split out of useMemberProfileContainer.test.ts so
 * both suites stay under the 300-line test ceiling.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { act, renderHook, waitFor } from '@testing-library/react-native';

import { type MemberProfile, type ProfileRequest } from '../../api/profileApi';
import { PROFILE_PHOTO_PATH } from '../../api/profilePhotoApi';
import {
  PHOTO_CONSENT_REQUIRED_MESSAGE,
  PHOTO_PICKER_UNAVAILABLE_MESSAGE,
  PHOTO_REQUIRED_MESSAGE,
  PHOTO_UPLOAD_FAILED_MESSAGE,
} from '../profileContainerModel';
import {
  useMemberProfileContainer,
  type MemberProfileContainer,
  type UseMemberProfileContainerOptions,
} from '../useMemberProfileContainer';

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

const UPLOADED_PHOTO = {
  photoId: 9,
  sizeBytes: 240000,
  mediaType: 'image/jpeg',
  previewUrl: 'file:///stored.jpg',
};

type RequestHandler = (
  path: string,
  options?: { method?: string; body?: string | FormData },
) => Promise<unknown>;

function clientOf(handler: RequestHandler): ProfileRequest {
  return { request: jest.fn(handler) as unknown as ProfileRequest['request'] };
}

function requestOf(client: ProfileRequest): jest.Mock {
  return client.request as unknown as jest.Mock;
}

function profileClient(): ProfileRequest {
  return clientOf(() => Promise.resolve(PROFILE));
}

function uploadCalls(client: ProfileRequest): unknown[][] {
  return requestOf(client).mock.calls.filter((call) => call[0] === PROFILE_PHOTO_PATH);
}

async function renderHydrated(options: UseMemberProfileContainerOptions) {
  const rendered = renderHook(() => useMemberProfileContainer(options));
  await waitFor(() => expect(rendered.result.current.profile).toEqual(PROFILE));
  return rendered;
}

async function pickAndUpload(result: { current: MemberProfileContainer }): Promise<void> {
  act(() => {
    result.current.photo.onPick();
  });
  await act(async () => {
    result.current.photo.onUpload();
  });
}

beforeEach(() => {
  jest.clearAllMocks();
  delete process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS;
  // The photo adapter reads the picked URI through XHR. Jest's platform mock
  // never settles, so a minimal stub resolves with bytes synchronously.
  (globalThis as { XMLHttpRequest?: unknown }).XMLHttpRequest = class {
    response: ArrayBuffer | null = new Uint8Array([1, 2, 3]).buffer;
    responseType = '';
    status = 200;
    timeout = 0;
    onload: (() => void) | null = null;
    onerror: (() => void) | null = null;
    ontimeout: (() => void) | null = null;
    open(): void {}
    send(): void {
      this.onload?.();
    }
  };
});

afterEach(() => {
  delete process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS;
});

describe('useMemberProfileContainer: photo pick', () => {
  it('uses the E2E photo stub on pick when the E2E convention is active', async () => {
    process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS = 'verified';
    const { result } = await renderHydrated({ enabled: true, client: profileClient() });
    act(() => {
      result.current.photo.onPick();
    });
    expect(result.current.photo.previewUri).not.toBeNull();
    expect(result.current.photo.errorMessage).toBeNull();
  });

  it('reports an unavailable picker when the platform returns no photo', async () => {
    const { result } = await renderHydrated({
      enabled: true,
      client: profileClient(),
      picker: () => null,
    });
    act(() => {
      result.current.photo.onPick();
    });
    expect(result.current.photo.previewUri).toBeNull();
    expect(result.current.photo.errorMessage).toBe(PHOTO_PICKER_UNAVAILABLE_MESSAGE);
  });
});

describe('useMemberProfileContainer: photo consent gate', () => {
  it('starts without consent; the member must opt in', async () => {
    const { result } = await renderHydrated({ enabled: true, client: profileClient() });
    expect(result.current.photo.consent).toBe(false);
  });

  it('rejects an upload without consent and makes no network call', async () => {
    const client = profileClient();
    const { result } = await renderHydrated({ enabled: true, client });
    await pickAndUpload(result);
    expect(result.current.photo.errorMessage).toBe(PHOTO_CONSENT_REQUIRED_MESSAGE);
    expect(uploadCalls(client)).toHaveLength(0);
    expect(result.current.photo.uploading).toBe(false);
  });
});

describe('useMemberProfileContainer: photo consent opt-in', () => {
  it('uploads with consent=true once the member ticks the consent box', async () => {
    const client = clientOf((path) =>
      path === PROFILE_PHOTO_PATH ? Promise.resolve(UPLOADED_PHOTO) : Promise.resolve(PROFILE),
    );
    const { result } = await renderHydrated({ enabled: true, client });
    act(() => {
      result.current.photo.onToggleConsent();
    });
    expect(result.current.photo.consent).toBe(true);
    await pickAndUpload(result);
    const upload = uploadCalls(client)[0] as [string, { body: FormData }];
    expect(upload[1].body.get('consent')).toBe('true');
    expect(result.current.photo.previewUri).toBe('file:///stored.jpg');
    expect(result.current.photo.errorMessage).toBeNull();
  });

  it('clears the consent error when the member opts in', async () => {
    const { result } = await renderHydrated({ enabled: true, client: profileClient() });
    await pickAndUpload(result);
    expect(result.current.photo.errorMessage).toBe(PHOTO_CONSENT_REQUIRED_MESSAGE);
    act(() => {
      result.current.photo.onToggleConsent();
    });
    expect(result.current.photo.errorMessage).toBeNull();
  });
});

describe('useMemberProfileContainer: upload guard', () => {
  it('rejects an unsupported picked file before any upload', async () => {
    const client = profileClient();
    const { result } = await renderHydrated({
      enabled: true,
      client,
      picker: () => ({
        uri: 'file:///notes.txt',
        name: 'notes.txt',
        mimeType: 'text/plain',
        sizeBytes: 5,
      }),
    });
    act(() => {
      result.current.photo.onPick();
    });
    await act(async () => {
      result.current.photo.onUpload();
    });
    expect(result.current.photo.errorMessage).toBe('Accepted file types: JPG, JPEG, PNG, WEBP.');
    expect(uploadCalls(client)).toHaveLength(0);
  });
});

describe('useMemberProfileContainer: upload results', () => {
  it('keeps the picked preview when the upload returns no preview', async () => {
    const client = clientOf((path) =>
      path === PROFILE_PHOTO_PATH
        ? Promise.resolve({ photoId: 9, sizeBytes: null, mediaType: null, previewUrl: null })
        : Promise.resolve(PROFILE),
    );
    const { result } = await renderHydrated({ enabled: true, client });
    act(() => {
      result.current.photo.onPick();
      result.current.photo.onToggleConsent();
    });
    const pickedUri = result.current.photo.previewUri;
    await act(async () => {
      result.current.photo.onUpload();
    });
    expect(result.current.photo.previewUri).toBe(pickedUri);
    expect(result.current.photo.errorMessage).toBeNull();
  });
});

describe('useMemberProfileContainer: photo upload', () => {
  it('shows the adapter message when the photo upload fails', async () => {
    const client = clientOf((path) =>
      path === PROFILE_PHOTO_PATH ? Promise.reject(new Error('offline')) : Promise.resolve(PROFILE),
    );
    const { result } = await renderHydrated({ enabled: true, client });
    act(() => {
      result.current.photo.onToggleConsent();
    });
    await pickAndUpload(result);
    expect(result.current.photo.errorMessage).toBe(PHOTO_UPLOAD_FAILED_MESSAGE);
  });

  it('asks for a photo when upload runs before a pick', async () => {
    const client = profileClient();
    const { result } = await renderHydrated({ enabled: true, client });
    await act(async () => {
      result.current.photo.onUpload();
    });
    expect(result.current.photo.errorMessage).toBe(PHOTO_REQUIRED_MESSAGE);
    expect(uploadCalls(client)).toHaveLength(0);
  });
});
