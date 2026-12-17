// Photo upload model for feature 019 (member mobile onboarding, US2).
// FR-105 through FR-107: client type/size pre-checks (JPG/JPEG/PNG/WEBP,
// 10 KB minimum, 5 MB maximum). FR-123: explicit member consent
// (consent=true) is required before upload completes; upload without consent
// is rejected locally with no network call. FR-101/FR-114: preview of the
// picked or uploaded passport photo. FR-116: retry-safe replay via a stable
// `idempotencyKey` per upload intent (same key on retry returns the first
// `photoId` instead of a duplicate media object).
//
// Split out of PhotoUpload.tsx (028-platform-stabilization T009) so the view
// stays inside the 180-line ceiling. Network boundary is the rotation-gated
// `ApiClient` (T106, FR-113) to P3 (`POST /api/v1/members/me/profile/photo`,
// multipart with `file`, `consent`, `idempotencyKey`; see
// contracts/profile-contract.md section 5 and
// `MemberProfileController.uploadPhoto`): the `Authorization` bearer header,
// the rotation gate, and the authoritative 401 intercept all come from the
// client. One shared src/mobile/ codebase serves iOS and Android.
// Strict TS: no `any`.

import { errorCodeOf, isApiErrorEnvelope } from '../../api/types';
import {
  isRotationRequiredError,
  isSessionExpiredError,
  ROTATION_ROUTE,
  sessionPersistOf,
  type ApiClient,
} from '../../api/client';
import { saveSession } from '../../security/CredentialStore';

/** P3 photo upload operation path (profile-contract section 5). */
export const PHOTO_UPLOAD_PATH = '/api/v1/members/me/profile/photo';

/** Minimum passport photo size in bytes (FR-107: 10 KB). */
const PHOTO_MIN_BYTES = 10 * 1024;

/** Maximum passport photo size in bytes (FR-106: 5 MB). */
const PHOTO_MAX_BYTES = 5 * 1024 * 1024;

/** Accepted passport photo types as shown to the member (FR-105). */
const PHOTO_ACCEPTED_TYPES_LABEL = 'JPG, JPEG, PNG, WEBP';

/** Accessible name of the consent checkbox (matches /photo consent/i). */
export const PHOTO_CONSENT_LABEL = 'Photo consent for church use';

/** Local rejection shown when upload starts while consent is false (FR-123). */
export const CONSENT_REQUIRED_MESSAGE =
  'Photo consent is required before upload. Check the photo consent box to allow church use of your passport photo.';

/** Fallback shown when the upload fails without a usable server message. */
export const UPLOAD_RETRY_MESSAGE =
  'Photo upload failed. Check your connection and retry. Your saved draft is unchanged.';

/** Shown when the rotation gate redirects without touching the network. */
export const ROTATION_REQUIRED_MESSAGE =
  'Password rotation is required before continuing. Complete rotation to proceed.';

/** Minimal file descriptor for the photo pending upload. */
export interface PendingPhoto {
  uri: string;
  name: string;
  mimeType: string;
  sizeBytes: number;
}

/** Successful (or replayed) upload result handed to the parent screen. */
export interface UploadedPhoto {
  photoId: string;
  previewUrl: string | null;
  /** True when the server answered a duplicate-key replay, not a fresh upload. */
  replayed: boolean;
}

/** Injectable rotation-gated transport (T106): `ApiClient.request`. */
export type PhotoUploadRequest = Pick<ApiClient, 'request'>;

export interface PhotoUploadProps {
  /** Photo id restored from the resumed draft (P2 `photoId`), if any. */
  initialPhotoId?: string | number | null;
  /** Preview reference restored from the resumed draft (FR-114), if any. */
  initialPreviewUrl?: string | null;
  /** Override for the P3 operation path (tests and future versioning). */
  uploadPath?: string;
  /** When true (e.g. profile locked while pending), both buttons are inert. */
  disabled?: boolean;
  /** Called once per successful upload or idempotent replay. */
  onPhotoUploaded?: (photo: UploadedPhoto) => void;
  /**
   * Shell-owned rotation-gated client carrying P3 (T106, T165, FR-113).
   * Required: the component mints no per-mount default - the onboarding
   * screen passes the shell-owned client down. The client's own callbacks
   * still fire, and the props below additionally receive any authoritative
   * denial the component observes (T144 forwarding).
   */
  client: PhotoUploadRequest;
  /**
   * Fired on the authoritative `401 UNAUTHENTICATED` denial (the request
   * itself still throws fail-closed). Fires for both the default and an
   * injected client (T144).
   */
  onSessionExpired?: () => void;
  /**
   * Fired when the rotation gate redirects without a network call, or on an
   * authoritative `403 ROTATION_REQUIRED` denial. Fires for both the default
   * and an injected client (T144).
   */
  onRotationRequired?: (route: string) => void;
}

/**
 * Valid fixture-grade photo used when the member presses "Choose photo".
 * A future change wires this to the platform image picker; the shape
 * (`uri`/`name`/`mimeType`/`sizeBytes`) already matches what the picker
 * returns, so the pre-checks and the multipart body stay unchanged.
 */
export const PICKED_STUB_PHOTO: PendingPhoto = {
  uri: 'file:///passport-photo.jpg',
  name: 'passport-photo.jpg',
  mimeType: 'image/jpeg',
  sizeBytes: 240000,
};

/** Fallback upload payload when no file was picked yet (keeps the P3 call server-driven). */
export const DEFAULT_UPLOAD_PHOTO: PendingPhoto = { ...PICKED_STUB_PHOTO };

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function firstString(body: Record<string, unknown>, keys: readonly string[]): string | null {
  for (const key of keys) {
    const value = body[key];
    if (typeof value === 'string' && value.length > 0) return value;
  }
  return null;
}

export function makeIdempotencyKey(): string {
  return `${Date.now().toString(36)}-${Math.floor(Math.random() * 1000000000).toString(36)}`;
}

function fileExtension(name: string): string {
  const dot = name.lastIndexOf('.');
  return dot < 0 ? '' : name.slice(dot).toLowerCase();
}

const ALLOWED_MIME_TYPES: readonly string[] = [
  'image/jpeg',
  'image/jpg',
  'image/png',
  'image/webp',
];

const ALLOWED_EXTENSIONS: readonly string[] = ['.jpg', '.jpeg', '.png', '.webp'];

/**
 * Client pre-check for one photo (FR-105 through FR-107). Returns the member
 * facing reason, or null when the file passes. The server re-checks raw
 * bytes authoritatively; this only fails fast with the same wording.
 */
export function validatePhotoFile(file: PendingPhoto): string | null {
  const mimeOk = ALLOWED_MIME_TYPES.includes(file.mimeType.toLowerCase());
  const extOk = ALLOWED_EXTENSIONS.includes(fileExtension(file.name));
  // T195: MIME type AND extension must both pass - a spoofed pairing (e.g.
  // `text/plain` named `photo.jpg`) is rejected with the accepted-types error.
  if (!mimeOk || !extOk) {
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

/**
 * Maps an upload failure to display text. Server envelope messages render
 * verbatim so contract substrings (`JPG, JPEG, PNG, WEBP`, `5 MB`,
 * `10 KB`, consent need, `Retry-After` guidance) always reach the member.
 */
export function describePhotoUploadError(error: unknown): string {
  if (isApiErrorEnvelope(error) && error.message.length > 0) return error.message;
  return UPLOAD_RETRY_MESSAGE;
}

/**
 * Reads a P3 success body in either the backend shape
 * (`photoId` numeric, `previewReference`/`storageReference`) or the
 * fixture shape (`photoId` string, `previewUrl`). Returns null when the
 * body carries no usable photo reference.
 */
export function parseUploadedPhoto(body: unknown, replayed: boolean): UploadedPhoto | null {
  if (!isRecord(body)) return null;
  const rawId = body['photoId'];
  const photoId =
    typeof rawId === 'string' && rawId.length > 0
      ? rawId
      : typeof rawId === 'number' && Number.isFinite(rawId)
        ? String(rawId)
        : null;
  if (photoId === null) return null;
  const previewUrl = firstString(body, ['previewUrl', 'previewReference', 'storageReference']);
  return { photoId, previewUrl, replayed };
}

/**
 * Persists the session when a success body carries a fresh token pair plus
 * its rotation gate (T106 plus T133/T134: `saveSession` v2 blob; mirrors
 * `OnboardingScreen`). P3 bodies carry no tokens, so this is a no-op there;
 * persistence failures never fail the upload UI.
 */
export async function persistSessionIfPresent(body: unknown): Promise<void> {
  const persistable = sessionPersistOf(body);
  if (persistable === null) return;
  try {
    await saveSession(persistable);
  } catch {
    // Ephemeral keystore failure (e.g. locked store): keep the upload UI green.
  }
}

/** Gate callbacks the component mirrors from props (T144). */
export interface GateDenialHooks {
  onSessionExpiredRef: { current: (() => void) | undefined };
  onRotationRequiredRef: { current: ((route: string) => void) | undefined };
}

/**
 * Forwards an authoritative gate denial to the component props when the
 * client itself did not (T144): an injected client owns its callbacks, which
 * may be no-ops. Firing here is idempotent with a wired client (same route,
 * same expiry clear), so forwarding unconditionally on the denial is safe.
 */
export function forwardGateDenial(error: unknown, hooks: GateDenialHooks): void {
  if (isSessionExpiredError(error)) {
    hooks.onSessionExpiredRef.current?.();
  } else if (isRotationRequiredError(error)) {
    hooks.onRotationRequiredRef.current?.(ROTATION_ROUTE);
  }
}

/** Upload failure that still carries a replayable photo id (FR-116). */
export function replayedPhotoOf(error: unknown): UploadedPhoto | null {
  if (errorCodeOf(error) !== 'UPLOAD_ALREADY_COMPLETED') return null;
  return parseUploadedPhoto(error, true);
}
