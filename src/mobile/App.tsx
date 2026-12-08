import { useEffect, useRef, useState } from 'react';
import './global.css';
import { StatusBar } from 'expo-status-bar';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { NavigationContainer } from '@react-navigation/native';
import { colors, spacing } from './src/theme/tokens';
import { ApiClient, ROTATION_ROUTE, createGlobalFetcher, type ApiFetcher } from './src/api/client';
import { getApiBaseUrl } from './src/api/config';
import { readSession, saveSession } from './src/security/CredentialStore';
import { useSignOut } from './src/hooks/useSignOut';
import { useRotationGuard } from './src/hooks/useRotationGuard';
import { ForcedRotationScreen } from './src/screens/ForcedRotationScreen';
import { OnboardingScreen } from './src/screens/OnboardingScreen';
import { SignInScreen } from './src/screens/SignInScreen';
import { StatusScreen } from './src/screens/StatusScreen';
import type {
  AuthSession,
  SecurityState,
  VerificationStatusObject,
  VerificationStatusValue,
} from './src/api/types';
import {
  RESTRICTED_ROUTES,
  STATUS_ROUTE,
  canAccessRestricted,
  isRestrictedRoute,
  useVerificationStatus,
  type VerificationGateStatus,
} from './src/hooks/useVerificationStatus';

const queryClient = new QueryClient();

/** Minimum touch target height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

const [
  CONTRIBUTIONS_ROUTE = '/restricted/contributions',
  DIRECTORY_ROUTE = '/restricted/directory',
  WORKFLOWS_ROUTE = '/restricted/workflows',
] = RESTRICTED_ROUTES;

/** T144 default sign-in target: `handleSignIn` navigates here when no `onSignIn` is provided. */
export const SIGN_IN_ROUTE = '/sign-in';

/**
 * T162 onboarding target (FR-002): `StatusScreen onStartOnboarding` navigates
 * here, `handleAuthSuccess` navigates here when the post-rotation session
 * still misses the PROFILE requirement, and the shell renders the real
 * `OnboardingScreen` on the shared client here. Not a restricted route, so
 * the verification gate never bounces it back to the status route.
 */
export const ONBOARDING_ROUTE = '/onboarding';

/**
 * T077 shell navigation (T056 gate, FR-306/FR-307, US3/AC3): one entry per
 * V2 restricted feature (verification-contract section 4.2). Buttons stay
 * tappable so the scenario-6 nav loop can execute; the destination is gated
 * by `useVerificationStatus` semantics — only `verified` opens a restricted
 * route, every other status redirects to STATUS_ROUTE. No backend change.
 */
const RESTRICTED_NAV_ITEMS: readonly { testID: string; label: string; route: string }[] = [
  { testID: 'nav-contributions', label: 'Contributions', route: CONTRIBUTIONS_ROUTE },
  { testID: 'nav-directory-restricted', label: 'Restricted directory', route: DIRECTORY_ROUTE },
  { testID: 'nav-workflows-restricted', label: 'Restricted workflows', route: WORKFLOWS_ROUTE },
];

export interface AppProps {
  /**
   * Verification status driving the T056 gate. Absent (`null`) fails closed
   * per verification-contract section 4.4 — restricted taps redirect to the
   * status route.
   */
  verificationStatus?: VerificationGateStatus;
  /**
   * Injectable transport for the shared client (T105): tests stub the 401
   * here. Defaults to platform `fetch` via `createGlobalFetcher`.
   */
  fetcher?: ApiFetcher;
  /**
   * Receives the shared rotation-gated `ApiClient` once created (T105):
   * tests fire denials through it. The client is owned by the shell — its
   * `onSessionExpired` is always the shell's `handleSessionExpiry`.
   */
  onClientReady?: (client: ApiClient) => void;
  /**
   * Navigate back to sign-in from the session-expired branch (T105). When
   * omitted, the shell navigates to the sign-in route itself (T144) instead
   * of a no-op. The shell renders `StatusScreen sessionExpired`, which
   * requires sign-in again and exposes no restricted data.
   */
  onSignIn?: () => void;
  /**
   * API origin prefixing every request path and the sign-out revocation
   * (T164, FR-010). Defaults to the shared origin (`getApiBaseUrl()`:
   * `EXPO_PUBLIC_API_BASE_URL`, else relative URLs); tests inject a stub
   * origin here instead of reaching the network.
   */
  apiBaseUrl?: string;
}

/** Verification statuses the shell maps to a `StatusScreen` object. */
const KNOWN_VERIFICATION_STATUSES: readonly VerificationStatusValue[] = [
  'onboarding_incomplete',
  'pending_verification',
  'verified',
  'rejected',
];

/**
 * Maps the gate status string to the status object `StatusScreen` renders.
 * Unknown or absent statuses map to null (the loading branch): the expiry
 * branch only needs a non-null object on the paths the shell actually
 * reaches with a known status.
 */
function toStatusObject(status: VerificationGateStatus): VerificationStatusObject | null {
  if (typeof status !== 'string') return null;
  if (!(KNOWN_VERIFICATION_STATUSES as readonly string[]).includes(status)) return null;
  return {
    status: status as VerificationStatusValue,
    effectiveTime: new Date().toISOString(),
    reasons: [],
    correctionSteps: [],
    churchId: '',
  };
}

/**
 * Post-rotation onboarding decision (T162, FR-002): after the password gate
 * closes, a session that still misses the PROFILE requirement belongs on the
 * onboarding route; anything else lands on the status route (never on
 * restricted content). Absent `securityState` (older A2 bodies) defaults to
 * the status route, preserving the pre-T162 behavior.
 */
function isOnboardingIncompleteSession(session: AuthSession): boolean {
  return session.securityState?.onboardingMissing.includes('PROFILE') ?? false;
}

export default function App({
  verificationStatus = null,
  fetcher,
  onClientReady,
  onSignIn,
  apiBaseUrl,
}: AppProps = {}) {
  const [currentRoute, setCurrentRoute] = useState<string>(STATUS_ROUTE);
  useVerificationStatus(verificationStatus, currentRoute, setCurrentRoute);
  // T151 rotation guard (FR-002/FR-003): while the session is gated
  // (`mustChangePassword`), every non-rotation route redirects to
  // ROTATION_ROUTE. Convenience only — the backend `403 ROTATION_REQUIRED`
  // denial stays authoritative. Null (no hydrated session) never redirects.
  const [securityState, setSecurityState] = useState<SecurityState | null>(null);
  useRotationGuard(securityState, currentRoute, setCurrentRoute);
  // T105: the shell owns one shared rotation-gated client. Its
  // `onSessionExpired` is `handleSessionExpiry` (clears every keystore key,
  // sets `sessionExpired`), which flips the shell to the sign-in branch with
  // no restricted data — fail-closed per verification-contract 4.4.
  // T157/T164: revocation routes through the shell fetcher plus the shared
  // API origin (`apiBaseUrl` prop, else `getApiBaseUrl()`), so the injected
  // transport observes the sign-out POST. Tests inject a stub origin here.
  // T163: `onCleared` drops the in-memory sessions of both shell clients on
  // expiry AND explicit sign-out (keystore clearing stays in the hook), so a
  // stale LIMITED session can never block a later A1 first-login.
  const clientRef = useRef<ApiClient | null>(null);
  const signInClientRef = useRef<ApiClient | null>(null);
  const resolvedBaseUrl = apiBaseUrl ?? getApiBaseUrl();
  const resolvedBaseUrlRef = useRef(resolvedBaseUrl);
  resolvedBaseUrlRef.current = resolvedBaseUrl;
  const { handleSessionExpiry, clearExpiry, sessionExpired } = useSignOut({
    baseUrl: resolvedBaseUrl,
    fetcher,
    onCleared: () => {
      clientRef.current?.clearSession();
      signInClientRef.current?.clearSession();
    },
  });
  const handleSessionExpiryRef = useRef(handleSessionExpiry);
  handleSessionExpiryRef.current = handleSessionExpiry;
  const fetcherRef = useRef(fetcher);
  fetcherRef.current = fetcher;

  if (clientRef.current === null) {
    clientRef.current = new ApiClient({
      baseUrl: resolvedBaseUrlRef.current,
      fetcher: (url, init) => {
        const transport = fetcherRef.current ?? createGlobalFetcher();
        return transport(url, init);
      },
      onRotationRequired: (route) => {
        setCurrentRoute(route);
        // T151: a gate denial also marks the shell gated so the rotation
        // guard keeps every non-rotation route on the rotation screen.
        // Fail-closed defaults: LIMITED until a success body clears the gate.
        setSecurityState((prev) =>
          prev !== null && prev.mustChangePassword === true
            ? prev
            : {
                mustChangePassword: true,
                onboardingRequired: true,
                onboardingMissing: ['PASSWORD'],
                credentialState: 'TEMPORARY',
                credentialEpoch: 0,
              },
        );
      },
      onSessionExpired: () => {
        void handleSessionExpiryRef.current();
      },
    });
  }
  const apiClient: ApiClient = clientRef.current;

  // T163: fresh unauthenticated client for SignInScreen first-login (FR-006).
  // It is never hydrated and never receives a session, so a stale LIMITED
  // session on the shared client can never block the A1 path client-side
  // (A1 is outside the LIMITED allow-list). Same wiring otherwise: gate
  // denials navigate, expiry clears via `onCleared` above.
  if (signInClientRef.current === null) {
    signInClientRef.current = new ApiClient({
      baseUrl: resolvedBaseUrlRef.current,
      fetcher: (url, init) => {
        const transport = fetcherRef.current ?? createGlobalFetcher();
        return transport(url, init);
      },
      onRotationRequired: (route) => {
        setCurrentRoute(route);
        setSecurityState((prev) =>
          prev !== null && prev.mustChangePassword === true
            ? prev
            : {
                mustChangePassword: true,
                onboardingRequired: true,
                onboardingMissing: ['PASSWORD'],
                credentialState: 'TEMPORARY',
                credentialEpoch: 0,
              },
        );
      },
      onSessionExpired: () => {
        void handleSessionExpiryRef.current();
      },
    });
  }
  const signInClient: ApiClient = signInClientRef.current;

  // Publish the shared client for tests/embedders and hydrate its session
  // from the keystore once. Refs only inside: the client is stable per mount.
  const onClientReadyRef = useRef(onClientReady);
  onClientReadyRef.current = onClientReady;
  useEffect(() => {
    onClientReadyRef.current?.(apiClient);
    let cancelled = false;
    void (async (): Promise<void> => {
      try {
        const stored = await readSession();
        if (!cancelled && stored !== null) {
          apiClient.setSession({
            accessToken: stored.accessToken,
            refreshToken: stored.refreshToken,
            rotationRequired: stored.rotationRequired,
            credentialState: stored.credentialState,
          });
          // T151: hydrate the rotation guard from the keystore so a stored
          // LIMITED session redirects to rotation instead of escalating
          // client-side. The server stays authoritative on drift.
          setSecurityState({
            mustChangePassword: stored.rotationRequired,
            onboardingRequired: true,
            onboardingMissing: stored.rotationRequired ? ['PASSWORD'] : [],
            credentialState: stored.credentialState,
            credentialEpoch: 0,
          });
        }
      } catch {
        // Ephemeral keystore failure: the client stays anonymous and both
        // gates stay fail-closed (server denials are authoritative).
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [apiClient]);

  const handleNavPress = (route: string): void => {
    if (canAccessRestricted(verificationStatus)) {
      setCurrentRoute(route);
    } else {
      setCurrentRoute(STATUS_ROUTE);
    }
  };

  const handleSignIn = (): void => {
    if (onSignIn !== undefined) {
      onSignIn();
      return;
    }
    // T144 default: no embedder handler, so navigate to the sign-in route
    // instead of a no-op. The shell renders the sign-in route below.
    setCurrentRoute(SIGN_IN_ROUTE);
  };

  // T151/T156 auth success (A1 sign-in + A2 rotation share it): hydrate the
  // shared gated client plus the keystore and navigate fail-closed —
  // rotation-required sessions land on the rotation screen, cleared sessions
  // land on the status route (never on restricted content; non-verified
  // members stay gated by `useVerificationStatus` there). T162: a
  // post-rotation session that still misses PROFILE lands on the onboarding
  // route instead of the status route. T163: success also clears the expired
  // render state — the member just proved a fresh session, so the expiry
  // branch must not keep precedence over the rotation/onboarding routes.
  const handleAuthSuccess = (session: AuthSession): void => {
    apiClient.setSession(session);
    void saveSession({
      accessToken: session.accessToken,
      refreshToken: session.refreshToken,
      rotationRequired: session.rotationRequired,
      credentialState: session.credentialState,
    }).catch(() => undefined);
    setSecurityState(
      session.securityState ?? {
        mustChangePassword: session.rotationRequired,
        onboardingRequired: true,
        onboardingMissing: session.rotationRequired ? ['PASSWORD'] : [],
        credentialState: session.credentialState,
        credentialEpoch: 0,
      },
    );
    setCurrentRoute(
      session.rotationRequired
        ? ROTATION_ROUTE
        : isOnboardingIncompleteSession(session)
          ? ONBOARDING_ROUTE
          : STATUS_ROUTE,
    );
    clearExpiry();
  };

  // T166 shell StatusScreen callbacks (FR-303): rejected members correct the
  // profile in onboarding and file P4 submit there, which completes the
  // rejected→pending_verification transition server-side; onboarding members
  // start onboarding directly. Both navigate to the onboarding route — the
  // shell never fabricates a verification status (the prop stays the source
  // of truth for the gate).
  const handleStartOnboarding = (): void => {
    setCurrentRoute(ONBOARDING_ROUTE);
  };

  const handleResubmit = (): void => {
    setCurrentRoute(ONBOARDING_ROUTE);
  };

  // T132 fail-closed render guard (mirrors the `useVerificationStatus`
  // redirect): a restricted route stays on the status route unless the
  // member is exactly `verified`. `verified` members reach the restricted
  // content below, so US3/AC3 taps land on real screens.
  const effectiveRoute =
    isRestrictedRoute(currentRoute) && !canAccessRestricted(verificationStatus)
      ? STATUS_ROUTE
      : currentRoute;
  const restrictedLabel =
    RESTRICTED_NAV_ITEMS.find((item) => item.route === effectiveRoute)?.label ?? effectiveRoute;

  // T132 route content: the status route renders the real `StatusScreen`
  // (wait guidance, rejection reasons plus correction steps, verified view,
  // with T166 `onResubmit`/`onStartOnboarding` wired into the shell renders);
  // T162 the onboarding route renders the real `OnboardingScreen` on the
  // shared client (T165: required client prop, no per-mount default);
  // T151 the rotation route renders `ForcedRotationScreen` on the shared
  // gated client (gate denial navigates here, not to the fallback below);
  // a verified restricted route renders its feature placeholder; the
  // sign-in route renders the T156 real `SignInScreen` on the fresh
  // unauthenticated client (T163: no LIMITED session ever blocks A1);
  // anything else fails closed on the status screen. Non-`verified` statuses
  // can never reach restricted content here, even if `currentRoute` was set
  // directly.
  const routeContent =
    effectiveRoute === STATUS_ROUTE ? (
      <StatusScreen
        status={toStatusObject(verificationStatus)}
        onSignIn={handleSignIn}
        onResubmit={handleResubmit}
        onStartOnboarding={handleStartOnboarding}
      />
    ) : effectiveRoute === ONBOARDING_ROUTE ? (
      <View testID="onboarding-route" style={styles.content}>
        <OnboardingScreen client={apiClient} />
      </View>
    ) : effectiveRoute === ROTATION_ROUTE ? (
      <ForcedRotationScreen client={apiClient} onSuccess={handleAuthSuccess} />
    ) : isRestrictedRoute(effectiveRoute) ? (
      <View testID="restricted-content" style={styles.content}>
        <Text accessible={true} accessibilityRole="header">
          {restrictedLabel}
        </Text>
        <Text>Available to verified members of your church.</Text>
      </View>
    ) : effectiveRoute === SIGN_IN_ROUTE ? (
      <View testID="sign-in-route" style={styles.content}>
        <SignInScreen
          client={signInClient}
          onSuccess={handleAuthSuccess}
          onRotationRequired={() => setCurrentRoute(ROTATION_ROUTE)}
        />
      </View>
    ) : (
      <StatusScreen
        status={toStatusObject(verificationStatus)}
        onSignIn={handleSignIn}
        onResubmit={handleResubmit}
        onStartOnboarding={handleStartOnboarding}
      />
    );

  // T105/T167 fail-closed expiry: while the session is expired the shell
  // chrome (header plus restricted nav) is replaced entirely — including on
  // the sign-in route (T167 precedence) — so no restricted content or nav can
  // render. The sign-in route still renders its form (fresh client, T163) so
  // the T144 default navigation stays observable; every other expired route
  // renders `StatusScreen sessionExpired`, which requires sign-in again.
  if (sessionExpired) {
    return (
      <QueryClientProvider client={queryClient}>
        <SafeAreaProvider>
          <NavigationContainer>
            {currentRoute === SIGN_IN_ROUTE ? (
              <View testID="sign-in-route" style={styles.content}>
                <SignInScreen
                  client={signInClient}
                  onSuccess={handleAuthSuccess}
                  onRotationRequired={() => setCurrentRoute(ROTATION_ROUTE)}
                />
              </View>
            ) : (
              <StatusScreen
                status={toStatusObject(verificationStatus)}
                sessionExpired
                onSignIn={handleSignIn}
              />
            )}
          </NavigationContainer>
        </SafeAreaProvider>
      </QueryClientProvider>
    );
  }

  return (
    <QueryClientProvider client={queryClient}>
      <SafeAreaProvider>
        <NavigationContainer>
          <SafeAreaView style={styles.safeArea}>
            <View style={styles.container}>
              <Text accessible={true} accessibilityRole="header">Church Management System</Text>
              <StatusBar style="auto" />
            </View>
            <View style={styles.content}>{routeContent}</View>
            <View style={styles.navBar}>
              {RESTRICTED_NAV_ITEMS.map((item) => (
                <Pressable
                  key={item.testID}
                  testID={item.testID}
                  style={styles.navButton}
                  onPress={() => handleNavPress(item.route)}
                  accessibilityRole="button"
                  accessibilityLabel={item.label}
                >
                  <Text style={styles.navButtonText}>{item.label}</Text>
                </Pressable>
              ))}
            </View>
          </SafeAreaView>
        </NavigationContainer>
      </SafeAreaProvider>
    </QueryClientProvider>
  );
}

const styles = StyleSheet.create({
  safeArea: {
    flex: 1,
    backgroundColor: colors.surface,
  },
  container: {
    flex: 1,
    backgroundColor: colors.surface,
    alignItems: 'center',
    justifyContent: 'center',
  },
  content: {
    flex: 2,
    backgroundColor: colors.surface,
  },
  navBar: {
    flexDirection: 'row',
    justifyContent: 'space-around',
    backgroundColor: colors.surface,
    paddingVertical: spacing.control,
  },
  navButton: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
    paddingHorizontal: spacing.control,
  },
  navButtonText: {
    color: colors.primary,
  },
});
