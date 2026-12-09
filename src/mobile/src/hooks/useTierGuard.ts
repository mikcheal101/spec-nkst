// Lifecycle re-guard hook: watches the tier principal and the current route,
// navigates to the denial route when a restricted screen stays open, and
// fires the purge callback once per privilege drop (downgrade, suspension,
// revocation). The pure decision lives in `tierGuard`; this owns lifecycle.
// Contracts: guard-errors (denial renders guidance, never data),
// data-model section 9 (suspended equals Guest, revoked loses all).
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { useEffect, useRef } from 'react';

import {
  effectiveTier,
  shouldRedirectToDenial,
  TIER_DENIAL_ROUTE,
  tierRank,
  type TierPrincipal,
} from '../security/tierGuard';

/** Read model passed to the hook each render (headless, no JSX). */
export interface TierGuardState {
  readonly principal: TierPrincipal | null | undefined;
  readonly currentRoute: string;
  readonly navigate: (route: string) => void;
  /** Fired once per privilege drop so the shell purges restricted cache. */
  readonly onPrivilegeLost?: () => void;
}

function effectiveRank(principal: TierPrincipal | null | undefined): number {
  if (principal?.revoked === true) return -1;
  const tier = effectiveTier(principal);
  if (tier === null) return -1;
  if (principal?.suspended === true) return tierRank('GUEST');
  return tierRank(tier);
}

/**
 * Route-guard hook: navigates to the denial route exactly when the pure
 * check requires it, and fires `onPrivilegeLost` once when the effective
 * rank drops between renders (downgrade, new suspension, revocation).
 */
export function useTierGuard(state: TierGuardState): void {
  const { principal, currentRoute, navigate, onPrivilegeLost } = state;
  const previousRankRef = useRef<number>(effectiveRank(principal));
  const lostRef = useRef<boolean>(false);

  useEffect(() => {
    const rank = effectiveRank(principal);
    if (rank < previousRankRef.current && !lostRef.current) {
      lostRef.current = true;
      onPrivilegeLost?.();
    }
    previousRankRef.current = rank;
    if (shouldRedirectToDenial(principal, currentRoute)) {
      navigate(TIER_DENIAL_ROUTE);
    }
  }, [principal, currentRoute, navigate, onPrivilegeLost]);
}
