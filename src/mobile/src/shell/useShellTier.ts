// Shell tier state (028-platform-stabilization T009: extracted from App.tsx).

import { useCallback, useRef, useState } from 'react';
import { effectiveTier, type TierPrincipal } from '../security/tierGuard';
import type { TierSnapshot } from '../security/tierSession';

export interface ShellTier {
  tierSnapshot: TierSnapshot | null | undefined;
  setTierSnapshot: (snapshot: TierSnapshot | null | undefined) => void;
  /**
   * Starts a tier read and returns its staleness check (Odin round 5): true
   * once a reset - session clear or account switch - supersedes the read, so
   * a late response never re-applies the previous account's snapshot.
   */
  beginTierRead: () => () => boolean;
  resolvedTierPrincipal: TierPrincipal | null;
  visibleTier: ReturnType<typeof effectiveTier>;
  canSeeContributionsTab: boolean;
}

/**
 * Resolves the guard principal. `tierPrincipal` is a test override - an
 * explicit null (revoked) must stay null so the guard denies; `??` would
 * collapse revoked to GUEST, which was the N4 gap. `undefined` means not yet
 * loaded (fail closed to GUEST); a null snapshot means revoked (denies).
 */
function principalOf(
  override: TierPrincipal | null | undefined,
  snapshot: TierSnapshot | null | undefined,
): TierPrincipal | null {
  if (override !== undefined) return override;
  if (snapshot === undefined) return { tier: 'GUEST', churchId: null };
  if (snapshot === null || snapshot.tier === null) return null;
  return {
    tier: snapshot.tier,
    churchId: snapshot.churchId,
    suspended: snapshot.suspended,
    revoked: snapshot.revoked,
  };
}

export function useShellTier(tierPrincipal: TierPrincipal | null | undefined): ShellTier {
  // ASD-STE100 (020, N4): shell-owned tier snapshot. `undefined` means not
  // yet loaded (fail closed to GUEST below); `null` means revoked (denies).
  const [tierSnapshot, setTierSnapshotState] = useState<TierSnapshot | null | undefined>(undefined);
  // Odin round 5: a fail-closed reset advances the epoch, so a read started
  // for the previous account can never re-apply its snapshot afterwards.
  const tierEpochRef = useRef(0);
  const setTierSnapshot = useCallback((snapshot: TierSnapshot | null | undefined): void => {
    if (snapshot === undefined) tierEpochRef.current += 1;
    setTierSnapshotState(snapshot);
  }, []);
  const beginTierRead = useCallback((): (() => boolean) => {
    const epoch = tierEpochRef.current;
    return () => tierEpochRef.current !== epoch;
  }, []);
  const resolvedTierPrincipal = principalOf(tierPrincipal, tierSnapshot);
  const visibleTier = effectiveTier(resolvedTierPrincipal);
  // Product decision (T086 run6): a Guest must not even know contributions
  // exist - the tab renders only for STANDARD_MEMBER/VERIFIED_COMMUNICANT.
  // effectiveTier folds suspended to Guest-level and revoked/unknown to null.
  const canSeeContributionsTab =
    visibleTier === 'STANDARD_MEMBER' || visibleTier === 'VERIFIED_COMMUNICANT';
  return {
    tierSnapshot,
    setTierSnapshot,
    beginTierRead,
    resolvedTierPrincipal,
    visibleTier,
    canSeeContributionsTab,
  };
}
