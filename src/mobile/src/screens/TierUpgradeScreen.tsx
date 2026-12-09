// Tier upgrade screen: Guests file completed onboarding for staff review,
// then the tier session refreshes. No member-self transition exists (the
// backend denies self transitions); staff grant Standard via admin/clerk
// tooling and the refresh surfaces it. Communicant-only content stays
// denied until a clerk approves verification. Contract: tier-transitions,
// guard-errors.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { useState } from 'react';

import { TIER_DENIAL_ROUTE } from '../security/tierGuard';
import { type TierRequestClient, type TierSnapshot } from '../security/tierSession';
import { useTierGuard, type TierGuardState } from '../hooks/useTierGuard';
import { submitTierUpgrade } from './tierUpgradeFlow';
import { TierUpgradeScreenView } from './TierUpgradeScreenViews';

export type TierUpgradeRequest = TierRequestClient;

/** Re-guard input; absent disables redirect without changing submit flow. */
const INERT_GUARD: TierGuardState = {
  principal: null,
  currentRoute: TIER_DENIAL_ROUTE,
  navigate: () => undefined,
};

export interface TierUpgradeScreenProps {
  /** Shell-owned gated client carrying submission plus tier refresh. */
  readonly client: TierUpgradeRequest;
  /** True when every onboarding prerequisite passes validation. */
  readonly onboardingComplete: boolean;
  /** Previous snapshot for privilege-loss detection during refresh. */
  readonly current: TierSnapshot | null;
  /** Fired with the fresh snapshot once staff grants member access or better. */
  readonly onUpgraded?: (snapshot: TierSnapshot) => void;
  /** Fired when the authoritative denial or offline guidance applies. */
  readonly onRefreshNeeded?: () => void;
  /** Lifecycle re-guard; privilege loss also purges restricted cache. */
  readonly guard?: TierGuardState;
}

export const TierUpgradeScreen = ({
  client,
  onboardingComplete,
  current,
  onUpgraded,
  onRefreshNeeded,
  guard,
}: TierUpgradeScreenProps) => {
  useTierGuard(guard ?? INERT_GUARD);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [upgraded, setUpgraded] = useState(false);

  const handleUpgrade = (): Promise<void> =>
    submitTierUpgrade({
      client, current, busy, onboardingComplete,
      onPrivilegeLost: guard?.onPrivilegeLost,
      setBusy, setError, setUpgraded, onUpgraded, onRefreshNeeded,
    });

  return (
    <TierUpgradeScreenView
      onboardingComplete={onboardingComplete}
      upgraded={upgraded}
      error={error}
      busy={busy}
      onUpgrade={() => void handleUpgrade()}
    />
  );
};
