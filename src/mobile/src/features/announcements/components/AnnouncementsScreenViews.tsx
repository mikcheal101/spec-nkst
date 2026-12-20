// Presentational sub-views for the announcements screen. Denial, rows, and
// offline banner; the container owns gating, filtering, and retry wiring.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';

import { TIER_DENIAL_MESSAGE } from '../../../security/tierGuard';
import { LockIcon } from '../../../components/icons/LockIcon';
import { colors, radius, spacing, typography } from '../../../theme/tokens';
import type { GuestAnnouncement } from './AnnouncementsScreen';

/** Upgrade guidance shared by the denial and list views. */
export const UPGRADE_GUIDANCE =
  'Guests see general announcements only. Complete onboarding to open contributions and announcements.';
const DENIAL_GUIDANCE = 'This content needs a higher tier. Complete onboarding to continue.';
const OFFLINE_GUIDANCE = 'You are offline. Only general announcements saved on this device are shown.';

/** Amber warning banner for the offline state. */
const WarningBanner = ({ testID, message }: { readonly testID: string; readonly message: string }) => (
  <View testID={testID} style={styles.warningBanner}>
    <Text style={styles.warningBannerText}>{message}</Text>
  </View>
);

/** Audience pill: light-blue info tag for `all`, amber otherwise. */
const AudiencePill = ({ audience }: { readonly audience: string }) => {
  const isGeneral = audience === 'all';
  return (
    <View style={[styles.pill, isGeneral ? styles.pillInfo : styles.pillWarning]}>
      <Text style={[styles.pillText, isGeneral ? styles.pillInfoText : styles.pillWarningText]}>
        {isGeneral ? 'General' : audience}
      </Text>
    </View>
  );
};

const rowMetaText = (item: GuestAnnouncement): string =>
  [item.author, item.publishedAt]
    .filter((part): part is string => typeof part === 'string' && part.length > 0)
    .join(' · ');

/** Loading state: no content and no denial. */
export const AnnouncementsLoadingView = () => (
  <View testID="announcements-loading" style={styles.center}>
    <Text style={styles.body}>Loading announcements…</Text>
  </View>
);

/** Denial actions: retry the read, or leave the session for another account. */
const DenialActions = ({
  onRetry,
  onSwitchAccount,
  switchAccountFailed = false,
}: {
  readonly onRetry?: () => void;
  readonly onSwitchAccount?: () => void;
  readonly switchAccountFailed?: boolean;
}) => (
  <>
    <Pressable
      testID="denial-retry-button"
      style={styles.primaryButton}
      onPress={() => onRetry?.()}
      accessibilityRole="button"
      accessibilityLabel="Back to announcements"
    >
      <Text style={styles.primaryButtonText}>Back to announcements</Text>
    </Pressable>
    <Pressable
      testID="denial-switch-account-button"
      style={styles.secondaryButton}
      onPress={() => onSwitchAccount?.()}
      accessibilityRole="button"
      accessibilityLabel="Switch account"
    >
      <Text style={styles.secondaryButtonText}>Switch account</Text>
    </Pressable>
    {switchAccountFailed && (
      <Text testID="denial-switch-account-error" style={styles.denialError} accessibilityRole="alert">
        Could not sign out. Your session is still active. Try again.
      </Text>
    )}
  </>
);

/** Denial view with upgrade guidance for restricted deep links. */
export const AnnouncementsDenialView = ({
  onRetry,
  onSwitchAccount,
  switchAccountFailed = false,
}: {
  readonly onRetry?: () => void;
  readonly onSwitchAccount?: () => void;
  readonly switchAccountFailed?: boolean;
}) => (
  <ScrollView testID="announcements-scroll" contentContainerStyle={styles.scroll}>
    <View testID="announcements-denial" style={styles.content}>
      <View style={styles.denialCard}>
        <LockIcon decorative testID="denial-lock-icon" />
        <Text style={styles.title} accessibilityRole="header">
          {TIER_DENIAL_MESSAGE}
        </Text>
        <Text style={styles.body}>{DENIAL_GUIDANCE}</Text>
        <Text style={styles.body}>{UPGRADE_GUIDANCE}</Text>
        <DenialActions
          onRetry={onRetry}
          onSwitchAccount={onSwitchAccount}
          switchAccountFailed={switchAccountFailed}
        />
      </View>
    </View>
  </ScrollView>
);

/** Offline banner plus announcement rows (empty state when none). */
export const AnnouncementRows = ({
  announcements,
  offline,
}: {
  readonly announcements: readonly GuestAnnouncement[];
  readonly offline: boolean;
}) => (
  <>
    {offline && <WarningBanner testID="announcements-offline-guidance" message={OFFLINE_GUIDANCE} />}
    {announcements.length === 0 ? (
      <Text testID="announcements-empty" style={styles.body}>
        No general announcements yet.
      </Text>
    ) : (
      announcements.map((item) => {
        const meta = rowMetaText(item);
        return (
          <View key={item.id} testID={`announcement-row-${item.id}`} style={styles.card}>
            <Text style={styles.rowTitle}>{item.title}</Text>
            {meta.length > 0 && <Text style={styles.rowMeta}>{meta}</Text>}
            <AudiencePill audience={item.audience} />
          </View>
        );
      })
    )}
  </>
);

const MIN_TOUCH_TARGET = 44;
const NARROW_VIEWPORT_WIDTH = 375;

const styles = StyleSheet.create({
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: spacing.screen },
  scroll: { flexGrow: 1, width: '100%', alignItems: 'center' },
  content: { width: '100%', maxWidth: NARROW_VIEWPORT_WIDTH, padding: spacing.screen, alignSelf: 'center' },
  title: { fontSize: typography.title, fontWeight: 'bold', color: colors.primary, marginBottom: spacing.titleGap },
  body: { fontSize: typography.body, color: colors.textSecondary, marginBottom: spacing.group },
  card: { backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.line, borderRadius: radius.card, padding: spacing.screen, marginBottom: spacing.group },
  denialCard: { backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.line, borderRadius: radius.card, padding: spacing.screen },
  rowTitle: { fontSize: typography.body, fontWeight: 'bold', color: colors.text, marginBottom: spacing.labelGap },
  rowMeta: { fontSize: typography.caption, color: colors.textSecondary, marginBottom: spacing.group },
  pill: { alignSelf: 'flex-start', paddingHorizontal: spacing.control, paddingVertical: spacing.labelGap, borderRadius: radius.pill },
  pillText: { fontSize: typography.caption },
  pillInfo: { backgroundColor: colors.infoBg },
  pillInfoText: { color: colors.info },
  pillWarning: { backgroundColor: colors.warningBg },
  pillWarningText: { color: colors.warning },
  warningBanner: { backgroundColor: colors.warningBg, borderRadius: radius.card, padding: spacing.control, marginBottom: spacing.group },
  warningBannerText: { fontSize: typography.body, color: colors.warning },
  primaryButton: { backgroundColor: colors.primary, padding: spacing.button, borderRadius: radius.control, alignItems: 'center', justifyContent: 'center', minHeight: MIN_TOUCH_TARGET, marginTop: spacing.titleGap },
  primaryButtonText: { color: colors.onPrimary, fontSize: typography.body },
  secondaryButton: { alignItems: 'center', justifyContent: 'center', minHeight: MIN_TOUCH_TARGET, marginTop: spacing.group },
  secondaryButtonText: { color: colors.primary, fontSize: typography.body },
  denialError: { color: colors.error, fontSize: typography.body, marginTop: spacing.group, textAlign: 'center' },
});
