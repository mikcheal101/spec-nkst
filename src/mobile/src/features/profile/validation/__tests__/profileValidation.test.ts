/**
 * T015 [fail-first] profile validation and normalization.
 *
 * Scope: phone is mandatory and normalized to one canonical digit form, a
 * blank email stores null, an address over the limit is rejected, and a
 * passport photo must pass both the type pairing and the size window.
 *
 * Red proof: `../profileValidation` does not exist until T030 lands, so this
 * suite fails to resolve its imports first; each assertion then pins one
 * normalization rule.
 *
 * Runner: Jest. Strict TS: no `any`.
 */

import {
  MAX_ADDRESS_LENGTH,
  PHOTO_MAX_BYTES,
  PHOTO_MIN_BYTES,
  normalizeAddress,
  normalizeEmail,
  normalizePhone,
  validateProfileForm,
  validateProfilePhoto,
} from '../profileValidation';

const VALID_PHOTO = {
  name: 'passport.jpg',
  mimeType: 'image/jpeg',
  sizeBytes: 240000,
};

describe('normalizePhone', () => {
  it('strips formatting and the leading plus', () => {
    expect(normalizePhone('+234 801-234.5678')).toBe('2348012345678');
  });

  it('strips brackets, tabs, and non-breaking spaces', () => {
    expect(normalizePhone('(080) 123\t4567\u00A0')).toBe('0801234567');
  });
});

describe('validateProfileForm: phone is mandatory', () => {
  it('rejects a blank phone', () => {
    const result = validateProfileForm({ phone: '   ', email: '', address: '' });
    expect(result.payload).toBeNull();
    expect(result.errors.phone).toBe('Phone number is required.');
  });

  it('rejects a phone with fewer than 7 digits', () => {
    const result = validateProfileForm({ phone: '12345', email: '', address: '' });
    expect(result.errors.phone).toBe('Phone must be 7 to 50 digits.');
  });

  it('rejects letters in the phone', () => {
    const result = validateProfileForm({ phone: '080-CALL-NOW', email: '', address: '' });
    expect(result.errors.phone).toBe('Phone must contain digits and formatting only.');
  });

  it('sends the canonical phone digits in the payload', () => {
    const result = validateProfileForm({ phone: '+234 801 234 5678', email: '', address: '' });
    expect(result.errors).toEqual({});
    expect(result.payload).toEqual({ phone: '2348012345678', email: null, address: null });
  });
});

describe('validateProfileForm: email', () => {
  it('stores a blank email as null', () => {
    const result = validateProfileForm({ phone: '0801234567', email: '   ', address: '' });
    expect(result.payload?.email).toBeNull();
  });

  it('trims and lowercases a non-blank email', () => {
    const result = validateProfileForm({
      phone: '0801234567',
      email: '  Member@Example.COM ',
      address: '',
    });
    expect(result.payload?.email).toBe('member@example.com');
  });

  it('rejects a malformed email', () => {
    const result = validateProfileForm({ phone: '0801234567', email: 'not-an-email', address: '' });
    expect(result.payload).toBeNull();
    expect(result.errors.email).toBe('Enter a valid email address.');
  });
});

describe('validateProfileForm: address', () => {
  it('stores a blank address as null', () => {
    const result = validateProfileForm({ phone: '0801234567', email: '', address: '  ' });
    expect(result.payload?.address).toBeNull();
  });

  it('trims an address and accepts exactly the limit', () => {
    const atLimit = 'a'.repeat(MAX_ADDRESS_LENGTH);
    const result = validateProfileForm({ phone: '0801234567', email: '', address: ` ${atLimit} ` });
    expect(result.errors).toEqual({});
    expect(result.payload?.address).toBe(atLimit);
  });

  it('rejects an address over the limit', () => {
    const result = validateProfileForm({
      phone: '0801234567',
      email: '',
      address: 'a'.repeat(MAX_ADDRESS_LENGTH + 1),
    });
    expect(result.payload).toBeNull();
    expect(result.errors.address).toBe(`Address must be at most ${MAX_ADDRESS_LENGTH} characters.`);
  });
});

describe('normalizeEmail and normalizeAddress', () => {
  it('maps blank values to null and trims the rest', () => {
    expect(normalizeEmail('  ')).toBeNull();
    expect(normalizeEmail(' A@B.CO ')).toBe('a@b.co');
    expect(normalizeAddress('  ')).toBeNull();
    expect(normalizeAddress('  12 Church Road ')).toBe('12 Church Road');
  });
});

describe('validateProfilePhoto', () => {
  it('accepts a supported type inside the size window', () => {
    expect(validateProfilePhoto(VALID_PHOTO)).toBeNull();
    expect(validateProfilePhoto({ ...VALID_PHOTO, name: 'passport.png', mimeType: 'image/png' })).toBeNull();
    expect(validateProfilePhoto({ ...VALID_PHOTO, name: 'passport.webp', mimeType: 'image/webp' })).toBeNull();
  });

  it('rejects a spoofed type pairing', () => {
    expect(validateProfilePhoto({ ...VALID_PHOTO, mimeType: 'text/plain' })).toBe(
      'Accepted file types: JPG, JPEG, PNG, WEBP.',
    );
  });

  it('rejects an unsupported extension even with a supported MIME type', () => {
    expect(validateProfilePhoto({ ...VALID_PHOTO, name: 'passport.gif' })).toBe(
      'Accepted file types: JPG, JPEG, PNG, WEBP.',
    );
  });

  it('rejects a photo over the maximum', () => {
    expect(validateProfilePhoto({ ...VALID_PHOTO, sizeBytes: PHOTO_MAX_BYTES + 1 })).toBe(
      'File exceeds the 5 MB limit. Choose a photo of 5 MB or less.',
    );
  });

  it('rejects a photo under the minimum', () => {
    expect(validateProfilePhoto({ ...VALID_PHOTO, sizeBytes: PHOTO_MIN_BYTES - 1 })).toBe(
      'Photo is smaller than the 10 KB minimum. Choose a clearer photo of at least 10 KB.',
    );
  });
});
