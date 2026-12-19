// One reusable radio-style option row: a labelled set of pills with explicit
// selected state and 44x44 touch targets. Purely presentational.
// Strict TS: no `any`.

import { Pressable, StyleSheet, Text, View } from 'react-native';

import { colors, radius, spacing, typography } from '../../../theme/tokens';

const MIN_TARGET = 44;

export interface PickerOption<T extends string> {
  readonly value: T;
  readonly label: string;
}

export interface OptionPickerProps<T extends string> {
  readonly label: string;
  readonly options: readonly PickerOption<T>[];
  readonly selected: T;
  readonly onSelect: (value: T) => void;
  readonly testID: string;
}

/** Labelled radio group; the caller owns the value. */
export function OptionPicker<T extends string>({
  label,
  options,
  selected,
  onSelect,
  testID,
}: OptionPickerProps<T>) {
  return (
    <View testID={testID} accessibilityLabel={label}>
      <Text style={styles.label}>{label}</Text>
      <View style={styles.row}>
        {options.map((option) => {
          const isSelected = option.value === selected;
          return (
            <Pressable
              key={option.value}
              testID={`${testID}-${option.value}`}
              onPress={() => onSelect(option.value)}
              accessibilityRole="radio"
              accessibilityLabel={option.label}
              accessibilityState={{ selected: isSelected }}
              style={[styles.option, isSelected && styles.optionSelected]}
            >
              <Text style={[styles.optionText, isSelected && styles.optionTextSelected]}>
                {option.label}
              </Text>
            </Pressable>
          );
        })}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  label: {
    fontSize: typography.body,
    color: colors.text,
    marginBottom: spacing.labelGap,
  },
  row: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.control,
    marginBottom: spacing.group,
  },
  option: {
    minHeight: MIN_TARGET,
    minWidth: MIN_TARGET,
    justifyContent: 'center',
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.pill,
    backgroundColor: colors.surface,
    paddingHorizontal: spacing.button,
  },
  optionSelected: {
    borderColor: colors.accent,
    backgroundColor: colors.infoBg,
  },
  optionText: {
    fontSize: typography.caption,
    color: colors.textSecondary,
    textAlign: 'center',
  },
  optionTextSelected: {
    color: colors.info,
    fontWeight: 'bold',
  },
});
