/**
 * T032 profile photo adapter: multipart body construction, idempotency key
 * reuse, P3 body parsing with storage-slot fallbacks, and fail-closed uploads.
 *
 * Runner: Jest with a stubbed `ApiClient.request`. Strict TS: no `any`.
 */

import {
  PROFILE_PHOTO_PATH,
  PROFILE_PHOTO_UNREADABLE_MESSAGE,
  buildProfilePhotoForm,
  makePhotoIdempotencyKey,
  parseUploadedProfilePhoto,
  uploadProfilePhoto,
  type ProfilePhotoFile,
  type ProfilePhotoRequest,
} from '../profilePhotoApi';

const FILE: ProfilePhotoFile = {
  uri: 'file:///photo.jpg',
  name: 'photo.jpg',
  mimeType: 'image/jpeg',
};

function transport(request: jest.Mock): ProfilePhotoRequest {
  return { request } as unknown as ProfilePhotoRequest;
}

afterEach(() => {
  jest.restoreAllMocks();
});

describe('makePhotoIdempotencyKey', () => {
  it('derives a stable base36 key from time and entropy', () => {
    jest.spyOn(Date, 'now').mockReturnValue(1700000000000);
    jest.spyOn(Math, 'random').mockReturnValue(0.25);
    const first = makePhotoIdempotencyKey();
    expect(first).toMatch(/^[a-z0-9]+-[a-z0-9]+$/);
    expect(makePhotoIdempotencyKey()).toBe(first);
    jest.spyOn(Math, 'random').mockReturnValue(0.75);
    expect(makePhotoIdempotencyKey()).not.toBe(first);
  });
});

describe('buildProfilePhotoForm', () => {
  it('appends the file part, the explicit consent, and the key', () => {
    const append = jest.spyOn(FormData.prototype, 'append');
    const form = buildProfilePhotoForm(FILE, { consent: false, idempotencyKey: 'key-7' });
    expect(append.mock.calls).toEqual([
      ['file', { uri: FILE.uri, name: FILE.name, type: FILE.mimeType }],
      ['consent', 'false'],
      ['idempotencyKey', 'key-7'],
    ]);
    expect(form.get('consent')).toBe('false');
    expect(form.get('idempotencyKey')).toBe('key-7');
  });

  it('sends consent true when the member agreed', () => {
    const form = buildProfilePhotoForm(FILE, { consent: true, idempotencyKey: 'key-8' });
    expect(form.get('consent')).toBe('true');
  });
});

describe('parseUploadedProfilePhoto', () => {
  it('parses the full P3 success body', () => {
    expect(
      parseUploadedProfilePhoto({
        photoId: 12,
        sizeBytes: 345,
        mediaType: 'image/jpeg',
        previewUrl: 'https://cdn.example/1.jpg',
      }),
    ).toEqual({ photoId: 12, sizeBytes: 345, mediaType: 'image/jpeg', previewUrl: 'https://cdn.example/1.jpg' });
  });

  it('accepts a numeric-string id and drops unusable optional slots', () => {
    expect(parseUploadedProfilePhoto({ photoId: ' 12 ', sizeBytes: '345', mediaType: 7 })).toEqual({
      photoId: 12,
      sizeBytes: null,
      mediaType: null,
      previewUrl: null,
    });
  });

  it('drops a non-finite size', () => {
    expect(parseUploadedProfilePhoto({ photoId: 1, sizeBytes: Number.NaN })?.sizeBytes).toBeNull();
    expect(parseUploadedProfilePhoto({ photoId: 1, sizeBytes: Infinity })?.sizeBytes).toBeNull();
  });
});

describe('parseUploadedProfilePhoto reference slots', () => {
  it('falls back through the preview reference slots', () => {
    expect(
      parseUploadedProfilePhoto({
        photoId: 1,
        previewUrl: '',
        previewReference: 'ref-1',
        storageReference: 'store-1',
      })?.previewUrl,
    ).toBe('ref-1');
    expect(parseUploadedProfilePhoto({ photoId: 1, storageReference: 'store-1' })?.previewUrl).toBe(
      'store-1',
    );
  });

  it('rejects bodies without a usable photo id', () => {
    for (const value of [
      null,
      'text',
      42,
      [],
      {},
      { photoId: 0 },
      { photoId: -2 },
      { photoId: 1.5 },
      { photoId: '0' },
      { photoId: 'abc' },
    ]) {
      expect(parseUploadedProfilePhoto(value)).toBeNull();
    }
  });
});

describe('uploadProfilePhoto', () => {
  it('mints a key when absent and posts the multipart body', async () => {
    jest.spyOn(Date, 'now').mockReturnValue(1700000000000);
    jest.spyOn(Math, 'random').mockReturnValue(0.5);
    const request = jest.fn().mockResolvedValue({ photoId: '5', sizeBytes: 2048 });
    await expect(
      uploadProfilePhoto(transport(request), FILE, { consent: true }),
    ).resolves.toEqual({ photoId: 5, sizeBytes: 2048, mediaType: null, previewUrl: null });
    const [path, init] = request.mock.calls[0];
    expect(path).toBe(PROFILE_PHOTO_PATH);
    expect(init.method).toBe('POST');
    expect(init.headers).toBeUndefined();
    const form = init.body as FormData;
    expect(form.get('consent')).toBe('true');
    expect(form.get('idempotencyKey')).toBe(makePhotoIdempotencyKey());
  });

  it('reuses the caller key and path on a retry', async () => {
    const request = jest.fn().mockResolvedValue({ photoId: 1 });
    await uploadProfilePhoto(transport(request), FILE, {
      consent: true,
      idempotencyKey: 'given-key',
      path: '/v2/photo',
    });
    expect(request.mock.calls[0][0]).toBe('/v2/photo');
    expect((request.mock.calls[0][1].body as FormData).get('idempotencyKey')).toBe('given-key');
  });

  it('fails closed when the 2xx body is unreadable', async () => {
    const request = jest.fn().mockResolvedValue({ photoId: 0 });
    await expect(uploadProfilePhoto(transport(request), FILE, { consent: true })).rejects.toThrow(
      PROFILE_PHOTO_UNREADABLE_MESSAGE,
    );
  });
});
