// Tab bar for the Contributions feature: Give and History. Selected state is
// exposed to assistive tech, and each target keeps 44x44.
// Strict TS: no `any`.

import { Pressable, StyleSheet, Text, View } from 'react-native';

import { colors, radius, spacing, typography } from '../../../theme/tokens';

export type ContributionTab = 'give' | 'history';

const TABS: readonly { readonly value: ContributionTab; readonly label: string }[] = [
  { value: 'give', label: 'Give' },
  { value: 'history', label: 'History' },
];

export interface ContributionTabBarProps {
  readonly tab: ContributionTab;
  readonly onTab: (tab: ContributionTab) => void;
}

export function ContributionTabBar({ tab, onTab }: ContributionTabBarProps) {
  return (
    <View style={styles.tabs}>
      {TABS.map((option) => {
        const selected = option.value === tab;
        return (
          <Pressable
            key={option.value}
            testID={`contributions-tab-${option.value}`}
            onPress={() => onTab(option.value)}
            accessibilityRole="button"
            accessibilityLabel={option.label}
            accessibilityState={{ selected }}
            style={[styles.tab, selected && styles.tabSelected]}
          >
            <Text style={[styles.label, selected && styles.labelSelected]}>{option.label}</Text>
          </Pressable>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  tabs: {
    flexDirection: 'row',
    gap: spacing.control,
    marginBottom: spacing.group,
  },
  tab: {
    minHeight: 44,
    minWidth: 44,
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radius.pill,
    borderWidth: 1,
    borderColor: colors.line,
    backgroundColor: colors.surface,
  },
  tabSelected: {
    borderColor: colors.accent,
    backgroundColor: colors.infoBg,
  },
  label: {
    fontSize: typography.body,
    color: colors.textSecondary,
  },
  labelSelected: {
    color: colors.info,
    fontWeight: 'bold',
  },
});
