// Styles for the contributions sheet. Tokens only, no Tailwind.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { StyleSheet } from 'react-native';

import { colors, radius, spacing, typography } from '../theme/tokens';

/** Minimum touch height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

export const styles = StyleSheet.create({
  wrapper: {
    flex: 1,
    backgroundColor: colors.surface,
  },
  sheet: {
    flex: 1,
    backgroundColor: colors.surface,
    padding: spacing.screen,
  },
  amountHeader: {
    backgroundColor: colors.navy,
    borderRadius: radius.card,
    padding: spacing.screen,
    marginBottom: spacing.group,
  },
  sheetTitle: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.surface,
    marginBottom: spacing.labelGap,
  },
  amount: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.surface,
    marginBottom: spacing.labelGap,
  },
  gateCopy: {
    fontSize: typography.body,
    color: colors.surface,
  },
  fundRow: {
    flexDirection: 'row',
    marginBottom: spacing.group,
  },
  fundPill: {
    borderWidth: 1,
    borderColor: colors.accent,
    borderRadius: radius.pill,
    paddingHorizontal: spacing.group,
    paddingVertical: spacing.control,
    marginRight: spacing.control,
    minHeight: MIN_TOUCH_TARGET,
    alignItems: 'center',
    justifyContent: 'center',
  },
  fundPillText: {
    fontSize: typography.body,
    color: colors.accent,
  },
  segmented: {
    flexDirection: 'row',
    backgroundColor: colors.surfaceMuted,
    borderRadius: radius.pill,
    padding: spacing.control,
    marginBottom: spacing.group,
  },
  segmentSelected: {
    flex: 1,
    backgroundColor: colors.accent,
    borderRadius: radius.pill,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
  },
  segmentSelectedText: {
    fontSize: typography.body,
    color: colors.onPrimary,
  },
  segment: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
  },
  segmentText: {
    fontSize: typography.body,
    color: colors.textSecondary,
  },
  giveNow: {
    backgroundColor: colors.accent,
    borderRadius: radius.control,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
    padding: spacing.button,
  },
  giveNowText: {
    fontSize: typography.body,
    color: colors.onPrimary,
  },
});
