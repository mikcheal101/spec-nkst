// Status screen for feature 019 (member mobile onboarding, US3).
// FR-303: each verification status shows the correct screen.
// FR-304: `pending_verification` shows wait guidance.
// FR-305: `rejected` shows reasons plus correction steps plus resubmit action.
// T076: `sessionExpired` shows the sign-in-required branch with no restricted data
// (spec Edge/session-expiry, verification-contract 4.4 `UNAUTHENTICATED`).
// SC-011 / FR-122: WCAG 2.1 AA text contrast, logical focus order, 44 px touch
// targets; 375 px narrow-viewport layout with no horizontal scrolling.
//
// Group D: `rejected` renders a red-tint banner plus reasons/steps/resubmit;
// `pending_verification` renders an amber banner; `verified` renders a green
// badge with entry links to Contributions and Announcements only (no other
// feature cards).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import type { VerificationStatusObject } from '../api/types';
import { colors, radius, spacing, typography } from '../theme/tokens';

/** Minimum touch target height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

/** T076 session-expired heading (spec Edge/session-expiry, verification-contract 4.4). */
const SESSION_EXPIRED_TITLE = 'Session expired';

/** T076 session-expired guidance: requires sign-in again, exposes no restricted data. */
const SESSION_EXPIRED_GUIDANCE = 'Your session has expired. Sign in again to continue.';

/** Narrow-viewport content cap (FR-122, SC-008). */
const NARROW_VIEWPORT_WIDTH = 375;

/** Default wait guidance when pending carries no server steps (FR-304). */
export const PENDING_WAIT_GUIDANCE =
  'Your profile is under review. We will notify you once a decision is made.';

export interface StatusScreenProps {
  /** Null while the V1 status read is in flight (data lives in `useVerificationStatus`, T056). */
  status: VerificationStatusObject | null;
  /** V5 idempotent resubmit intent (`rejected` -> `pending_verification`). */
  onResubmit?: () => void;
  /** Navigate into onboarding from `onboarding_incomplete`. */
  onStartOnboarding?: () => void;
  /** Resubmit request in flight; disables the resubmit button. */
  isResubmitting?: boolean;
  /** Resubmit failure text; rendered verbatim. */
  resubmitError?: string;
  /**
   * Session expired (401/refresh failure cleared via
   * `useSignOut.handleSessionExpiry`, T076). Takes precedence over every
   * status branch: the screen requires sign-in again and exposes no
   * restricted data (verification-contract 4.4 `UNAUTHENTICATED`).
   */
  sessionExpired?: boolean;
  /** Navigate back to sign-in from the session-expired branch. */
  onSignIn?: () => void;
  /** Open contributions from the `verified` badge (Group D entry link). */
  onOpenContributions?: () => void;
  /** Open announcements from the `verified` badge (Group D entry link). */
  onOpenAnnouncements?: () => void;
}

export const StatusScreen = ({
  status,
  onResubmit,
  onStartOnboarding,
  isResubmitting = false,
  resubmitError,
  sessionExpired = false,
  onSignIn,
  onOpenContributions,
  onOpenAnnouncements,
}: StatusScreenProps) => {
  const handleSignIn = (): void => {
    onSignIn?.();
  };

  if (sessionExpired) {
    return (
      <ScrollView testID="status-scroll" contentContainerStyle={styles.scroll}>
        <View testID="status-content" style={styles.content}>
          <View testID="session-expired">
            <Text style={styles.title} accessibilityRole="header">
              {SESSION_EXPIRED_TITLE}
            </Text>
            <Text style={styles.body}>{SESSION_EXPIRED_GUIDANCE}</Text>
            <Pressable
              testID="sign-in-button"
              style={styles.primaryButton}
              onPress={handleSignIn}
              accessibilityRole="button"
              accessibilityLabel="Sign in"
            >
              <Text style={styles.primaryButtonText}>Sign in</Text>
            </Pressable>
          </View>
        </View>
      </ScrollView>
    );
  }

  if (status === null) {
    return (
      <View testID="status-loading" style={styles.loading} accessibilityRole="progressbar">
        <ActivityIndicator size="large" />
        <Text style={styles.loadingText}>Loading your status…</Text>
        <Text style={styles.body}>If this takes long, sign in again to continue.</Text>
        <Pressable
          testID="sign-in-button"
          style={styles.primaryButton}
          onPress={handleSignIn}
          accessibilityRole="button"
          accessibilityLabel="Sign in"
        >
          <Text style={styles.primaryButtonText}>Sign in</Text>
        </Pressable>
      </View>
    );
  }

  const handleResubmit = (): void => {
    if (isResubmitting) return;
    onResubmit?.();
  };

  const handleStartOnboarding = (): void => {
    onStartOnboarding?.();
  };

  const handleOpenContributions = (): void => {
    onOpenContributions?.();
  };

  const handleOpenAnnouncements = (): void => {
    onOpenAnnouncements?.();
  };

  return (
    <ScrollView testID="status-scroll" contentContainerStyle={styles.scroll}>
      <View testID="status-content" style={styles.content}>
        {status.status === 'onboarding_incomplete' && (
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
              onPress={handleStartOnboarding}
              accessibilityRole="button"
              accessibilityLabel="Start onboarding"
            >
              <Text style={styles.primaryButtonText}>Start onboarding</Text>
            </Pressable>
          </View>
        )}

        {status.status === 'pending_verification' && (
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
        )}

        {status.status === 'rejected' && (
          <View>
            <Text style={styles.title} accessibilityRole="header">
              Verification needs attention
            </Text>
            <View testID="rejected-banner" style={styles.rejectedBanner}>
              <Text style={styles.rejectedBannerText}>
                Your profile was not approved. Review the reasons below, make the corrections, then
                resubmit.
              </Text>
            </View>
            <Text style={styles.sectionHeading} accessibilityRole="header">
              Reasons
            </Text>
            <View testID="rejection-reasons">
              {status.reasons.map((reason, index) => (
                <View key={`reason-${index}`} style={styles.row}>
                  <Text style={styles.listItem} accessibilityElementsHidden>
                    {'\u2022 '}
                  </Text>
                  <Text style={styles.listItem}>{reason}</Text>
                </View>
              ))}
            </View>
            <Text style={styles.sectionHeading} accessibilityRole="header">
              Correction steps
            </Text>
            <View testID="correction-steps">
              {status.correctionSteps.map((step, index) => (
                <View key={`correction-${index}`} style={styles.row}>
                  <Text style={styles.listItem} accessibilityElementsHidden>{`${index + 1}.`}</Text>
                  <Text style={styles.listItem}>{step}</Text>
                </View>
              ))}
            </View>
            {resubmitError !== undefined && resubmitError.length > 0 && (
              <Text style={styles.error} accessibilityRole="alert" accessibilityLiveRegion="polite">
                {resubmitError}
              </Text>
            )}
            <Pressable
              testID="resubmit-button"
              style={[styles.primaryButton, isResubmitting && styles.primaryButtonDisabled]}
              onPress={handleResubmit}
              disabled={isResubmitting}
              accessibilityRole="button"
              accessibilityLabel="Resubmit for review"
              accessibilityState={{ disabled: isResubmitting }}
            >
              {isResubmitting ? (
                <View testID="resubmit-loading">
                  <ActivityIndicator size="small" />
                </View>
              ) : (
                <Text style={styles.primaryButtonText}>Resubmit for review</Text>
              )}
            </Pressable>
          </View>
        )}

        {status.status === 'verified' && (
          <View>
            <Text style={styles.title} accessibilityRole="header">
              Verified
            </Text>
            <View testID="verified-access" style={styles.verifiedBadge}>
              <Text style={styles.verifiedText}>
                Your member access is ready. Choose where to go next.
              </Text>
              <Pressable
                testID="verified-contributions-link"
                style={styles.entryLink}
                onPress={handleOpenContributions}
                accessibilityRole="button"
                accessibilityLabel="Open contributions"
              >
                <Text style={styles.entryLinkText}>Open contributions</Text>
              </Pressable>
              <Pressable
                testID="verified-announcements-link"
                style={styles.entryLink}
                onPress={handleOpenAnnouncements}
                accessibilityRole="button"
                accessibilityLabel="Open announcements"
              >
                <Text style={styles.entryLinkText}>Open announcements</Text>
              </Pressable>
            </View>
          </View>
        )}
      </View>
    </ScrollView>
  );
};

const styles = StyleSheet.create({
  loading: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    padding: spacing.screen,
  },
  loadingText: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginTop: spacing.titleGap,
  },
  scroll: {
    flexGrow: 1,
    width: '100%',
    alignItems: 'center',
  },
  content: {
    width: '100%',
    maxWidth: NARROW_VIEWPORT_WIDTH,
    padding: spacing.screen,
    alignSelf: 'center',
  },
  title: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.primary,
    marginBottom: spacing.titleGap,
  },
  body: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginBottom: spacing.group,
  },
  sectionHeading: {
    fontSize: typography.body,
    fontWeight: 'bold',
    marginBottom: spacing.labelGap,
  },
  listItem: {
    fontSize: typography.body,
    marginBottom: spacing.labelGap,
    flexShrink: 1,
  },
  row: {
    flexDirection: 'row',
    gap: spacing.labelGap,
    flexWrap: 'wrap',
  },
  error: {
    fontSize: typography.body,
    color: colors.error,
    marginBottom: spacing.titleGap,
  },
  primaryButton: {
    backgroundColor: colors.primary,
    padding: spacing.button,
    borderRadius: radius.control,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
    marginTop: spacing.titleGap,
  },
  primaryButtonDisabled: {
    backgroundColor: colors.line,
  },
  primaryButtonText: {
    color: colors.onPrimary,
    fontSize: typography.body,
  },
  pendingBanner: {
    backgroundColor: colors.warningBg,
    borderRadius: radius.card,
    padding: spacing.control,
  },
  pendingBannerText: {
    fontSize: typography.body,
    color: colors.warning,
    marginBottom: spacing.labelGap,
  },
  rejectedBanner: {
    backgroundColor: colors.destructiveBg,
    borderRadius: radius.card,
    padding: spacing.control,
    marginBottom: spacing.group,
  },
  rejectedBannerText: {
    fontSize: typography.body,
    color: colors.destructive,
  },
  verifiedBadge: {
    backgroundColor: colors.successBg,
    borderRadius: radius.card,
    padding: spacing.control,
  },
  verifiedText: {
    fontSize: typography.body,
    color: colors.success,
    marginBottom: spacing.group,
  },
  entryLink: {
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.card,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
    marginTop: spacing.labelGap,
    padding: spacing.button,
  },
  entryLinkText: {
    fontSize: typography.body,
    color: colors.success,
  },
});
