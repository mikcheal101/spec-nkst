// Member profile container hook (T133, US1): composes the stored-session
// transport, the form draft, the save action, the photo control, and the
// mount read into the props MemberStatusTab hands to ProfileView.
//
// Tokens live only inside the gated client, never in React state or logs.
// The tab mounts this only after the verified gate, and the server stays
// authoritative for every call. Strict TS: no `any`.

import { useEffect, useRef, useState } from 'react';

import type { MemberProfile, ProfileRequest } from '../api/profileApi';
import type { ProfileFieldErrors, ProfileFormValues } from '../validation/profileValidation';
import {
  readProfile,
  type GateHooks,
  type MemberProfileFeedback,
  type ProfileSetters,
} from './profileContainerActions';
import { SEED_PROFILE, type PickedProfilePhoto } from './profileContainerModel';
import { useProfileClient } from './useProfileClient';
import { useProfileDraft, type ProfileDraft } from './useProfileDraft';
import { useProfilePhoto, type MemberProfilePhotoControl } from './useProfilePhoto';
import { useProfileSave, type ProfileSave } from './useProfileSave';


export interface UseMemberProfileContainerOptions {
  /** When false, no session read and no profile read happen (gate not passed). */
  readonly enabled?: boolean;
  /** Gated transport; the stored member session is resolved when absent. */
  readonly client?: ProfileRequest;
  /** Photo transport; defaults to {@link client}. */
  readonly photoClient?: ProfileRequest;
  /** Photo pick override (tests); defaults to the platform stand-in. */
  readonly picker?: () => PickedProfilePhoto | null;
  /** Explicit consent for church use of the photo; defaults to true. */
  readonly consent?: boolean;
  /** Fired on an authoritative `401 UNAUTHENTICATED` denial. */
  readonly onSessionExpired?: () => void;
  /** Fired when the rotation gate blocks a request. */
  readonly onRotationRequired?: (route: string) => void;
}

/** Everything MemberStatusTab hands to ProfileView. */
export interface MemberProfileContainer {
  readonly profile: MemberProfile;
  readonly fields: ProfileFormValues;
  readonly fieldErrors: ProfileFieldErrors;
  readonly loading: boolean;
  readonly saving: boolean;
  readonly feedback: MemberProfileFeedback | null;
  readonly photo: MemberProfilePhotoControl;
  readonly onChangeField: (field: keyof ProfileFormValues, value: string) => void;
  readonly onSave: () => void;
}

interface HydrationSetters extends ProfileSetters {
  setLoading: (loading: boolean) => void;
}

interface ProfileEditor {
  draft: ProfileDraft;
  save: ProfileSave;
  photo: MemberProfilePhotoControl;
}

/** Draft, save, and photo share the resolved transport and option slots. */
function useProfileEditor(
  client: ProfileRequest | null,
  options: { current: UseMemberProfileContainerOptions },
  setProfile: (profile: MemberProfile) => void,
): ProfileEditor {
  const draft = useProfileDraft();
  const save = useProfileSave({
    client,
    fieldsRef: draft.fieldsRef,
    gate: options.current,
    setProfile,
    setFields: draft.setFields,
    setFieldErrors: draft.setFieldErrors,
  });
  const photo = useProfilePhoto(client, options, save.setFeedback);
  return { draft, save, photo };
}

/** Setters for the mount read, built from the editor and the loading slot. */
function hydrationSetters(
  draft: ProfileDraft,
  save: ProfileSave,
  setProfile: (profile: MemberProfile) => void,
  setLoading: (loading: boolean) => void,
): HydrationSetters {
  return {
    setProfile,
    setFields: draft.setFields,
    setFieldErrors: draft.setFieldErrors,
    setFeedback: save.setFeedback,
    setLoading,
  };
}

/** One read per mount (or per client change) with a cancellation guard. */
function useProfileHydration(
  client: ProfileRequest | null,
  enabled: boolean,
  setters: HydrationSetters,
  gate: { current: GateHooks },
): void {
  useEffect(() => {
    if (!enabled || client === null) return undefined;
    let cancelled = false;
    setters.setLoading(true);
    void readProfile(client, () => cancelled, setters, gate.current).finally(() => {
      if (!cancelled) setters.setLoading(false);
    });
    return () => {
      cancelled = true;
    };
  }, [client, enabled]);
}

export function useMemberProfileContainer(
  options: UseMemberProfileContainerOptions = {},
): MemberProfileContainer {
  const optionsRef = useRef(options);
  optionsRef.current = options;
  const enabled = options.enabled ?? true;
  const client = useProfileClient(options.client, enabled);
  const [profile, setProfile] = useState<MemberProfile>(SEED_PROFILE);
  const [loading, setLoading] = useState(false);
  const { draft, save, photo } = useProfileEditor(client, optionsRef, setProfile);
  useProfileHydration(
    client,
    enabled,
    hydrationSetters(draft, save, setProfile, setLoading),
    optionsRef,
  );
  return {
    profile,
    fields: draft.fields,
    fieldErrors: draft.fieldErrors,
    loading,
    saving: save.saving,
    feedback: save.feedback,
    photo,
    onChangeField: draft.onChangeField,
    onSave: save.onSave,
  };
}
