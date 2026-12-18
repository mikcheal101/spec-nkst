// Shell navigation handlers (028-platform-stabilization T009: extracted from
// App.tsx).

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
  setTierSnapshot: (snapshot: TierSnapshot | null) => void;
  clearExpiry: () => void;
}

export function useShellHandlers(args: ShellHandlerArgs): ShellHandlers {
  return {
    handleNavPress: (route: string): void =>
      args.setCurrentRoute(canAccessRestricted(args.verificationStatus) ? route : STATUS_ROUTE),
    handleTierDenialRetry: (): void => args.setCurrentRoute(STATUS_ROUTE),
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
  args.apiClient.setSession(session);
  void persistAuthSession(session);
  args.setSecurityState(session.securityState ?? fallbackSecurityStateOf(session));
  args.setCurrentRoute(routeAfterAuth(session));
  args.clearExpiry();
  // FR-012: leadership and admin accounts keep their session but never enter
  // the member app. The denial is read from the token claims for rendering
  // only; the server remains the authority.
  if (denialFromAccessToken(session.accessToken) !== null) {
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
  void refreshShellTier(args.apiClient, args.setTierSnapshot, () => {
    args.setCurrentRoute(TIER_DENIAL_ROUTE);
  });
}
