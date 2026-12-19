// Forced-rotation styles (028-platform-stabilization T009: split out of
// ForcedRotationScreen.tsx).

import { StyleSheet } from 'react-native';
import { colors, radius, spacing, typography } from '../../../theme/tokens';

/** Minimum touch target height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

export const styles = StyleSheet.create({
  flex: {
    flex: 1,
    backgroundColor: colors.navy,
  },
  header: {
    backgroundColor: colors.navy,
    alignItems: 'center',
    paddingTop: spacing.screen,
    paddingHorizontal: spacing.screen,
    paddingBottom: spacing.group,
  },
  logoChip: {
    backgroundColor: colors.surface,
    width: 56,
    height: 56,
    borderRadius: 28,
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: spacing.titleGap,
  },
  headerBand: {
    backgroundColor: colors.accent,
    height: 4,
    width: '100%',
  },
  scroll: {
    flexGrow: 1,
    backgroundColor: colors.navy,
    paddingHorizontal: spacing.screen,
    paddingBottom: spacing.screen,
    paddingTop: spacing.group,
    width: '100%',
    alignSelf: 'center',
  },
  sheet: {
    backgroundColor: colors.surface,
    borderRadius: radius.sheet,
    padding: spacing.screen,
    width: '100%',
    maxWidth: 375,
    alignSelf: 'center',
  },
  title: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.surface,
    textAlign: 'center',
    marginBottom: spacing.labelGap,
  },
  subtitle: {
    fontSize: typography.body,
    color: colors.surface,
    textAlign: 'center',
    marginBottom: spacing.labelGap,
  },
  label: {
    fontSize: typography.body,
    color: colors.text,
    marginBottom: spacing.labelGap,
  },
  fieldRow: {
    flexDirection: 'row',
    alignItems: 'center',
    borderColor: colors.line,
    borderWidth: 1,
    borderRadius: radius.control,
    paddingHorizontal: spacing.control,
    marginBottom: spacing.control,
    minHeight: MIN_TOUCH_TARGET,
    backgroundColor: colors.surface,
  },
  fieldRowFocused: {
    borderColor: colors.accent,
    borderWidth: 2,
  },
  fieldRowError: {
    borderColor: colors.error,
  },
  glyph: {
    marginRight: spacing.control,
    alignItems: 'center',
    justifyContent: 'center',
  },
  inputFlex: {
    flex: 1,
    fontSize: typography.body,
    color: colors.text,
    minHeight: MIN_TOUCH_TARGET,
  },
  eyeToggle: {
    minHeight: MIN_TOUCH_TARGET,
    minWidth: MIN_TOUCH_TARGET,
    alignItems: 'center',
    justifyContent: 'center',
  },
  error: {
    color: colors.error,
    fontSize: typography.body,
    marginBottom: spacing.titleGap,
  },
  submitButton: {
    backgroundColor: colors.accent,
    padding: spacing.button,
    borderRadius: radius.control,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
    marginTop: spacing.titleGap,
  },
  submitButtonDisabled: {
    backgroundColor: colors.line,
  },
  submitText: {
    color: colors.onPrimary,
    fontSize: typography.body,
    fontWeight: 'bold',
  },
});
