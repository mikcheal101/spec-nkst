// Profile photo upload transport (T032, US1):
// `POST /api/v1/members/me/profile/photo` (multipart). Contract:
// member-profile-api.openapi.yaml (uploadMyPhoto) and the existing P3 upload
// flow. The multipart body carries the file, the member's explicit consent,
// and a stable idempotency key so a retry replays the first photo instead of
// filing a duplicate. Type and size pre-checks belong to the validation layer
// (T030); this adapter is a leaf and trusts its caller for the file shape.
// No Content-Type header is set: the platform fetch adds the multipart
// boundary. Strict TS: no `any`.

import type { ApiClient } from '../../../api/client';

/** P3 photo upload path (api-service). */
export const PROFILE_PHOTO_PATH = '/api/v1/members/me/profile/photo';

/** Shown when a 2xx body carries no usable photo reference. */
export const PROFILE_PHOTO_UNREADABLE_MESSAGE =
  'Photo upload response was not readable. Check the photo and retry.';

/** Minimal file descriptor returned by the platform image picker. */
export interface ProfilePhotoFile {
  uri: string;
  name: string;
  mimeType: string;
}

/** Per-upload options. Consent is explicit, never assumed. */
export interface UploadProfilePhotoOptions {
  /** Member consent for church use of the photo (server requires true). */
  consent: boolean;
  /** Stable per upload intent; retries reuse it, a fresh pick rotates it. */
  idempotencyKey?: string;
  /** Override for the operation path (tests and future versioning). */
  path?: string;
}

/** Parsed P3 success body. */
export interface UploadedProfilePhoto {
  photoId: number;
  sizeBytes: number | null;
  mediaType: string | null;
  previewUrl: string | null;
}

/** Injectable transport: the rotation-gated `ApiClient.request`. */
export type ProfilePhotoRequest = Pick<ApiClient, 'request'>;

/** Mints a non-secret, collision-resistant key for one upload intent. */
export function makePhotoIdempotencyKey(): string {
  return `${Date.now().toString(36)}-${Math.floor(Math.random() * 1000000000).toString(36)}`;
}

/** Milliseconds a picked-file read may take before it fails closed. */
export const PICKED_FILE_READ_TIMEOUT_MS = 30000;

/**
 * Reads a picked file URI into bytes. XHR is the platform reader that serves
 * both a native picker's file:// URI and a dev asset's http(s):// URI; Expo's
 * fetch cannot read file://, and its multipart encoder rejects React Native's
 * proprietary `{uri}` file part. A non-2xx response fails closed (status 0 is
 * the platform's file:// success), and a stalled read is abandoned on timeout.
 */
function readPickedFileBytes(uri: string): Promise<Uint8Array> {
  return new Promise((resolve, reject) => {
    const request = new XMLHttpRequest();
    let settled = false;
    const fail = (): void => {
      if (settled) return;
      settled = true;
      reject(new Error(PROFILE_PHOTO_UNREADABLE_MESSAGE));
    };
    request.open('GET', uri);
    request.responseType = 'arraybuffer';
    request.timeout = PICKED_FILE_READ_TIMEOUT_MS;
    request.onload = () => {
      if (settled) return;
      const status = request.status;
      if (status !== 0 && (status < 200 || status >= 300)) {
        fail();
        return;
      }
      const buffer = request.response as ArrayBuffer | null;
      if (buffer === null) {
        fail();
        return;
      }
      settled = true;
      resolve(new Uint8Array(buffer));
    };
    request.onerror = fail;
    request.ontimeout = fail;
    request.send();
  });
}

/**
 * Builds the multipart body from the file bytes. The file part carries the
 * filename and mime type and resolves its bytes lazily, which is the part
 * shape the Expo fetch multipart encoder accepts. `consent` is always sent as
 * the explicit boolean; the idempotency key is sent when present so an
 * unkeyed upload stays unkeyed.
 */
export function buildProfilePhotoForm(
  file: ProfilePhotoFile,
  bytes: Uint8Array,
  options: UploadProfilePhotoOptions & { idempotencyKey: string },
): FormData {
  const form = new FormData();
  const filePart: unknown = { name: file.name, type: file.mimeType, bytes: () => bytes };
  form.append('file', filePart as Blob);
  form.append('consent', String(options.consent));
  form.append('idempotencyKey', options.idempotencyKey);
  return form;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function positiveIdOf(value: unknown): number | null {
  if (typeof value === 'number' && Number.isInteger(value) && value > 0) return value;
  if (typeof value === 'string' && /^\d+$/.test(value.trim())) {
    const parsed = Number.parseInt(value.trim(), 10);
    return parsed > 0 ? parsed : null;
  }
  return null;
}

function optionalNumber(value: unknown): number | null {
  return typeof value === 'number' && Number.isFinite(value) ? value : null;
}

function firstString(body: Record<string, unknown>, keys: readonly string[]): string | null {
  for (const key of keys) {
    const value = body[key];
    if (typeof value === 'string' && value.length > 0) return value;
  }
  return null;
}

/**
 * Reads the P3 body: `photoId` is the persisted numeric asset id; the preview
 * reference falls back through the backend's storage slots.
 */
export function parseUploadedProfilePhoto(body: unknown): UploadedProfilePhoto | null {
  if (!isRecord(body)) return null;
  const photoId = positiveIdOf(body.photoId);
  if (photoId === null) return null;
  return {
    photoId,
    sizeBytes: optionalNumber(body.sizeBytes),
    mediaType: typeof body.mediaType === 'string' ? body.mediaType : null,
    previewUrl: firstString(body, ['previewUrl', 'previewReference', 'storageReference']),
  };
}

/**
 * Uploads or replaces the passport photo. A keyed retry reuses the first
 * photo id; the server answers 201 with the asset body either way.
 */
export async function uploadProfilePhoto(
  client: ProfilePhotoRequest,
  file: ProfilePhotoFile,
  options: UploadProfilePhotoOptions,
): Promise<UploadedProfilePhoto> {
  const idempotencyKey = options.idempotencyKey ?? makePhotoIdempotencyKey();
  const bytes = await readPickedFileBytes(file.uri);
  const body = buildProfilePhotoForm(file, bytes, { ...options, idempotencyKey });
  const response = await client.request<unknown>(options.path ?? PROFILE_PHOTO_PATH, {
    method: 'POST',
    body,
  });
  const photo = parseUploadedProfilePhoto(response);
  if (photo === null) throw new Error(PROFILE_PHOTO_UNREADABLE_MESSAGE);
  return photo;
}
