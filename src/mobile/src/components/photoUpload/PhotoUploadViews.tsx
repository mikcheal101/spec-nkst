// Photo upload sub-views (028-platform-stabilization T009: split out of
// PhotoUpload.tsx so each function stays under 35 lines and the file under
// 180). One shared src/mobile/ codebase serves iOS and Android.
// Strict TS: no `any`.

import { ActivityIndicator, Image, Pressable, Text, View } from 'react-native';
import { PHOTO_CONSENT_LABEL } from './model';
import type { PendingPhoto } from './model';
import { styles } from './styles';

interface PickButtonProps {
  pendingFile: PendingPhoto | null;
  inert: boolean;
  onPress: () => void;
}

export function PickButton({ pendingFile, inert, onPress }: PickButtonProps) {
  return (
    <Pressable
      testID="photo-pick-button"
      style={styles.pickButton}
      onPress={onPress}
      disabled={inert}
      hitSlop={8}
      accessibilityRole="button"
      accessibilityLabel="Choose passport photo"
      accessibilityState={{ disabled: inert }}
    >
      <Text style={styles.pickButtonText}>
        {pendingFile === null ? 'Choose photo' : 'Choose a different photo'}
      </Text>
    </Pressable>
  );
}

interface ConsentRowProps {
  consent: boolean;
  inert: boolean;
  onPress: () => void;
}

export function ConsentRow({ consent, inert, onPress }: ConsentRowProps) {
  return (
    <Pressable
      style={styles.consentRow}
      onPress={onPress}
      disabled={inert}
      hitSlop={8}
      accessibilityRole="checkbox"
      accessibilityLabel={PHOTO_CONSENT_LABEL}
      accessibilityState={{ checked: consent, disabled: inert }}
    >
      <View style={[styles.consentBox, consent && styles.consentBoxChecked]}>
        {consent && (
          <Text style={styles.consentTick} accessibilityElementsHidden>
            ✓
          </Text>
        )}
      </View>
      <Text style={styles.consentText}>
        I give photo consent for the church to use my passport photo for member onboarding.
      </Text>
    </Pressable>
  );
}

interface UploadButtonProps {
  uploading: boolean;
  inert: boolean;
  onPress: () => void;
}

export function UploadButton({ uploading, inert, onPress }: UploadButtonProps) {
  return (
    <Pressable
      testID="photo-upload-button"
      style={[styles.uploadButton, inert && styles.buttonDisabled]}
      onPress={onPress}
      disabled={inert}
      hitSlop={8}
      accessibilityRole="button"
      accessibilityLabel="Upload passport photo"
      accessibilityState={{ disabled: inert }}
    >
      {uploading ? (
        <ActivityIndicator size="small" />
      ) : (
        <Text style={styles.buttonText}>Upload photo</Text>
      )}
    </Pressable>
  );
}

export function PhotoPreview({ uri }: { uri: string | null }) {
  if (uri === null) return null;
  return (
    <View testID="photo-preview" style={styles.preview} accessibilityLabel="Passport photo preview">
      <Image
        source={{ uri }}
        style={styles.previewImage}
        accessibilityLabel="Passport photo preview"
      />
    </View>
  );
}
