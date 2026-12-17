// Member 3-tab navigator (T039, US1): composes the fixed bottom bar from
// MEMBER_TABS, hides Contributions from every principal that cannot open it,
// and renders the active destination through a caller-provided slot. Every
// tab control meets the 44x44 touch-target floor and carries a tab role, a
// label, and a selected state.
//
// Hiding a tab is UI only: the backend repeats the authorization check on
// every call, so the bar never grants access and never removes it.
//
// Destination content is injected because navigation imports a feature
// through its entry point only; the caller owns which feature view each
// destination shows.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import type { ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Icon, type IconName } from '../components/ui';
import { canOpenContributions, type TierPrincipal } from '../security/tierGuard';
import { colors, radius, spacing, typography } from '../theme/tokens';
import {
  MEMBER_TABS,
  MEMBER_TAB_MIN_TOUCH_TARGET,
  type MemberTab,
  type MemberTabKey,
} from './memberTabs';

/** Decorative glyph per destination; the text label carries the meaning. */
const TAB_ICONS: Record<MemberTabKey, IconName> = {
  status: 'user',
  announcements: 'bell',
  contributions: 'church',
};

/** Glyph edge length in points, inside the 44x44 touch target. */
const TAB_ICON_SIZE = 20;

export interface MemberNavigatorProps {
  /** Current route; the matching destination renders as selected. */
  readonly activeRoute: string;
  /** Route change request from a tab press. */
  readonly onNavigate: (route: string) => void;
  /** Session principal; a Guest, suspended, revoked, or unknown one hides Contributions. */
  readonly principal?: TierPrincipal | null;
  /** Standard Member eligibility flag from the privilege matrix. */
  readonly eligibleStandard?: boolean;
  /** Active destination content; omitted leaves the content area empty. */
  readonly renderTab?: (tab: MemberTab) => ReactNode;
}

/** Destinations the principal may see: Contributions stays hidden unless eligible. */
function visibleTabs(
  principal: TierPrincipal | null,
  eligibleStandard: boolean,
): readonly MemberTab[] {
  const canSeeContributions = canOpenContributions(
    principal,
    { churchId: principal?.churchId },
    eligibleStandard,
  );
  return MEMBER_TABS.filter((tab) => tab.key !== 'contributions' || canSeeContributions);
}

/** The active destination, falling back to the first visible one. */
function activeTabOf(
  tabs: readonly MemberTab[],
  activeRoute: string,
): MemberTab | undefined {
  return tabs.find((tab) => tab.route === activeRoute) ?? tabs[0];
}

interface MemberTabButtonProps {
  readonly tab: MemberTab;
  readonly selected: boolean;
  readonly onPress: (tab: MemberTab) => void;
}

function MemberTabButton({ tab, selected, onPress }: MemberTabButtonProps) {
  return (
    <Pressable
      testID={tab.testID}
      accessibilityRole="tab"
      accessibilityLabel={tab.label}
      accessibilityState={{ selected }}
      onPress={() => onPress(tab)}
      style={selected ? [styles.tab, styles.tabSelected] : styles.tab}
    >
      <Icon
        name={TAB_ICONS[tab.key]}
        decorative
        size={TAB_ICON_SIZE}
        color={selected ? colors.accent : colors.textSecondary}
      />
      <Text style={selected ? [styles.tabLabel, styles.tabLabelSelected] : styles.tabLabel}>
        {tab.label}
      </Text>
    </Pressable>
  );
}

/**
 * Renders the member bottom bar with exactly the permitted MEMBER_TABS in
 * fixed order and the active destination above it. A route that is not
 * visible (for example Contributions for a Guest) falls back to the first
 * permitted destination, so a hidden screen never renders.
 */
export function MemberNavigator({
  activeRoute,
  onNavigate,
  principal = null,
  eligibleStandard = true,
  renderTab,
}: MemberNavigatorProps) {
  const tabs = visibleTabs(principal, eligibleStandard);
  const activeTab = activeTabOf(tabs, activeRoute);
  const content =
    activeTab === undefined || renderTab === undefined ? null : renderTab(activeTab);
  return (
    <View style={styles.container}>
      <View testID="member-tab-content" style={styles.content}>
        {content}
      </View>
      <View testID="member-tab-bar" accessibilityRole="tablist" style={styles.tabBar}>
        {tabs.map((tab) => (
          <MemberTabButton
            key={tab.key}
            tab={tab}
            selected={tab.key === activeTab?.key}
            onPress={(next) => onNavigate(next.route)}
          />
        ))}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
  },
  content: {
    flex: 1,
  },
  tabBar: {
    flexDirection: 'row',
    justifyContent: 'space-around',
    backgroundColor: colors.surface,
    borderTopWidth: 1,
    borderTopColor: colors.line,
    paddingVertical: spacing.control,
  },
  tab: {
    flex: 1,
    minWidth: MEMBER_TAB_MIN_TOUCH_TARGET,
    minHeight: MEMBER_TAB_MIN_TOUCH_TARGET,
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.labelGap,
    paddingHorizontal: spacing.control,
    borderRadius: radius.pill,
  },
  tabSelected: {
    backgroundColor: colors.infoBg,
  },
  tabLabel: {
    fontSize: typography.caption,
    color: colors.textSecondary,
  },
  tabLabelSelected: {
    color: colors.accent,
    fontWeight: 'bold',
  },
});
