// Save action for the T133 profile container: validates the draft, sends one
// update through the gated transport, and owns the feedback line and the
// double-tap guard. A failed save keeps the draft for a retry.

import { useCallback, useRef, useState } from 'react';

import type { MemberProfile, ProfileRequest } from '../api/profileApi';
import {
  validateProfileForm,
  type ProfileFieldErrors,
  type ProfileFormValues,
} from '../validation/profileValidation';
import { PROFILE_NOT_LOADED_MESSAGE, PROFILE_VALIDATION_MESSAGE } from './profileContainerModel';
import {
  saveProfile,
  type GateHooks,
  type MemberProfileFeedback,
  type ProfileSetters,
} from './profileContainerActions';

export interface ProfileSaveArgs {
  client: ProfileRequest | null;
  fieldsRef: { current: ProfileFormValues };
  /** True only after one profile read was applied; gates every save. */
  loadedRef: { current: boolean };
  /** Bumped when a save starts so an in-flight read cannot overwrite it. */
  saveEpochRef: { current: number };
  gate: GateHooks;
  setProfile: (profile: MemberProfile) => void;
  setFields: (fields: ProfileFormValues) => void;
  setFieldErrors: (errors: ProfileFieldErrors) => void;
}

export interface ProfileSave {
  saving: boolean;
  feedback: MemberProfileFeedback | null;
  setFeedback: (feedback: MemberProfileFeedback | null) => void;
  onSave: () => void;
}

/** Blocks a save before validation when no profile read succeeded yet. */
function refuseUnloaded(
  loadedRef: { current: boolean },
  setFeedback: (feedback: MemberProfileFeedback | null) => void,
): boolean {
  if (loadedRef.current) return false;
  setFeedback({ tone: 'error', message: PROFILE_NOT_LOADED_MESSAGE });
  return true;
}

export function useProfileSave(args: ProfileSaveArgs): ProfileSave {
  const argsRef = useRef(args);
  argsRef.current = args;
  const [saving, setSaving] = useState(false);
  const [feedback, setFeedback] = useState<MemberProfileFeedback | null>(null);
  const inFlight = useRef(false);
  const onSave = useCallback((): void => {
    const current = argsRef.current;
    if (inFlight.current || current.client === null) return;
    if (refuseUnloaded(current.loadedRef, setFeedback)) return;
    const result = validateProfileForm(current.fieldsRef.current);
    current.setFieldErrors(result.errors);
    if (result.payload === null) {
      setFeedback({ tone: 'error', message: PROFILE_VALIDATION_MESSAGE });
      return;
    }
    const setters: ProfileSetters = {
      setProfile: current.setProfile,
      setFields: current.setFields,
      setFieldErrors: current.setFieldErrors,
      setFeedback,
    };
    inFlight.current = true;
    current.saveEpochRef.current += 1;
    setSaving(true);
    setFeedback(null);
    void saveProfile(current.client, result.payload, setters, current.gate).finally(() => {
      inFlight.current = false;
      setSaving(false);
    });
  }, []);
  return { saving, feedback, setFeedback, onSave };
}
