// Presentational sub-views for the notifications screen: bell entry header
// and notification rows. The container owns loading, notices, and retry.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { Pressable, StyleSheet, Text, View } from 'react-native';

import { BellIcon } from '../../../components/icons/BellIcon';
import { colors, radius, spacing, typography } from '../../../theme/tokens';
import type { NotificationItem } from './NotificationsScreen';

/** Bell entry with the unread dot. */
export const NotificationsBellHeader = ({
  hasUnread,
  onBellPress,
}: {
  readonly hasUnread: boolean;
  readonly onBellPress?: () => void;
}) => (
  <View style={styles.header}>
    <Text style={styles.title} accessibilityRole="header">
      Notifications
    </Text>
    <Pressable
      testID="notifications-bell"
      style={styles.bell}
      onPress={() => onBellPress?.()}
      accessibilityRole="button"
      accessibilityLabel={hasUnread ? 'Notifications, has unread' : 'Notifications'}
      hitSlop={8}
    >
      <BellIcon decorative={false} testID="notifications-bell-icon" />
      {hasUnread && <View testID="notifications-unread-dot" style={styles.dot} />}
    </Pressable>
  </View>
);

/** Notification rows (empty state when none). */
export const NotificationRowList = ({
  notifications,
  onOpenNotification,
}: {
  readonly notifications: readonly NotificationItem[];
  readonly onOpenNotification?: (id: string) => void;
}) => (
  <>
    {notifications.length === 0 ? (
      <Text testID="notifications-empty" style={styles.body}>
        No notifications yet.
      </Text>
    ) : (
      notifications.map((item) => (
        <Pressable
          key={item.id}
          testID={`notification-row-${item.id}`}
          style={styles.row}
          onPress={() => onOpenNotification?.(item.id)}
          accessibilityRole="button"
          accessibilityLabel={item.title}
        >
          <Text style={styles.rowTitle}>{item.title}</Text>
          {item.body !== undefined && item.body.length > 0 && (
            <Text testID={`notification-row-${item.id}-body`} style={styles.rowBody}>
              {item.body}
            </Text>
          )}
        </Pressable>
      ))
    )}
  </>
);

/** Retry action below the list. */
export const NotificationsRetryButton = ({ onRetry }: { readonly onRetry?: () => void }) => (
  <Pressable
    testID="notifications-retry-button"
    style={styles.retryButton}
    onPress={() => onRetry?.()}
    accessibilityRole="button"
    accessibilityLabel="Refresh notifications"
    hitSlop={8}
  >
    <Text style={styles.retryButtonText}>Refresh</Text>
  </Pressable>
);

const MIN_TOUCH_TARGET = 44;
const DOT_SIZE = 10;

const styles = StyleSheet.create({
  header: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', minHeight: MIN_TOUCH_TARGET },
  title: { fontSize: typography.title, fontWeight: 'bold', color: colors.navy },
  body: { fontSize: typography.body, color: colors.textSecondary, marginBottom: spacing.group },
  bell: { minHeight: MIN_TOUCH_TARGET, minWidth: MIN_TOUCH_TARGET, alignItems: 'center', justifyContent: 'center' },
  dot: { position: 'absolute', top: 6, right: 6, width: DOT_SIZE, height: DOT_SIZE, borderRadius: DOT_SIZE / 2, backgroundColor: colors.destructive },
  row: { borderWidth: 1, borderColor: colors.line, borderRadius: radius.control, padding: spacing.control, marginBottom: spacing.control, minHeight: MIN_TOUCH_TARGET, justifyContent: 'center' },
  rowTitle: { fontSize: typography.body, color: colors.text },
  rowBody: { fontSize: typography.caption, color: colors.textSecondary, marginTop: spacing.labelGap },
  retryButton: { backgroundColor: colors.surfaceMuted, borderWidth: 1, borderColor: colors.line, padding: spacing.button, borderRadius: radius.control, alignItems: 'center', justifyContent: 'center', minHeight: MIN_TOUCH_TARGET, marginTop: spacing.titleGap },
  retryButtonText: { color: colors.text, fontSize: typography.body },
});
