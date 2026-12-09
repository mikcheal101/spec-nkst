// Presentational view for the tier upgrade screen. No lifecycle, no
// transport; the container owns the upgrade press and session refresh.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';

import { CheckIcon } from '../components/icons/CheckIcon';
import { colors, radius, spacing, typography } from '../theme/tokens';

const NARROW_VIEWPORT_WIDTH = 375;
const MIN_TOUCH_TARGET = 44;
const COMPLETE_GUIDANCE = 'Your onboarding is complete. Upgrade to open eligible sermons and contributions.';
const INCOMPLETE_GUIDANCE = 'Finish every onboarding step first. The upgrade stays blocked until onboarding is complete.';
const COMMUNICANT_NOTE = 'Communicant-only content stays closed until a clerk approves verification.';

/** Render props for the upgrade view; the container wires the press. */
export interface TierUpgradeScreenViewProps {
  readonly onboardingComplete: boolean;
  readonly upgraded: boolean;
  readonly error: string | null;
  readonly busy: boolean;
  readonly onUpgrade: () => void;
}

export const TierUpgradeScreenView = ({
  onboardingComplete,
  upgraded,
  error,
  busy,
  onUpgrade,
}: TierUpgradeScreenViewProps) => (
  <ScrollView testID="tier-upgrade-scroll" contentContainerStyle={styles.scroll}>
    <View testID="tier-upgrade-content" style={styles.content}>
      <Text style={styles.title} accessibilityRole="header">
        Become a Standard Member
      </Text>
      <Text style={styles.body}>{onboardingComplete ? COMPLETE_GUIDANCE : INCOMPLETE_GUIDANCE}</Text>
      <Text testID="tier-upgrade-communicant-note" style={styles.body}>
        {COMMUNICANT_NOTE}
      </Text>
      {upgraded && (
        <View testID="tier-upgrade-success">
          <CheckIcon testID="upgrade-check-icon" />
          <Text style={styles.body}>Upgrade complete. Your new tier is active.</Text>
        </View>
      )}
      {error !== null && (
        <Text testID="tier-upgrade-error" style={styles.error} accessibilityRole="alert">
          {error}
        </Text>
      )}
      <TierUpgradeButton busy={busy} disabled={busy || !onboardingComplete} onPress={onUpgrade} />
    </View>
  </ScrollView>
);

/** Upgrade pressable with the in-flight loading state. */
const TierUpgradeButton = ({
  busy,
  disabled,
  onPress,
}: {
  readonly busy: boolean;
  readonly disabled: boolean;
  readonly onPress: () => void;
}) => (
  <Pressable
    testID="tier-upgrade-button"
    style={styles.primaryButton}
    onPress={onPress}
    disabled={disabled}
    accessibilityRole="button"
    accessibilityLabel="Upgrade to Standard Member"
    accessibilityState={{ disabled }}
  >
    {busy ? (
      <View testID="tier-upgrade-loading">
        <ActivityIndicator size="small" />
      </View>
    ) : (
      <Text style={styles.primaryButtonText}>Upgrade to Standard Member</Text>
    )}
  </Pressable>
);

const styles = StyleSheet.create({
  scroll: { flexGrow: 1, width: '100%', alignItems: 'center' },
  content: { width: '100%', maxWidth: NARROW_VIEWPORT_WIDTH, padding: spacing.screen, alignSelf: 'center' },
  title: { fontSize: typography.title, fontWeight: 'bold', color: colors.primary, marginBottom: spacing.titleGap },
  body: { fontSize: typography.body, color: colors.textSecondary, marginBottom: spacing.group },
  error: { fontSize: typography.body, color: colors.error, marginBottom: spacing.titleGap },
  primaryButton: { backgroundColor: colors.primary, padding: spacing.button, borderRadius: radius.control, alignItems: 'center', justifyContent: 'center', minHeight: MIN_TOUCH_TARGET, marginTop: spacing.titleGap },
  primaryButtonText: { color: colors.onPrimary, fontSize: typography.body },
});
