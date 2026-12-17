// Onboarding fields: form values, draft adoption, missing-field rules, and
// P1/P4 payloads (028-platform-stabilization T009: split out of
// OnboardingScreen.tsx). Strict TS: no `any`.

import type {
  BaptismStatus,
  CommunicantStatus,
  UploadedPhoto,
} from '../api/model';
import {
  asBaptismStatus,
  asCommunicantStatus,
  asPhotoId,
  asPreviewRef,
  asString,
  countryUsesPostalCodes,
} from './draftReading';

export interface OnboardingFields {
  displayName: string;
  phone: string;
  email: string;
  street: string;
  city: string;
  stateOrRegion: string;
  country: string;
  postalCode: string;
  baptismStatus: BaptismStatus | null;
  baptismDate: string;
  baptismPlace: string;
  communicantStatus: CommunicantStatus | null;
  communicantDate: string;
  communicantPlace: string;
  photoId: string | null;
  photoPreviewUrl: string | null;
}

/** Identity text inputs rendered from one data-driven list. */
export type IdentityKey =
  | 'displayName'
  | 'phone'
  | 'email'
  | 'street'
  | 'city'
  | 'stateOrRegion'
  | 'country'
  | 'postalCode';

export const INITIAL_FIELDS: OnboardingFields = {
  displayName: '',
  phone: '',
  email: '',
  street: '',
  city: '',
  stateOrRegion: '',
  country: '',
  postalCode: '',
  baptismStatus: null,
  baptismDate: '',
  baptismPlace: '',
  communicantStatus: null,
  communicantDate: '',
  communicantPlace: '',
  photoId: null,
  photoPreviewUrl: null,
};

/** Adopts the P2 resume body; contract-canonical `state` wins over the fixture key. */
export function draftToFields(draft: Record<string, unknown>): OnboardingFields {
  const region = asString(draft['state']);
  return {
    displayName: asString(draft['displayName']),
    phone: asString(draft['phone']),
    email: asString(draft['email']),
    street: asString(draft['street']),
    city: asString(draft['city']),
    stateOrRegion: region.length > 0 ? region : asString(draft['stateOrRegion']),
    country: asString(draft['country']),
    postalCode: asString(draft['postalCode']),
    baptismStatus: asBaptismStatus(draft['baptismStatus']),
    baptismDate: asString(draft['baptismDate']),
    baptismPlace: asString(draft['baptismPlace']),
    communicantStatus: asCommunicantStatus(draft['communicantStatus']),
    communicantDate: asString(draft['communicantDate']),
    communicantPlace: asString(draft['communicantPlace']),
    photoId: asPhotoId(draft['photoId']),
    photoPreviewUrl: asPreviewRef(draft),
  };
}

/** Adopts a fresh upload or `UPLOAD_ALREADY_COMPLETED` replay (FR-116). */
export function fieldsWithPhoto(fields: OnboardingFields, photo: UploadedPhoto): OnboardingFields {
  return {
    ...fields,
    photoId: photo.photoId.length > 0 ? photo.photoId : fields.photoId,
    photoPreviewUrl: photo.previewUrl ?? fields.photoPreviewUrl,
  };
}

/** FR-111/FR-112: every missing field, in form order. */
export function missingFieldsOf(fields: OnboardingFields): string[] {
  return [
    ...missingIdentity(fields),
    ...missingBaptism(fields),
    ...missingCommunicant(fields),
    ...(fields.photoId === null ? ['Passport photo'] : []),
  ];
}

function missingIdentity(fields: OnboardingFields): string[] {
  const missing: string[] = [];
  if (fields.displayName.trim().length === 0) missing.push('Display name');
  if (fields.phone.trim().length === 0) missing.push('Phone');
  if (fields.email.trim().length === 0) missing.push('Email');
  if (fields.street.trim().length === 0) missing.push('Street');
  if (fields.city.trim().length === 0) missing.push('City');
  if (fields.stateOrRegion.trim().length === 0) missing.push('State or region');
  if (fields.country.trim().length === 0) missing.push('Country');
  // T096 (FR-102): postal code is required exactly when the selected country
  // uses postal codes; for no-postcode countries an empty code is valid.
  if (countryUsesPostalCodes(fields.country) && fields.postalCode.trim().length === 0) {
    missing.push('Postal code');
  }
  return missing;
}

function missingBaptism(fields: OnboardingFields): string[] {
  if (fields.baptismStatus === null) return ['Baptism status'];
  if (fields.baptismStatus !== 'baptized') return [];
  const missing: string[] = [];
  if (fields.baptismDate.trim().length === 0) missing.push('Baptism date');
  if (fields.baptismPlace.trim().length === 0) missing.push('Baptism place');
  return missing;
}

function missingCommunicant(fields: OnboardingFields): string[] {
  if (fields.communicantStatus === null) return ['Communicant status'];
  if (fields.communicantStatus !== 'communicant') return [];
  const missing: string[] = [];
  if (fields.communicantDate.trim().length === 0) missing.push('Communicant date');
  if (fields.communicantPlace.trim().length === 0) missing.push('Communicant place');
  return missing;
}

/** P1 save-draft body (partial draft plus the stable per-intent key). */
export function draftPayloadOf(fields: OnboardingFields, idempotencyKey: string): string {
  return JSON.stringify({
    displayName: fields.displayName,
    phone: fields.phone,
    email: fields.email,
    street: fields.street,
    city: fields.city,
    state: fields.stateOrRegion,
    country: fields.country,
    postalCode: fields.postalCode,
    baptismStatus: fields.baptismStatus,
    baptismDate: fields.baptismDate,
    baptismPlace: fields.baptismPlace,
    communicantStatus: fields.communicantStatus,
    communicantDate: fields.communicantDate,
    communicantPlace: fields.communicantPlace,
    photoId: fields.photoId,
    idempotencyKey,
  });
}

/** P4 submit body: trimmed values, conditional sacrament details, stable key. */
export function submitPayloadOf(fields: OnboardingFields, idempotencyKey: string): string {
  return JSON.stringify({
    displayName: fields.displayName.trim(),
    phone: fields.phone.trim(),
    email: fields.email.trim(),
    street: fields.street.trim(),
    city: fields.city.trim(),
    state: fields.stateOrRegion.trim(),
    country: fields.country.trim(),
    postalCode: fields.postalCode.trim(),
    baptismStatus: fields.baptismStatus,
    baptismDate: fields.baptismStatus === 'baptized' ? fields.baptismDate.trim() : undefined,
    baptismPlace: fields.baptismStatus === 'baptized' ? fields.baptismPlace.trim() : undefined,
    communicantStatus: fields.communicantStatus,
    communicantDate:
      fields.communicantStatus === 'communicant' ? fields.communicantDate.trim() : undefined,
    communicantPlace:
      fields.communicantStatus === 'communicant' ? fields.communicantPlace.trim() : undefined,
    photoId: fields.photoId,
    idempotencyKey,
  });
}
