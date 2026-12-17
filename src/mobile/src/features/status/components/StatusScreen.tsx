// Status screen for feature 019 (member mobile onboarding, US3).
// FR-303: each verification status shows the correct screen.
// FR-304: `pending_verification` shows wait guidance.
// FR-305: `rejected` shows reasons plus correction steps plus resubmit action.
// T076: `sessionExpired` shows the sign-in-required branch with no restricted data
// (spec Edge/session-expiry, verification-contract 4.4 `UNAUTHENTICATED`).
// SC-011 / FR-122: WCAG 2.1 AA text contrast, logical focus order, 44 px touch
// targets; 375 px narrow-viewport layout with no horizontal scrolling.
// Group D: `rejected` renders a red-tint banner plus reasons/steps/resubmit;
// `pending_verification` renders an amber banner; `verified` renders a green
// badge with entry links to Contributions and Announcements only.
// The status branches live in StatusScreenViews and StatusScreenDecisionViews
// (028-platform-stabilization T009).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { ScrollView, View } from 'react-native';
import type { VerificationStatusObject } from '../../../api/types';
import { styles } from './StatusScreen.styles';
import {
  OnboardingIncompleteView,
  PendingView,
  SessionExpiredView,
  StatusLoadingView,
} from './StatusScreenViews';
import { RejectedView, VerifiedView } from './StatusScreenDecisionViews';

export interface StatusScreenProps {
  /** Null while the V1 status read is in flight (data lives in `useVerificationStatus`, T056). */
  status: VerificationStatusObject | null;
  /** V5 idempotent resubmit intent (`rejected` -> `pending_verification`). */
  onResubmit?: () => void;
  /** Navigate into onboarding from `onboarding_incomplete`. */
  onStartOnboarding?: () => void;
  /** Resubmit request in flight; disables the resubmit button. */
  isResubmitting?: boolean;
  /** Resubmit failure text; rendered verbatim. */
  resubmitError?: string;
  /**
   * Session expired (401/refresh failure cleared via
   * `useSignOut.handleSessionExpiry`, T076). Takes precedence over every
   * status branch: the screen requires sign-in again and exposes no
   * restricted data (verification-contract 4.4 `UNAUTHENTICATED`).
   */
  sessionExpired?: boolean;
  /** Navigate back to sign-in from the session-expired branch. */
  onSignIn?: () => void;
  /** Open contributions from the `verified` badge (Group D entry link). */
  onOpenContributions?: () => void;
  /** Open announcements from the `verified` badge (Group D entry link). */
  onOpenAnnouncements?: () => void;
}

export const StatusScreen = (props: StatusScreenProps) => {
  if (props.sessionExpired) return <SessionExpiredView onSignIn={props.onSignIn} />;
  if (props.status === null) return <StatusLoadingView onSignIn={props.onSignIn} />;
  return (
    <ScrollView testID="status-scroll" contentContainerStyle={styles.scroll}>
      <View testID="status-content" style={styles.content}>
        {props.status.status === 'onboarding_incomplete' && (
          <OnboardingIncompleteView onStartOnboarding={props.onStartOnboarding} />
        )}
        {props.status.status === 'pending_verification' && <PendingView status={props.status} />}
        {props.status.status === 'rejected' && (
          <RejectedView
            status={props.status}
            isResubmitting={props.isResubmitting ?? false}
            resubmitError={props.resubmitError}
            onResubmit={props.onResubmit}
          />
        )}
        {props.status.status === 'verified' && (
          <VerifiedView
            onOpenContributions={props.onOpenContributions}
            onOpenAnnouncements={props.onOpenAnnouncements}
          />
        )}
      </View>
    </ScrollView>
  );
};
