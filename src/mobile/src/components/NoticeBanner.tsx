// Notice banner for feature 020 (member classification tiers), Group F.
// Scope: notifications surface only. Green Success Toast + amber Warning
// Banner per the 006 kit, painted exclusively with Group A tokens
// (colors.success/successBg, colors.warning/warningBg). No literals.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { Pressable, StyleSheet, Text, View } from 'react-native';

import { AlertTriangleIcon } from './icons/AlertIcon';
import { CheckCircleIcon } from './icons/CheckIcon';
import { colors, radius, spacing, typography } from '../theme/tokens';

/** Banner variant: green success toast or amber warning banner. */
export type NoticeVariant = 'success' | 'warning';

export interface NoticeBannerProps {
  /** Green toast (`success`) or amber banner (`warning`). */
  readonly variant: NoticeVariant;
  /** Member-facing message text. */
  readonly message: string;
  /** Stable test identifier override. Defaults per variant. */
  readonly testID?: string;
  /** Optional dismiss handler; renders a dismiss control when provided. */
  readonly onDismiss?: () => void;
}

const TEST_IDS: Record<NoticeVariant, string> = {
  success: 'notice-banner-success',
  warning: 'notice-banner-warning',
};

export const NoticeBanner = ({ variant, message, testID, onDismiss }: NoticeBannerProps) => {
  const resolvedTestID = testID ?? TEST_IDS[variant];
  const isSuccess = variant === 'success';
  return (
    <View
      testID={resolvedTestID}
      style={[styles.base, isSuccess ? styles.success : styles.warning]}
      accessibilityRole="alert"
      accessibilityLabel={isSuccess ? `Success: ${message}` : `Warning: ${message}`}
    >
      {isSuccess ? (
        <CheckCircleIcon color={colors.success} testID="notice-banner-success-icon" />
      ) : (
        <AlertTriangleIcon color={colors.warning} testID="notice-banner-warning-icon" />
      )}
      <Text testID={`${resolvedTestID}-message`} style={[styles.message, isSuccess ? styles.successText : styles.warningText]}>
        {message}
      </Text>
      {onDismiss !== undefined && (
        <Pressable
          testID={`${resolvedTestID}-dismiss`}
          style={styles.dismiss}
          onPress={() => onDismiss()}
          accessibilityRole="button"
          accessibilityLabel="Dismiss notice"
          hitSlop={8}
        >
          <Text style={[styles.dismissText, isSuccess ? styles.successText : styles.warningText]}>Dismiss</Text>
        </Pressable>
      )}
    </View>
  );
};

const MIN_TOUCH_TARGET = 44;

const styles = StyleSheet.create({
  base: {
    width: '100%',
    flexDirection: 'row',
    alignItems: 'center',
    minHeight: MIN_TOUCH_TARGET,
    borderWidth: 1,
    borderRadius: radius.control,
    padding: spacing.control,
    gap: spacing.control,
  },
  success: {
    backgroundColor: colors.successBg,
    borderColor: colors.success,
  },
  warning: {
    backgroundColor: colors.warningBg,
    borderColor: colors.warning,
  },
  message: {
    flex: 1,
    flexShrink: 1,
    fontSize: typography.body,
  },
  successText: {
    color: colors.success,
  },
  warningText: {
    color: colors.warning,
  },
  dismiss: {
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    paddingHorizontal: spacing.control,
  },
  dismissText: {
    fontSize: typography.body,
    fontWeight: 'bold',
  },
});
