// Shell client wiring (028-platform-stabilization T009: extracted from
// App.tsx). Owns the shared rotation-gated client, the fresh sign-in client,
// and the sign-out/session-expiry hook that both clients call into.

import { useCallback, useRef } from 'react';
import type { Dispatch, SetStateAction } from 'react';
import { ApiClient, createGlobalFetcher, type ApiFetcher } from '../api/client';
import { getAnnouncementsBaseUrl, getApiBaseUrl, getAuthBaseUrl } from '../api/config';
import { useSignOut, type UseSignOutResult } from '../hooks/useSignOut';
import type { SecurityState } from '../api/types';

/** Keeps the latest value in a ref without re-subscribing effects. */
export function useLatestRef<T>(value: T): { current: T } {
  const ref = useRef(value);
  ref.current = value;
  return ref;
}

export interface ShellClients extends UseSignOutResult {
  apiClient: ApiClient;
  signInClient: ApiClient;
}

interface ShellConstants {
  apiBaseUrl?: string;
  authBaseUrl?: string;
  announcementsBaseUrl?: string;
  fetcher?: ApiFetcher;
  setCurrentRoute: (route: string) => void;
  setSecurityState: Dispatch<SetStateAction<SecurityState | null>>;
  /** Drops session-derived shell state (sticky denial, tier snapshot, auth epoch). */
  onSessionCleared?: () => void;
}

interface ClientPairArgs extends ShellConstants {
  baseUrl: string;
  authBaseUrl: string;
  announcementsBaseUrl: string;
  fetcherRef: { current: ApiFetcher | undefined };
  handleSessionExpiryRef: { current: (sentAccessToken?: string | null) => Promise<void> };
  onRotationRequired: (route: string) => void;
}

function createShellClient(args: ClientPairArgs): ApiClient {
  return new ApiClient({
    baseUrl: args.baseUrl,
    authBaseUrl: args.authBaseUrl,
    announcementsBaseUrl: args.announcementsBaseUrl,
    fetcher: (url, init) => (args.fetcherRef.current ?? createGlobalFetcher())(url, init),
    onRotationRequired: args.onRotationRequired,
    onSessionExpired: (sentAccessToken) => {
      void args.handleSessionExpiryRef.current(sentAccessToken);
    },
  });
}

/** Limited-session security state after a gate denial (T151). */
function gatedSecurityState(prev: SecurityState | null): SecurityState {
  if (prev !== null && prev.mustChangePassword === true) return prev;
  return {
    mustChangePassword: true,
    onboardingRequired: true,
    onboardingMissing: ['PASSWORD'],
    credentialState: 'TEMPORARY',
    credentialEpoch: 0,
  };
}

function useRotationDenialHandler(
  setCurrentRoute: (route: string) => void,
  setSecurityState: (update: (prev: SecurityState | null) => SecurityState) => void,
): (route: string) => void {
  return useCallback(
    (route: string): void => {
      setCurrentRoute(route);
      // T151: a gate denial also marks the shell gated so the rotation guard
      // keeps every non-rotation route on the rotation screen. Fail-closed
      // defaults: LIMITED until a success body clears the gate.
      setSecurityState(gatedSecurityState);
    },
    [setCurrentRoute, setSecurityState],
  );
}

function ensureClients(
  apiRef: { current: ApiClient | null },
  signInRef: { current: ApiClient | null },
  args: ClientPairArgs,
): { apiClient: ApiClient; signInClient: ApiClient } {
  if (apiRef.current === null) apiRef.current = createShellClient(args);
  if (signInRef.current === null) signInRef.current = createShellClient(args);
  return { apiClient: apiRef.current, signInClient: signInRef.current };
}

/**
 * T105: the shell owns one shared rotation-gated client plus a fresh
 * unauthenticated client for sign-in (T163, FR-006). Both use the resolved
 * origins (`apiBaseUrl` prop, else `getApiBaseUrl()`; auth paths via
 * `authBaseUrl`, else the derived `getAuthBaseUrl()`; announcement reads via
 * `announcementsBaseUrl`, else the derived `getAnnouncementsBaseUrl()`), so
 * the injected transport observes every request. `onCleared` drops both
 * in-memory sessions on expiry and explicit sign-out (T163).
 */
export function useShellClients(args: ShellConstants): ShellClients {
  const baseUrl = args.apiBaseUrl ?? getApiBaseUrl();
  const authBaseUrl = args.authBaseUrl ?? getAuthBaseUrl(baseUrl);
  const announcementsBaseUrl =
    args.announcementsBaseUrl ?? getAnnouncementsBaseUrl(baseUrl, authBaseUrl);
  const fetcherRef = useLatestRef(args.fetcher);
  const apiRef = useRef<ApiClient | null>(null);
  const signInRef = useRef<ApiClient | null>(null);
  const signOut = useSignOut({
    baseUrl,
    authBaseUrl,
    fetcher: args.fetcher,
    onCleared: () => {
      apiRef.current?.clearSession();
      signInRef.current?.clearSession();
      args.onSessionCleared?.();
    },
  });
  const handleSessionExpiryRef = useLatestRef(signOut.handleSessionExpiry);
  const onRotationRequired = useRotationDenialHandler(
    args.setCurrentRoute,
    args.setSecurityState,
  );
  const clients = ensureClients(apiRef, signInRef, {
    ...args,
    baseUrl,
    authBaseUrl,
    announcementsBaseUrl,
    fetcherRef,
    handleSessionExpiryRef,
    onRotationRequired,
  });
  return { ...signOut, ...clients };
}
