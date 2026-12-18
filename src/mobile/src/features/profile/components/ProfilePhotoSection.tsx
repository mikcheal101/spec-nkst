// Photo section for the T133 profile editor: preview, pick/upload actions,
// and the explicit consent row. Mirrors the onboarding photo consent
// (unchecked by default, upload rejected locally until the member opts in).
// Split out of ProfileView.tsx so both view files stay under the 180-line
// ceiling. Strict TS: no `any`.

import { Image, Pressable, StyleSheet, Text, View } from 'react-native';

import { ActionBar, MIN_TOUCH_TARGET } from '../../../components/ui';
import { colors, radius, spacing, typography } from '../../../theme/tokens';

/** Photo control state and handlers owned by the caller. */
export interface ProfilePhotoControl {
  readonly previewUri: string | null;
  readonly uploading?: boolean;
  readonly errorMessage?: string | null;
  /** Explicit member consent; never assumed true. */
  readonly consent: boolean;
  readonly onPick: () => void;
  readonly onToggleConsent: () => void;
  readonly onUpload: () => void;
}

const PHOTO_HINT = 'JPG, JPEG, PNG, or WEBP. 10 KB to 5 MB.';

/** Accessible name of the consent checkbox (matches /photo consent/i). */
const CONSENT_LABEL = 'Photo consent for church use';

const CONSENT_TEXT = 'I give consent for the church to use my passport photo on my member profile.';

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

function ConsentRow({ photo, uploading }: { photo: ProfilePhotoControl; uploading: boolean }) {
  return (
    <Pressable
      testID="profile-photo-consent"
      style={styles.consentRow}
      onPress={photo.onToggleConsent}
      disabled={uploading}
      hitSlop={8}
      accessibilityRole="checkbox"
      accessibilityLabel={CONSENT_LABEL}
      accessibilityState={{ checked: photo.consent, disabled: uploading }}
    >
      <View style={[styles.consentBox, photo.consent && styles.consentBoxChecked]}>
        {photo.consent ? (
          <Text style={styles.consentTick} accessibilityElementsHidden>
            ✓
          </Text>
        ) : null}
      </View>
      <Text style={styles.consentText}>{CONSENT_TEXT}</Text>
    </Pressable>
  );
}

function PhotoPreview({ uri }: { uri: string | null }) {
  if (uri === null) {
    return (
      <View testID="profile-photo-placeholder" style={[styles.photo, styles.photoEmpty]}>
        <Text style={styles.caption}>No photo</Text>
      </View>
    );
  }
  return (
    <Image
      testID="profile-photo-preview"
      source={{ uri }}
      style={styles.photo}
      accessibilityLabel="Passport photo preview"
    />
  );
}

/** Renders the passport photo control with its consent row and error line. */
export function ProfilePhotoSection({ photo }: { photo: ProfilePhotoControl }) {
  const uploading = photo.uploading === true;
  return (
    <View style={styles.photoBlock}>
      <Text style={styles.sectionLabel}>Passport photo</Text>
      <View style={styles.photoRow}>
        <PhotoPreview uri={photo.previewUri} />
        <View style={styles.photoActions}>
          <PhotoActions photo={photo} uploading={uploading} />
        </View>
      </View>
      <Text style={styles.caption}>{PHOTO_HINT}</Text>
      <ConsentRow photo={photo} uploading={uploading} />
      {photo.errorMessage ? (
        <Text testID="profile-photo-error" style={styles.error} accessibilityRole="alert">
          {photo.errorMessage}
        </Text>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  photoBlock: { gap: spacing.control },
  sectionLabel: { fontSize: typography.body, fontWeight: 'bold', color: colors.text },
  photoRow: { flexDirection: 'row', alignItems: 'center', gap: spacing.control },
  photo: {
    width: 88,
    height: 88,
    borderRadius: radius.control,
    backgroundColor: colors.surfaceMuted,
    borderWidth: 1,
    borderColor: colors.line,
  },
  photoEmpty: { alignItems: 'center', justifyContent: 'center' },
  photoActions: { flex: 1 },
  caption: { fontSize: typography.caption, color: colors.textSecondary },
  consentRow: {
    flexDirection: 'row',
    alignItems: 'center',
    minHeight: MIN_TOUCH_TARGET,
  },
  consentBox: {
    width: 24,
    height: 24,
    borderColor: colors.textSecondary,
    borderWidth: 1,
    borderRadius: radius.control,
    marginRight: spacing.control,
    alignItems: 'center',
    justifyContent: 'center',
  },
  consentBoxChecked: { borderColor: colors.primary, borderWidth: 2 },
  consentTick: { fontSize: typography.body, color: colors.primary },
  consentText: { flex: 1, fontSize: typography.body, flexShrink: 1 },
  error: { fontSize: typography.caption, color: colors.error },
});
