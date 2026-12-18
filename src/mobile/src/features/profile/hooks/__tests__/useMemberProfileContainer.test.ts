/**
 * T133 member profile container: hydration, save feedback, field errors,
 * photo pick and upload, and gate forwarding.
 *
 * Red proof: `../useMemberProfileContainer` did not exist before T133; the
 * first run failed with "Cannot find module '../profileContainerModel'".
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { act, renderHook, waitFor } from '@testing-library/react-native';

import { ROTATION_ROUTE } from '../../../../api/client';
import { readSession } from '../../../../security/CredentialStore';
import { PROFILE_PATH, type MemberProfile, type ProfileRequest } from '../../api/profileApi';
import { PROFILE_PHOTO_PATH } from '../../api/profilePhotoApi';
import {
  PHOTO_PICKER_UNAVAILABLE_MESSAGE,
  PHOTO_REQUIRED_MESSAGE,
  PHOTO_UPLOAD_FAILED_MESSAGE,
  PROFILE_LOAD_FAILED_MESSAGE,
  PROFILE_SAVED_MESSAGE,
  ROTATION_REQUIRED_MESSAGE,
  SEED_PROFILE,
  SESSION_EXPIRED_MESSAGE,
} from '../profileContainerModel';
import {
  useMemberProfileContainer,
  type MemberProfileContainer,
  type UseMemberProfileContainerOptions,
} from '../useMemberProfileContainer';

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

const UPLOADED_PHOTO = {
  photoId: 9,
  sizeBytes: 240000,
  mediaType: 'image/jpeg',
  previewUrl: 'file:///stored.jpg',
};

const EXPIRED_DENIAL = {
  status: 401,
  error: 'Unauthorized',
  code: 'UNAUTHENTICATED',
  message: 'Session expired',
  correlationId: 'corr-1',
};

const ROTATION_DENIAL = {
  status: 403,
  error: 'Forbidden',
  code: 'ROTATION_REQUIRED',
  message: 'Rotation required',
  correlationId: 'corr-2',
};

type DraftEdits = Partial<Record<'phone' | 'email' | 'address', string>>;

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

function patchCall(
  client: ProfileRequest,
): [string, { method?: string; body?: string | FormData }] | undefined {
  return requestOf(client).mock.calls.find((call) => call[1]?.method === 'PATCH');
}

async function renderHydrated(options: UseMemberProfileContainerOptions) {
  const rendered = renderHook(() => useMemberProfileContainer(options));
  await waitFor(() => expect(rendered.result.current.profile).toEqual(PROFILE));
  return rendered;
}

async function saveDraft(client: ProfileRequest, edits: DraftEdits) {
  const { result } = await renderHydrated({ enabled: true, client });
  act(() => {
    if (edits.phone !== undefined) result.current.onChangeField('phone', edits.phone);
    if (edits.email !== undefined) result.current.onChangeField('email', edits.email);
    if (edits.address !== undefined) result.current.onChangeField('address', edits.address);
  });
  await act(async () => {
    result.current.onSave();
  });
  return result;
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
    onload: (() => void) | null = null;
    onerror: (() => void) | null = null;
    open(): void {}
    send(): void {
      this.onload?.();
    }
  };
});

afterEach(() => {
  delete process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS;
});

describe('useMemberProfileContainer: hydration', () => {
  it('reads the signed-in profile on mount and fills the form fields', async () => {
    const client = profileClient();
    const { result } = await renderHydrated({ enabled: true, client });
    expect(result.current.fields).toEqual({
      phone: PROFILE.phone,
      email: 'ada@example.com',
      address: '12 Broad Street',
    });
    expect(result.current.loading).toBe(false);
    expect(requestOf(client)).toHaveBeenCalledWith(PROFILE_PATH, { method: 'GET' });
  });

  it('does not read the profile until the verification gate enables it', () => {
    const client = profileClient();
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: false, client }));
    expect(requestOf(client)).not.toHaveBeenCalled();
    expect(result.current.profile).toEqual(SEED_PROFILE);
  });

  it('keeps the seed editor and shows an error when the read fails', async () => {
    const client = clientOf(() => Promise.reject(new Error('offline')));
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true, client }));
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.profile).toEqual(SEED_PROFILE);
    expect(result.current.feedback).toEqual({
      tone: 'error',
      message: PROFILE_LOAD_FAILED_MESSAGE,
    });
  });

  it('falls back to the stored session transport when no client is injected', async () => {
    readSessionMock.mockResolvedValue(null);
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true }));
    await waitFor(() => expect(readSessionMock).toHaveBeenCalledTimes(1));
    expect(result.current.profile).toEqual(SEED_PROFILE);
  });
});

async function saveValidDraft() {
  const updated: MemberProfile = {
    ...PROFILE,
    phone: '2348099999999',
    email: 'new@example.com',
    address: 'New street',
  };
  const client = clientOf((_path, options) =>
    options?.method === 'PATCH' ? Promise.resolve(updated) : Promise.resolve(PROFILE),
  );
  const result = await saveDraft(client, {
    phone: '+234 809 999 9999',
    email: ' New@Example.com ',
    address: ' New street ',
  });
  return { client, result };
}

function expectSavedDraft(
  client: ProfileRequest,
  result: { current: MemberProfileContainer },
): void {
  const patch = patchCall(client);
  expect(patch?.[0]).toBe(PROFILE_PATH);
  expect(JSON.parse(String(patch?.[1]?.body))).toEqual({
    phone: '2348099999999',
    email: 'new@example.com',
    address: 'New street',
  });
  expect(result.current.feedback).toEqual({ tone: 'success', message: PROFILE_SAVED_MESSAGE });
  expect(result.current.fields).toEqual({
    phone: '2348099999999',
    email: 'new@example.com',
    address: 'New street',
  });
}

describe('useMemberProfileContainer: save', () => {
  it('saves the normalized draft through the adapter and shows success feedback', async () => {
    const { client, result } = await saveValidDraft();
    expectSavedDraft(client, result);
  });

  it('rejects an invalid phone locally with the field error and no PATCH', async () => {
    const client = profileClient();
    const result = await saveDraft(client, { phone: '' });
    expect(result.current.fieldErrors.phone).toBe('Phone number is required.');
    expect(result.current.feedback?.tone).toBe('error');
    expect(patchCall(client)).toBeUndefined();
  });

  it('clears one field error when that field changes', async () => {
    const result = await saveDraft(profileClient(), { phone: '' });
    expect(result.current.fieldErrors.phone).toBeDefined();
    act(() => {
      result.current.onChangeField('phone', '2348012345678');
    });
    expect(result.current.fieldErrors.phone).toBeUndefined();
  });
});

describe('useMemberProfileContainer: gate denials', () => {
  it('forwards an authoritative session-expiry denial to the shell', async () => {
    const onSessionExpired = jest.fn();
    const client = clientOf(() => Promise.reject(EXPIRED_DENIAL));
    const { result } = renderHook(() =>
      useMemberProfileContainer({ enabled: true, client, onSessionExpired }),
    );
    await waitFor(() => expect(onSessionExpired).toHaveBeenCalledTimes(1));
    expect(result.current.feedback?.message).toBe(SESSION_EXPIRED_MESSAGE);
  });

  it('forwards a rotation denial and shows the rotation guidance', async () => {
    const onRotationRequired = jest.fn();
    const client = clientOf(() => Promise.reject(ROTATION_DENIAL));
    const { result } = renderHook(() =>
      useMemberProfileContainer({ enabled: true, client, onRotationRequired }),
    );
    await waitFor(() => expect(onRotationRequired).toHaveBeenCalledWith(ROTATION_ROUTE));
    expect(result.current.feedback?.message).toBe(ROTATION_REQUIRED_MESSAGE);
  });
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

describe('useMemberProfileContainer: photo upload', () => {
  it('uploads the picked photo with explicit consent and updates the preview', async () => {
    const client = clientOf((path) =>
      path === PROFILE_PHOTO_PATH ? Promise.resolve(UPLOADED_PHOTO) : Promise.resolve(PROFILE),
    );
    const { result } = await renderHydrated({ enabled: true, client });
    await pickAndUpload(result);
    const upload = requestOf(client).mock.calls.find((call) => call[0] === PROFILE_PHOTO_PATH);
    expect(upload?.[1]?.method).toBe('POST');
    expect((upload?.[1]?.body as FormData).get('consent')).toBe('true');
    expect(result.current.photo.previewUri).toBe('file:///stored.jpg');
    expect(result.current.photo.errorMessage).toBeNull();
  });

  it('shows the adapter message when the photo upload fails', async () => {
    const client = clientOf((path) =>
      path === PROFILE_PHOTO_PATH ? Promise.reject(new Error('offline')) : Promise.resolve(PROFILE),
    );
    const { result } = await renderHydrated({ enabled: true, client });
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
    expect(
      requestOf(client).mock.calls.filter((call) => call[0] === PROFILE_PHOTO_PATH),
    ).toHaveLength(0);
  });
});
