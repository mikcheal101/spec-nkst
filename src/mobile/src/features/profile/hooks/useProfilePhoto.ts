// Photo control for the T133 profile container: pick (E2E stub or the
// platform stand-in), local pre-check, and one multipart upload with explicit
// consent and a stable idempotency key. The picked URI is display state only;
// no image bytes or tokens are logged.

import { useCallback, useRef, useState } from 'react';

import type { ProfileRequest } from '../api/profileApi';
import { makePhotoIdempotencyKey } from '../api/profilePhotoApi';
import { validateProfilePhoto } from '../validation/profileValidation';
import {
  PHOTO_CONSENT_REQUIRED_MESSAGE,
  PHOTO_PICKER_UNAVAILABLE_MESSAGE,
  PHOTO_REQUIRED_MESSAGE,
  pickProfilePhoto,
  type PickedProfilePhoto,
} from './profileContainerModel';
import {
  uploadPickedPhoto,
  type MemberProfileFeedback,
  type PhotoSetters,
} from './profileContainerActions';

/** Photo control state and handlers handed to ProfileView. */
export interface MemberProfilePhotoControl {
  readonly previewUri: string | null;
  readonly uploading: boolean;
  readonly errorMessage: string | null;
  /** Explicit member consent for church use of the photo; starts false. */
  readonly consent: boolean;
  readonly onPick: () => void;
  readonly onToggleConsent: () => void;
  readonly onUpload: () => void;
}

/** Option slots the photo control reads from the container options. */
export interface PhotoOptions {
  picker?: () => PickedProfilePhoto | null;
  photoClient?: ProfileRequest;
  /** Initial consent state (tests); the member must opt in, so it never defaults to true. */
  consent?: boolean;
}

interface PhotoState {
  previewUri: string | null;
  uploading: boolean;
  errorMessage: string | null;
  consent: boolean;
  setPreviewUri: (uri: string) => void;
  setUploading: (uploading: boolean) => void;
  setErrorMessage: (message: string | null) => void;
  setConsent: (consent: boolean) => void;
  pendingPhoto: { current: PickedProfilePhoto | null };
  idempotencyKey: { current: string };
  uploadingRef: { current: boolean };
}

function usePhotoState(initialConsent: boolean): PhotoState {
  const [previewUri, setPreviewUri] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [consent, setConsent] = useState(initialConsent);
  const pendingPhoto = useRef<PickedProfilePhoto | null>(null);
  const idempotencyKey = useRef(makePhotoIdempotencyKey());
  const uploadingRef = useRef(false);
  return {
    previewUri,
    uploading,
    errorMessage,
    consent,
    setPreviewUri,
    setUploading,
    setErrorMessage,
    setConsent,
    pendingPhoto,
    idempotencyKey,
    uploadingRef,
  };
}

function usePickPhoto(state: PhotoState, options: { current: PhotoOptions }): () => void {
  return useCallback((): void => {
    const picked = (options.current.picker ?? pickProfilePhoto)();
    if (picked === null) {
      state.setErrorMessage(PHOTO_PICKER_UNAVAILABLE_MESSAGE);
      return;
    }
    state.pendingPhoto.current = picked;
    state.idempotencyKey.current = makePhotoIdempotencyKey();
    state.setPreviewUri(picked.uri);
    state.setErrorMessage(null);
  }, [options, state]);
}

/** Explicit opt-in only: toggling on clears a pending consent error. */
function useToggleConsent(state: PhotoState): () => void {
  return useCallback((): void => {
    const next = !state.consent;
    state.setConsent(next);
    if (next) state.setErrorMessage(null);
  }, [state]);
}

function photoSettersOf(
  state: PhotoState,
  setFeedback: (feedback: MemberProfileFeedback | null) => void,
): PhotoSetters {
  return {
    setPhotoError: state.setErrorMessage,
    setPreviewUri: state.setPreviewUri,
    setFeedback,
  };
}

/** Starts one upload and clears the busy ref when it settles. */
function startPickedUpload(args: {
  target: ProfileRequest;
  file: PickedProfilePhoto;
  consent: boolean;
  key: string;
  state: PhotoState;
  setFeedback: (feedback: MemberProfileFeedback | null) => void;
}): void {
  args.state.uploadingRef.current = true;
  args.state.setUploading(true);
  args.state.setErrorMessage(null);
  args.setFeedback(null);
  void uploadPickedPhoto(
    args.target,
    args.file,
    args.key,
    args.consent,
    photoSettersOf(args.state, args.setFeedback),
  ).finally(() => {
    args.state.uploadingRef.current = false;
    args.state.setUploading(false);
  });
}

function useUploadPhoto(
  client: ProfileRequest | null,
  options: { current: PhotoOptions },
  state: PhotoState,
  setFeedback: (feedback: MemberProfileFeedback | null) => void,
): () => void {
  return useCallback((): void => {
    if (state.uploadingRef.current) return;
    const file = state.pendingPhoto.current;
    if (file === null) {
      state.setErrorMessage(PHOTO_REQUIRED_MESSAGE);
      return;
    }
    const precheck = validateProfilePhoto(file);
    if (precheck !== null) {
      state.setErrorMessage(precheck);
      return;
    }
    if (!state.consent) {
      state.setErrorMessage(PHOTO_CONSENT_REQUIRED_MESSAGE);
      return;
    }
    const target = options.current.photoClient ?? client;
    if (target === null) return;
    startPickedUpload({
      target,
      file,
      consent: state.consent,
      key: state.idempotencyKey.current,
      state,
      setFeedback,
    });
  }, [client, options, setFeedback, state]);
}

export function useProfilePhoto(
  client: ProfileRequest | null,
  options: { current: PhotoOptions },
  setFeedback: (feedback: MemberProfileFeedback | null) => void,
): MemberProfilePhotoControl {
  const state = usePhotoState(options.current.consent ?? false);
  const onPick = usePickPhoto(state, options);
  const onToggleConsent = useToggleConsent(state);
  const onUpload = useUploadPhoto(client, options, state, setFeedback);
  return {
    previewUri: state.previewUri,
    uploading: state.uploading,
    errorMessage: state.errorMessage,
    consent: state.consent,
    onPick,
    onToggleConsent,
    onUpload,
  };
}
