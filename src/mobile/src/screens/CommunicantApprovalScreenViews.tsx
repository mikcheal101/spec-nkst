// Presentational sub-views for the communicant approval screen: member
// guidance, clerk queue rows, and offline/error status. The container owns
// the approval press and tier refresh wiring.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import { CheckIcon } from '../components/icons/CheckIcon';
import { LockIcon } from '../components/icons/LockIcon';
import { colors, radius, spacing, typography } from '../theme/tokens';
import type { ApprovalCandidate } from './CommunicantApprovalScreen';

const MEMBER_GUIDANCE = 'Submit baptism details and communicant details. A clerk of your church reviews them.';
const CLERK_GUIDANCE = 'Approve members of your church only. Self-approval and cross-church approval stay blocked.';
const OFFLINE_GUIDANCE = 'You are offline. Approvals need a connection. Status shown may be stale.';

/** Title plus current-tier status line. */
export const ApprovalHeaderView = ({ tierLabel }: { readonly tierLabel: string }) => (
  <>
    <Text style={styles.title} accessibilityRole="header">
      Communicant verification
    </Text>
    <Text testID="communicant-tier-status" style={styles.body}>
      Current tier: {tierLabel}
    </Text>
  </>
);

/** Member status view with verification guidance. */
export const MemberGuidanceView = () => (
  <View testID="communicant-member-guidance">
    <LockIcon decorative testID="member-lock-icon" />
    <Text style={styles.body}>{MEMBER_GUIDANCE}</Text>
  </View>
);

/** One queue row with its approve action. */
export const ApprovalRow = ({
  candidate,
  approving,
  disabled,
  onApprove,
}: {
  readonly candidate: ApprovalCandidate;
  readonly approving: boolean;
  readonly disabled: boolean;
  readonly onApprove: (candidate: ApprovalCandidate) => void;
}) => (
  <View testID={`approval-row-${candidate.memberId}`} style={styles.row}>
    <Text style={styles.rowTitle}>{candidate.displayName}</Text>
    <Pressable
      testID={`approve-button-${candidate.memberId}`}
      style={styles.primaryButton}
      onPress={() => onApprove(candidate)}
      disabled={disabled}
      accessibilityRole="button"
      accessibilityLabel={`Approve ${candidate.displayName}`}
      accessibilityState={{ disabled }}
    >
      {approving ? (
        <View testID="approval-loading">
          <ActivityIndicator size="small" />
        </View>
      ) : (
        <Text style={styles.primaryButtonText}>Approve</Text>
      )}
    </Pressable>
  </View>
);

/** Clerk queue with same-church guidance and approve actions. */
export const ClerkQueueView = ({
  candidates,
  approvingId,
  offline,
  onApprove,
}: {
  readonly candidates: readonly ApprovalCandidate[];
  readonly approvingId: string | null;
  readonly offline: boolean;
  readonly onApprove: (candidate: ApprovalCandidate) => void;
}) => (
  <View testID="communicant-clerk-queue">
    <Text style={styles.body}>{CLERK_GUIDANCE}</Text>
    {candidates.map((candidate) => (
      <ApprovalRow
        key={candidate.memberId}
        candidate={candidate}
        approving={approvingId === candidate.memberId}
        disabled={approvingId !== null || offline}
        onApprove={onApprove}
      />
    ))}
  </View>
);

/** Offline guidance plus failure guidance; empty when online and clean. */
export const ApprovalStatusView = ({
  offline,
  error,
}: {
  readonly offline: boolean;
  readonly error: string | null;
}) => (
  <>
    {offline && (
      <Text testID="communicant-offline-guidance" style={styles.body}>
        {OFFLINE_GUIDANCE}
      </Text>
    )}
    {error !== null && (
      <Text testID="communicant-approval-error" style={styles.error} accessibilityRole="alert">
        {error}
      </Text>
    )}
  </>
);

/** Icons shown below the status content. */
export const ApprovalIconsView = () => (
  <View testID="communicant-approved-icons">
    <CheckIcon testID="approval-check-icon" />
  </View>
);

const MIN_TOUCH_TARGET = 44;

const styles = StyleSheet.create({
  title: { fontSize: typography.title, fontWeight: 'bold', color: colors.primary, marginBottom: spacing.titleGap },
  body: { fontSize: typography.body, color: colors.textSecondary, marginBottom: spacing.group },
  error: { fontSize: typography.body, color: colors.error, marginBottom: spacing.titleGap },
  row: { borderWidth: 1, borderColor: colors.line, borderRadius: radius.control, padding: spacing.control, marginBottom: spacing.control },
  rowTitle: { fontSize: typography.body, color: colors.text, marginBottom: spacing.labelGap },
  primaryButton: { backgroundColor: colors.primary, padding: spacing.button, borderRadius: radius.control, alignItems: 'center', justifyContent: 'center', minHeight: MIN_TOUCH_TARGET, marginTop: spacing.labelGap },
  primaryButtonText: { color: colors.onPrimary, fontSize: typography.body },
});
