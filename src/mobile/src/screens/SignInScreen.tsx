// Sign-in screen for feature 019 (member mobile onboarding, US1).
// FR-001: a provisioned member signs in with username plus temporary password.
// FR-013/FR-015: errors are non-disclosing and rate-limit denials show retry
// guidance. One shared src/mobile/ codebase serves iOS and Android.
// Strict TS: no `any`. Layout targets 375 px; touch targets meet WCAG AA (44 px).

import { useState } from 'react';
import {
  ActivityIndicator,
  KeyboardAvoidingView,
  Platform,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
} from 'react-native';
import type { ApiClient } from '../api/client';
import { FIRST_LOGIN_OPERATION_PATH, sessionPersistOf } from '../api/client';
import {
  errorCodeOf,
  isApiErrorEnvelope,
  retryAfterSecondsOf,
  violationMessagesOf,
  type AuthSession,
} from '../api/types';
import { saveSession } from '../security/CredentialStore';
import { colors, radius, spacing, typography } from '../theme/tokens';

/** A1 first-login operation path (contract section 3, `FirstLoginController`). */
export const FIRST_LOGIN_PATH = FIRST_LOGIN_OPERATION_PATH;

/** Minimum touch target height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

/** Injectable transport: the rotation-gated `ApiClient.request`. */
export type SignInRequest = Pick<ApiClient, 'request'>;

export interface SignInScreenProps {
  /** Rotation-gated API client used for the A1 request. */
  client: SignInRequest;
  /** Called with the limited session on A1 success (`rotationRequired: true`). */
  onSuccess: (session: AuthSession) => void;
  /** Optional extra hook fired when A1 success reports a limited session. */
  onRotationRequired?: () => void;
}

/** Generic message used for every credential failure: discloses nothing. */
export const NON_DISCLOSING_SIGN_IN_MESSAGE =
  'Sign-in failed. Check your username and temporary password and try again.';

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

/** Type guard for an A1 success body (limited session token pair). */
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
 * Persists the session on A1 success (T133, FR-010): the token pair plus the
 * rotation gate travel in the v2 keystore blob, so a restart hydrates the
 * same gate instead of escalating client-side. Best-effort: a locked
 * keystore must not fail the sign-in UI — the in-memory session still
 * authorizes the rotation step.
 */
async function persistSessionIfPresent(body: unknown): Promise<void> {
  const persistable = sessionPersistOf(body);
  if (persistable === null) return;
  try {
    await saveSession(persistable);
  } catch {
    // Ephemeral keystore failure (e.g. locked store): keep the sign-in UI green.
  }
}

/**
 * Maps an A1 failure to display text. Wrong username and wrong password share
 * one generic message (contract 2.4); expiry directs the member to
 * admin re-provisioning; rate limiting carries retry guidance (contract 2.2).
 */
export function describeSignInError(error: unknown): string {
  if (isApiErrorEnvelope(error)) {
    switch (errorCodeOf(error)) {
      case 'TEMPORARY_PASSWORD_EXPIRED':
        return 'Your temporary password has expired. Ask your administrator to issue new credentials.';
      case 'RATE_LIMITED': {
        const retryAfter = retryAfterSecondsOf(error);
        if (retryAfter !== undefined) {
          return `Too many attempts. Wait ${retryAfter} seconds before trying again.`;
        }
        return 'Too many attempts. Wait a while before trying again.';
      }
      case 'VALIDATION_FAILED': {
        const violations = violationMessagesOf(error);
        if (violations.length > 0) return `Some fields need attention. ${violations.join(' ')}`;
        return 'Enter your username and temporary password.';
      }
      case 'INVALID_CREDENTIALS':
      default:
        return NON_DISCLOSING_SIGN_IN_MESSAGE;
    }
  }
  return NON_DISCLOSING_SIGN_IN_MESSAGE;
}

export const SignInScreen = ({ client, onSuccess, onRotationRequired }: SignInScreenProps) => {
  const [username, setUsername] = useState('');
  const [temporaryPassword, setTemporaryPassword] = useState('');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (): Promise<void> => {
    if (submitting) return;
    if (username.trim().length === 0 || temporaryPassword.length === 0) {
      setErrorMessage('Enter your username and temporary password.');
      return;
    }
    setSubmitting(true);
    setErrorMessage(null);
    try {
      const body = await client.request<unknown>(FIRST_LOGIN_PATH, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: username.trim(), temporaryPassword }),
      });
      if (!isAuthSession(body)) {
        setErrorMessage(NON_DISCLOSING_SIGN_IN_MESSAGE);
        return;
      }
      await persistSessionIfPresent(body);
      onSuccess(body);
      if (body.rotationRequired) {
        onRotationRequired?.();
      }
    } catch (error: unknown) {
      setErrorMessage(describeSignInError(error));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <KeyboardAvoidingView
      style={styles.flex}
      behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
      keyboardVerticalOffset={Platform.OS === 'ios' ? 64 : 0}
    >
      <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
        <Text style={styles.title} accessibilityRole="header">
          Member sign-in
        </Text>
        <Text style={styles.subtitle}>Sign in with the temporary password your church gave you.</Text>
        <Text style={styles.label} nativeID="signin-username-label">
          Username
        </Text>
        <TextInput
          testID="signin-username"
          accessibilityLabel="Username"
          aria-labelledby="signin-username-label"
          value={username}
          onChangeText={setUsername}
          style={styles.input}
          autoCapitalize="none"
          autoCorrect={false}
          returnKeyType="next"
        />
        <Text style={styles.label} nativeID="signin-password-label">
          Temporary password
        </Text>
        <TextInput
          testID="signin-temporary-password"
          accessibilityLabel="Temporary password"
          aria-labelledby="signin-password-label"
          value={temporaryPassword}
          onChangeText={setTemporaryPassword}
          secureTextEntry
          style={styles.input}
          autoCapitalize="none"
          autoCorrect={false}
          returnKeyType="done"
          onSubmitEditing={() => {
            void handleSubmit();
          }}
        />
        {errorMessage !== null && (
          <Text
            testID="signin-error"
            style={styles.error}
            accessibilityRole="alert"
            accessibilityLiveRegion="polite"
          >
            {errorMessage}
          </Text>
        )}
        <Pressable
          testID="signin-submit"
          style={[styles.submitButton, submitting && styles.submitButtonDisabled]}
          onPress={() => {
            void handleSubmit();
          }}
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
      </ScrollView>
    </KeyboardAvoidingView>
  );
};
const styles = StyleSheet.create({
  flex: {
    flex: 1,
  },
  scroll: {
    flexGrow: 1,
    padding: spacing.screen,
    width: '100%',
    maxWidth: 375,
    alignSelf: 'center',
  },
  title: {
    fontSize: typography.title,
    fontWeight: 'bold',
    marginBottom: spacing.labelGap,
  },
  subtitle: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginBottom: spacing.group,
  },
  label: {
    fontSize: typography.body,
    marginBottom: spacing.labelGap,
  },
  input: {
    borderColor: colors.line,
    borderWidth: 1,
    borderRadius: radius.control,
    padding: spacing.control,
    fontSize: typography.body,
    marginBottom: spacing.control,
    minHeight: MIN_TOUCH_TARGET,
  },
  error: {
    color: colors.error,
    fontSize: typography.body,
    marginBottom: spacing.titleGap,
  },
  submitButton: {
    backgroundColor: colors.primary,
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
  },
});
