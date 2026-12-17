/**
 * T031 profile adapter: GET/PATCH `/api/v1/members/me/profile`, strict
 * contract parsing, optional contact normalization, and fail-closed bodies.
 *
 * Runner: Jest with a stubbed `ApiClient.request`. Strict TS: no `any`.
 */

import {
  PROFILE_PATH,
  PROFILE_UNREADABLE_MESSAGE,
  fetchProfile,
  parseMemberProfile,
  updateProfile,
  type ProfileRequest,
} from '../profileApi';

function transport(request: jest.Mock): ProfileRequest {
  return { request } as unknown as ProfileRequest;
}

function body(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id: 7,
    churchId: 3,
    firstName: ' Ada ',
    lastName: 'Okafor',
    memberClass: 'ADULT',
    role: 'MEMBER',
    status: 'ACTIVE',
    phone: '+234 801 234 5678',
    email: 'ada@example.com',
    address: '12 Broad Street',
    photoId: 9,
    ...overrides,
  };
}

const PARSED = {
  id: 7,
  churchId: 3,
  firstName: 'Ada',
  lastName: 'Okafor',
  memberClass: 'ADULT',
  role: 'MEMBER',
  status: 'ACTIVE',
  phone: '+234 801 234 5678',
  email: 'ada@example.com',
  address: '12 Broad Street',
  photoId: 9,
};

const IDENTITY_CASES: ReadonlyArray<readonly [string, unknown]> = [
  ['id', 0],
  ['churchId', -1],
  ['firstName', '   '],
  ['lastName', 42],
  ['memberClass', null],
  ['role', ''],
  ['status', undefined],
  ['phone', '   '],
];

describe('parseMemberProfile', () => {
  it('parses the full contract body and trims text slots', () => {
    expect(parseMemberProfile(body())).toEqual(PARSED);
  });

  it('accepts numeric-string ids', () => {
    const parsed = parseMemberProfile(body({ id: ' 7 ', churchId: '3', photoId: '9' }));
    expect(parsed?.id).toBe(7);
    expect(parsed?.churchId).toBe(3);
    expect(parsed?.photoId).toBe(9);
  });

  it('normalizes blank optional contact slots to null', () => {
    const parsed = parseMemberProfile(body({ email: '  ', address: '', photoId: null }));
    expect(parsed?.email).toBeNull();
    expect(parsed?.address).toBeNull();
    expect(parsed?.photoId).toBeNull();
  });
});

describe('parseMemberProfile rejected bodies', () => {
  it('rejects bodies that are not readable records', () => {
    for (const value of [null, undefined, 'profile', 42, [], {}]) {
      expect(parseMemberProfile(value)).toBeNull();
    }
  });

  it('rejects a body missing any required identity field', () => {
    for (const [field, value] of IDENTITY_CASES) {
      expect(parseMemberProfile(body({ [field]: value }))).toBeNull();
    }
  });

  it('rejects unusable id slots', () => {
    for (const value of [0, -2, 1.5, 'abc', '0', true]) {
      expect(parseMemberProfile(body({ id: value }))).toBeNull();
    }
  });

  it('drops an invalid photo id without losing the profile', () => {
    expect(parseMemberProfile(body({ photoId: 0 }))?.photoId).toBeNull();
    expect(parseMemberProfile(body({ photoId: 'abc' }))?.photoId).toBeNull();
  });
});

describe('fetchProfile', () => {
  it('reads the default path with GET and returns the parsed profile', async () => {
    const request = jest.fn().mockResolvedValue(body());
    await expect(fetchProfile(transport(request))).resolves.toEqual(PARSED);
    expect(request).toHaveBeenCalledWith(PROFILE_PATH, { method: 'GET' });
  });

  it('honours a path override', async () => {
    const request = jest.fn().mockResolvedValue(body());
    await fetchProfile(transport(request), '/v2/me');
    expect(request.mock.calls[0][0]).toBe('/v2/me');
  });

  it('fails closed when the 2xx body is unreadable', async () => {
    const request = jest.fn().mockResolvedValue({ id: 0 });
    await expect(fetchProfile(transport(request))).rejects.toThrow(PROFILE_UNREADABLE_MESSAGE);
  });
});

describe('updateProfile', () => {
  const UPDATE = { phone: '08012345678', email: null, address: ' 1 Way ' };

  it('patches the three contact fields with JSON headers', async () => {
    const request = jest.fn().mockResolvedValue(body());
    await expect(updateProfile(transport(request), UPDATE)).resolves.toEqual(PARSED);
    const [path, init] = request.mock.calls[0];
    expect(path).toBe(PROFILE_PATH);
    expect(init.method).toBe('PATCH');
    expect(init.headers).toEqual({ 'Content-Type': 'application/json' });
    expect(JSON.parse(String(init.body))).toEqual(UPDATE);
  });

  it('honours a path override', async () => {
    const request = jest.fn().mockResolvedValue(body());
    await updateProfile(transport(request), UPDATE, '/v2/me');
    expect(request.mock.calls[0][0]).toBe('/v2/me');
  });

  it('fails closed when the 2xx body is unreadable', async () => {
    const request = jest.fn().mockResolvedValue([]);
    await expect(updateProfile(transport(request), UPDATE)).rejects.toThrow(
      PROFILE_UNREADABLE_MESSAGE,
    );
  });
});
