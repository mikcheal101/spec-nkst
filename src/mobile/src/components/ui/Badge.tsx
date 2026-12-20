import { StyleSheet, Text, View, type TextStyle, type ViewStyle } from 'react-native';

import { badge, colors, radius, spacing, typography } from '../../theme/tokens';

export type BadgeTone = 'neutral' | 'success' | 'warning' | 'danger' | 'info';

export interface BadgeProps {
  /** Short status text. */
  readonly label: string;
  /** Semantic fill. Default: neutral. */
  readonly tone?: BadgeTone;
  /** Stable test identifier. Default: badge. */
  readonly testID?: string;
}

/**
 * Compact status tag. Fills and text colors come only from theme tokens,
 * and each tone pair holds WCAG 2.1 AA contrast on its fill.
 */
export function Badge({ label, tone = 'neutral', testID = 'badge' }: BadgeProps) {
  return (
    <View
      testID={testID}
      style={[styles.badge, toneStyles[tone]]}
      accessible
      accessibilityRole="text"
      accessibilityLabel={label}
    >
      <Text testID={`${testID}-label`} style={[styles.label, toneTextStyles[tone]]}>
        {label}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  badge: {
    alignSelf: 'flex-start',
    maxWidth: '100%',
    borderRadius: radius.pill,
    paddingHorizontal: spacing.control,
    paddingVertical: spacing.labelGap,
  },
  label: {
    fontSize: typography.caption,
    flexShrink: 1,
  },
});

const toneStyles: Record<BadgeTone, ViewStyle> = {
  neutral: {
    backgroundColor: colors.surfaceMuted,
  },
  success: {
    backgroundColor: badge.success,
  },
  warning: {
    backgroundColor: badge.warning,
  },
  danger: {
    backgroundColor: badge.danger,
  },
  info: {
    backgroundColor: badge.info,
  },
};

const toneTextStyles: Record<BadgeTone, TextStyle> = {
  neutral: {
    color: colors.textSecondary,
  },
  success: {
    color: colors.success,
  },
  warning: {
    color: colors.warning,
  },
  danger: {
    color: colors.destructive,
  },
  info: {
    color: colors.info,
  },
};
