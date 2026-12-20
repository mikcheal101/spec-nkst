import { StyleSheet, Text, TextInput, View, type TextInputProps } from 'react-native';

import { ClearAction } from './ClearAction';
import { MIN_TOUCH_TARGET } from './ui.constants';
import { colors, radius, spacing, typography } from '../../theme/tokens';

export interface FormFieldProps extends Omit<TextInputProps, 'style' | 'value' | 'onChangeText'> {
  /** Visible label. Also the input accessible name. */
  readonly label: string;
  /** Controlled value. */
  readonly value: string;
  /** Value change handler. */
  readonly onChangeText: (value: string) => void;
  /** Validation message. A non-null value renders the error state. */
  readonly error?: string | null;
  /** Renders the clear action when the field is editable and filled. */
  readonly onClear?: () => void;
  /** Stable test identifier prefix. Default: form-field. */
  readonly testID?: string;
}

function FieldError({ message, testID }: { message: string; testID: string }) {
  return (
    <Text testID={testID} style={styles.error} accessibilityRole="alert" accessibilityLiveRegion="polite">
      {message}
    </Text>
  );
}

/**
 * Labelled text input with an optional clear action and error state.
 * Remaining TextInput props pass through, so callers set keyboard type,
 * secure entry, and placeholders without new field variants. The input is
 * at least 44 points tall and shrinks inside a 375 px layout.
 */
export function FormField({
  label,
  value,
  onChangeText,
  error = null,
  onClear,
  testID = 'form-field',
  editable = true,
  ...inputProps
}: FormFieldProps) {
  return (
    <View style={styles.container} testID={testID}>
      <Text style={styles.label} nativeID={`${testID}-label`}>
        {label}
      </Text>
      <View style={[styles.row, error !== null && styles.rowError, !editable && styles.rowDisabled]}>
        <TextInput
          {...inputProps}
          testID={`${testID}-input`}
          style={styles.input}
          value={value}
          onChangeText={onChangeText}
          editable={editable}
          accessibilityLabel={label}
          aria-labelledby={`${testID}-label`}
          accessibilityState={{ disabled: !editable }}
        />
        {editable && onClear !== undefined && value.length > 0 && (
          <ClearAction onPress={onClear} fieldLabel={label} testID={`${testID}-clear`} />
        )}
      </View>
      {error !== null && <FieldError message={error} testID={`${testID}-error`} />}
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    width: '100%',
    alignSelf: 'stretch',
  },
  label: {
    fontSize: typography.body,
    color: colors.text,
    marginBottom: spacing.labelGap,
  },
  row: {
    minHeight: MIN_TOUCH_TARGET,
    flexDirection: 'row',
    alignItems: 'center',
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.control,
    backgroundColor: colors.surface,
    paddingLeft: spacing.control,
  },
  rowError: {
    borderColor: colors.error,
  },
  rowDisabled: {
    backgroundColor: colors.surfaceMuted,
  },
  input: {
    flex: 1,
    minHeight: MIN_TOUCH_TARGET,
    fontSize: typography.body,
    color: colors.text,
    paddingHorizontal: spacing.control,
  },
  error: {
    fontSize: typography.caption,
    color: colors.error,
    marginTop: spacing.labelGap,
  },
});
