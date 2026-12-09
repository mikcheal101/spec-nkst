// Communicant approval screen: members see tier status with verification
// guidance; clerks see the same-church approval queue and approve Standard
// Members to Verified Communicant with `expectedVersion`. Self-approval and
// cross-church approval stay rejected fail-closed by the backend.
// Contract: tier-transitions (approved baptism plus communicant evidence).
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { useState } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';

import { TIER_DENIAL_ROUTE } from '../security/tierGuard';
import { useTierGuard, type TierGuardState } from '../hooks/useTierGuard';
import type { TierRequestClient } from '../security/tierSession';
import { spacing } from '../theme/tokens';
import { submitCommunicantApproval } from './communicantApprovalFlow';
import {
  ApprovalHeaderView,
  ApprovalIconsView,
  ApprovalStatusView,
  ClerkQueueView,
  MemberGuidanceView,
} from './CommunicantApprovalScreenViews';

const NARROW_VIEWPORT_WIDTH = 375;

export type CommunicantApprovalRequest = TierRequestClient;

export interface ApprovalCandidate {
  readonly memberId: string;
  readonly displayName: string;
  readonly version: number;
}

/** Re-guard input; absent disables redirect without changing approvals. */
const INERT_GUARD: TierGuardState = {
  principal: null,
  currentRoute: TIER_DENIAL_ROUTE,
  navigate: () => undefined,
};

export interface CommunicantApprovalScreenProps {
  /** Shell-owned gated client carrying the approval call. */
  readonly client: CommunicantApprovalRequest;
  /** `member` shows status guidance; `clerk` shows the approval queue. */
  readonly mode: 'member' | 'clerk';
  /** Current tier label shown in the status view. */
  readonly tierLabel: string;
  /** Queue of same-church Standard Members awaiting approval. */
  readonly candidates?: readonly ApprovalCandidate[];
  /** True when the device has no network (offline guidance, spec N4). */
  readonly offline?: boolean;
  /** Fired after a successful approval so the shell refreshes tier state. */
  readonly onApproved?: (memberId: string) => void;
  /** Lifecycle re-guard; restricted screens re-guard on navigation. */
  readonly guard?: TierGuardState;
}

export const CommunicantApprovalScreen = ({
  client,
  mode,
  tierLabel,
  candidates = [],
  offline = false,
  onApproved,
  guard,
}: CommunicantApprovalScreenProps) => {
  useTierGuard(guard ?? INERT_GUARD);
  const [approvingId, setApprovingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const handleApprove = (candidate: ApprovalCandidate): Promise<void> =>
    submitCommunicantApproval({ client, candidate, approvingId, offline, setApprovingId, setError, onApproved });

  return (
    <ScrollView testID="communicant-approval-scroll" contentContainerStyle={styles.scroll}>
      <View testID="communicant-approval-content" style={styles.content}>
        <ApprovalHeaderView tierLabel={tierLabel} />
        {mode === 'member' && <MemberGuidanceView />}
        {mode === 'clerk' && (
          <ClerkQueueView
            candidates={candidates}
            approvingId={approvingId}
            offline={offline}
            onApprove={(candidate) => void handleApprove(candidate)}
          />
        )}
        <ApprovalStatusView offline={offline} error={error} />
        <ApprovalIconsView />
      </View>
    </ScrollView>
  );
};

const styles = StyleSheet.create({
  scroll: { flexGrow: 1, width: '100%', alignItems: 'center' },
  content: { width: '100%', maxWidth: NARROW_VIEWPORT_WIDTH, padding: spacing.screen, alignSelf: 'center' },
});
