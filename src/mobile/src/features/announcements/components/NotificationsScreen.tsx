// Notifications surface (Group F): bell-with-dot entry, list/empty/loading
// states mirroring AnnouncementsScreen, 375 narrow-viewport cap, 44px rows.
// Notice states render through NoticeBanner (green Success Toast + amber
// Warning Banner per the 006 kit, Group A tokens only).
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { ScrollView, StyleSheet, Text, View } from 'react-native';

import { TIER_DENIAL_ROUTE } from '../../../security/tierGuard';
import { useTierGuard, type TierGuardState } from '../../../hooks/useTierGuard';
import { NoticeBanner, type NoticeVariant } from '../../../components/NoticeBanner';
import { colors, spacing, typography } from '../../../theme/tokens';
import { NotificationRowList, NotificationsBellHeader, NotificationsRetryButton } from './NotificationsScreenViews';

/** Re-guard input; absent disables redirect without changing the list. */
const INERT_GUARD: TierGuardState = {
  principal: null,
  currentRoute: TIER_DENIAL_ROUTE,
  navigate: () => undefined,
};

export interface NotificationItem {
  readonly id: string;
  readonly title: string;
  readonly body?: string;
}

interface NotificationNotice {
  readonly variant: NoticeVariant;
  readonly message: string;
}

export interface NotificationsScreenProps {
  /** Rows to render. Server-filtered for the viewer's tier. */
  readonly notifications: readonly NotificationItem[];
  /** True while the notification read is in flight. */
  readonly isLoading?: boolean;
  /** True when at least one notification is unread (bell dot). */
  readonly hasUnread?: boolean;
  /** Optional toast/banner rendered above the list via NoticeBanner. */
  readonly notice?: NotificationNotice | null;
  /** Dismiss handler forwarded to the rendered NoticeBanner. */
  readonly onDismissNotice?: () => void;
  /** Bell entry activation (opens/refreshes the list). */
  readonly onBellPress?: () => void;
  /** Row activation. */
  readonly onOpenNotification?: (id: string) => void;
  /** Retry the notification read after a failure. */
  readonly onRetry?: () => void;
  /** Lifecycle re-guard; restricted screens re-guard on navigation. */
  readonly guard?: TierGuardState;
}

export const NotificationsScreen = ({
  notifications,
  isLoading = false,
  hasUnread = false,
  notice = null,
  onDismissNotice,
  onBellPress,
  onOpenNotification,
  onRetry,
  guard,
}: NotificationsScreenProps) => {
  useTierGuard(guard ?? INERT_GUARD);
  if (isLoading) {
    return (
      <View testID="notifications-loading" style={styles.center}>
        <Text style={styles.body}>Loading notifications…</Text>
      </View>
    );
  }

  return (
    <ScrollView testID="notifications-scroll" contentContainerStyle={styles.scroll}>
      <View testID="notifications-content" style={styles.content}>
        <NotificationsBellHeader hasUnread={hasUnread} onBellPress={onBellPress} />
        {notice !== null && (
          <NoticeBanner variant={notice.variant} message={notice.message} onDismiss={onDismissNotice} />
        )}
        <NotificationRowList notifications={notifications} onOpenNotification={onOpenNotification} />
        <NotificationsRetryButton onRetry={onRetry} />
      </View>
    </ScrollView>
  );
};

const NARROW_VIEWPORT_WIDTH = 375;

const styles = StyleSheet.create({
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: spacing.screen },
  scroll: { flexGrow: 1, width: '100%', alignItems: 'center' },
  content: { width: '100%', maxWidth: NARROW_VIEWPORT_WIDTH, padding: spacing.screen, alignSelf: 'center', gap: spacing.control },
  body: { fontSize: typography.body, color: colors.textSecondary, marginBottom: spacing.group },
});
