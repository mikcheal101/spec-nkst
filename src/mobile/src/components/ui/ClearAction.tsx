import { Pressable, StyleSheet, View } from 'react-native';

import { MIN_TOUCH_TARGET } from './ui.constants';
import { colors, radius } from '../../theme/tokens';

const GLYPH_SIZE = 12;
const LINE_THICKNESS = 2;
const DISABLED_OPACITY = 0.5;

export interface ClearActionProps {
  /** Clears the field value. */
  readonly onPress: () => void;
  /** Field name used in the accessible label: "Clear <fieldLabel>". */
  readonly fieldLabel?: string;
  /** Disables the control. Assistive technology still announces the disabled state. */
  readonly disabled?: boolean;
  /** Stable test identifier. Default: clear-action. */
  readonly testID?: string;
}

/**
 * Clear control for a form field. The cross glyph is drawn with two plain
 * views, so no raw Unicode symbol is used. The accessible name carries the
 * meaning and the touch target is at least 44x44.
 */
export function ClearAction({
  onPress,
  fieldLabel = 'field',
  disabled = false,
  testID = 'clear-action',
}: ClearActionProps) {
  return (
    <Pressable
      testID={testID}
      style={[styles.button, disabled && styles.buttonDisabled]}
      onPress={onPress}
      disabled={disabled}
      hitSlop={8}
      accessibilityRole="button"
      accessibilityLabel={`Clear ${fieldLabel}`}
      accessibilityState={{ disabled }}
    >
      <View
        testID={`${testID}-glyph`}
        style={styles.glyph}
        accessibilityElementsHidden
        importantForAccessibility="no-hide-descendants"
      >
        <View style={[styles.line, styles.lineForward]} />
        <View style={[styles.line, styles.lineBackward]} />
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: {
    minWidth: MIN_TOUCH_TARGET,
    minHeight: MIN_TOUCH_TARGET,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radius.pill,
  },
  buttonDisabled: {
    opacity: DISABLED_OPACITY,
  },
  glyph: {
    width: GLYPH_SIZE,
    height: GLYPH_SIZE,
    alignItems: 'center',
    justifyContent: 'center',
  },
  line: {
    position: 'absolute',
    width: GLYPH_SIZE,
    height: LINE_THICKNESS,
    borderRadius: LINE_THICKNESS,
    backgroundColor: colors.textSecondary,
  },
  lineForward: {
    transform: [{ rotate: '45deg' }],
  },
  lineBackward: {
    transform: [{ rotate: '-45deg' }],
  },
});
