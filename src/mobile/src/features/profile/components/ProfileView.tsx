// Profile edit view (T035, US1): presentational surface for the signed-in
// member's contact fields plus the passport photo control and status
// feedback. State and transport live outside (hooks/adapters, one-way layer
// flow), so this view renders props only and imports just types from the
// feature's api and validation layers. Shared primitives (FormField, Badge,
// StatusState, ActionBar) keep the layout and accessibility consistent.
// Layout targets 375 px; every control meets the 44 px touch target.
// Strict TS: no `any`.

import { ScrollView, StyleSheet, Text, View, type TextInputProps } from 'react-native';

import { ActionBar, Badge, FormField, StatusState } from '../../../components/ui';
import { colors, spacing, typography } from '../../../theme/tokens';
import type { MemberProfile } from '../api/profileApi';
import type { ProfileFieldErrors, ProfileFormValues } from '../validation/profileValidation';
import { ProfilePhotoSection, type ProfilePhotoControl } from './ProfilePhotoSection';

export type { ProfilePhotoControl } from './ProfilePhotoSection';

type ProfileFeedbackTone = 'success' | 'error' | 'info';

/** One status line rendered after a save or upload attempt. */
interface ProfileFeedback {
  readonly tone: ProfileFeedbackTone;
  readonly message: string;
}

export interface ProfileViewProps {
  /** Current profile, or null while it cannot be read. */
  readonly profile: MemberProfile | null;
  readonly fields: ProfileFormValues;
  readonly fieldErrors?: ProfileFieldErrors;
  readonly photo: ProfilePhotoControl;
  readonly saving?: boolean;
  /** True while the profile read is in flight; locks the form and save. */
  readonly loading?: boolean;
  readonly feedback?: ProfileFeedback | null;
  readonly onChangeField: (field: keyof ProfileFormValues, value: string) => void;
  readonly onSave: () => void;
}

interface ProfileFieldConfig {
  readonly field: keyof ProfileFormValues;
  readonly label: string;
  readonly placeholder: string;
  readonly keyboardType?: TextInputProps['keyboardType'];
  readonly multiline?: boolean;
}

const FIELDS: readonly ProfileFieldConfig[] = [
  { field: 'phone', label: 'Phone', placeholder: '+234 801 234 5678', keyboardType: 'phone-pad' },
  { field: 'email', label: 'Email', placeholder: 'member@example.com', keyboardType: 'email-address' },
  { field: 'address', label: 'Address', placeholder: 'Street, city, region, country', multiline: true },
];

const FEEDBACK_TITLES: Record<ProfileFeedbackTone, string> = {
  success: 'Profile saved',
  error: 'Profile not saved',
  info: 'Profile',
};

/**
 * The form stays locked until a server profile hydrated: while the read runs,
 * after a failed read, and for the id-0 seed. The container also refuses the
 * save, so a locked view can never clear fields it has not seen.
 */
function formLocked(props: ProfileViewProps): boolean {
  return props.loading === true || props.profile === null || props.profile.id <= 0;
}

function ProfileForm({ props, locked }: { props: ProfileViewProps; locked: boolean }) {
  return (
    <View style={styles.form}>
      {FIELDS.map((config) => (
        <FormField
          key={config.field}
          label={config.label}
          testID={`profile-${config.field}`}
          value={props.fields[config.field]}
          onChangeText={(value) => props.onChangeField(config.field, value)}
          error={props.fieldErrors?.[config.field] ?? null}
          placeholder={config.placeholder}
          keyboardType={config.keyboardType}
          multiline={config.multiline}
          editable={!locked}
        />
      ))}
    </View>
  );
}

function FeedbackLine({ feedback }: { feedback: ProfileFeedback | null }) {
  if (feedback === null) return null;
  const state = feedback.tone === 'success' ? 'success' : feedback.tone === 'error' ? 'error' : 'info';
  return (
    <StatusState
      state={state}
      title={FEEDBACK_TITLES[feedback.tone]}
      message={feedback.message}
      testID="profile-feedback"
    />
  );
}

function SaveAction({
  saving,
  locked,
  onSave,
}: {
  saving: boolean;
  locked: boolean;
  onSave: () => void;
}) {
  return (
    <ActionBar
      testID="profile-actions"
      primary={{
        label: saving ? 'Saving...' : 'Save profile',
        onPress: onSave,
        disabled: saving || locked,
        accessibilityHint: 'Saves your phone, email, and address.',
        testID: 'profile-save',
      }}
    />
  );
}

/**
 * Renders the profile editor, or the unavailable surface when the profile
 * cannot be read (the parent renders loading). Save stays disabled until a
 * server profile hydrated and while a save runs; feedback announces politely.
 */
export function ProfileView(props: ProfileViewProps) {
  if (props.profile === null) {
    return (
      <StatusState state="error" title="Profile unavailable" message="Sign in again to load your profile." testID="profile-unavailable" />
    );
  }
  const locked = formLocked(props);
  return (
    <ScrollView testID="profile-scroll" style={styles.flex} contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled" keyboardDismissMode="on-drag">
      <View style={styles.header}>
        <Text style={styles.title} accessibilityRole="header">
          My profile
        </Text>
        <Text style={styles.subtitle}>
          {props.profile.firstName} {props.profile.lastName}
        </Text>
        <Badge label={props.profile.status} tone="info" testID="profile-status" />
      </View>
      <ProfilePhotoSection photo={props.photo} />
      <ProfileForm props={props} locked={locked} />
      <FeedbackLine feedback={props.feedback ?? null} />
      <SaveAction saving={props.saving === true} locked={locked} onSave={props.onSave} />
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  scroll: { padding: spacing.screen, gap: spacing.group },
  header: { gap: spacing.labelGap },
  title: { fontSize: typography.title, fontWeight: 'bold', color: colors.text },
  subtitle: { fontSize: typography.message, color: colors.textSecondary },
  form: { gap: spacing.group },
});
