// Shell session hydration (028-platform-stabilization T009: extracted from
// App.tsx). Reads the keystore once, hydrates the shared client, and
// restores the rotation guard and tier state fail-closed.

import { useEffect } from 'react';
import type { ApiClient } from '../api/client';
import { readSession, type PersistedSession } from '../security/CredentialStore';
import { denialFromAccessToken } from '../security/memberSessionGuard';
import type { SecurityState } from '../api/types';
import { TIER_DENIAL_ROUTE } from '../security/tierGuard';
import type { TierSnapshot } from '../security/tierSession';
import { refreshShellTier } from './tierRefresh';
import { useLatestRef } from './useShellClients';

interface HydrationArgs {
  apiClient: ApiClient;
  onClientReady?: (client: ApiClient) => void;
  isCancelled: () => boolean;
  setSecurityState: (state: SecurityState) => void;
  setTierSnapshot: (snapshot: TierSnapshot | null | undefined) => void;
  setCurrentRoute: (route: string) => void;
  setMemberDenied: (denied: boolean) => void;
}

export function useSessionHydration(
  apiClient: ApiClient,
  onClientReady: ((client: ApiClient) => void) | undefined,
  setSecurityState: (state: SecurityState) => void,
  setTierSnapshot: (snapshot: TierSnapshot | null | undefined) => void,
  setCurrentRoute: (route: string) => void,
  setMemberDenied: (denied: boolean) => void,
): void {
  const onClientReadyRef = useLatestRef(onClientReady);
  useEffect(() => {
    onClientReadyRef.current?.(apiClient);
    let cancelled = false;
    void hydrateStoredSession({
      apiClient,
      isCancelled: () => cancelled,
      setSecurityState,
      setTierSnapshot,
      setCurrentRoute,
      setMemberDenied,
    });
    return () => {
      cancelled = true;
    };
  }, [apiClient, onClientReadyRef, setCurrentRoute, setSecurityState, setTierSnapshot, setMemberDenied]);
}

async function hydrateStoredSession(args: HydrationArgs): Promise<void> {
  try {
    const stored = await readSession();
    if (args.isCancelled() || stored === null) return;
    applyStoredSession(stored, args);
  } catch {
    // Ephemeral keystore failure: the client stays anonymous and both gates
    // stay fail-closed (server denials are authoritative).
  }
}

function applyStoredSession(stored: PersistedSession, args: HydrationArgs): void {
  args.apiClient.setSession({
    accessToken: stored.accessToken,
    refreshToken: stored.refreshToken,
    rotationRequired: stored.rotationRequired,
    credentialState: stored.credentialState,
  });
  // T151: hydrate the rotation guard from the keystore so a stored LIMITED
  // session redirects to rotation instead of escalating client-side.
  args.setSecurityState({
    mustChangePassword: stored.rotationRequired,
    onboardingRequired: true,
    onboardingMissing: stored.rotationRequired ? ['PASSWORD'] : [],
    credentialState: stored.credentialState,
    credentialEpoch: 0,
  });
  // FR-012: a stored leadership/admin session stays valid but never opens
  // the member app, even before the tier read. H2: the sticky flag keeps it
  // closed against member navigation and the denial retry.
  const denial = denialFromAccessToken(stored.accessToken);
  args.setMemberDenied(denial !== null);
  if (denial !== null) {
    args.setCurrentRoute(TIER_DENIAL_ROUTE);
    return;
  }
  if (stored.rotationRequired) return;
  // ASD-STE100 (020, N4): a persisted revoked session must also land on the
  // denial route. Limited sessions skip the read (rotation renders first).
  void refreshShellTier(args.apiClient, args.setTierSnapshot, () => {
    if (!args.isCancelled()) args.setCurrentRoute(TIER_DENIAL_ROUTE);
  });
}
