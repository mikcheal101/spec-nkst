// Sign-in chrome (028-platform-stabilization T009: split out of
// SignInScreen.tsx).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { ActivityIndicator, Pressable, Text, View } from 'react-native';
import { colors } from '../../../theme/tokens';
import { ChurchIcon } from '../../../components/icons/ChurchIcon';
import { styles } from './SignInScreen.styles';

export function SignInHeader() {
  return (
    <>
      <View testID="signin-header" style={styles.header}>
        <View style={styles.logoChip}>
          <ChurchIcon decorative size={28} color={colors.navy} testID="signin-logo-icon" />
        </View>
        <Text style={styles.title} accessibilityRole="header">
          Member sign-in
        </Text>
        <Text style={styles.subtitle}>Sign in with the temporary password your church gave you.</Text>
      </View>
      <View style={styles.headerBand} />
    </>
  );
}

export function SignInError({ message }: { message: string | null }) {
  if (message === null) return null;
  return (
    <Text
      testID="signin-error"
      style={styles.error}
      accessibilityRole="alert"
      accessibilityLiveRegion="polite"
    >
      {message}
    </Text>
  );
}

export function SignInSubmitButton({
  submitting,
  onSubmit,
}: {
  submitting: boolean;
  onSubmit: () => void;
}) {
  return (
    <Pressable
      testID="signin-submit"
      style={[styles.submitButton, submitting && styles.submitButtonDisabled]}
      onPress={onSubmit}
      disabled={submitting}
      accessibilityRole="button"
      accessibilityLabel="Sign in"
      accessibilityState={{ disabled: submitting }}
    >
      {submitting ? (
        <ActivityIndicator size="small" />
      ) : (
        <Text style={styles.submitText}>Sign in</Text>
      )}
    </Pressable>
  );
}

// T038/T112: the guest entry (`signin-continue-guest`) and the biometric
// placeholder (`signin-biometric-slot`) were removed. Guests use the web
// portal and biometric sign-in is not part of the member mobile scope.
