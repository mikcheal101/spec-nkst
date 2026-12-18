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
  /** Initial photo-consent state (tests); the member must opt in, so it never defaults to true. */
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

/** Refs shared by the read and the save: loaded only after a real read. */
interface HydrationGuard {
  loaded: { current: boolean };
  epoch: { current: number };
}

/** Draft, save, and photo share the resolved transport and option slots. */
function useProfileEditor(
  client: ProfileRequest | null,
  options: { current: UseMemberProfileContainerOptions },
  setProfile: (profile: MemberProfile) => void,
  guard: HydrationGuard,
): ProfileEditor {
  const draft = useProfileDraft();
  const save = useProfileSave({
    client,
    fieldsRef: draft.fieldsRef,
    loadedRef: guard.loaded,
    saveEpochRef: guard.epoch,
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

/**
 * One read per mount (or per client change) with a cancellation guard. The
 * loaded flag is set only when the read was applied, and a read that resolves
 * after a save started is dropped instead of overwriting the saved fields.
 */
function useProfileHydration(
  client: ProfileRequest | null,
  enabled: boolean,
  setters: HydrationSetters,
  gate: { current: GateHooks },
  guard: HydrationGuard,
): void {
  useEffect(() => {
    if (!enabled || client === null) return undefined;
    let cancelled = false;
    const epoch = guard.epoch.current;
    setters.setLoading(true);
    void readProfile(
      client,
      () => cancelled,
      setters,
      gate.current,
      () => guard.epoch.current !== epoch,
    )
      .then((applied) => {
        if (applied && !cancelled) guard.loaded.current = true;
      })
      .finally(() => {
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
  const guardRef = useRef<HydrationGuard>({ loaded: { current: false }, epoch: { current: 0 } });
  const guard = guardRef.current;
  const { draft, save, photo } = useProfileEditor(client, optionsRef, setProfile, guard);
  useProfileHydration(
    client,
    enabled,
    hydrationSetters(draft, save, setProfile, setLoading),
    optionsRef,
    guard,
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
