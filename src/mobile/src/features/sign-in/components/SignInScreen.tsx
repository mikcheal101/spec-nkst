// Sign-in screen for feature 019 (member mobile onboarding, US1).
// FR-001: a provisioned member signs in with username plus temporary password.
// FR-013/FR-015: errors are non-disclosing and rate-limit denials show retry
// guidance. One shared src/mobile/ codebase serves iOS and Android.
// Strict TS: no `any`. Layout targets 375 px; touch targets meet WCAG AA (44 px).
// Group C visual convergence (002-left): navy header with accent band, logo
// chip, white bottom-sheet card, centered titles, left-glyph inputs, password
// eye toggle, accent CTA, focused/error borders per the 006 kit.
// Layers: transport and copy live under api/, form state under hooks/, fields
// and chrome under components/ (028-platform-stabilization T112: feature
// split keeps this file under 180 lines and every function under 35).
// T038: member-only sign-in. Guests use the web portal and biometric sign-in
// is not part of the member mobile scope.

import { KeyboardAvoidingView, Platform, ScrollView, View } from 'react-native';
import { SignInFormFields } from './SignInFields';
import { SignInError, SignInHeader, SignInSubmitButton } from './SignInViews';
import { useSignInForm } from '../hooks/useSignInForm';
import { styles } from './SignInScreen.styles';
import type { AuthSession } from '../../../api/types';
import type { SignInRequest } from '../api/signInApi';

// Preserved public surface lives on the feature entry point (`index.ts`);
// views export components only so the one-way layer flow holds.

export interface SignInScreenProps {
  /** Rotation-gated API client used for the A1 request. */
  client: SignInRequest;
  /** Called with the limited session on A1 success (`rotationRequired: true`). */
  onSuccess: (session: AuthSession) => void;
  /** Optional extra hook fired when A1 success reports a limited session. */
  onRotationRequired?: () => void;
}

export const SignInScreen = ({
  client,
  onSuccess,
  onRotationRequired,
}: SignInScreenProps) => {
  const form = useSignInForm(client, onSuccess, onRotationRequired);
  return (
    <KeyboardAvoidingView
      style={styles.flex}
      behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
      keyboardVerticalOffset={Platform.OS === 'ios' ? 64 : 0}
    >
      <SignInHeader />
      <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
        <View testID="signin-sheet" style={styles.sheet}>
          <SignInFormFields form={form} />
          <SignInError message={form.errorMessage} />
          <SignInSubmitButton submitting={form.submitting} onSubmit={form.submit} />
        </View>
      </ScrollView>
    </KeyboardAvoidingView>
  );
};
