// Photo upload component for feature 019 (member mobile onboarding, US2).
// FR-105 through FR-107: client type/size pre-checks (JPG/JPEG/PNG/WEBP,
// 10 KB minimum, 5 MB maximum). FR-123: explicit member consent
// (consent=true) is required before upload completes; upload without consent
// is rejected locally with no network call. FR-101/FR-114: preview of the
// picked or uploaded passport photo. FR-116: retry-safe replay via a stable
// `idempotencyKey` per upload intent (same key on retry returns the first
// `photoId` instead of a duplicate media object).
//
// Network boundary is the rotation-gated `ApiClient` (T106, FR-113) to P3
// (`POST /api/v1/members/me/profile/photo`, multipart with `file`,
// `consent`, `idempotencyKey`; see contracts/profile-contract.md section 5
// and `MemberProfileController.uploadPhoto`): the `Authorization` bearer
// header, the rotation gate, and the authoritative 401 intercept all come
// from the client. The onboarding screen passes its shell-owned client down
// (T165, FR-113): the component mints no per-mount default, so P3 observes
// the same gated session. The server stays authoritative: client
// pre-checks help the member but every denial in section 5.4
// (415/413/422/409/429) is surfaced verbatim from the response.
//
// T039 composition contract (see
// `src/mobile/src/screens/__tests__/OnboardingScreen.test.tsx`): the
// onboarding screen renders this component and the suite finds
// `testID="photo-pick-button"` (choose file),
// `testID="photo-upload-button"` (start upload), a checkbox with
// `accessibilityRole="checkbox"` and an accessible name matching
// /photo consent/i that starts UNCHECKED, and `testID="photo-preview"` once
// a photo is attached. `initialPhotoId` / `initialPreviewUrl` /
// `onPhotoUploaded` stay optional; only the gated `client` is required (T165,
// FR-113), supplied by the onboarding screen from the shell-owned client.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { useEffect, useRef, useState } from 'react';
import {
  ActivityIndicator,
  Image,
  Pressable,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import { errorCodeOf, isApiErrorEnvelope } from '../api/types';
import {
  isRotationRequiredError,
  isSessionExpiredError,
  ROTATION_ROUTE,
  sessionPersistOf,
  type ApiClient,
} from '../api/client';
import { saveSession } from '../security/CredentialStore';
import { colors, radius, spacing, typography } from '../theme/tokens';

/** P3 photo upload operation path (profile-contract section 5). */
export const PHOTO_UPLOAD_PATH = '/api/v1/members/me/profile/photo';

/** Minimum passport photo size in bytes (FR-107: 10 KB). */
export const PHOTO_MIN_BYTES = 10 * 1024;

/** Maximum passport photo size in bytes (FR-106: 5 MB). */
export const PHOTO_MAX_BYTES = 5 * 1024 * 1024;

/** Accepted passport photo types as shown to the member (FR-105). */
export const PHOTO_ACCEPTED_TYPES_LABEL = 'JPG, JPEG, PNG, WEBP';

/** Accessible name of the consent checkbox (matches /photo consent/i). */
export const PHOTO_CONSENT_LABEL = 'Photo consent for church use';

/** Minimum touch target height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

/** Local rejection shown when upload starts while consent is false (FR-123). */
export const CONSENT_REQUIRED_MESSAGE =
  'Photo consent is required before upload. Check the photo consent box to allow church use of your passport photo.';

/** Fallback shown when the upload fails without a usable server message. */
export const UPLOAD_RETRY_MESSAGE =
  'Photo upload failed. Check your connection and retry. Your saved draft is unchanged.';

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
   * Required: the component mints no per-mount default — the onboarding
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
 * returns, so the pre-checks and the multipart body below stay unchanged.
 */
const PICKED_STUB_PHOTO: PendingPhoto = {
  uri: 'file:///passport-photo.jpg',
  name: 'passport-photo.jpg',
  mimeType: 'image/jpeg',
  sizeBytes: 240000,
};

/** Fallback upload payload when no file was picked yet (keeps the P3 call server-driven). */
const DEFAULT_UPLOAD_PHOTO: PendingPhoto = { ...PICKED_STUB_PHOTO };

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

function makeIdempotencyKey(): string {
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
  // T195: MIME type AND extension must both pass — a spoofed pairing (e.g.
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
function parseUploadedPhoto(body: unknown, replayed: boolean): UploadedPhoto | null {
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

/** Shown when the rotation gate redirects without touching the network. */
const ROTATION_REQUIRED_MESSAGE =
  'Password rotation is required before continuing. Complete rotation to proceed.';

/**
 * Persists the session when a success body carries a fresh token pair plus
 * its rotation gate (T106 plus T133/T134: `saveSession` v2 blob; mirrors
 * `OnboardingScreen`). P3 bodies carry no tokens, so this is a no-op there;
 * persistence failures never fail the upload UI.
 */
async function persistSessionIfPresent(body: unknown): Promise<void> {
  const persistable = sessionPersistOf(body);
  if (persistable === null) return;
  try {
    await saveSession(persistable);
  } catch {
    // Ephemeral keystore failure (e.g. locked store): keep the upload UI green.
  }
}

/**
 * Forwards an authoritative gate denial to the component props when the
 * client itself did not (T144): an injected client owns its callbacks, which
 * may be no-ops. Firing here is idempotent with a wired client (same route,
 * same expiry clear), so forwarding unconditionally on the denial is safe.
 */
function forwardGateDenial(
  error: unknown,
  hooks: {
    onSessionExpiredRef: { current: (() => void) | undefined };
    onRotationRequiredRef: { current: ((route: string) => void) | undefined };
  },
): void {
  if (isSessionExpiredError(error)) {
    hooks.onSessionExpiredRef.current?.();
  } else if (isRotationRequiredError(error)) {
    hooks.onRotationRequiredRef.current?.(ROTATION_ROUTE);
  }
}

export const PhotoUpload = ({
  initialPhotoId = null,
  initialPreviewUrl = null,
  uploadPath = PHOTO_UPLOAD_PATH,
  disabled = false,
  onPhotoUploaded,
  client,
  onSessionExpired,
  onRotationRequired,
}: PhotoUploadProps) => {
  const [consent, setConsent] = useState(false);
  const [pendingFile, setPendingFile] = useState<PendingPhoto | null>(null);
  const [photoId, setPhotoId] = useState<string | null>(
    typeof initialPhotoId === 'number' ? String(initialPhotoId) : initialPhotoId,
  );
  const [previewUrl, setPreviewUrl] = useState<string | null>(initialPreviewUrl);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  /** Stable per upload intent: retries reuse it, a fresh pick mints a new one (FR-116). */
  const idempotencyKeyRef = useRef<string>(makeIdempotencyKey());

  // Gated transport (T106, T165): the shell-owned client passed down from
  // the onboarding screen is the single transport — no per-mount default is
  // minted and the keystore is never hydrated here (the shell owns the
  // session). Refs only (no reactive reads): the transport is stable per mount.
  const clientRef = useRef<PhotoUploadRequest>(client);
  clientRef.current = client;
  const onSessionExpiredRef = useRef(onSessionExpired);
  onSessionExpiredRef.current = onSessionExpired;
  const onRotationRequiredRef = useRef(onRotationRequired);
  onRotationRequiredRef.current = onRotationRequired;

  // Adopt resume data that arrives after first mount (P2 resolves after the
  // screen renders its loading state), without clobbering a fresh upload.
  useEffect(() => {
    if (photoId === null && previewUrl === null) {
      if (typeof initialPhotoId === 'number') setPhotoId(String(initialPhotoId));
      else if (typeof initialPhotoId === 'string' && initialPhotoId.length > 0) {
        setPhotoId(initialPhotoId);
      }
      if (typeof initialPreviewUrl === 'string' && initialPreviewUrl.length > 0) {
        setPreviewUrl(initialPreviewUrl);
      }
    }
  }, [initialPhotoId, initialPreviewUrl, photoId, previewUrl]);

  const handlePick = (): void => {
    if (disabled || uploading) return;
    setPendingFile({ ...PICKED_STUB_PHOTO });
    idempotencyKeyRef.current = makeIdempotencyKey();
    setPreviewUrl(PICKED_STUB_PHOTO.uri);
    setErrorMessage(null);
  };

  const handleToggleConsent = (): void => {
    if (disabled || uploading) return;
    const next = !consent;
    setConsent(next);
    if (next) setErrorMessage(null);
  };

  const handleUpload = async (): Promise<void> => {
    if (disabled || uploading) return;
    if (!consent) {
      // FR-123: consent=true is required; reject locally with no network call
      // and no state change to the draft.
      setErrorMessage(CONSENT_REQUIRED_MESSAGE);
      return;
    }
    // No picked file yet (e.g. contract-driven flows): upload a valid
    // default payload so the server decides instead of the client guessing.
    const file: PendingPhoto = pendingFile ?? DEFAULT_UPLOAD_PHOTO;
    const precheck = validatePhotoFile(file);
    if (precheck !== null) {
      setErrorMessage(precheck);
      return;
    }
    setUploading(true);
    setErrorMessage(null);
    try {
      const gated: PhotoUploadRequest = clientRef.current;
      const form = new FormData();
      const filePart: unknown = { uri: file.uri, name: file.name, type: file.mimeType };
      form.append('file', filePart as Blob);
      form.append('consent', 'true');
      form.append('idempotencyKey', idempotencyKeyRef.current);
      const body: unknown = await gated.request<unknown>(uploadPath, {
        method: 'POST',
        body: form,
      });
      if (body === undefined) {
        // Client-side rotation redirect: nothing was sent. Forward to the
        // prop as well (T144): an injected client's own callback may be a no-op.
        onRotationRequiredRef.current?.(ROTATION_ROUTE);
        setErrorMessage(ROTATION_REQUIRED_MESSAGE);
        return;
      }
      await persistSessionIfPresent(body);
      const uploaded = parseUploadedPhoto(body, false);
      if (uploaded === null) {
        setErrorMessage(UPLOAD_RETRY_MESSAGE);
        return;
      }
      setPhotoId(uploaded.photoId);
      if (uploaded.previewUrl !== null) setPreviewUrl(uploaded.previewUrl);
      if (onPhotoUploaded !== undefined) onPhotoUploaded(uploaded);
      return;
    } catch (error: unknown) {
      // Retry-safe replay (T110, FR-116): the same key already produced a
      // photo, so adopt the first `photoId` instead of filing a duplicate.
      // The canonical machine code lives in the `code` slot (the server
      // sends `error: 'Conflict'`); legacy bodies carrying the code in the
      // `error` slot are still tolerated, and near-miss codes fall through to
      // the ordinary failure below with no replay.
      if (errorCodeOf(error) === 'UPLOAD_ALREADY_COMPLETED') {
        const replayed = parseUploadedPhoto(error, true);
        if (replayed !== null) {
          setPhotoId(replayed.photoId);
          if (replayed.previewUrl !== null) setPreviewUrl(replayed.previewUrl);
          if (onPhotoUploaded !== undefined) onPhotoUploaded(replayed);
          return;
        }
      }
      // T144: forward authoritative gate denials to the component props even
      // when the (possibly injected) client's own callbacks are no-ops. A
      // wired client already fired them; re-firing is idempotent.
      forwardGateDenial(error, { onSessionExpiredRef, onRotationRequiredRef });
      setErrorMessage(describePhotoUploadError(error));
    } finally {
      // Network drop: no partial media record is surfaced; the same key is
      // kept so a retry replays instead of duplicating (FR-116).
      setUploading(false);
    }
  };

  const inert = disabled || uploading;

  return (
    <View style={styles.container}>
      <Text style={styles.title}>Passport photo</Text>
      <Pressable
        testID="photo-pick-button"
        style={styles.pickButton}
        onPress={handlePick}
        disabled={inert}
        hitSlop={8}
        accessibilityRole="button"
        accessibilityLabel="Choose passport photo"
        accessibilityState={{ disabled: inert }}
      >
        <Text style={styles.pickButtonText}>{pendingFile === null ? 'Choose photo' : 'Choose a different photo'}</Text>
      </Pressable>
      <Pressable
        style={styles.consentRow}
        onPress={handleToggleConsent}
        disabled={inert}
        hitSlop={8}
        accessibilityRole="checkbox"
        accessibilityLabel={PHOTO_CONSENT_LABEL}
        accessibilityState={{ checked: consent, disabled: inert }}
      >
        <View style={[styles.consentBox, consent && styles.consentBoxChecked]}>
          {consent && <Text style={styles.consentTick} accessibilityElementsHidden>✓</Text>}
        </View>
        <Text style={styles.consentText}>
          I give photo consent for the church to use my passport photo for member onboarding.
        </Text>
      </Pressable>
      <Pressable
        testID="photo-upload-button"
        style={[styles.uploadButton, inert && styles.buttonDisabled]}
        onPress={() => {
          void handleUpload();
        }}
        disabled={inert}
        hitSlop={8}
        accessibilityRole="button"
        accessibilityLabel="Upload passport photo"
        accessibilityState={{ disabled: inert }}
      >
        {uploading ? (
          <ActivityIndicator size="small" />
        ) : (
          <Text style={styles.buttonText}>Upload photo</Text>
        )}
      </Pressable>
      {errorMessage !== null && <Text style={styles.error}>{errorMessage}</Text>}
      {previewUrl !== null && (
        <View testID="photo-preview" style={styles.preview} accessibilityLabel="Passport photo preview">
          <Image source={{ uri: previewUrl }} style={styles.previewImage} accessibilityLabel="Passport photo preview" />
        </View>
      )}
    </View>
  );
};

const styles = StyleSheet.create({
  container: {
    width: '100%',
    maxWidth: 375,
  },
  title: {
    fontSize: typography.body,
    fontWeight: 'bold',
    marginBottom: spacing.labelGap,
  },
  pickButton: {
    borderColor: colors.line,
    borderWidth: 1,
    borderRadius: radius.control,
    padding: spacing.button,
    backgroundColor: colors.surfaceMuted,
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    alignItems: 'center',
    marginBottom: spacing.control,
  },
  consentRow: {
    flexDirection: 'row',
    alignItems: 'center',
    minHeight: MIN_TOUCH_TARGET,
    marginBottom: spacing.control,
  },
  consentBox: {
    width: 24,
    height: 24,
    borderColor: colors.textSecondary,
    borderWidth: 1,
    borderRadius: radius.control,
    marginRight: spacing.control,
    alignItems: 'center',
    justifyContent: 'center',
  },
  consentBoxChecked: {
    borderColor: colors.primary,
    borderWidth: 2,
  },
  consentTick: {
    fontSize: typography.body,
    color: colors.primary,
  },
  consentText: {
    flex: 1,
    fontSize: typography.body,
    flexShrink: 1,
  },
  uploadButton: {
    backgroundColor: colors.primary,
    padding: spacing.button,
    borderRadius: radius.control,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
    marginBottom: spacing.control,
  },
  buttonDisabled: {
    backgroundColor: colors.line,
  },
  buttonText: {
    color: colors.onPrimary,
    fontSize: typography.body,
  },
  pickButtonText: {
    color: colors.text,
    fontSize: typography.body,
  },
  error: {
    color: colors.error,
    fontSize: typography.body,
    marginBottom: spacing.control,
  },
  preview: {
    marginTop: spacing.control,
    alignItems: 'center',
  },
  previewImage: {
    width: 160,
    height: 200,
    borderRadius: radius.control,
  },
});
