// Forced-rotation sub-views (028-platform-stabilization T009: split out of
// ForcedRotationScreen.tsx so every function stays under 35 lines).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { ActivityIndicator, Pressable, Text, TextInput, View } from 'react-native';
import { colors } from '../../../theme/tokens';
import { ChurchIcon } from '../../../components/icons/ChurchIcon';
import { EyeIcon } from '../../../components/icons/EyeIcon';
import { EyeOffIcon } from '../../../components/icons/EyeOffIcon';
import { LockIcon } from '../../../components/icons/LockIcon';
import { styles } from './RotationScreen.styles';
import type { RotationField } from '../api/types';
import type { RotationForm } from '../hooks/useRotationForm';

export function RotationHeader() {
  return (
    <>
      <View testID="rotation-header" style={styles.header}>
        <View style={styles.logoChip}>
          <ChurchIcon decorative size={28} color={colors.navy} testID="rotation-logo-icon" />
        </View>
        <Text style={styles.title} accessibilityRole="header">
          Choose a new password
        </Text>
        <Text style={styles.subtitle}>
          Your temporary password must be replaced before you can continue. Use at least 12
          characters with upper-case, lower-case, a digit, and a special character.
        </Text>
      </View>
      <View style={styles.headerBand} />
    </>
  );
}

interface RotationPasswordFieldProps {
  field: RotationField;
  label: string;
  value: string;
  onChange: (value: string) => void;
  focused: boolean;
  hasError: boolean;
  visible: boolean;
  onToggleVisible: () => void;
  onFocus: () => void;
  onBlur: () => void;
  returnKeyType: 'next' | 'done';
  onSubmitEditing?: () => void;
}

export function RotationPasswordField(props: RotationPasswordFieldProps) {
  const labelId = `rotation-${props.field}-label`;
  const rowStyle = [
    styles.fieldRow,
    props.focused ? styles.fieldRowFocused : undefined,
    props.hasError ? styles.fieldRowError : undefined,
  ];
  return (
    <>
      <Text style={styles.label} nativeID={labelId}>
        {props.label}
      </Text>
      <View style={rowStyle}>
        <View style={styles.glyph}>
          <LockIcon size={20} color={colors.textSecondary} testID={`rotation-${props.field}-icon`} />
        </View>
        <RotationTextInput {...props} labelId={labelId} />
        <EyeToggle field={props.field} visible={props.visible} onToggle={props.onToggleVisible} />
      </View>
    </>
  );
}

function RotationTextInput(props: RotationPasswordFieldProps & { labelId: string }) {
  return (
    <TextInput
      testID={`rotation-${props.field}-password`}
      accessibilityLabel={props.label}
      aria-labelledby={props.labelId}
      value={props.value}
      onChangeText={props.onChange}
      onFocus={props.onFocus}
      onBlur={props.onBlur}
      secureTextEntry={!props.visible}
      style={styles.inputFlex}
      autoCapitalize="none"
      autoCorrect={false}
      returnKeyType={props.returnKeyType}
      onSubmitEditing={props.onSubmitEditing}
    />
  );
}

function EyeToggle({
  field,
  visible,
  onToggle,
}: {
  field: RotationField;
  visible: boolean;
  onToggle: () => void;
}) {
  const testID = `rotation-toggle-${field}`;
  const label = visible ? 'Hide password' : 'Show password';
  return (
    <Pressable
      testID={testID}
      style={styles.eyeToggle}
      onPress={onToggle}
      accessibilityRole="button"
      accessibilityLabel={label}
    >
      {visible ? (
        <EyeOffIcon decorative size={20} color={colors.textSecondary} testID={`${testID}-icon`} />
      ) : (
        <EyeIcon decorative size={20} color={colors.textSecondary} testID={`${testID}-icon`} />
      )}
    </Pressable>
  );
}

function RotationErrorText({ testID, text }: { testID: string; text: string }) {
  return (
    <Text testID={testID} style={styles.error} accessibilityRole="alert" accessibilityLiveRegion="polite">
      {text}
    </Text>
  );
}

export function RotationErrors({ form }: { form: RotationForm }) {
  return (
    <>
      {form.violations.length > 0 && (
        <RotationErrorText testID="rotation-validation-errors" text={form.violations.join(' ')} />
      )}
      {form.errorMessage !== null && (
        <RotationErrorText testID="rotation-error" text={form.errorMessage} />
      )}
    </>
  );
}

export function RotationSubmitButton({
  submitting,
  onSubmit,
}: {
  submitting: boolean;
  onSubmit: () => void;
}) {
  return (
    <Pressable
      testID="rotation-submit"
      style={[styles.submitButton, submitting && styles.submitButtonDisabled]}
      onPress={onSubmit}
      disabled={submitting}
      accessibilityRole="button"
      accessibilityLabel="Set new password"
      accessibilityState={{ disabled: submitting }}
    >
      {submitting ? (
        <ActivityIndicator size="small" />
      ) : (
        <Text style={styles.submitText}>Set new password</Text>
      )}
    </Pressable>
  );
}
