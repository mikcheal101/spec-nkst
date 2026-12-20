// Profile validation and normalization (T030, US1; FR-016).
// Pure functions only: the form view renders these errors and the API
// adapters send the normalized payload. Mirrors the api-service self-update
// rules (`MemberProfileService#updateSelfProfile`): phone is mandatory and
// canonical (digits only, 7 to 50), a blank email stores null, address is
// optional free text capped at 500 characters, and a passport photo must pass
// both the type pairing and the size window. Strict TS: no `any`.

/** Same address limit as the server (`MAX_ADDRESS` in MemberProfileService). */
export const MAX_ADDRESS_LENGTH = 500;

/** Address-style email ceiling; longer values cannot be valid. */
const MAX_EMAIL_LENGTH = 254;

/** Canonical phone digit bounds (server: 7 to 50). */
const PHONE_MIN_DIGITS = 7;
const PHONE_MAX_DIGITS = 50;

/** Passport photo size window shared with the P3 upload contract. */
export const PHOTO_MIN_BYTES = 10 * 1024;
export const PHOTO_MAX_BYTES = 5 * 1024 * 1024;

/** Accepted passport photo types as shown to the member. */
const PHOTO_ACCEPTED_TYPES_LABEL = 'JPG, JPEG, PNG, WEBP';

/** Formatting the server strips before storing the canonical phone. */
const PHONE_FORMATTING = /[ \t\u00A0\-.()[\]]/g;

/** Deliberately simple shape check; the server stays authoritative. */
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

const ALLOWED_MIME_TYPES: readonly string[] = [
  'image/jpeg',
  'image/jpg',
  'image/png',
  'image/webp',
];

const ALLOWED_EXTENSIONS: readonly string[] = ['.jpg', '.jpeg', '.png', '.webp'];

/** Raw form values as typed by the member. */
export interface ProfileFormValues {
  phone: string;
  email: string;
  address: string;
}

/** Normalized body for `PATCH /api/v1/members/me/profile`. */
interface ProfileUpdatePayload {
  phone: string;
  email: string | null;
  address: string | null;
}

/** Per-field messages rendered by the profile form. */
export type ProfileFieldErrors = Partial<Record<'phone' | 'email' | 'address', string>>;

/** The payload exists only when every field passed. */
export interface ProfileValidationResult {
  payload: ProfileUpdatePayload | null;
  errors: ProfileFieldErrors;
}

/** Minimal photo descriptor shared by the picker and the validator. */
export interface ProfilePhotoCandidate {
  name: string;
  mimeType: string;
  sizeBytes: number;
}

/**
 * Canonical phone digits: trims, strips formatting and one leading `+`.
 * Returns `''` for a blank value; validity is checked by the form validator.
 */
export function normalizePhone(raw: string): string {
  return raw.trim().replace(PHONE_FORMATTING, '').replace(/^\+/, '');
}

function phoneErrorOf(canonical: string): string | null {
  if (canonical.length === 0) return 'Phone number is required.';
  if (!/^\d+$/.test(canonical)) return 'Phone must contain digits and formatting only.';
  if (canonical.length < PHONE_MIN_DIGITS || canonical.length > PHONE_MAX_DIGITS) {
    return `Phone must be ${PHONE_MIN_DIGITS} to ${PHONE_MAX_DIGITS} digits.`;
  }
  return null;
}

/** Trimmed lowercase email, or null when blank (the server stores null). */
export function normalizeEmail(raw: string): string | null {
  const canonical = raw.trim().toLowerCase();
  return canonical.length === 0 ? null : canonical;
}

function emailErrorOf(canonical: string | null): string | null {
  if (canonical === null) return null;
  if (canonical.length > MAX_EMAIL_LENGTH || !EMAIL_PATTERN.test(canonical)) {
    return 'Enter a valid email address.';
  }
  return null;
}

/** Trimmed address, or null when blank (the server stores null). */
export function normalizeAddress(raw: string): string | null {
  const canonical = raw.trim();
  return canonical.length === 0 ? null : canonical;
}

function addressErrorOf(canonical: string | null): string | null {
  if (canonical !== null && canonical.length > MAX_ADDRESS_LENGTH) {
    return `Address must be at most ${MAX_ADDRESS_LENGTH} characters.`;
  }
  return null;
}

function putError(
  errors: ProfileFieldErrors,
  field: keyof ProfileFieldErrors,
  message: string | null,
): void {
  if (message !== null) errors[field] = message;
}

/**
 * Validates and normalizes one profile edit. The payload is null while any
 * field carries an error, so an invalid form can never be sent.
 */
export function validateProfileForm(values: ProfileFormValues): ProfileValidationResult {
  const phone = normalizePhone(values.phone);
  const email = normalizeEmail(values.email);
  const address = normalizeAddress(values.address);
  const errors: ProfileFieldErrors = {};
  putError(errors, 'phone', phoneErrorOf(phone));
  putError(errors, 'email', emailErrorOf(email));
  putError(errors, 'address', addressErrorOf(address));
  const payload = Object.keys(errors).length === 0 ? { phone, email, address } : null;
  return { payload, errors };
}

function extensionOf(name: string): string {
  const dot = name.lastIndexOf('.');
  return dot < 0 ? '' : name.slice(dot).toLowerCase();
}

/**
 * Client pre-check for one passport photo. Returns the member-facing reason,
 * or null when the file passes. MIME type AND extension must both be
 * supported (a spoofed pairing is rejected), and the size must sit inside the
 * 10 KB to 5 MB window; the server re-checks the raw bytes authoritatively.
 */
export function validateProfilePhoto(file: ProfilePhotoCandidate): string | null {
  const mimeOk = ALLOWED_MIME_TYPES.includes(file.mimeType.toLowerCase());
  const extensionOk = ALLOWED_EXTENSIONS.includes(extensionOf(file.name));
  if (!mimeOk || !extensionOk) {
    return `Accepted file types: ${PHOTO_ACCEPTED_TYPES_LABEL}.`;
  }
  if (file.sizeBytes > PHOTO_MAX_BYTES) {
    return 'File exceeds the 5 MB limit. Choose a photo of 5 MB or less.';
  }
  if (file.sizeBytes < PHOTO_MIN_BYTES) {
    return 'Photo is smaller than the 10 KB minimum. Choose a clearer photo of at least 10 KB.';
  }
  return null;
}
