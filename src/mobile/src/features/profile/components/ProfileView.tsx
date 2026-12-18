// Profile edit view (T035, US1): presentational surface for the signed-in
// member's contact fields plus the passport photo control and status
// feedback. State and transport live outside (hooks/adapters, one-way layer
// flow), so this view renders props only and imports just types from the
// feature's api and validation layers. Shared primitives (FormField, Badge,
// StatusState, ActionBar) keep the layout and accessibility consistent.
// Layout targets 375 px; every control meets the 44 px touch target.
// Strict TS: no `any`.

import { Image, ScrollView, StyleSheet, Text, View, type TextInputProps } from 'react-native';

import { ActionBar, Badge, FormField, StatusState } from '../../../components/ui';
import { colors, radius, spacing, typography } from '../../../theme/tokens';
import type { MemberProfile } from '../api/profileApi';
import type { ProfileFieldErrors, ProfileFormValues } from '../validation/profileValidation';

/** Photo control state and handlers owned by the caller. */
export interface ProfilePhotoControl {
  readonly previewUri: string | null;
  readonly uploading?: boolean;
  readonly errorMessage?: string | null;
  readonly onPick: () => void;
  readonly onUpload: () => void;
}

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

const PHOTO_HINT = 'JPG, JPEG, PNG, or WEBP. 10 KB to 5 MB.';

const FEEDBACK_TITLES: Record<ProfileFeedbackTone, string> = {
  success: 'Profile saved',
  error: 'Profile not saved',
  info: 'Profile',
};

function ProfileForm({ props }: { props: ProfileViewProps }) {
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
        />
      ))}
    </View>
  );
}

function PhotoActions({ photo, uploading }: { photo: ProfilePhotoControl; uploading: boolean }) {
  return (
    <ActionBar
      testID="profile-photo-actions"
      secondary={{
        label: 'Choose photo',
        onPress: photo.onPick,
        disabled: uploading,
        testID: 'profile-photo-pick',
      }}
      primary={{
        label: uploading ? 'Uploading...' : 'Upload photo',
        onPress: photo.onUpload,
        disabled: uploading || photo.previewUri === null,
        testID: 'profile-photo-upload',
      }}
    />
  );
}

function PhotoControl({ photo }: { photo: ProfilePhotoControl }) {
  const uploading = photo.uploading === true;
  return (
    <View style={styles.photoBlock}>
      <Text style={styles.sectionLabel}>Passport photo</Text>
      <View style={styles.photoRow}>
        {photo.previewUri === null ? (
          <View testID="profile-photo-placeholder" style={[styles.photo, styles.photoEmpty]}>
            <Text style={styles.subtitle}>No photo</Text>
          </View>
        ) : (
          <Image
            testID="profile-photo-preview"
            source={{ uri: photo.previewUri }}
            style={styles.photo}
            accessibilityLabel="Passport photo preview"
          />
        )}
        <View style={styles.photoActions}>
          <PhotoActions photo={photo} uploading={uploading} />
        </View>
      </View>
      <Text style={styles.caption}>{PHOTO_HINT}</Text>
      {photo.errorMessage ? (
        <Text testID="profile-photo-error" style={styles.error} accessibilityRole="alert">
          {photo.errorMessage}
        </Text>
      ) : null}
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

function SaveAction({ saving, onSave }: { saving: boolean; onSave: () => void }) {
  return (
    <ActionBar
      testID="profile-actions"
      primary={{
        label: saving ? 'Saving...' : 'Save profile',
        onPress: onSave,
        disabled: saving,
        accessibilityHint: 'Saves your phone, email, and address.',
        testID: 'profile-save',
      }}
    />
  );
}

/**
 * Renders the profile editor, or the unavailable surface when the profile
 * cannot be read (the parent renders loading). The save action is disabled
 * while a save runs, and feedback announces politely.
 */
export function ProfileView(props: ProfileViewProps) {
  if (props.profile === null) {
    return (
      <StatusState state="error" title="Profile unavailable" message="Sign in again to load your profile." testID="profile-unavailable" />
    );
  }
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
      <PhotoControl photo={props.photo} />
      <ProfileForm props={props} />
      <FeedbackLine feedback={props.feedback ?? null} />
      <SaveAction saving={props.saving === true} onSave={props.onSave} />
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  scroll: { padding: spacing.screen, gap: spacing.group },
  header: { gap: spacing.labelGap },
  title: { fontSize: typography.title, fontWeight: 'bold', color: colors.text },
  subtitle: { fontSize: typography.message, color: colors.textSecondary },
  photoBlock: { gap: spacing.control },
  sectionLabel: { fontSize: typography.body, fontWeight: 'bold', color: colors.text },
  photoRow: { flexDirection: 'row', alignItems: 'center', gap: spacing.control },
  photo: { width: 88, height: 88, borderRadius: radius.control, backgroundColor: colors.surfaceMuted, borderWidth: 1, borderColor: colors.line },
  photoEmpty: { alignItems: 'center', justifyContent: 'center' },
  photoActions: { flex: 1 },
  caption: { fontSize: typography.caption, color: colors.textSecondary },
  error: { fontSize: typography.caption, color: colors.error },
  form: { gap: spacing.group },
});
