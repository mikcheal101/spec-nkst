// Photo upload state and handlers (028-platform-stabilization T009: split
// out of PhotoUpload.tsx so the view stays under 180 lines and every
// function under 35). One shared src/mobile/ codebase serves iOS and
// Android. Strict TS: no `any`.

import { useEffect, useRef, useState } from 'react';
import { ROTATION_ROUTE } from '../../api/client';
import {
  CONSENT_REQUIRED_MESSAGE,
  DEFAULT_UPLOAD_PHOTO,
  PHOTO_UPLOAD_PATH,
  PICKED_STUB_PHOTO,
  ROTATION_REQUIRED_MESSAGE,
  UPLOAD_RETRY_MESSAGE,
  describePhotoUploadError,
  forwardGateDenial,
  makeIdempotencyKey,
  parseUploadedPhoto,
  persistSessionIfPresent,
  replayedPhotoOf,
  validatePhotoFile,
} from './model';
import type {
  GateDenialHooks,
  PendingPhoto,
  PhotoUploadProps,
  PhotoUploadRequest,
  UploadedPhoto,
} from './model';

interface UploadState {
  consent: boolean;
  setConsent: (consent: boolean) => void;
  pendingFile: PendingPhoto | null;
  setPendingFile: (file: PendingPhoto | null) => void;
  photoId: string | null;
  setPhotoId: (photoId: string | null) => void;
  previewUrl: string | null;
  setPreviewUrl: (url: string | null) => void;
  errorMessage: string | null;
  setErrorMessage: (message: string | null) => void;
  uploading: boolean;
  setUploading: (uploading: boolean) => void;
  idempotencyKeyRef: { current: string };
}

function useUploadState(
  initialPhotoId: string | number | null,
  initialPreviewUrl: string | null,
): UploadState {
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
  return {
    consent, setConsent, pendingFile, setPendingFile, photoId, setPhotoId,
    previewUrl, setPreviewUrl, errorMessage, setErrorMessage, uploading, setUploading,
    idempotencyKeyRef,
  };
}

interface GateRefs extends GateDenialHooks {
  clientRef: { current: PhotoUploadRequest };
}

// Refs only (no reactive reads): the transport is stable per mount.
function useGateRefs(props: PhotoUploadProps): GateRefs {
  const clientRef = useRef<PhotoUploadRequest>(props.client);
  clientRef.current = props.client;
  const onSessionExpiredRef = useRef(props.onSessionExpired);
  onSessionExpiredRef.current = props.onSessionExpired;
  const onRotationRequiredRef = useRef(props.onRotationRequired);
  onRotationRequiredRef.current = props.onRotationRequired;
  return { clientRef, onSessionExpiredRef, onRotationRequiredRef };
}

// Adopts resume data that arrives after first mount (P2 resolves after the
// screen renders its loading state), without clobbering a fresh upload.
function useResumeAdoption(
  initialPhotoId: string | number | null,
  initialPreviewUrl: string | null,
  state: UploadState,
): void {
  const { photoId, previewUrl, setPhotoId, setPreviewUrl } = state;
  useEffect(() => {
    if (photoId !== null || previewUrl !== null) return;
    if (typeof initialPhotoId === 'number') setPhotoId(String(initialPhotoId));
    else if (typeof initialPhotoId === 'string' && initialPhotoId.length > 0) setPhotoId(initialPhotoId);
    if (typeof initialPreviewUrl === 'string' && initialPreviewUrl.length > 0) {
      setPreviewUrl(initialPreviewUrl);
    }
  }, [initialPhotoId, initialPreviewUrl, photoId, previewUrl, setPhotoId, setPreviewUrl]);
}

function pickPhoto(state: UploadState, inert: boolean): void {
  if (inert) return;
  state.setPendingFile({ ...PICKED_STUB_PHOTO });
  state.idempotencyKeyRef.current = makeIdempotencyKey();
  state.setPreviewUrl(PICKED_STUB_PHOTO.uri);
  state.setErrorMessage(null);
}

function toggleConsent(state: UploadState, inert: boolean): void {
  if (inert) return;
  const next = !state.consent;
  state.setConsent(next);
  if (next) state.setErrorMessage(null);
}

type UploadOutcome =
  | { kind: 'photo'; photo: UploadedPhoto }
  | { kind: 'rotation' }
  | { kind: 'error'; message: string };

interface UploadContext extends GateDenialHooks {
  clientRef: { current: PhotoUploadRequest };
  uploadPath: string;
  file: PendingPhoto;
  key: string;
}

async function performUpload(ctx: UploadContext): Promise<UploadOutcome> {
  const form = new FormData();
  const filePart: unknown = { uri: ctx.file.uri, name: ctx.file.name, type: ctx.file.mimeType };
  form.append('file', filePart as Blob);
  form.append('consent', 'true');
  form.append('idempotencyKey', ctx.key);
  try {
    const body: unknown = await ctx.clientRef.current.request<unknown>(ctx.uploadPath, {
      method: 'POST',
      body: form,
    });
    if (body === undefined) {
      // Client-side rotation redirect: nothing was sent. Forward to the prop
      // as well (T144): an injected client's own callback may be a no-op.
      ctx.onRotationRequiredRef.current?.(ROTATION_ROUTE);
      return { kind: 'rotation' };
    }
    await persistSessionIfPresent(body);
    const uploaded = parseUploadedPhoto(body, false);
    return uploaded === null ? { kind: 'error', message: UPLOAD_RETRY_MESSAGE } : { kind: 'photo', photo: uploaded };
  } catch (error: unknown) {
    return uploadFailure(error, ctx);
  }
}

function uploadFailure(error: unknown, ctx: UploadContext): UploadOutcome {
  // Retry-safe replay (T110, FR-116): the same key already produced a photo,
  // so adopt the first `photoId` instead of filing a duplicate.
  const replayed = replayedPhotoOf(error);
  if (replayed !== null) return { kind: 'photo', photo: replayed };
  // T144: forward authoritative gate denials even when the (possibly
  // injected) client's own callbacks are no-ops.
  forwardGateDenial(error, ctx);
  return { kind: 'error', message: describePhotoUploadError(error) };
}

function applyOutcome(
  outcome: UploadOutcome,
  state: UploadState,
  onPhotoUploaded: ((photo: UploadedPhoto) => void) | undefined,
): void {
  if (outcome.kind === 'rotation') {
    state.setErrorMessage(ROTATION_REQUIRED_MESSAGE);
    return;
  }
  if (outcome.kind === 'error') {
    state.setErrorMessage(outcome.message);
    return;
  }
  state.setPhotoId(outcome.photo.photoId);
  if (outcome.photo.previewUrl !== null) state.setPreviewUrl(outcome.photo.previewUrl);
  if (onPhotoUploaded !== undefined) onPhotoUploaded(outcome.photo);
}

function startUpload(props: PhotoUploadProps, state: UploadState, refs: GateRefs): void {
  if ((props.disabled ?? false) || state.uploading) return;
  if (!state.consent) {
    // FR-123: consent=true is required; reject locally with no network call
    // and no state change to the draft.
    state.setErrorMessage(CONSENT_REQUIRED_MESSAGE);
    return;
  }
  // No picked file yet (e.g. contract-driven flows): upload a valid default
  // payload so the server decides instead of the client guessing.
  const file: PendingPhoto = state.pendingFile ?? DEFAULT_UPLOAD_PHOTO;
  const precheck = validatePhotoFile(file);
  if (precheck !== null) {
    state.setErrorMessage(precheck);
    return;
  }
  const ctx: UploadContext = {
    ...refs,
    uploadPath: props.uploadPath ?? PHOTO_UPLOAD_PATH,
    file,
    key: state.idempotencyKeyRef.current,
  };
  state.setUploading(true);
  state.setErrorMessage(null);
  void performUpload(ctx)
    .then((outcome) => applyOutcome(outcome, state, props.onPhotoUploaded))
    .finally(() => state.setUploading(false));
}

export interface PhotoUploadState extends UploadState {
  inert: boolean;
  pick: () => void;
  toggleConsent: () => void;
  upload: () => void;
}

export function usePhotoUpload(props: PhotoUploadProps): PhotoUploadState {
  const state = useUploadState(props.initialPhotoId ?? null, props.initialPreviewUrl ?? null);
  const refs = useGateRefs(props);
  useResumeAdoption(props.initialPhotoId ?? null, props.initialPreviewUrl ?? null, state);
  const inert = (props.disabled ?? false) || state.uploading;
  return {
    ...state,
    inert,
    pick: () => pickPhoto(state, inert),
    toggleConsent: () => toggleConsent(state, inert),
    upload: () => startUpload(props, state, refs),
  };
}
