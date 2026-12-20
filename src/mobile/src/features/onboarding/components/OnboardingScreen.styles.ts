// Onboarding styles (028-platform-stabilization T009: split out of
// OnboardingScreen.tsx). Every style is a `StyleSheet` ID built from theme
// tokens: the form keeps the 375 px maxWidth layout contract and every input
// and button meets the 44 px minimum touch target.

import { StyleSheet } from 'react-native';
import { colors, radius, spacing, typography } from '../../../theme/tokens';

/** Narrow-viewport layout contract (FR-122, SC-008). */
const NARROW_VIEWPORT_WIDTH = 375;

/** Minimum touch target height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

export const styles = StyleSheet.create({
  loading: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
  },
  loadingText: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginTop: spacing.titleGap,
  },
  form: {
    width: '100%',
    maxWidth: NARROW_VIEWPORT_WIDTH,
    alignSelf: 'center',
    padding: spacing.screen,
  },
  title: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.text,
    marginBottom: spacing.labelGap,
  },
  subtitle: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginBottom: spacing.group,
    flexShrink: 1,
  },
  input: {
    minHeight: MIN_TOUCH_TARGET,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.control,
    padding: spacing.control,
    fontSize: typography.body,
    color: colors.text,
    marginBottom: spacing.control,
  },
  sectionHeader: {
    fontSize: typography.body,
    marginBottom: spacing.labelGap,
  },
  optionRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    marginBottom: spacing.control,
  },
  optionButton: {
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    padding: spacing.control,
    marginRight: spacing.control,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.control,
  },
  optionButtonLast: {
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    padding: spacing.control,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.control,
  },
  missingPhotoNotice: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginBottom: spacing.control,
    flexShrink: 1,
  },
  missingList: {
    marginBottom: spacing.group,
  },
  missingHeading: {
    fontSize: typography.body,
    color: colors.error,
    marginBottom: spacing.labelGap,
  },
  missingItem: {
    fontSize: typography.body,
    color: colors.error,
    flexShrink: 1,
  },
  errorText: {
    fontSize: typography.body,
    color: colors.error,
    marginBottom: spacing.control,
    flexShrink: 1,
  },
  successText: {
    fontSize: typography.body,
    color: colors.text,
    marginBottom: spacing.control,
    flexShrink: 1,
  },
  savedNotice: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginBottom: spacing.control,
    flexShrink: 1,
  },
  saveDraftButton: {
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    alignItems: 'center',
    padding: spacing.button,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.control,
    marginBottom: spacing.control,
  },
  submitButton: {
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    alignItems: 'center',
    padding: spacing.button,
    borderRadius: radius.control,
    backgroundColor: colors.primary,
    marginBottom: spacing.group,
  },
  submitButtonText: {
    color: colors.onPrimary,
  },
});
