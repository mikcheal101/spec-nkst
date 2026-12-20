// Guest announcements screen: Guests in the assigned church see only
// audience `all` rows; other reads render the denial view with upgrade
// guidance. Deep links into restricted content render the same denial view.
// Contract: announcement-filter (Guest sees `all`), guard-errors (denial
// message `Access denied`, no data).
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { ScrollView, StyleSheet, Text, View } from 'react-native';

import { TIER_DENIAL_ROUTE } from '../../../security/tierGuard';
import { useTierGuard, type TierGuardState } from '../../../hooks/useTierGuard';
import { useVisibleAnnouncements } from '../hooks/useVisibleAnnouncements';
import { colors, spacing, typography } from '../../../theme/tokens';
import { AnnouncementRows, AnnouncementsDenialView, AnnouncementsLoadingView, UPGRADE_GUIDANCE } from './AnnouncementsScreenViews';

/** Re-guard input; absent disables redirect without changing the feed. */
const INERT_GUARD: TierGuardState = {
  principal: null,
  currentRoute: TIER_DENIAL_ROUTE,
  navigate: () => undefined,
};

export interface GuestAnnouncement {
  readonly id: string;
  readonly title: string;
  readonly audience: string;
  /** Row author line; optional so server rows without an author still render. */
  readonly author?: string;
  /** Row date line; optional so server rows without a date still render. */
  readonly publishedAt?: string;
  /** Church scope for the offline tier filter; absent rows never match. */
  readonly churchId?: string | number | null;
  /** Standard-tier eligibility for targeted audiences. */
  readonly eligibleStandard?: boolean;
}

export interface AnnouncementsScreenProps {
  /** Server-filtered audience-`all` rows for the assigned church. */
  readonly announcements: readonly GuestAnnouncement[];
  /** True while the announcement read is in flight. */
  readonly isLoading?: boolean;
  /** True when a deep link or direct ID hit restricted content. */
  readonly denied?: boolean;
  /** True when the device has no network (offline guidance, spec N4). */
  readonly offline?: boolean;
  /** Retry the announcement read after a failure or denial. */
  readonly onRetry?: () => void;
  /** Leave the denied session and open sign-in for another account. */
  readonly onSwitchAccount?: () => void;
  /** True when the last switch-account attempt could not clear the session. */
  readonly switchAccountFailed?: boolean;
  /** Lifecycle re-guard; offline reads filter through the tier principal. */
  readonly guard?: TierGuardState;
}

export const AnnouncementsScreen = ({
  announcements,
  isLoading = false,
  denied = false,
  offline = false,
  onRetry,
  onSwitchAccount,
  switchAccountFailed = false,
  guard,
}: AnnouncementsScreenProps) => {
  useTierGuard(guard ?? INERT_GUARD);
  const rows = useVisibleAnnouncements(guard?.principal, announcements, offline, guard !== undefined);
  if (isLoading) {
    return <AnnouncementsLoadingView />;
  }

  if (denied) {
    return <AnnouncementsDenialView onRetry={onRetry} onSwitchAccount={onSwitchAccount} switchAccountFailed={switchAccountFailed} />;
  }

  return (
    <ScrollView testID="announcements-scroll" contentContainerStyle={styles.scroll}>
      <View testID="announcements-content" style={styles.content}>
        <Text style={styles.title} accessibilityRole="header">
          Announcements
        </Text>
        <AnnouncementRows announcements={rows} offline={offline} />
        <Text testID="announcements-upgrade-guidance" style={styles.guidance}>
          {UPGRADE_GUIDANCE}
        </Text>
      </View>
    </ScrollView>
  );
};

const NARROW_VIEWPORT_WIDTH = 375;

const styles = StyleSheet.create({
  scroll: { flexGrow: 1, width: '100%', alignItems: 'center' },
  content: { width: '100%', maxWidth: NARROW_VIEWPORT_WIDTH, padding: spacing.screen, alignSelf: 'center' },
  title: { fontSize: typography.title, fontWeight: 'bold', color: colors.primary, marginBottom: spacing.titleGap },
  guidance: { fontSize: typography.body, color: colors.textSecondary, marginTop: spacing.group },
});
