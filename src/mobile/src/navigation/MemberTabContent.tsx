// Member tab content switch (028-platform-stabilization T112): maps each
// member tab to its feature view. The shell renders this inside the member
// route; navigation imports every feature through its barrel only.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { ContributionsScreen } from '../features/contributions';
import type { ApiClient } from '../api/client';
import type { VerificationStatusObject } from '../api/types';
import type { TierPrincipal } from '../security/tierGuard';
import { MemberAnnouncementsTab } from './MemberAnnouncementsTab';
import { MemberStatusTab } from './MemberStatusTab';
import type { MemberTab } from './memberTabs';

interface MemberTabDeps {
  /** Shell-owned gated client for feed, giving, and history reads. */
  readonly client: Pick<ApiClient, 'request'>;
  /** Session principal; a Guest hides Contributions. */
  readonly principal: TierPrincipal | null;
  /** Verification object for the status branches; null while loading. */
  readonly status: VerificationStatusObject | null;
  /** True once the member is verified; gates restricted content. */
  readonly verified: boolean;
  /** Navigate back to sign-in from the session-expired branch. */
  readonly onSignIn?: () => void;
  /** V5 idempotent resubmit intent. */
  readonly onResubmit?: () => void;
  /** Navigate into onboarding from `onboarding_incomplete`. */
  readonly onStartOnboarding?: () => void;
}

export interface MemberTabContentProps {
  /** Active destination; the matching feature view renders. */
  readonly tab: MemberTab;
  /** Shell-owned dependencies shared by every destination. */
  readonly deps: MemberTabDeps;
}

/**
 * Renders the active destination: verification plus profile on status, the
 * live scoped feed on announcements, and giving/history on contributions.
 * Unknown keys fall back to the status tab (fail closed, never blank).
 */
export function MemberTabContent({ tab, deps }: MemberTabContentProps) {
  if (tab.key === 'announcements') {
    return <MemberAnnouncementsTab client={deps.client} />;
  }
  if (tab.key === 'contributions') {
    return <ContributionsScreen client={deps.client} principal={deps.principal} />;
  }
  return (
    <MemberStatusTab
      client={deps.client}
      status={deps.status}
      verified={deps.verified}
      onSignIn={deps.onSignIn}
      onResubmit={deps.onResubmit}
      onStartOnboarding={deps.onStartOnboarding}
    />
  );
}
