// Shell chrome: brand header and bottom tab bar (028-platform-stabilization
// T009: extracted from App.tsx).

import type { ReactNode } from 'react';
import { Pressable, Text, View } from 'react-native';
import { StatusBar } from 'expo-status-bar';
import { styles } from './styles';
import {
  ANNOUNCEMENTS_ROUTE,
  CONTRIBUTIONS_ROUTE,
  STATUS_ROUTE,
} from './routes';
import type { ShellState } from './useShellState';

export function BrandHeader() {
  return (
    <View testID="brand-header" style={styles.brandHeader}>
      <View style={styles.brandChip}>
        <Text style={styles.brandCross} accessibilityElementsHidden={true}>
          +
        </Text>
      </View>
      <Text accessible={true} accessibilityRole="header" style={styles.wordmark}>
        DaChurchMan
      </Text>
      <StatusBar style="auto" />
    </View>
  );
}

interface TabButtonProps {
  testID: string;
  label: string;
  accent?: boolean;
  onPress: () => void;
  children?: ReactNode;
}

function TabButton({ testID, label, accent = false, onPress, children }: TabButtonProps) {
  return (
    <Pressable
      testID={testID}
      style={accent ? [styles.tab, styles.tabAccent] : styles.tab}
      onPress={onPress}
      accessibilityRole="button"
      accessibilityLabel={label}
    >
      {children ?? (
        <Text style={accent ? [styles.tabText, styles.tabAccentText] : styles.tabText}>
          {label}
        </Text>
      )}
    </Pressable>
  );
}

/**
 * Group B bottom tab bar (002-right/005, FR-306/FR-307): Status and
 * Announcements for every tier; Contributions only for
 * STANDARD_MEMBER/VERIFIED_COMMUNICANT (T086 run6).
 */
export function BottomTabBar({ shell }: { shell: ShellState }) {
  return (
    <View testID="bottom-tab-bar" style={styles.tabBar}>
      <TabButton testID="nav-status" label="Status" onPress={() => shell.setCurrentRoute(STATUS_ROUTE)} />
      {shell.canSeeContributionsTab && (
        <TabButton
          testID="nav-contributions"
          label="Contributions"
          accent
          onPress={() => shell.handleNavPress(CONTRIBUTIONS_ROUTE)}
        />
      )}
      <TabButton testID="nav-announcements" label="Announcements" onPress={() => shell.setCurrentRoute(ANNOUNCEMENTS_ROUTE)} />
    </View>
  );
}
