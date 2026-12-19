// Photo upload styles (028-platform-stabilization T009: split out of
// PhotoUpload.tsx to keep the view under 180 lines).

import { StyleSheet } from 'react-native';
import { colors, radius, spacing, typography } from '../../theme/tokens';

/** Minimum touch target height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

export const styles = StyleSheet.create({
  container: {
    width: '100%',
    maxWidth: 375,
  },
  title: {
    fontSize: typography.body,
    fontWeight: 'bold',
    marginBottom: spacing.labelGap,
  },
  pickButton: {
    borderColor: colors.line,
    borderWidth: 1,
    borderRadius: radius.control,
    padding: spacing.button,
    backgroundColor: colors.surfaceMuted,
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    alignItems: 'center',
    marginBottom: spacing.control,
  },
  consentRow: {
    flexDirection: 'row',
    alignItems: 'center',
    minHeight: MIN_TOUCH_TARGET,
    marginBottom: spacing.control,
  },
  consentBox: {
    width: 24,
    height: 24,
    borderColor: colors.textSecondary,
    borderWidth: 1,
    borderRadius: radius.control,
    marginRight: spacing.control,
    alignItems: 'center',
    justifyContent: 'center',
  },
  consentBoxChecked: {
    borderColor: colors.primary,
    borderWidth: 2,
  },
  consentTick: {
    fontSize: typography.body,
    color: colors.primary,
  },
  consentText: {
    flex: 1,
    fontSize: typography.body,
    flexShrink: 1,
  },
  uploadButton: {
    backgroundColor: colors.primary,
    padding: spacing.button,
    borderRadius: radius.control,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
    marginBottom: spacing.control,
  },
  buttonDisabled: {
    backgroundColor: colors.line,
  },
  buttonText: {
    color: colors.onPrimary,
    fontSize: typography.body,
  },
  pickButtonText: {
    color: colors.text,
    fontSize: typography.body,
  },
  error: {
    color: colors.error,
    fontSize: typography.body,
    marginBottom: spacing.control,
  },
  preview: {
    marginTop: spacing.control,
    alignItems: 'center',
  },
  previewImage: {
    width: 160,
    height: 200,
    borderRadius: radius.control,
  },
});
