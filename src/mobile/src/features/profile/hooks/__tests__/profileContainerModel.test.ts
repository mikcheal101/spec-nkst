/**
 * T133 profile container model: stored-session transport resolution and the
 * photo pick defaults (E2E stub versus the platform stand-in).
 *
 * Runner: Jest. Strict TS: no `any`.
 */

import { Image } from 'react-native';

import { readSession } from '../../../../security/CredentialStore';
import type { MemberProfile } from '../../api/profileApi';
import {
  fieldsOf,
  isE2e,
  pickProfilePhoto,
  storedProfileClient,
} from '../profileContainerModel';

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

const ACTIVE_SESSION = {
  accessToken: 'access',
  refreshToken: 'refresh',
  rotationRequired: false,
  credentialState: 'ACTIVE',
};

beforeEach(() => {
  jest.clearAllMocks();
  delete process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS;
});

afterEach(() => {
  jest.restoreAllMocks();
  delete process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS;
});

describe('storedProfileClient: session states', () => {
  it('returns null without a stored session', async () => {
    readSessionMock.mockResolvedValue(null);
    await expect(storedProfileClient()).resolves.toBeNull();
  });

  it('returns null while the session is rotation-gated', async () => {
    readSessionMock.mockResolvedValue({
      ...ACTIVE_SESSION,
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
    await expect(storedProfileClient()).resolves.toBeNull();
  });

  it('builds a request transport from an active stored session', async () => {
    readSessionMock.mockResolvedValue(ACTIVE_SESSION);
    const client = await storedProfileClient();
    expect(typeof client?.request).toBe('function');
  });
});

describe('storedProfileClient: failure paths', () => {
  it('fails closed when the keystore read throws', async () => {
    readSessionMock.mockRejectedValue(new Error('locked'));
    await expect(storedProfileClient()).resolves.toBeNull();
  });

  it('keeps the stored client gated on a rotation denial', async () => {
    readSessionMock.mockResolvedValue(ACTIVE_SESSION);
    const fetchMock = jest.fn().mockResolvedValue({
      status: 403,
      headers: {},
      json: () =>
        Promise.resolve({
          status: 403,
          code: 'ROTATION_REQUIRED',
          message: 'Rotation required',
          correlationId: 'corr-4',
        }),
    });
    const originalFetch = (globalThis as { fetch?: unknown }).fetch;
    (globalThis as { fetch?: unknown }).fetch = fetchMock;
    try {
      const client = await storedProfileClient();
      await expect(client?.request('/api/v1/members/me/profile')).rejects.toBeDefined();
    } finally {
      (globalThis as { fetch?: unknown }).fetch = originalFetch;
    }
  });
});

describe('pickProfilePhoto', () => {
  it('keeps the platform stand-in outside E2E', () => {
    expect(isE2e()).toBe(false);
    expect(pickProfilePhoto()).toEqual({
      uri: 'file:///passport-photo.jpg',
      name: 'passport-photo.jpg',
      mimeType: 'image/jpeg',
      sizeBytes: 240000,
    });
  });

  it('resolves the E2E fixture when the convention is active', () => {
    process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS = 'verified';
    const picked = pickProfilePhoto();
    expect(picked.name).toBe('e2e-passport-photo.png');
    expect(picked.mimeType).toBe('image/png');
    expect(picked.uri.length).toBeGreaterThan(0);
  });
});

describe('pickProfilePhoto: E2E detection', () => {
  it('prefers the resolved bundled asset URI', () => {
    process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS = 'verified';
    jest.spyOn(Image, 'resolveAssetSource').mockReturnValue({
      uri: 'file:///bundled.png',
      width: 1,
      height: 1,
      scale: 1,
    });
    expect(pickProfilePhoto().uri).toBe('file:///bundled.png');
  });

  it('fails closed outside a dev bundle', () => {
    process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS = 'verified';
    const slot = globalThis as { __DEV__?: boolean };
    const original = slot.__DEV__;
    slot.__DEV__ = false;
    try {
      expect(isE2e()).toBe(false);
    } finally {
      slot.__DEV__ = original;
    }
  });
});

describe('fieldsOf', () => {
  it('maps absent contact values to empty strings', () => {
    expect(fieldsOf({ ...PROFILE, email: null, address: null })).toEqual({
      phone: PROFILE.phone,
      email: '',
      address: '',
    });
  });
});
