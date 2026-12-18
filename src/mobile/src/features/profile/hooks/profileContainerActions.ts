// Async profile actions for the T133 container: one read, one save, one photo
// upload, plus the shared gate forwarding. Each helper maps an outcome to
// setters; the hook owns state and lifecycle. No helper logs a body or keeps a
// token: the transport already carries the session.

import {
  ROTATION_ROUTE,
  isRotationRequiredError,
  isSessionExpiredError,
} from '../../../api/client';
import {
  fetchProfile,
  updateProfile,
  type MemberProfile,
  type ProfileRequest,
  type ProfileUpdateRequest,
} from '../api/profileApi';
import { uploadProfilePhoto } from '../api/profilePhotoApi';
import type { ProfileFieldErrors, ProfileFormValues } from '../validation/profileValidation';
import {
  PHOTO_UPLOAD_FAILED_MESSAGE,
  PHOTO_UPLOADED_MESSAGE,
  PROFILE_LOAD_FAILED_MESSAGE,
  PROFILE_SAVED_MESSAGE,
  PROFILE_SAVE_FAILED_MESSAGE,
  ROTATION_REQUIRED_MESSAGE,
  SESSION_EXPIRED_MESSAGE,
  fieldsOf,
  profileMessageOf,
  type PickedProfilePhoto,
} from './profileContainerModel';

/** One status line for the ProfileView feedback slot. */
export interface MemberProfileFeedback {
  tone: 'success' | 'error' | 'info';
  message: string;
}

/** Setters the read and save helpers write their outcome into. */
export interface ProfileSetters {
  setProfile: (profile: MemberProfile) => void;
  setFields: (fields: ProfileFormValues) => void;
  setFieldErrors: (errors: ProfileFieldErrors) => void;
  setFeedback: (feedback: MemberProfileFeedback | null) => void;
}

/** Setters the photo upload helper writes its outcome into. */
export interface PhotoSetters {
  setPhotoError: (message: string | null) => void;
  setPreviewUri: (uri: string) => void;
  setFeedback: (feedback: MemberProfileFeedback | null) => void;
}

/** Callbacks the container forwards an authoritative denial to. */
export interface GateHooks {
  onSessionExpired?: () => void;
  onRotationRequired?: (route: string) => void;
}

/** Which gate denied the request, or null for a plain failure. */
type GateKind = 'expired' | 'rotation' | null;

/**
 * Forwards an authoritative gate denial when the client itself did not
 * (injected clients may own no-op callbacks). Returns the gate kind so the
 * rendered message matches the denial.
 */
function forwardGateDenial(error: unknown, gate: GateHooks): GateKind {
  if (isSessionExpiredError(error)) {
    gate.onSessionExpired?.();
    return 'expired';
  }
  if (isRotationRequiredError(error)) {
    gate.onRotationRequired?.(ROTATION_ROUTE);
    return 'rotation';
  }
  return null;
}

/** Member-facing gate copy, or null when the failure is not a gate denial. */
function gateMessage(kind: GateKind): string | null {
  if (kind === 'expired') return SESSION_EXPIRED_MESSAGE;
  if (kind === 'rotation') return ROTATION_REQUIRED_MESSAGE;
  return null;
}

/** Applies one readable profile to the header and the form draft. */
function applyProfile(profile: MemberProfile, setters: ProfileSetters): void {
  setters.setProfile(profile);
  setters.setFields(fieldsOf(profile));
  setters.setFieldErrors({});
}

/**
 * Reads the signed-in profile once. A failure keeps the seed editor usable
 * and renders error feedback; a gate denial is forwarded to the shell.
 * Resolves true only when the profile was applied, so the caller can mark the
 * editor loaded without trusting a cancelled or stale read.
 */
export async function readProfile(
  client: ProfileRequest,
  isCancelled: () => boolean,
  setters: ProfileSetters,
  gate: GateHooks,
  isStale: () => boolean = () => false,
): Promise<boolean> {
  try {
    const profile = await fetchProfile(client);
    if (isCancelled() || isStale()) return false;
    applyProfile(profile, setters);
    return true;
  } catch (error: unknown) {
    if (isCancelled()) return false;
    const kind = forwardGateDenial(error, gate);
    setters.setFeedback({
      tone: 'error',
      message: gateMessage(kind) ?? profileMessageOf(error, PROFILE_LOAD_FAILED_MESSAGE),
    });
    return false;
  }
}

/**
 * Sends one validated update. Success adopts the server profile and shows
 * success feedback; failure keeps the draft and shows the server message.
 */
export async function saveProfile(
  client: ProfileRequest,
  payload: ProfileUpdateRequest,
  setters: ProfileSetters,
  gate: GateHooks,
): Promise<void> {
  try {
    const updated = await updateProfile(client, payload);
    applyProfile(updated, setters);
    setters.setFeedback({ tone: 'success', message: PROFILE_SAVED_MESSAGE });
  } catch (error: unknown) {
    const kind = forwardGateDenial(error, gate);
    setters.setFeedback({
      tone: 'error',
      message: gateMessage(kind) ?? profileMessageOf(error, PROFILE_SAVE_FAILED_MESSAGE),
    });
  }
}

/**
 * Uploads the picked photo with the caller's consent decision and a stable
 * idempotency key. Success adopts the server preview and shows feedback.
 */
export async function uploadPickedPhoto(
  client: ProfileRequest,
  file: PickedProfilePhoto,
  idempotencyKey: string,
  consent: boolean,
  setters: PhotoSetters,
): Promise<void> {
  try {
    const uploaded = await uploadProfilePhoto(client, file, { consent, idempotencyKey });
    if (uploaded.previewUrl !== null) setters.setPreviewUri(uploaded.previewUrl);
    setters.setFeedback({ tone: 'success', message: PHOTO_UPLOADED_MESSAGE });
  } catch (error: unknown) {
    setters.setPhotoError(profileMessageOf(error, PHOTO_UPLOAD_FAILED_MESSAGE));
  }
}
