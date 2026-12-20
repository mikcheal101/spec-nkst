// Forced-rotation screen for feature 019 (member mobile onboarding, US1).
// FR-007: the replacement password is at least 12 characters with upper-case,
// lower-case, digit, and special character. FR-008: it must differ from the
// temporary password and the confirmation must match exactly.
// One shared src/mobile/ codebase serves iOS and Android.
// Strict TS: no `any`. Layout targets 375 px; touch targets meet WCAG AA (44 px).
// Group C visual convergence (002-left): navy header with accent band, logo
// chip, white bottom-sheet card, centered titles, left-glyph inputs, password
// eye toggles, accent CTA, focused/error borders per the 006 kit.
// The form hook and sub-views live under rotation/ (028-platform-stabilization
// T009: split to keep this file under 180 lines and every function under 35).

import { KeyboardAvoidingView, Platform, ScrollView, View } from 'react-native';
import type { AuthSession } from '../../../api/types';
import { useRotationForm, type RotationForm } from '../hooks/useRotationForm';
import {
  RotationErrors,
  RotationHeader,
  RotationPasswordField,
  RotationSubmitButton,
} from './RotationViews';
import { styles } from './RotationScreen.styles';
import type { RotationRequest } from '../api/rotationApi';
import type { RotationField } from '../api/types';

// Preserved public surface lives on the feature entry point (`index.ts`);
// views export components only so the one-way layer flow holds.

export interface ForcedRotationScreenProps {
  /** Rotation-gated API client used for the A2 request. */
  client: RotationRequest;
  /** Called with the full session on A2 success (`rotationRequired: false`). */
  onSuccess: (session: AuthSession) => void;
}

interface FieldProps {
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
}

/** One field's props, derived from the shared form state. */
function fieldPropsOf(field: RotationField, label: string, form: RotationForm): FieldProps {
  const [value, onChange, visible, setVisible] = fieldStateOf(field, form);
  return {
    field,
    label,
    value,
    onChange,
    focused: form.focusedField === field,
    hasError: form.hasError,
    visible,
    onToggleVisible: () => setVisible(!visible),
    onFocus: () => form.setFocusedField(field),
    onBlur: () => form.setFocusedField(null),
    returnKeyType: field === 'confirm' ? 'done' : 'next',
  };
}

type FieldState = readonly [
  string,
  (value: string) => void,
  boolean,
  (visible: boolean) => void,
];

function fieldStateOf(field: RotationField, form: RotationForm): FieldState {
  if (field === 'current') {
    return [form.currentPassword, form.setCurrentPassword, form.showCurrent, form.setShowCurrent];
  }
  if (field === 'new') {
    return [form.newPassword, form.setNewPassword, form.showNew, form.setShowNew];
  }
  return [form.confirmPassword, form.setConfirmPassword, form.showConfirm, form.setShowConfirm];
}

export const ForcedRotationScreen = ({ client, onSuccess }: ForcedRotationScreenProps) => {
  const form = useRotationForm(client, onSuccess);
  const onSubmit = (): void => {
    void form.handleSubmit();
  };
  return (
    <KeyboardAvoidingView
      style={styles.flex}
      behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
      keyboardVerticalOffset={Platform.OS === 'ios' ? 64 : 0}
    >
      <RotationHeader />
      <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
        <View testID="rotation-sheet" style={styles.sheet}>
          <RotationPasswordField {...fieldPropsOf('current', 'Temporary password', form)} />
          <RotationPasswordField {...fieldPropsOf('new', 'New password', form)} />
          <RotationPasswordField
            {...fieldPropsOf('confirm', 'Confirm new password', form)}
            onSubmitEditing={onSubmit}
          />
          <RotationErrors form={form} />
          <RotationSubmitButton submitting={form.submitting} onSubmit={onSubmit} />
        </View>
      </ScrollView>
    </KeyboardAvoidingView>
  );
};
