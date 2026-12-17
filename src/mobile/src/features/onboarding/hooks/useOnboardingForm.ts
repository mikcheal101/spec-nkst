// Onboarding form composition (028-platform-stabilization T009: split out of
// OnboardingScreen.tsx so every function stays under 35 lines).

import { useRef, useState } from 'react';
import type { UploadedPhoto } from '../api/model';
import { makeIdempotencyKey, type OnboardingRequest, type OnboardingScreenProps } from '../api/model';
import type { OnboardingFields } from '../validation/fields';
import { useDraftResume } from './useDraftResume';
import { useOnboardingActions } from './useOnboardingActions';
import { useOnboardingFields } from './useOnboardingFields';
import { useOnboardingTransport } from './useOnboardingTransport';

export interface OnboardingForm extends OnboardingFields {
  setField: <K extends keyof OnboardingFields>(key: K, value: OnboardingFields[K]) => void;
  onPhotoUploaded: (photo: UploadedPhoto) => void;
  photoClient: OnboardingRequest;
  loading: boolean;
  missingFields: readonly string[] | null;
  error: string | null;
  success: string | null;
  savedNotice: string | null;
  busy: boolean;
  saveDraft: () => void;
  submit: () => void;
}

function useOnboardingStatus() {
  const [loading, setLoading] = useState(true);
  const [missingFields, setMissingFields] = useState<readonly string[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [savedNotice, setSavedNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  return {
    loading, setLoading, missingFields, setMissingFields, error, setError,
    success, setSuccess, savedNotice, setSavedNotice, busy, setBusy,
  };
}

export function useOnboardingForm(props: OnboardingScreenProps): OnboardingForm {
  const transport = useOnboardingTransport(props);
  const fieldState = useOnboardingFields();
  const status = useOnboardingStatus();
  const draftKeyRef = useRef<string>(makeIdempotencyKey());
  const submitKeyRef = useRef<string>(makeIdempotencyKey());
  useDraftResume({
    ...transport,
    applyDraft: fieldState.applyDraft,
    setLoading: status.setLoading,
    setError: status.setError,
  });
  const actions = useOnboardingActions({
    transport,
    fields: fieldState.fields,
    draftKeyRef,
    submitKeyRef,
    status,
  });
  return {
    ...fieldState.fields,
    setField: fieldState.setField,
    onPhotoUploaded: fieldState.applyPhoto,
    photoClient: transport.clientRef.current,
    loading: status.loading,
    missingFields: status.missingFields,
    error: status.error,
    success: status.success,
    savedNotice: status.savedNotice,
    busy: status.busy,
    saveDraft: actions.saveDraft,
    submit: actions.submit,
  };
}
