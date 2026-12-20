// Announcements view (T037, US1): renders the live announcement feed with
// loading, empty, and error states. Church and tier scope are applied by the
// announcement service from the session principal; this view renders what the
// scoped read returns and never filters or overrides scope on the client.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { ScrollView, StyleSheet, Text, View } from 'react-native';

import { Badge, StatusState, type BadgeTone } from '../../../components/ui';
import { REFERENCE_VIEWPORT_WIDTH } from '../../../components/ui/ui.constants';
import { colors, radius, spacing, typography } from '../../../theme/tokens';
import type { Announcement } from '../api/announcementsApi';

export interface AnnouncementsViewProps {
  /** Rows already scoped by the server for this member's church and tier. */
  readonly announcements: readonly Announcement[];
  /** True while the scoped read is in flight. */
  readonly isLoading?: boolean;
  /** Display-safe failure message; never a raw payload. */
  readonly error?: string | null;
  /** Retries the scoped read after a failure. */
  readonly onRetry?: () => void;
}

const AUDIENCE_LABELS: Record<string, string> = {
  ALL: 'General',
  TARGETED: 'Targeted',
  COMMUNICANT_ONLY: 'Communicants',
};

const AUDIENCE_TONES: Record<string, BadgeTone> = {
  ALL: 'info',
  TARGETED: 'warning',
  COMMUNICANT_ONLY: 'success',
};

/** Visual cap for server content; the full text stays in the payload. */
const MAX_CONTENT_LINES = 4;

function audienceLabel(audience: string): string {
  return AUDIENCE_LABELS[audience] ?? 'Announcement';
}

function audienceTone(audience: string): BadgeTone {
  return AUDIENCE_TONES[audience] ?? 'neutral';
}

function AnnouncementRow({ item }: { readonly item: Announcement }) {
  return (
    <View testID={`announcement-row-${item.id}`} style={styles.card}>
      <Text style={styles.rowTitle} numberOfLines={2}>
        {item.title}
      </Text>
      {item.content.length > 0 && (
        <Text style={styles.rowContent} numberOfLines={MAX_CONTENT_LINES}>
          {item.content}
        </Text>
      )}
      <View style={styles.rowMeta}>
        <Badge
          label={audienceLabel(item.audience)}
          tone={audienceTone(item.audience)}
          testID={`announcement-audience-${item.id}`}
        />
        {item.priority.length > 0 && (
          <Text testID={`announcement-priority-${item.id}`} style={styles.priority}>
            {item.priority}
          </Text>
        )}
      </View>
    </View>
  );
}

function AnnouncementsFeed({ announcements }: { readonly announcements: readonly Announcement[] }) {
  return (
    <ScrollView testID="announcements-list" contentContainerStyle={styles.list}>
      <Text style={styles.heading} accessibilityRole="header">
        Announcements
      </Text>
      {announcements.map((item) => (
        <AnnouncementRow key={item.id} item={item} />
      ))}
    </ScrollView>
  );
}

/**
 * One screen for the four read states: spinner while loading, an alert with a
 * retry action on failure, the empty state when the scoped feed has no rows,
 * and the row list otherwise. Error text is rendered as plain text through the
 * shared StatusState, so no server payload is interpreted as markup.
 */
export function AnnouncementsView({
  announcements,
  isLoading = false,
  error = null,
  onRetry,
}: AnnouncementsViewProps) {
  if (isLoading) {
    return <StatusState state="loading" title="Loading announcements" message="" testID="announcements-loading" />;
  }
  if (error !== null) {
    return (
      <StatusState
        state="error"
        title="Announcements unavailable"
        message={error}
        actionLabel={onRetry === undefined ? undefined : 'Try again'}
        onAction={onRetry}
        testID="announcements-error"
      />
    );
  }
  if (announcements.length === 0) {
    return (
      <StatusState
        state="empty"
        title="No announcements yet"
        message="New announcements appear here."
        testID="announcements-empty"
      />
    );
  }
  return <AnnouncementsFeed announcements={announcements} />;
}

const styles = StyleSheet.create({
  list: {
    width: '100%',
    maxWidth: REFERENCE_VIEWPORT_WIDTH,
    alignSelf: 'center',
    padding: spacing.screen,
    gap: spacing.group,
  },
  heading: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.primary,
  },
  card: {
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.card,
    padding: spacing.screen,
    gap: spacing.control,
  },
  rowTitle: {
    fontSize: typography.body,
    fontWeight: 'bold',
    color: colors.text,
  },
  rowContent: {
    fontSize: typography.body,
    color: colors.textSecondary,
  },
  rowMeta: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.control,
  },
  priority: {
    fontSize: typography.caption,
    color: colors.textSecondary,
  },
});
