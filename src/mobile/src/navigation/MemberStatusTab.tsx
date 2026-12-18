// Member status tab content (028-platform-stabilization T112/T133): the
// verification branches plus the member profile editor. The shell renders
// this tab for the status route; guests and unverified members see the
// verification branches only, verified members additionally see the editor.
// The profile feature is imported through its barrel only.
// Hydration: the editor reads the signed-in profile, validates the draft,
// saves it with feedback, and uploads the passport photo. The gated client is
// injected when the caller has one; otherwise the stored member session is
// resolved inside the profile container (never kept in this view's state).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { ProfileView, useMemberProfileContainer, type ProfileRequest } from '../features/profile';
import { StatusScreen } from '../features/status';
import type { VerificationStatusObject } from '../api/types';
import { StyleSheet, View } from 'react-native';

export interface MemberStatusTabProps {
  /** Verification object for the status branches; null while loading. */
  readonly status: VerificationStatusObject | null;
  /** True once the member is verified; gates the profile editor. */
  readonly verified: boolean;
  /** Navigate back to sign-in from the session-expired branch. */
  readonly onSignIn?: () => void;
  /** V5 idempotent resubmit intent (`rejected` -> `pending_verification`). */
  readonly onResubmit?: () => void;
  /** Navigate into onboarding from `onboarding_incomplete`. */
  readonly onStartOnboarding?: () => void;
  /** Optional gated transport; the stored member session is used when absent. */
  readonly client?: ProfileRequest;
}

/**
 * Renders the verification branches (all statuses) and, once verified, the
 * profile editor below them. Fail-closed: the editor never mounts, and no
 * profile read runs, until the backend-verified decision arrives.
 */
export function MemberStatusTab(props: MemberStatusTabProps) {
  const canEditProfile = props.verified && props.status !== null;
  const profile = useMemberProfileContainer({
    enabled: canEditProfile,
    client: props.client,
    // A shell-injected client already routes a 401 to the shell's
    // session-expired branch, so forwarding it again would navigate twice.
    // Without one the container owns the stored-session transport and must
    // forward the denial itself.
    onSessionExpired: props.client === undefined ? props.onSignIn : undefined,
  });
  return (
    <>
      <View testID="status-region" style={canEditProfile ? styles.statusCompact : styles.statusFull}>
        <StatusScreen
          status={props.status}
          onSignIn={props.onSignIn}
          onResubmit={props.onResubmit}
          onStartOnboarding={props.onStartOnboarding}
        />
      </View>
      {canEditProfile ? (
        <ProfileView
          profile={profile.profile}
          fields={profile.fields}
          fieldErrors={profile.fieldErrors}
          photo={profile.photo}
          saving={profile.saving}
          feedback={profile.feedback}
          onChangeField={profile.onChangeField}
          onSave={profile.onSave}
        />
      ) : null}
    </>
  );
}

const styles = StyleSheet.create({
  // The profile editor owns the tab once it mounts: the status branches keep
  // a short, scrollable region so the form keeps a usable viewport.
  statusCompact: { maxHeight: 240 },
  statusFull: { flex: 1 },
});
