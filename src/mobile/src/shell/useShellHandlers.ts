// Shell navigation handlers (028-platform-stabilization T009: extracted from
// App.tsx).

import { useRef, useState } from 'react';

import { ROTATION_ROUTE, type ApiClient } from '../api/client';
import { saveSession } from '../security/CredentialStore';
import { denialFromAccessToken } from '../security/memberSessionGuard';
import type { AuthSession, SecurityState } from '../api/types';
import {
  STATUS_ROUTE,
  canAccessRestricted,
  type VerificationGateStatus,
} from '../hooks/useVerificationStatus';
import { TIER_DENIAL_ROUTE } from '../security/tierGuard';
import type { TierSnapshot } from '../security/tierSession';
import { refreshShellTier } from './tierRefresh';
import { ONBOARDING_ROUTE, SIGN_IN_ROUTE } from './routes';
import { isOnboardingIncompleteSession } from './sessionMappings';

export interface ShellHandlers {
  handleNavPress: (route: string) => void;
  handleTierDenialRetry: () => void;
  handleSwitchAccount: () => void;
  /** True when the last switch-account attempt could not clear the session. */
  switchAccountFailed: boolean;
  handleSignIn: () => void;
  handleAuthSuccess: (session: AuthSession) => void;
  handleStartOnboarding: () => void;
  handleResubmit: () => void;
}

interface ShellHandlerArgs {
  verificationStatus: VerificationGateStatus;
  setCurrentRoute: (route: string) => void;
  onSignIn?: () => void;
  apiClient: ApiClient;
  setSecurityState: (state: SecurityState) => void;
  setTierSnapshot: (snapshot: TierSnapshot | null | undefined) => void;
  /** Starts a tier read; the check turns true once a reset supersedes it. */
  beginTierRead: () => () => boolean;
  setMemberDenied: (denied: boolean) => void;
  clearExpiry: () => void;
  /**
   * Clears the stored and in-memory session (also drops the sticky denial).
   * Resolves false when the keystore could not be cleared.
   */
  signOut: () => Promise<boolean>;
}

export function useShellHandlers(args: ShellHandlerArgs): ShellHandlers {
  // Odin round 6: a failed clear keeps the denial screen, so the switch
  // button must say why instead of looking inert. Reset on each retry.
  const [switchAccountFailed, setSwitchAccountFailed] = useState(false);
  // Odin round 7: one sign-out at a time. Two rapid taps would race their
  // clears, and a late failure could repaint the error after a successful
  // switch already navigated away.
  const switchInFlightRef = useRef(false);
  return {
    handleNavPress: (route: string): void =>
      args.setCurrentRoute(canAccessRestricted(args.verificationStatus) ? route : STATUS_ROUTE),
    // Retry never clears the sticky leadership denial: only a new token check
    // or a cleared session does (the effective route stays on denial).
    handleTierDenialRetry: (): void => args.setCurrentRoute(STATUS_ROUTE),
    // H2 exit: a sticky denial is left only by dropping the session; the
    // cleared hook drops `memberDenied`, then sign-in opens for another account.
    // Odin round 5: a failed keystore clear keeps the old session, so the
    // switch stays on the denial screen (the button is the retry path) instead
    // of implying a sign-out that did not happen.
    // Odin round 6: that retry path now reports the failure visibly.
    handleSwitchAccount: (): void => {
      if (switchInFlightRef.current) return;
      switchInFlightRef.current = true;
      setSwitchAccountFailed(false);
      void args
        .signOut()
        .then((cleared) => {
          if (cleared) args.setCurrentRoute(SIGN_IN_ROUTE);
          else setSwitchAccountFailed(true);
        })
        .catch(() => setSwitchAccountFailed(true))
        .finally(() => {
          switchInFlightRef.current = false;
        });
    },
    switchAccountFailed,
    handleSignIn: (): void =>
      args.onSignIn === undefined ? args.setCurrentRoute(SIGN_IN_ROUTE) : args.onSignIn(),
    handleAuthSuccess: (session: AuthSession): void => applyAuthSession(session, args),
    handleStartOnboarding: (): void => args.setCurrentRoute(ONBOARDING_ROUTE),
    handleResubmit: (): void => args.setCurrentRoute(ONBOARDING_ROUTE),
  };
}

/**
 * T151/T156 auth success (A1 sign-in + A2 rotation share it): hydrate the
 * shared gated client plus the keystore and navigate fail-closed. T162: a
 * post-rotation session that still misses PROFILE lands on onboarding.
 * T163: success clears the expired render state.
 */
function applyAuthSession(session: AuthSession, args: ShellHandlerArgs): void {
  // M1: a switch to another account must never inherit the previous tier
  // snapshot. `undefined` is the shell's fail-closed GUEST default until the
  // fresh read resolves (null means revoked and would block even rotation).
  args.setTierSnapshot(undefined);
  args.apiClient.setSession(session);
  void persistAuthSession(session);
  args.setSecurityState(session.securityState ?? fallbackSecurityStateOf(session));
  args.setCurrentRoute(routeAfterAuth(session));
  args.clearExpiry();
  // FR-012: leadership and admin accounts keep their session but never enter
  // the member app. The denial is read from the token claims for rendering
  // only; the server remains the authority. H2: the flag is sticky so member
  // navigation and the denial retry cannot re-enter the member app.
  const denial = denialFromAccessToken(session.accessToken);
  args.setMemberDenied(denial !== null);
  if (denial !== null) {
    args.setCurrentRoute(TIER_DENIAL_ROUTE);
    return;
  }
  if (!session.rotationRequired) refreshTierAfterAuth(args);
}

function persistAuthSession(session: AuthSession): Promise<void> {
  return saveSession({
    accessToken: session.accessToken,
    refreshToken: session.refreshToken,
    rotationRequired: session.rotationRequired,
    credentialState: session.credentialState,
  }).catch(() => undefined);
}

function fallbackSecurityStateOf(session: AuthSession): SecurityState {
  return {
    mustChangePassword: session.rotationRequired,
    onboardingRequired: true,
    onboardingMissing: session.rotationRequired ? ['PASSWORD'] : [],
    credentialState: session.credentialState,
    credentialEpoch: 0,
  };
}

function routeAfterAuth(session: AuthSession): string {
  if (session.rotationRequired) return ROTATION_ROUTE;
  return isOnboardingIncompleteSession(session) ? ONBOARDING_ROUTE : STATUS_ROUTE;
}

// ASD-STE100 (020, N4): rotation-gated sessions skip the tier read (the
// request would resolve `undefined` while limited, and the rotation screen
// must render first). Fire-and-forget: the GUEST default fail-closes while
// the read is in flight.
function refreshTierAfterAuth(args: ShellHandlerArgs): void {
  const isCancelled = args.beginTierRead();
  void refreshShellTier(args.apiClient, args.setTierSnapshot, () => {
    args.setCurrentRoute(TIER_DENIAL_ROUTE);
  }, isCancelled);
}
