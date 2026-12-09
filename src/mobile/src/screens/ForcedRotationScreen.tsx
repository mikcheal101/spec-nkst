// Forced-rotation screen for feature 019 (member mobile onboarding, US1).
// FR-007: the replacement password is at least 12 characters with upper-case,
// lower-case, digit, and special character. FR-008: it must differ from the
// temporary password and the confirmation must match exactly.
// One shared src/mobile/ codebase serves iOS and Android.
// Strict TS: no `any`. Layout targets 375 px; touch targets meet WCAG AA (44 px).
// Group C visual convergence (002-left): navy header with accent band
// (two-tone View, no new native deps), logo chip, white bottom-sheet card
// (radius 24), centered titles, left-glyph inputs (Group E icons), password
// eye toggles, accent CTA, focused/error borders per the 006 kit.

import { useState, type ReactElement } from 'react';
import {
  ActivityIndicator,
  KeyboardAvoidingView,
  Platform,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';
import { ROTATION_OPERATION_PATH, ROTATION_ROUTE, sessionPersistOf, type ApiClient } from '../api/client';
import {
  errorCodeOf,
  isApiErrorEnvelope,
  retryAfterSecondsOf,
  violationMessagesOf,
  type AuthSession,
} from '../api/types';
import { saveSession } from '../security/CredentialStore';
import { ChurchIcon } from '../components/icons/ChurchIcon';
import { EyeIcon } from '../components/icons/EyeIcon';
import { EyeOffIcon } from '../components/icons/EyeOffIcon';
import { LockIcon } from '../components/icons/LockIcon';
import { colors, radius, spacing, typography } from '../theme/tokens';

/** A2 forced-rotation operation path; matches the client limited-session allow-list. */
export const ROTATION_PATH = ROTATION_OPERATION_PATH;

/** Minimum touch target height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

/** Injectable transport: the rotation-gated `ApiClient.request`. */
export type RotationRequest = Pick<ApiClient, 'request'>;

export interface ForcedRotationScreenProps {
  /** Rotation-gated API client used for the A2 request. */
  client: RotationRequest;
  /** Called with the full session on A2 success (`rotationRequired: false`). */
  onSuccess: (session: AuthSession) => void;
}

export interface RotationValidationInput {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

/** Type guard for an A2 success body (full session, gate closed). */
function isAuthSession(value: unknown): value is AuthSession {
  if (!isRecord(value)) return false;
  return (
    typeof value.accessToken === 'string' &&
    typeof value.refreshToken === 'string' &&
    typeof value.rotationRequired === 'boolean' &&
    typeof value.credentialState === 'string'
  );
}

/**
 * Persists the session on A2 success (T133, FR-010): the token pair plus the
 * closed gate travel in the v2 keystore blob, so a restart hydrates the full
 * session. Best-effort: a locked keystore must not fail the rotation UI.
 */
async function persistSessionIfPresent(body: unknown): Promise<void> {
  const persistable = sessionPersistOf(body);
  if (persistable === null) return;
  try {
    await saveSession(persistable);
  } catch {
    // Ephemeral keystore failure (e.g. locked store): keep the rotation UI green.
  }
}

/**
 * Client-side A2 validation mirroring contract 4.2 plus the 12-character
 * policy (FR-007) and reuse/confirm rules (FR-008). Returns one message per
 * violated rule; empty means the input may be submitted. Server 422 details
 * remain authoritative.
 */
export function validateRotationPassword(input: RotationValidationInput): string[] {
  const violations: string[] = [];
  if (input.currentPassword.length === 0) {
    violations.push('Enter your temporary password.');
  }
  if (input.newPassword.length < 12) {
    violations.push('Use at least 12 characters.');
  }
  if (!/[A-Z]/.test(input.newPassword)) {
    violations.push('Add an upper-case letter (A-Z).');
  }
  if (!/[a-z]/.test(input.newPassword)) {
    violations.push('Add a lower-case letter (a-z).');
  }
  if (!/[0-9]/.test(input.newPassword)) {
    violations.push('Add a digit (0-9).');
  }
  if (!/[^A-Za-z0-9]/.test(input.newPassword)) {
    violations.push('Add a special character (for example !@#$%).');
  }
  if (input.newPassword.length > 0 && input.newPassword === input.currentPassword) {
    violations.push('The new password must differ from the temporary password.');
  }
  if (input.confirmPassword !== input.newPassword) {
    violations.push('The confirmation does not match the new password.');
  }
  return violations;
}

/**
 * Maps an A2 failure to display text. Validation lists every violation and
 * keeps the gate active; a concurrent winner (409) sends the member back to
 * sign-in; rate limiting carries retry guidance (contract 2.2/4.4).
 */
export function describeRotationError(error: unknown): string {
  if (isApiErrorEnvelope(error)) {
    switch (errorCodeOf(error)) {
      case 'VALIDATION_FAILED': {
        const violations = violationMessagesOf(error);
        if (violations.length > 0) {
          return `The new password was rejected. ${violations.join(' ')} The rotation step is still required.`;
        }
        return 'The new password was rejected. Fix each issue and try again. The rotation step is still required.';
      }
      case 'ROTATION_ALREADY_COMPLETED':
        return 'This password was already rotated. Sign in with your new password.';
      case 'ROTATION_NOT_REQUIRED':
        return 'Rotation is not required for this account. Continue to sign-in.';
      case 'RATE_LIMITED': {
        const retryAfter = retryAfterSecondsOf(error);
        if (retryAfter !== undefined) {
          return `Too many attempts. Wait ${retryAfter} seconds before trying again.`;
        }
        return 'Too many attempts. Wait a while before trying again.';
      }
      case 'INVALID_CREDENTIALS':
      case 'UNAUTHENTICATED':
      default:
        return 'Rotation failed. Check your temporary password and try again.';
    }
  }
  return 'Rotation failed. Check your temporary password and try again.';
}

type RotationField = 'current' | 'new' | 'confirm';

export const ForcedRotationScreen = ({ client, onSuccess }: ForcedRotationScreenProps) => {
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [violations, setViolations] = useState<string[]>([]);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [showCurrent, setShowCurrent] = useState(false);
  const [showNew, setShowNew] = useState(false);
  const [showConfirm, setShowConfirm] = useState(false);
  const [focusedField, setFocusedField] = useState<RotationField | null>(null);

  const handleSubmit = async (): Promise<void> => {
    if (submitting) return;
    const localViolations = validateRotationPassword({ currentPassword, newPassword, confirmPassword });
    setViolations(localViolations);
    if (localViolations.length > 0) return;
    setSubmitting(true);
    setErrorMessage(null);
    try {
      const body = await client.request<unknown>(ROTATION_PATH, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ currentPassword, newPassword, confirmPassword }),
      });
      if (!isAuthSession(body)) {
        setErrorMessage('Rotation failed. Check your temporary password and try again.');
        return;
      }
      await persistSessionIfPresent(body);
      onSuccess(body);
    } catch (error: unknown) {
      setErrorMessage(describeRotationError(error));
    } finally {
      setSubmitting(false);
    }
  };

  const hasError = errorMessage !== null || violations.length > 0;

  const renderEyeToggle = (field: RotationField, visible: boolean, setVisible: (value: boolean) => void): ReactElement => {
    const testID =
      field === 'current' ? 'rotation-toggle-current' : field === 'new' ? 'rotation-toggle-new' : 'rotation-toggle-confirm';
    const label = visible ? 'Hide password' : 'Show password';
    const iconTestID = `${testID}-icon`;
    return (
      <Pressable
        testID={testID}
        style={styles.eyeToggle}
        onPress={() => setVisible(!visible)}
        accessibilityRole="button"
        accessibilityLabel={label}
      >
        {visible ? (
          <EyeOffIcon decorative size={20} color={colors.textSecondary} testID={iconTestID} />
        ) : (
          <EyeIcon decorative size={20} color={colors.textSecondary} testID={iconTestID} />
        )}
      </Pressable>
    );
  };

  return (
    <KeyboardAvoidingView
      style={styles.flex}
      behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
      keyboardVerticalOffset={Platform.OS === 'ios' ? 64 : 0}
    >
      <View testID="rotation-header" style={styles.header}>
        <View style={styles.logoChip}>
          <ChurchIcon decorative size={28} color={colors.navy} testID="rotation-logo-icon" />
        </View>
        <Text style={styles.title} accessibilityRole="header">
          Choose a new password
        </Text>
        <Text style={styles.subtitle}>
          Your temporary password must be replaced before you can continue (route {ROTATION_ROUTE}).
          Use at least 12 characters with upper-case, lower-case, a digit, and a special character.
        </Text>
      </View>
      <View style={styles.headerBand} />
      <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
        <View testID="rotation-sheet" style={styles.sheet}>
          <Text style={styles.label} nativeID="rotation-current-label">
            Temporary password
          </Text>
          <View
            style={[
              styles.fieldRow,
              focusedField === 'current' ? styles.fieldRowFocused : undefined,
              hasError ? styles.fieldRowError : undefined,
            ]}
          >
            <View style={styles.glyph}>
              <LockIcon size={20} color={colors.textSecondary} testID="rotation-current-icon" />
            </View>
            <TextInput
              testID="rotation-current-password"
              accessibilityLabel="Temporary password"
              aria-labelledby="rotation-current-label"
              value={currentPassword}
              onChangeText={setCurrentPassword}
              onFocus={() => setFocusedField('current')}
              onBlur={() => setFocusedField(null)}
              secureTextEntry={!showCurrent}
              style={styles.inputFlex}
              autoCapitalize="none"
              autoCorrect={false}
              returnKeyType="next"
            />
            {renderEyeToggle('current', showCurrent, setShowCurrent)}
          </View>
          <Text style={styles.label} nativeID="rotation-new-label">
            New password
          </Text>
          <View
            style={[
              styles.fieldRow,
              focusedField === 'new' ? styles.fieldRowFocused : undefined,
              hasError ? styles.fieldRowError : undefined,
            ]}
          >
            <View style={styles.glyph}>
              <LockIcon size={20} color={colors.textSecondary} testID="rotation-new-icon" />
            </View>
            <TextInput
              testID="rotation-new-password"
              accessibilityLabel="New password"
              aria-labelledby="rotation-new-label"
              value={newPassword}
              onChangeText={setNewPassword}
              onFocus={() => setFocusedField('new')}
              onBlur={() => setFocusedField(null)}
              secureTextEntry={!showNew}
              style={styles.inputFlex}
              autoCapitalize="none"
              autoCorrect={false}
              returnKeyType="next"
            />
            {renderEyeToggle('new', showNew, setShowNew)}
          </View>
          <Text style={styles.label} nativeID="rotation-confirm-label">
            Confirm new password
          </Text>
          <View
            style={[
              styles.fieldRow,
              focusedField === 'confirm' ? styles.fieldRowFocused : undefined,
              hasError ? styles.fieldRowError : undefined,
            ]}
          >
            <View style={styles.glyph}>
              <LockIcon size={20} color={colors.textSecondary} testID="rotation-confirm-icon" />
            </View>
            <TextInput
              testID="rotation-confirm-password"
              accessibilityLabel="Confirm new password"
              aria-labelledby="rotation-confirm-label"
              value={confirmPassword}
              onChangeText={setConfirmPassword}
              onFocus={() => setFocusedField('confirm')}
              onBlur={() => setFocusedField(null)}
              secureTextEntry={!showConfirm}
              style={styles.inputFlex}
              autoCapitalize="none"
              autoCorrect={false}
              returnKeyType="done"
              onSubmitEditing={() => {
                void handleSubmit();
              }}
            />
            {renderEyeToggle('confirm', showConfirm, setShowConfirm)}
          </View>
          {violations.length > 0 && (
            <Text
              testID="rotation-validation-errors"
              style={styles.error}
              accessibilityRole="alert"
              accessibilityLiveRegion="polite"
            >
              {violations.join(' ')}
            </Text>
          )}
          {errorMessage !== null && (
            <Text
              testID="rotation-error"
              style={styles.error}
              accessibilityRole="alert"
              accessibilityLiveRegion="polite"
            >
              {errorMessage}
            </Text>
          )}
          <Pressable
            testID="rotation-submit"
            style={[styles.submitButton, submitting && styles.submitButtonDisabled]}
            onPress={() => {
              void handleSubmit();
            }}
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
        </View>
      </ScrollView>
    </KeyboardAvoidingView>
  );
};
const styles = StyleSheet.create({
  flex: {
    flex: 1,
    backgroundColor: colors.navy,
  },
  header: {
    backgroundColor: colors.navy,
    alignItems: 'center',
    paddingTop: spacing.screen,
    paddingHorizontal: spacing.screen,
    paddingBottom: spacing.group,
  },
  logoChip: {
    backgroundColor: colors.surface,
    width: 56,
    height: 56,
    borderRadius: 28,
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: spacing.titleGap,
  },
  headerBand: {
    backgroundColor: colors.accent,
    height: 4,
    width: '100%',
  },
  scroll: {
    flexGrow: 1,
    backgroundColor: colors.navy,
    paddingHorizontal: spacing.screen,
    paddingBottom: spacing.screen,
    paddingTop: spacing.group,
    width: '100%',
    alignSelf: 'center',
  },
  sheet: {
    backgroundColor: colors.surface,
    borderRadius: radius.sheet,
    padding: spacing.screen,
    width: '100%',
    maxWidth: 375,
    alignSelf: 'center',
  },
  title: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.surface,
    textAlign: 'center',
    marginBottom: spacing.labelGap,
  },
  subtitle: {
    fontSize: typography.body,
    color: colors.surface,
    textAlign: 'center',
    marginBottom: spacing.labelGap,
  },
  label: {
    fontSize: typography.body,
    color: colors.text,
    marginBottom: spacing.labelGap,
  },
  fieldRow: {
    flexDirection: 'row',
    alignItems: 'center',
    borderColor: colors.line,
    borderWidth: 1,
    borderRadius: radius.control,
    paddingHorizontal: spacing.control,
    marginBottom: spacing.control,
    minHeight: MIN_TOUCH_TARGET,
    backgroundColor: colors.surface,
  },
  fieldRowFocused: {
    borderColor: colors.accent,
    borderWidth: 2,
  },
  fieldRowError: {
    borderColor: colors.error,
  },
  glyph: {
    marginRight: spacing.control,
    alignItems: 'center',
    justifyContent: 'center',
  },
  inputFlex: {
    flex: 1,
    fontSize: typography.body,
    color: colors.text,
    minHeight: MIN_TOUCH_TARGET,
  },
  eyeToggle: {
    minHeight: MIN_TOUCH_TARGET,
    minWidth: MIN_TOUCH_TARGET,
    alignItems: 'center',
    justifyContent: 'center',
  },
  error: {
    color: colors.error,
    fontSize: typography.body,
    marginBottom: spacing.titleGap,
  },
  submitButton: {
    backgroundColor: colors.accent,
    padding: spacing.button,
    borderRadius: radius.control,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
    marginTop: spacing.titleGap,
  },
  submitButtonDisabled: {
    backgroundColor: colors.line,
  },
  submitText: {
    color: colors.onPrimary,
    fontSize: typography.body,
    fontWeight: 'bold',
  },
});
