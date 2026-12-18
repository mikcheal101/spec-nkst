// Member profile container model (T133, US1): copy, the seed profile, the
// E2E photo stub, field mapping, and the stored-session transport.
//
// The transport never keeps tokens in React state or logs: a stored session
// is copied into one ApiClient and dropped. The E2E stub follows the existing
// mobile convention (`EXPO_PUBLIC_E2E_VERIFICATION_STATUS=verified` in a dev
// bundle, see useVerificationStatus); unset keeps the default path.
// Strict TS: no `any`.

import { Image, type ImageSourcePropType } from 'react-native';

import { ApiClient, createGlobalFetcher } from '../../../api/client';
import { getApiBaseUrl } from '../../../api/config';
import { isApiErrorEnvelope } from '../../../api/types';
import { readSession } from '../../../security/CredentialStore';
import type { MemberProfile, ProfileRequest } from '../api/profileApi';
import type { ProfileFormValues } from '../validation/profileValidation';

import iconAsset from '../../../../assets/icon.png';

/** Success line after a confirmed save (the title is "Profile saved"). */
export const PROFILE_SAVED_MESSAGE = 'Your contact details were saved.';

/** Fallback when a save fails without a usable server message. */
export const PROFILE_SAVE_FAILED_MESSAGE = 'Profile save failed. Check your connection and retry.';

/** Fallback when the profile read fails without a usable server message. */
export const PROFILE_LOAD_FAILED_MESSAGE =
  'Profile could not be loaded. Check your connection and retry.';

/** Local validation stopped the save before any request. */
export const PROFILE_VALIDATION_MESSAGE = 'Check the highlighted fields and try again.';

/** Save ran before one profile read succeeded (still loading or failed). */
export const PROFILE_NOT_LOADED_MESSAGE =
  'Your profile is still loading or could not be loaded. Retry before saving.';

/** Photo pick ran with no platform picker result. */
export const PHOTO_PICKER_UNAVAILABLE_MESSAGE =
  'Photo picker is not available. Choose a JPG, JPEG, PNG, or WEBP file.';

/** Upload ran before a photo was chosen. */
export const PHOTO_REQUIRED_MESSAGE = 'Choose a photo before uploading.';

/** Upload ran without the member's explicit photo consent. */
export const PHOTO_CONSENT_REQUIRED_MESSAGE =
  'Photo consent is required before upload. Tick the photo consent box to allow church use of your passport photo.';

/** Fallback when the photo upload fails without a usable server message. */
export const PHOTO_UPLOAD_FAILED_MESSAGE = 'Photo upload failed. Check your connection and retry.';

/** Success line after a confirmed photo upload. */
export const PHOTO_UPLOADED_MESSAGE = 'Your passport photo was uploaded.';

/** Shown when the rotation gate blocks the request. */
export const ROTATION_REQUIRED_MESSAGE =
  'Password rotation is required before continuing. Complete rotation to proceed.';

/** Shown when the server reports an expired session. */
export const SESSION_EXPIRED_MESSAGE = 'Your session expired. Sign in again.';

/**
 * Editor seed: the tab renders a usable form before the read resolves, so a
 * slow network never hides the controls. The read replaces every value.
 */
export const SEED_PROFILE: MemberProfile = {
  id: 0,
  firstName: 'Member',
  lastName: '',
  memberClass: '',
  role: '',
  churchId: 0,
  status: 'verified',
  phone: '',
  email: null,
  address: null,
  photoId: null,
};

/** One picked photo plus the size the validation window needs. */
export interface PickedProfilePhoto {
  uri: string;
  name: string;
  mimeType: string;
  sizeBytes: number;
}

/**
 * Default pick result. The mobile app has no platform picker module, so the
 * existing photo flow uses a fixture-shaped stand-in (PhotoUpload); this
 * keeps the same default and swaps only under E2E.
 */
const DEFAULT_PICKED_PHOTO: PickedProfilePhoto = {
  uri: 'file:///passport-photo.jpg',
  name: 'passport-photo.jpg',
  mimeType: 'image/jpeg',
  sizeBytes: 240000,
};

/** Bundled E2E photo: a real asset file so the multipart upload can read it. */
const E2E_PHOTO = { name: 'e2e-passport-photo.png', mimeType: 'image/png', sizeBytes: 240000 };

/** Used only when the asset registry cannot resolve a URI (Jest). */
const E2E_PHOTO_URI_FALLBACK = 'file:///e2e-passport-photo.png';

/** True in a dev bundle when the E2E verification convention is set. */
export function isE2e(): boolean {
  const devSlot = globalThis as unknown as { __DEV__?: unknown };
  if (devSlot.__DEV__ !== true) return false;
  return process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS === 'verified';
}

function e2ePhotoUri(): string {
  const resolved: { uri: string } | null = Image.resolveAssetSource(
    iconAsset as ImageSourcePropType,
  );
  return resolved?.uri ?? E2E_PHOTO_URI_FALLBACK;
}

/** One photo pick: the E2E fixture under E2E, the platform stand-in otherwise. */
export function pickProfilePhoto(): PickedProfilePhoto {
  if (!isE2e()) return { ...DEFAULT_PICKED_PHOTO };
  return { ...E2E_PHOTO, uri: e2ePhotoUri() };
}

/** Form draft from one profile; absent contact values become empty strings. */
export function fieldsOf(profile: MemberProfile): ProfileFormValues {
  return {
    phone: profile.phone,
    email: profile.email ?? '',
    address: profile.address ?? '',
  };
}

/** Server envelope message when usable, else the caller's fallback. */
export function profileMessageOf(error: unknown, fallback: string): string {
  if (isApiErrorEnvelope(error) && error.message.length > 0) return error.message;
  return fallback;
}

/**
 * Builds a gated transport from the stored member session, or null when no
 * usable session exists (absent, unreadable, or rotation-gated: fail closed).
 * Gate denials are forwarded by the calling hook, so the client callbacks
 * stay no-ops here.
 */
export async function storedProfileClient(): Promise<ProfileRequest | null> {
  try {
    const stored = await readSession();
    if (stored === null || stored.rotationRequired) return null;
    const client = new ApiClient({
      baseUrl: getApiBaseUrl(),
      fetcher: createGlobalFetcher(),
      onRotationRequired: () => undefined,
    });
    client.setSession(stored);
    return client;
  } catch {
    return null;
  }
}
