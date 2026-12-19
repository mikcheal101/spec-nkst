// Sign-in form fields (028-platform-stabilization T009: split out of
// SignInScreen.tsx so every function stays under 35 lines).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import type { ReactNode } from 'react';
import { Pressable, Text, TextInput, View } from 'react-native';
import { colors } from '../../../theme/tokens';
import { EyeIcon } from '../../../components/icons/EyeIcon';
import { EyeOffIcon } from '../../../components/icons/EyeOffIcon';
import { LockIcon } from '../../../components/icons/LockIcon';
import { UserIcon } from '../../../components/icons/UserIcon';
import { styles } from './SignInScreen.styles';
import type { SignInForm } from '../hooks/useSignInForm';

interface FieldFrameProps {
  label: string;
  labelId: string;
  focused: boolean;
  hasError: boolean;
  glyph: ReactNode;
  children: ReactNode;
}

function FieldFrame({ label, labelId, focused, hasError, glyph, children }: FieldFrameProps) {
  return (
    <>
      <Text style={styles.label} nativeID={labelId}>
        {label}
      </Text>
      <View
        style={[
          styles.fieldRow,
          focused ? styles.fieldRowFocused : undefined,
          hasError ? styles.fieldRowError : undefined,
        ]}
      >
        <View style={styles.glyph}>{glyph}</View>
        {children}
      </View>
    </>
  );
}

interface UsernameFieldProps {
  value: string;
  onChange: (value: string) => void;
  focused: boolean;
  hasError: boolean;
  onFocus: () => void;
  onBlur: () => void;
}

function UsernameField(props: UsernameFieldProps) {
  return (
    <FieldFrame
      label="Username"
      labelId="signin-username-label"
      focused={props.focused}
      hasError={props.hasError}
      glyph={<UserIcon decorative size={20} color={colors.textSecondary} testID="signin-username-icon" />}
    >
      <TextInput
        testID="signin-username"
        accessibilityLabel="Username"
        aria-labelledby="signin-username-label"
        value={props.value}
        onChangeText={props.onChange}
        onFocus={props.onFocus}
        onBlur={props.onBlur}
        style={styles.inputFlex}
        autoCapitalize="none"
        autoCorrect={false}
        // T086 follow-up: `textContentType="none"` (+ `autoComplete="off"`)
        // suppresses the iOS "Save Password?" system sheet that blocks
        // Detox after a 200 OK sign-in.
        textContentType="none"
        autoComplete="off"
        returnKeyType="next"
      />
    </FieldFrame>
  );
}

interface PasswordFieldProps {
  value: string;
  onChange: (value: string) => void;
  focused: boolean;
  hasError: boolean;
  visible: boolean;
  onToggleVisible: () => void;
  onFocus: () => void;
  onBlur: () => void;
  onSubmitEditing: () => void;
}

function PasswordField(props: PasswordFieldProps) {
  return (
    <FieldFrame
      label="Temporary password"
      labelId="signin-password-label"
      focused={props.focused}
      hasError={props.hasError}
      glyph={<LockIcon size={20} color={colors.textSecondary} testID="signin-password-icon" />}
    >
      <TextInput
        testID="signin-temporary-password"
        accessibilityLabel="Temporary password"
        aria-labelledby="signin-password-label"
        value={props.value}
        onChangeText={props.onChange}
        onFocus={props.onFocus}
        onBlur={props.onBlur}
        secureTextEntry={!props.visible}
        style={styles.inputFlex}
        autoCapitalize="none"
        autoCorrect={false}
        // T086 follow-up: `none` (not `password`) so iOS offers no
        // save-password prompt over the post-sign-in tab shell.
        textContentType="none"
        autoComplete="off"
        returnKeyType="done"
        onSubmitEditing={props.onSubmitEditing}
      />
      <PasswordEyeToggle visible={props.visible} onToggle={props.onToggleVisible} />
    </FieldFrame>
  );
}

function PasswordEyeToggle({ visible, onToggle }: { visible: boolean; onToggle: () => void }) {
  return (
    <Pressable
      testID="signin-toggle-password"
      style={styles.eyeToggle}
      onPress={onToggle}
      accessibilityRole="button"
      accessibilityLabel={visible ? 'Hide password' : 'Show password'}
    >
      {visible ? (
        <EyeOffIcon decorative size={20} color={colors.textSecondary} testID="signin-eye-off-icon" />
      ) : (
        <EyeIcon decorative size={20} color={colors.textSecondary} testID="signin-eye-icon" />
      )}
    </Pressable>
  );
}

/** Both credential fields wired to one form state. */
export function SignInFormFields({ form }: { form: SignInForm }) {
  return (
    <>
      <UsernameField
        value={form.username}
        onChange={form.setUsername}
        focused={form.focusedField === 'username'}
        hasError={form.hasError}
        onFocus={() => form.setFocusedField('username')}
        onBlur={() => form.setFocusedField(null)}
      />
      <PasswordField
        value={form.temporaryPassword}
        onChange={form.setTemporaryPassword}
        focused={form.focusedField === 'password'}
        hasError={form.hasError}
        visible={form.showPassword}
        onToggleVisible={() => form.setShowPassword(!form.showPassword)}
        onFocus={() => form.setFocusedField('password')}
        onBlur={() => form.setFocusedField(null)}
        onSubmitEditing={form.submit}
      />
    </>
  );
}
