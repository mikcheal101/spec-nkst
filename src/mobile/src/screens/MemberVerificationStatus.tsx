// T041 member status screen (US4): pending, verified, rejected reason, + unknown-fallback views.
// FR-017: member sees verification status; rejected lists reasons verbatim.
// FR-021: 375 px narrow-viewport layout, no horizontal scroll/clipped controls.
// WCAG 2.1 AA: header roles, token contrast pairs, logical reading order.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { ActivityIndicator, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import type { VerificationStatusObject } from '../api/types';
import { colors, radius, spacing, typography } from '../theme/tokens';

/** Narrow-viewport content cap (FR-021, SC-008). */
const NARROW_VIEWPORT_WIDTH = 375;

/** Pending wait guidance (matches /under review|pending/i per T036 contract). */
const PENDING_GUIDANCE =
  'Your profile is under review. We will notify you once a decision is made.';

export interface MemberVerificationStatusProps {
  /** Null while the status read is in flight; renders the loading state. */
  status: VerificationStatusObject | null;
}

const PendingStatusView = () => (
  <View testID="member-status-pending">
    <Text style={styles.title} accessibilityRole="header">
      Your verification status
    </Text>
    <View style={styles.pendingBanner}>
      <Text style={styles.pendingText}>{PENDING_GUIDANCE}</Text>
    </View>
  </View>
);

const VerifiedStatusView = () => (
  <View testID="member-status-verified">
    <Text style={styles.title} accessibilityRole="header">
      Verification complete
    </Text>
    <View style={styles.verifiedBanner}>
      <Text style={styles.verifiedText}>
        Your profile is verified. You now have full access to member features.
      </Text>
    </View>
  </View>
);

const RejectedStatusView = ({ reasons }: { reasons: readonly string[] }) => (
  <View testID="member-status-rejected">
    <Text style={styles.title} accessibilityRole="header">
      Verification rejected
    </Text>
    <View testID="member-rejection-reason" style={styles.rejectedBanner} accessibilityRole="alert">
      {reasons.map((reason, index) => (
        <View key={`reason-${index}`} style={styles.row}>
          <Text style={styles.reasonBullet} accessibilityElementsHidden>
            {'\u2022 '}
          </Text>
          <Text style={styles.reasonText}>{reason}</Text>
        </View>
      ))}
    </View>
  </View>
);

const UnknownStatusView = () => (
  <View testID="member-status-unknown">
    <Text style={styles.title} accessibilityRole="header">
      Verification status unavailable
    </Text>
    <View style={styles.unknownBanner}>
      <Text style={styles.unknownText}>
        We could not determine your verification status. Please try again later.
      </Text>
    </View>
  </View>
);

export const MemberVerificationStatus = ({ status }: MemberVerificationStatusProps) => {
  if (status === null) {
    return (
      <SafeAreaView
        testID="member-status-loading"
        style={styles.safeArea}
        accessibilityRole="progressbar"
      >
        <View style={styles.loading}>
          <ActivityIndicator size="large" />
          <Text style={styles.loadingText}>Loading your verification status…</Text>
        </View>
      </SafeAreaView>
    );
  }
  const isKnownStatus =
    status.status === 'pending_verification' ||
    status.status === 'rejected' ||
    status.status === 'verified';
  return (
    <SafeAreaView style={styles.safeArea}>
      <ScrollView
        testID="member-status-scroll"
        horizontal={false}
        contentContainerStyle={styles.scroll}
      >
        <View testID="member-status-content" style={styles.content}>
          {status.status === 'pending_verification' && <PendingStatusView />}
          {status.status === 'rejected' && <RejectedStatusView reasons={status.reasons} />}
          {status.status === 'verified' && <VerifiedStatusView />}
          {/* Safe fallback: never render a silent blank for unexpected values. */}
          {!isKnownStatus && <UnknownStatusView />}
        </View>
      </ScrollView>
    </SafeAreaView>
  );
};

const styles = StyleSheet.create({
  safeArea: { flex: 1 },
  loading: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: spacing.screen },
  loadingText: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginTop: spacing.titleGap,
  },
  scroll: { flexGrow: 1, width: '100%', alignItems: 'center' },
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
  pendingBanner: {
    backgroundColor: colors.warningBg,
    borderRadius: radius.card,
    padding: spacing.control,
  },
  pendingText: { fontSize: typography.body, color: colors.warning },
  verifiedBanner: {
    backgroundColor: colors.successBg,
    borderRadius: radius.card,
    padding: spacing.control,
  },
  verifiedText: { fontSize: typography.body, color: colors.success },
  unknownBanner: {
    backgroundColor: colors.infoBg,
    borderRadius: radius.card,
    padding: spacing.control,
  },
  unknownText: { fontSize: typography.body, color: colors.info },
  rejectedBanner: {
    backgroundColor: colors.destructiveBg,
    borderRadius: radius.card,
    padding: spacing.control,
  },
  row: { flexDirection: 'row', gap: spacing.labelGap, flexWrap: 'wrap', marginBottom: spacing.labelGap },
  reasonBullet: { fontSize: typography.body, color: colors.destructive },
  reasonText: { fontSize: typography.body, color: colors.destructive, flexShrink: 1 },
});
