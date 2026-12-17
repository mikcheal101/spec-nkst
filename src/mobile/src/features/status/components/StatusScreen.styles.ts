// Status screen styles (028-platform-stabilization T009: split out of
// StatusScreen.tsx to keep every file under its ceiling).

import { StyleSheet } from 'react-native';
import { colors, radius, spacing, typography } from '../../../theme/tokens';

/** Minimum touch target height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

/** Narrow-viewport content cap (FR-122, SC-008). */
const NARROW_VIEWPORT_WIDTH = 375;

export const styles = StyleSheet.create({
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
