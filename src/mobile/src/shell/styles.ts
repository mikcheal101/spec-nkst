// Shell styles (028-platform-stabilization T009: extracted from App.tsx so
// the composition file stays inside the 180-line view ceiling).

import { StyleSheet } from 'react-native';
import { colors, radius, spacing, typography } from '../theme/tokens';

/** Minimum touch target height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

/** Brand chip diameter (Group B shell brand). */
const BRAND_CHIP_SIZE = 32;

export const styles = StyleSheet.create({
  safeArea: {
    flex: 1,
    backgroundColor: colors.surface,
  },
  brandHeader: {
    flexDirection: 'row',
    backgroundColor: colors.surface,
    alignItems: 'center',
    justifyContent: 'center',
    paddingVertical: spacing.control,
  },
  brandChip: {
    width: BRAND_CHIP_SIZE,
    height: BRAND_CHIP_SIZE,
    borderRadius: radius.pill,
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.navy,
    alignItems: 'center',
    justifyContent: 'center',
    marginRight: spacing.control,
  },
  brandCross: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.navy,
  },
  wordmark: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.navy,
  },
  content: {
    flex: 2,
    backgroundColor: colors.surface,
  },
  tabBar: {
    flexDirection: 'row',
    justifyContent: 'space-around',
    backgroundColor: colors.surface,
    borderTopWidth: 1,
    borderTopColor: colors.line,
    paddingVertical: spacing.control,
  },
  tab: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
    paddingHorizontal: spacing.control,
    borderRadius: radius.pill,
  },
  tabAccent: {
    backgroundColor: colors.accent,
  },
  tabText: {
    fontSize: typography.caption,
    color: colors.textSecondary,
  },
  tabAccentText: {
    color: colors.onPrimary,
  },
  bellWrap: {
    flexDirection: 'row',
    alignItems: 'flex-start',
  },
  dot: {
    width: spacing.control,
    height: spacing.control,
    borderRadius: radius.pill,
    backgroundColor: colors.accent,
  },
});
