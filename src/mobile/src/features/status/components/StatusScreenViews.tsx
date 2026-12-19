// Status screen branches (028-platform-stabilization T009: split out of
// StatusScreen.tsx so every function stays under 35 lines).
// FR-303: each verification status shows the correct screen.
// FR-304: `pending_verification` shows wait guidance.
// FR-305: `rejected` shows reasons plus correction steps plus resubmit action.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { ActivityIndicator, Pressable, Text, View } from 'react-native';
import type { VerificationStatusObject } from '../../../api/types';
import { styles } from './StatusScreen.styles';

/** Default wait guidance when pending carries no server steps (FR-304). */
const PENDING_WAIT_GUIDANCE =
  'Your profile is under review. We will notify you once a decision is made.';

/** T076 session-expired heading (spec Edge/session-expiry, verification-contract 4.4). */
const SESSION_EXPIRED_TITLE = 'Session expired';

/** T076 session-expired guidance: requires sign-in again, exposes no restricted data. */
const SESSION_EXPIRED_GUIDANCE = 'Your session has expired. Sign in again to continue.';

export function SessionExpiredView({ onSignIn }: { onSignIn?: () => void }) {
  return (
    <View testID="session-expired">
      <Text style={styles.title} accessibilityRole="header">
        {SESSION_EXPIRED_TITLE}
      </Text>
      <Text style={styles.body}>{SESSION_EXPIRED_GUIDANCE}</Text>
      <SignInButton onPress={onSignIn} />
    </View>
  );
}

export function StatusLoadingView({ onSignIn }: { onSignIn?: () => void }) {
  return (
    <View testID="status-loading" style={styles.loading} accessibilityRole="progressbar">
      <ActivityIndicator size="large" />
      <Text style={styles.loadingText}>Loading your status…</Text>
      <Text style={styles.body}>If this takes long, sign in again to continue.</Text>
      <SignInButton onPress={onSignIn} />
    </View>
  );
}

function SignInButton({ onPress }: { onPress?: () => void }) {
  return (
    <Pressable
      testID="sign-in-button"
      style={styles.primaryButton}
      onPress={onPress}
      accessibilityRole="button"
      accessibilityLabel="Sign in"
    >
      <Text style={styles.primaryButtonText}>Sign in</Text>
    </Pressable>
  );
}

export function OnboardingIncompleteView({ onStartOnboarding }: { onStartOnboarding?: () => void }) {
  return (
    <View>
      <Text style={styles.title} accessibilityRole="header">
        Complete your onboarding
      </Text>
      <Text style={styles.body}>
        Your member profile is not finished yet. Start onboarding to complete your details and
        submit them for verification.
      </Text>
      <Pressable
        testID="start-onboarding-button"
        style={styles.primaryButton}
        onPress={onStartOnboarding}
        accessibilityRole="button"
        accessibilityLabel="Start onboarding"
      >
        <Text style={styles.primaryButtonText}>Start onboarding</Text>
      </Pressable>
    </View>
  );
}

export function PendingView({ status }: { status: VerificationStatusObject }) {
  return (
    <View>
      <Text style={styles.title} accessibilityRole="header">
        Verification pending
      </Text>
      <View testID="status-pending-guidance" style={styles.pendingBanner}>
        {status.correctionSteps.length > 0 ? (
          status.correctionSteps.map((step, index) => (
            <Text key={`pending-step-${index}`} style={styles.pendingBannerText}>
              {step}
            </Text>
          ))
        ) : (
          <Text style={styles.pendingBannerText}>{PENDING_WAIT_GUIDANCE}</Text>
        )}
      </View>
    </View>
  );
}
