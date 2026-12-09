// Sign-in screen for feature 019 (member mobile onboarding, US1).
// FR-001: a provisioned member signs in with username plus temporary password.
// FR-013/FR-015: errors are non-disclosing and rate-limit denials show retry
// guidance. One shared src/mobile/ codebase serves iOS and Android.
// Strict TS: no `any`. Layout targets 375 px; touch targets meet WCAG AA (44 px).
// Group C visual convergence (002-left): navy header with accent band
// (two-tone View, no new native deps), logo chip, white bottom-sheet card
// (radius 24), centered titles, left-glyph inputs (Group E icons), password
// eye toggle, accent CTA, focused/error borders per the 006 kit.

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
  View,
} from 'react-native';
import type { ApiClient } from '../api/client';
import { FIRST_LOGIN_OPERATION_PATH, sessionPersistOf } from '../api/client';
import {
  errorCodeOf,
  isApiErrorEnvelope,
  retryAfterSecondsOf,
  violationMessagesOf,
  type AuthSession,
  type CredentialState,
  type OnboardingRequirement,
  type SecurityState,
} from '../api/types';
import { saveSession } from '../security/CredentialStore';
import { ChurchIcon } from '../components/icons/ChurchIcon';
import { EyeIcon } from '../components/icons/EyeIcon';
import { EyeOffIcon } from '../components/icons/EyeOffIcon';
import { LockIcon } from '../components/icons/LockIcon';
import { UserIcon } from '../components/icons/UserIcon';
import { colors, radius, spacing, typography } from '../theme/tokens';

/** A1 first-login operation path (contract section 3, `FirstLoginController`). */
export const FIRST_LOGIN_PATH = FIRST_LOGIN_OPERATION_PATH;

/** A3 returning-user sign-in path (`AuthController` on the auth service). */
export const SIGN_IN_PATH = '/api/v1/auth/sign-in';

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
  /**
   * Optional hook for the "Continue as a first-time guest" link. The shell
   * wires this to the existing onboarding route (`ONBOARDING_ROUTE`); when
   * absent the link renders as a no-op affordance so the layout converges.
   */
  onContinueAsGuest?: () => void;
}

/** Generic message used for every credential failure: discloses nothing. */
export const NON_DISCLOSING_SIGN_IN_MESSAGE =
  'Sign-in failed. Check your username and temporary password and try again.';

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function asCredentialState(value: unknown): CredentialState | null {
  if (value === 'TEMPORARY' || value === 'ACTIVE' || value === 'EXPIRED') return value;
  return null;
}

function asOnboardingMissing(value: unknown): OnboardingRequirement[] {
  if (!Array.isArray(value)) return [];
  const missing: OnboardingRequirement[] = [];
  for (const entry of value) {
    if (entry === 'PASSWORD' || entry === 'PROFILE') missing.push(entry);
  }
  return missing;
}

function securityStateOf(body: Record<string, unknown>): SecurityState | undefined {
  const raw = body.securityState;
  if (!isRecord(raw)) return undefined;
  if (typeof raw.mustChangePassword !== 'boolean') return undefined;
  return {
    mustChangePassword: raw.mustChangePassword,
    onboardingRequired: raw.onboardingRequired === true,
    onboardingMissing: asOnboardingMissing(raw.onboardingMissing),
    credentialState: asCredentialState(raw.credentialState) ?? (raw.mustChangePassword ? 'TEMPORARY' : 'ACTIVE'),
    credentialEpoch:
      typeof raw.credentialEpoch === 'number' && Number.isFinite(raw.credentialEpoch) ? raw.credentialEpoch : 0,
  };
}

/**
 * Normalizes BOTH sign-in success shapes to an `AuthSession`: A1
 * first-login (top-level `rotationRequired` plus `credentialState`) and A3
 * returning-user sign-in (nested `securityState` plus the
 * `rotationRequired`/`mustChangePassword` mirrors). Returns null when the
 * body carries no usable token pair. Gate resolution is fail-closed: an
 * absent gate restores as LIMITED, and a non-`ACTIVE` state always pairs
 * with `rotationRequired: true` (T186), so a partial body can never
 * escalate a session client-side — the server corrects drift with
 * authoritative `403 ROTATION_REQUIRED`.
 */
export function normalizeSignInSession(body: unknown): AuthSession | null {
  if (!isRecord(body)) return null;
  const { accessToken, refreshToken } = body;
  if (typeof accessToken !== 'string' || accessToken.length === 0) return null;
  if (typeof refreshToken !== 'string' || refreshToken.length === 0) return null;
  const securityState = securityStateOf(body);
  const rotationRequired =
    typeof body.rotationRequired === 'boolean'
      ? body.rotationRequired
      : typeof body.mustChangePassword === 'boolean'
        ? body.mustChangePassword
        : (securityState?.mustChangePassword ?? true);
  const credentialState =
    asCredentialState(body.credentialState) ??
    securityState?.credentialState ??
    (rotationRequired ? 'TEMPORARY' : 'ACTIVE');
  const session: AuthSession = {
    accessToken,
    refreshToken,
    rotationRequired: credentialState === 'ACTIVE' ? rotationRequired : true,
    credentialState,
  };
  if (securityState !== undefined) {
    session.securityState = securityState;
  }
  return session;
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

export const SignInScreen = ({ client, onSuccess, onRotationRequired, onContinueAsGuest }: SignInScreenProps) => {
  const [username, setUsername] = useState('');
  const [temporaryPassword, setTemporaryPassword] = useState('');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [focusedField, setFocusedField] = useState<'username' | 'password' | null>(null);

  const handleSubmit = async (): Promise<void> => {
    if (submitting) return;
    if (username.trim().length === 0 || temporaryPassword.length === 0) {
      setErrorMessage('Enter your username and temporary password.');
      return;
    }
    setSubmitting(true);
    setErrorMessage(null);
    try {
      const trimmed = username.trim();
      let session: AuthSession | null = null;
      try {
        const firstLogin = await client.request<unknown>(FIRST_LOGIN_PATH, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ username: trimmed, temporaryPassword }),
        });
        session = normalizeSignInSession(firstLogin);
      } catch (firstError: unknown) {
        // Returning users hold permanent (rotated) passwords, so A1
        // first-login rejects them with 401 INVALID_CREDENTIALS
        // (mobile-matrix §10.3, corr `bb78a0f8-…`): fall back to the A3
        // returning-user sign-in on the same credentials. Every other A1
        // denial keeps its own guidance — expiry needs admin
        // re-provisioning, rate limits need waiting, and network failures
        // fail closed without spending a second auth attempt.
        if (errorCodeOf(firstError) !== 'INVALID_CREDENTIALS') {
          throw firstError;
        }
        const returning = await client.request<unknown>(SIGN_IN_PATH, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ username: trimmed, password: temporaryPassword, isMobileAuthentication: true }),
        });
        session = normalizeSignInSession(returning);
      }
      if (session === null) {
        setErrorMessage(NON_DISCLOSING_SIGN_IN_MESSAGE);
        return;
      }
      await persistSessionIfPresent(session);
      onSuccess(session);
      if (session.rotationRequired) {
        onRotationRequired?.();
      }
    } catch (error: unknown) {
      setErrorMessage(describeSignInError(error));
    } finally {
      setSubmitting(false);
    }
  };

  const hasError = errorMessage !== null;

  return (
    <KeyboardAvoidingView
      style={styles.flex}
      behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
      keyboardVerticalOffset={Platform.OS === 'ios' ? 64 : 0}
    >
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
      <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
        <View testID="signin-sheet" style={styles.sheet}>
          <Text style={styles.label} nativeID="signin-username-label">
            Username
          </Text>
          <View
            style={[
              styles.fieldRow,
              focusedField === 'username' ? styles.fieldRowFocused : undefined,
              hasError ? styles.fieldRowError : undefined,
            ]}
          >
            <View style={styles.glyph}>
              <UserIcon decorative size={20} color={colors.textSecondary} testID="signin-username-icon" />
            </View>
            <TextInput
              testID="signin-username"
              accessibilityLabel="Username"
              aria-labelledby="signin-username-label"
              value={username}
              onChangeText={setUsername}
              onFocus={() => setFocusedField('username')}
              onBlur={() => setFocusedField(null)}
              style={styles.inputFlex}
              autoCapitalize="none"
              autoCorrect={false}
              // T086 follow-up: `textContentType="none"` (+ `autoComplete="off"`)
              // suppresses the iOS "Save Password?" system sheet that blocks
              // Detox after a 200 OK sign-in. `username` would enable login
              // autofill, but the sheet occludes the tab shell and fails the
              // post-sign-in tap; `none` on both fields keeps E2E deterministic.
              textContentType="none"
              autoComplete="off"
              returnKeyType="next"
            />
          </View>
          <Text style={styles.label} nativeID="signin-password-label">
            Temporary password
          </Text>
          <View
            style={[
              styles.fieldRow,
              focusedField === 'password' ? styles.fieldRowFocused : undefined,
              hasError ? styles.fieldRowError : undefined,
            ]}
          >
            <View style={styles.glyph}>
              <LockIcon size={20} color={colors.textSecondary} testID="signin-password-icon" />
            </View>
            <TextInput
              testID="signin-temporary-password"
              accessibilityLabel="Temporary password"
              aria-labelledby="signin-password-label"
              value={temporaryPassword}
              onChangeText={setTemporaryPassword}
              onFocus={() => setFocusedField('password')}
              onBlur={() => setFocusedField(null)}
              secureTextEntry={!showPassword}
              style={styles.inputFlex}
              autoCapitalize="none"
              autoCorrect={false}
              // T086 follow-up: `none` (not `password`) so iOS offers no
              // save-password prompt over the post-sign-in tab shell.
              textContentType="none"
              autoComplete="off"
              returnKeyType="done"
              onSubmitEditing={() => {
                void handleSubmit();
              }}
            />
            <Pressable
              testID="signin-toggle-password"
              style={styles.eyeToggle}
              onPress={() => setShowPassword((visible) => !visible)}
              accessibilityRole="button"
              accessibilityLabel={showPassword ? 'Hide password' : 'Show password'}
            >
              {showPassword ? (
                <EyeOffIcon decorative size={20} color={colors.textSecondary} testID="signin-eye-off-icon" />
              ) : (
                <EyeIcon decorative size={20} color={colors.textSecondary} testID="signin-eye-icon" />
              )}
            </Pressable>
          </View>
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
          <Pressable
            testID="signin-continue-guest"
            style={styles.guestLink}
            onPress={() => {
              onContinueAsGuest?.();
            }}
            accessibilityRole="link"
            accessibilityLabel="Continue as a first-time guest"
          >
            <Text style={styles.guestLinkText}>Continue as a first-time guest</Text>
          </Pressable>
          <View testID="signin-biometric-slot" style={styles.biometricSlot}>
            <Text style={styles.biometricText}>Biometric sign-in appears here after your first sign-in.</Text>
          </View>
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
  guestLink: {
    minHeight: MIN_TOUCH_TARGET,
    alignItems: 'center',
    justifyContent: 'center',
    marginTop: spacing.group,
  },
  guestLinkText: {
    color: colors.accent,
    fontSize: typography.body,
    textAlign: 'center',
  },
  biometricSlot: {
    marginTop: spacing.titleGap,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
  },
  biometricText: {
    color: colors.textSecondary,
    fontSize: typography.caption,
    textAlign: 'center',
  },
});
