// Shell state composition (028-platform-stabilization T009: extracted from
// App.tsx so the default export stays a thin view composition).

import { useEffect, useState } from 'react';
import type { Dispatch, SetStateAction } from 'react';
import type { ApiClient } from '../api/client';
import type { SecurityState } from '../api/types';
import {
  STATUS_ROUTE,
  useVerificationStatus,
  type VerificationGateStatus,
} from '../hooks/useVerificationStatus';
import { useRotationGuard } from '../hooks/useRotationGuard';
import { useTierGuard } from '../hooks/useTierGuard';
import { clearTierSnapshot, type TierSnapshot } from '../security/tierSession';
import type { AppProps } from './types';
import { useLatestRef, useShellClients } from './useShellClients';
import { useShellHandlers, type ShellHandlers } from './useShellHandlers';
import { useShellTier, type ShellTier } from './useShellTier';
import { useSessionHydration } from './useSessionHydration';
import { useMemberVerificationStatus } from './useMemberVerificationStatus';

export interface ShellState extends ShellHandlers, ShellTier {
  verificationStatus: VerificationGateStatus;
  currentRoute: string;
  setCurrentRoute: (route: string) => void;
  sessionExpired: boolean;
  apiClient: ApiClient;
  signInClient: ApiClient;
  securityState: SecurityState | null;
  /** Sticky leadership denial: forces the denial route until the session changes. */
  memberDenied: boolean;
}

/** Wires every shell hook in the order the guards and clients depend on. */
export function useShellState(props: AppProps): ShellState {
  const [currentRoute, setCurrentRoute] = useState<string>(STATUS_ROUTE);
  const [memberDenied, setMemberDenied] = useState(false);
  const tier = useShellTier(props.tierPrincipal);
  useTierGuard({ principal: tier.resolvedTierPrincipal, currentRoute, navigate: setCurrentRoute });
  const [securityState, setSecurityState] = useState<SecurityState | null>(null);
  useRotationGuard(securityState, currentRoute, setCurrentRoute);
  const clients = useShellTransport(
    props, setCurrentRoute, setSecurityState, tier.setTierSnapshot, tier.beginTierRead, setMemberDenied);
  const verificationStatus = useGatedVerificationStatus(
    props, clients.apiClient, currentRoute, setCurrentRoute, securityState !== null);
  const handlers = useShellHandlers({
    verificationStatus,
    setCurrentRoute,
    onSignIn: props.onSignIn,
    apiClient: clients.apiClient,
    setSecurityState,
    setTierSnapshot: tier.setTierSnapshot, beginTierRead: tier.beginTierRead,
    setMemberDenied,
    clearExpiry: clients.clearExpiry,
    signOut: clients.signOut,
  });
  return {
    verificationStatus,
    currentRoute,
    setCurrentRoute,
    sessionExpired: clients.sessionExpired,
    apiClient: clients.apiClient,
    signInClient: clients.signInClient,
    securityState,
    memberDenied,
    ...tier,
    ...handlers,
  };
}

/** Verification status plus the lifecycle re-guard on the current route. */
function useGatedVerificationStatus(
  props: AppProps,
  apiClient: ApiClient,
  currentRoute: string,
  setCurrentRoute: (route: string) => void,
  sessionReady: boolean,
): VerificationGateStatus {
  const status = useMemberVerificationStatusState(props, apiClient, sessionReady);
  useVerificationStatus(status, currentRoute, setCurrentRoute);
  return status;
}

/** Status the shell renders: the prop when given, else the server value. */
function useMemberVerificationStatusState(
  props: AppProps,
  apiClient: ApiClient,
  sessionReady: boolean,
): VerificationGateStatus {
  const [status, setStatus] = useState<VerificationGateStatus>(props.verificationStatus ?? null);
  useMemberVerificationStatus(
    apiClient,
    props.verificationStatus === undefined && sessionReady,
    setStatus,
  );
  useDropStatusWithoutSession(sessionReady, () => setStatus(props.verificationStatus ?? null));
  return status;
}

/**
 * Odin round 4: when the session goes away, drop the loaded verification
 * status. Otherwise the next account inherits the previous account's gate
 * (the fetch only re-runs once the session-derived enable flag flips). A
 * configured prop override stays in force.
 */
function useDropStatusWithoutSession(sessionReady: boolean, reset: () => void): void {
  const resetRef = useLatestRef(reset);
  useEffect(() => {
    if (!sessionReady) resetRef.current();
  }, [sessionReady, resetRef]);
}

/** Creates the shell clients and hydrates the stored session once. */
function useShellTransport(
  props: AppProps,
  setCurrentRoute: (route: string) => void,
  setSecurityState: Dispatch<SetStateAction<SecurityState | null>>,
  setTierSnapshot: (snapshot: TierSnapshot | null | undefined) => void,
  beginTierRead: () => () => boolean,
  setMemberDenied: (denied: boolean) => void,
) {
  const clients = useShellClients({
    apiBaseUrl: props.apiBaseUrl,
    authBaseUrl: props.authBaseUrl,
    announcementsBaseUrl: props.announcementsBaseUrl,
    fetcher: props.fetcher,
    setCurrentRoute,
    setSecurityState,
    onSessionCleared: () => {
      // Odin round 4: clear the whole session-derived guard state. A stale
      // rotation gate would bounce sign-in back to /rotation with no session.
      setSecurityState(null);
      setMemberDenied(false);
      // Same fail-closed GUEST default as a fresh mount (null is revoked).
      setTierSnapshot(undefined);
      // Odin round 5: the persisted snapshot belongs to the account that
      // just ended. Keeping it would make the next account's refresh compare
      // against it - a false privilege loss, denial, and cache purge.
      void clearTierSnapshot();
    },
  });
  useSessionHydration(
    clients.apiClient,
    props.onClientReady,
    setSecurityState,
    setTierSnapshot,
    beginTierRead,
    setCurrentRoute,
    setMemberDenied,
  );
  return clients;
}
