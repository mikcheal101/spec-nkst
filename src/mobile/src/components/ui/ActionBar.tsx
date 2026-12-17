import { Pressable, StyleSheet, Text, View, type TextStyle, type ViewStyle } from 'react-native';

import { MIN_TOUCH_TARGET } from './ui.constants';
import { colors, radius, spacing, typography } from '../../theme/tokens';

type ActionTone = 'primary' | 'secondary' | 'destructive';

/** One action rendered by ActionBar. */
interface ActionBarAction {
  /** Visible button text. Also the accessible name. */
  readonly label: string;
  /** Press handler. */
  readonly onPress: () => void;
  /** Disables the button. Assistive technology still announces the disabled state. */
  readonly disabled?: boolean;
  /** Optional accessible hint for the action result. */
  readonly accessibilityHint?: string;
  /** Stable test identifier. Default: action-bar-<tone>. */
  readonly testID?: string;
}

export interface ActionBarProps {
  /** Main action, rendered last (rightmost). */
  readonly primary?: ActionBarAction;
  /** Supporting action, rendered first. */
  readonly secondary?: ActionBarAction;
  /** Destructive action, rendered before the primary action. */
  readonly destructive?: ActionBarAction;
  /** Stable test identifier. Default: action-bar. */
  readonly testID?: string;
}

function ActionButton({ action, tone }: { action: ActionBarAction; tone: ActionTone }) {
  const disabled = action.disabled === true;
  return (
    <Pressable
      testID={action.testID ?? `action-bar-${tone}`}
      style={[styles.button, toneStyles[tone], disabled && styles.buttonDisabled]}
      onPress={action.onPress}
      disabled={disabled}
      accessibilityRole="button"
      accessibilityLabel={action.label}
      accessibilityHint={action.accessibilityHint}
      accessibilityState={{ disabled }}
    >
      <Text style={[styles.buttonText, toneTextStyles[tone], disabled && styles.buttonTextDisabled]}>
        {action.label}
      </Text>
    </Pressable>
  );
}

/**
 * Row of form actions with one visual hierarchy: secondary, destructive,
 * primary. Every button meets the 44x44 touch target and wraps at 375 px.
 * Renders nothing when no action is supplied.
 */
export function ActionBar({ primary, secondary, destructive, testID = 'action-bar' }: ActionBarProps) {
  if (primary === undefined && secondary === undefined && destructive === undefined) return null;
  return (
    <View style={styles.bar} testID={testID}>
      {secondary !== undefined && <ActionButton action={secondary} tone="secondary" />}
      {destructive !== undefined && <ActionButton action={destructive} tone="destructive" />}
      {primary !== undefined && <ActionButton action={primary} tone="primary" />}
    </View>
  );
}

const styles = StyleSheet.create({
  bar: {
    width: '100%',
    flexDirection: 'row',
    flexWrap: 'wrap',
    alignItems: 'center',
    gap: spacing.control,
  },
  button: {
    flexGrow: 1,
    flexShrink: 1,
    flexBasis: 0,
    minWidth: MIN_TOUCH_TARGET,
    minHeight: MIN_TOUCH_TARGET,
    paddingHorizontal: spacing.button,
    paddingVertical: spacing.control,
    borderRadius: radius.control,
    alignItems: 'center',
    justifyContent: 'center',
  },
  buttonDisabled: {
    backgroundColor: colors.surfaceMuted,
    borderColor: colors.line,
  },
  buttonText: {
    fontSize: typography.body,
    textAlign: 'center',
  },
  buttonTextDisabled: {
    color: colors.textSecondary,
  },
});

const toneStyles: Record<ActionTone, ViewStyle> = {
  primary: {
    backgroundColor: colors.accent,
  },
  secondary: {
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
  },
  destructive: {
    backgroundColor: colors.destructiveBg,
    borderWidth: 1,
    borderColor: colors.destructive,
  },
};

const toneTextStyles: Record<ActionTone, TextStyle> = {
  primary: {
    color: colors.onPrimary,
    fontWeight: 'bold',
  },
  secondary: {
    color: colors.text,
  },
  destructive: {
    color: colors.destructive,
  },
};
