import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import { Icon } from './Icon';
import { MIN_TOUCH_TARGET, REFERENCE_VIEWPORT_WIDTH } from './ui.constants';
import { colors, radius, spacing, typography } from '../../theme/tokens';

type StatusStateKind = 'loading' | 'empty' | 'error' | 'success' | 'info';

export interface StatusStateProps {
  /** Which state to render. Selects the default copy and glyph. */
  readonly state: StatusStateKind;
  /** Overrides the default title. */
  readonly title?: string;
  /** Overrides the default message. An empty string hides the line. */
  readonly message?: string;
  /** Action button text. Rendered only with an onAction handler. */
  readonly actionLabel?: string;
  /** Action press handler. */
  readonly onAction?: () => void;
  /** Stable test identifier prefix. Default: status-state. */
  readonly testID?: string;
}

const DEFAULT_COPY: Record<StatusStateKind, { title: string; message: string }> = {
  loading: { title: 'Loading', message: 'Wait.' },
  empty: { title: 'Nothing here yet', message: 'New items appear here.' },
  error: { title: 'Something went wrong', message: 'Check your connection and try again.' },
  success: { title: 'Done', message: 'The action completed.' },
  info: { title: 'Information', message: 'Review this information.' },
};

function StatusGlyph({ state, testID }: { state: StatusStateKind; testID: string }) {
  if (state === 'loading') {
    return (
      <ActivityIndicator
        testID={`${testID}-spinner`}
        size="small"
        color={colors.accent}
        accessibilityLabel="Loading"
      />
    );
  }
  if (state === 'error') return <Icon name="alert" decorative testID={`${testID}-icon`} />;
  if (state === 'success') return <Icon name="check-circle" decorative testID={`${testID}-icon`} />;
  return null;
}

function StatusAction({ label, onPress, testID }: { label: string; onPress: () => void; testID: string }) {
  return (
    <Pressable
      testID={testID}
      style={styles.action}
      onPress={onPress}
      accessibilityRole="button"
      accessibilityLabel={label}
    >
      <Text style={styles.actionText}>{label}</Text>
    </Pressable>
  );
}

/**
 * One shared surface for loading, empty, error, success, and info states.
 * The title announces politely on change, and the error title carries the
 * alert role. The optional action button meets the 44x44 touch target.
 */
export function StatusState({
  state,
  title,
  message,
  actionLabel,
  onAction,
  testID = 'status-state',
}: StatusStateProps) {
  const copy = DEFAULT_COPY[state];
  const resolvedTitle = title ?? copy.title;
  const resolvedMessage = message ?? copy.message;
  return (
    <View style={styles.container} testID={testID}>
      <StatusGlyph state={state} testID={testID} />
      <Text
        testID={`${testID}-title`}
        style={[styles.title, state === 'error' && styles.errorTitle]}
        accessibilityRole={state === 'error' ? 'alert' : 'text'}
        accessibilityLiveRegion={state === 'error' ? 'polite' : 'none'}
      >
        {resolvedTitle}
      </Text>
      {resolvedMessage.length > 0 && (
        <Text testID={`${testID}-message`} style={styles.message}>
          {resolvedMessage}
        </Text>
      )}
      {actionLabel !== undefined && onAction !== undefined && (
        <StatusAction label={actionLabel} onPress={onAction} testID={`${testID}-action`} />
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    width: '100%',
    maxWidth: REFERENCE_VIEWPORT_WIDTH,
    alignSelf: 'center',
    alignItems: 'center',
    justifyContent: 'center',
    padding: spacing.group,
    gap: spacing.control,
  },
  title: {
    fontSize: typography.message,
    fontWeight: 'bold',
    color: colors.text,
    textAlign: 'center',
  },
  errorTitle: {
    color: colors.error,
  },
  message: {
    fontSize: typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
  },
  action: {
    minHeight: MIN_TOUCH_TARGET,
    minWidth: MIN_TOUCH_TARGET,
    paddingHorizontal: spacing.button,
    paddingVertical: spacing.control,
    borderRadius: radius.control,
    backgroundColor: colors.accent,
    alignItems: 'center',
    justifyContent: 'center',
  },
  actionText: {
    fontSize: typography.body,
    fontWeight: 'bold',
    color: colors.onPrimary,
    textAlign: 'center',
  },
});
