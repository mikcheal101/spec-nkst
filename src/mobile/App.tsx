import { useEffect, useRef, useState } from 'react';
import './global.css';
import { StatusBar } from 'expo-status-bar';
import * as SecureStore from 'expo-secure-store';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { NavigationContainer } from '@react-navigation/native';
import { colors, radius, spacing, typography } from './src/theme/tokens';
import { ApiClient, ROTATION_ROUTE, createGlobalFetcher, type ApiFetcher } from './src/api/client';
import { getApiBaseUrl, getAuthBaseUrl } from './src/api/config';
import { purgeRestrictedCache, type TierCacheStore } from './src/api/tierPurge';
import { readSession, saveSession } from './src/security/CredentialStore';
import { useSignOut } from './src/hooks/useSignOut';
import { useRotationGuard } from './src/hooks/useRotationGuard';
import { useTierGuard } from './src/hooks/useTierGuard';
import {
  readTierSnapshot,
  refreshTierSession,
  type TierSnapshot,
} from './src/security/tierSession';
import {
  TIER_DENIAL_ROUTE,
  effectiveTier,
  type TierPrincipal,
} from './src/security/tierGuard';
import { AnnouncementsScreen } from './src/screens/AnnouncementsScreen';
import { CommunicantApprovalScreen } from './src/screens/CommunicantApprovalScreen';
import { ContributionsScreen } from './src/screens/ContributionsScreen';
import { ForcedRotationScreen } from './src/screens/ForcedRotationScreen';
import { OnboardingScreen } from './src/screens/OnboardingScreen';
import { BellIcon } from './src/components/icons/BellIcon';
import { SignInScreen } from './src/screens/SignInScreen';
import { StatusScreen } from './src/screens/StatusScreen';
import { TierUpgradeScreen } from './src/screens/TierUpgradeScreen';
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

/** Brand chip diameter (Group B shell brand). */
const BRAND_CHIP_SIZE = 32;

const [CONTRIBUTIONS_ROUTE = '/restricted/contributions'] = RESTRICTED_ROUTES;

/**
 * ASD-STE100 shell tier refresh (020, N4): the shell re-reads the
 * authoritative tier after sign-in and on launch hydration because the
 * keystore token tier is never trusted. Fail-closed: network failures keep
 * the GUEST default (the server re-checks every read); a null snapshot
 * (revoked or malformed) purges restricted cache and lands on the denial
 * route. The store reuses the shell's existing encrypted SecureStore — no
 * new dependency — and the purge never throws.
 */
const shellTierCacheStore: TierCacheStore = {
  removeItem: (key: string): Promise<void> => SecureStore.deleteItemAsync(key),
};

async function refreshShellTier(
  client: ApiClient,
  setSnapshot: (snapshot: TierSnapshot | null) => void,
  onRevoked: () => void,
): Promise<void> {
  let previous: TierSnapshot | null = null;
  try {
    previous = await readTierSnapshot();
  } catch {
    previous = null;
  }
  let snapshot: TierSnapshot | null;
  let privilegeLost = false;
  try {
    const result = await refreshTierSession(client, previous, () => {
      void purgeRestrictedCache(shellTierCacheStore).catch(() => undefined);
      onRevoked();
    });
    snapshot = result.snapshot;
    privilegeLost = result.privilegeLost;
  } catch {
    // Unreachable tier read (offline/locked store): keep the GUEST default.
    return;
  }
  setSnapshot(snapshot);
  if (snapshot === null && !privilegeLost) {
    // First read establishes access, so no previous privilege was lost —
    // a revoked snapshot still holds no access: purge and deny as well.
    void purgeRestrictedCache(shellTierCacheStore).catch(() => undefined);
    onRevoked();
  }
}

/**
 * Group B bottom tab bar (002-right/005): general announcements feed route.
 * Non-restricted, so the verification gate never bounces it to the status
 * route — Guests in the assigned church read general announcements per the
 * tier matrix. The shell renders `AnnouncementsScreen` with an empty feed
 * here (feed wiring is outside this slice). `nav-announcements` must exist:
 * the tier matrix has no announcements feed without it.
 */
export const ANNOUNCEMENTS_ROUTE = '/announcements';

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
 * Q3 product fix (020, US2/US3): signed-in members reach the tier upgrade
 * and communicant approval screens here. Upgrade stays open to every tier
 * (Guests upgrade to Standard); approval nests under `/communicant` so the
 * tier lifecycle re-guard denies Guests/Standard Members to the denial
 * route. Neither is a restricted route, so the verification gate never
 * bounces them back to the status route.
 */
export const TIER_UPGRADE_ROUTE = '/tier-upgrade';
export const COMMUNICANT_APPROVAL_ROUTE = '/communicant/approval';

/**
 * Group B bottom tab bar (002-right/005, T077 shell navigation, FR-306/
 * FR-307, US3/AC3): strict user scope (auth + contributions + announcements
 * + notifications) exposes Status, Announcements, and a Notifications
 * bell-dot placeholder to every tier; Contributions (center-accented)
 * renders only for STANDARD_MEMBER / VERIFIED_COMMUNICANT sessions —
 * Guests never see the tab (product decision, T086 run6). Upgrade and
 * Approval tabs navigate directly (non-restricted, like Announcements —
 * the test-only `verificationStatus` prop never gates them); the tier
 * lifecycle re-guard then denies blocked tiers to the denial route. Status and
 * Announcements navigate directly; the hidden tab needs no gate because
 * it is absent, and defense-in-depth stays: `useVerificationStatus`
 * semantics (only `verified` opens restricted routes), the tier-deep-link
 * guard, and the server gates. Notifications is an
 * inert placeholder (no route). No sermons/directory/workflows tabs exist.
 * Buttons stay tappable so the scenario-6 nav loop can execute.
 * No backend change.
 */

/**
 * Strict user scope (auth + contributions + announcements + notifications):
 * the shell exposes no sermons tabs. Tier-gated reads outside
 * this scope stay server-gated; the shell keeps the tier upgrade screen,
 * the communicant approval screen, and the tier denial view
 * (`TIER_DENIAL_ROUTE` → `AnnouncementsScreen denied`) for deep links and
 * the lifecycle re-guard below. No backend change.
 */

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
  /**
   * Auth-service origin for the `/api/v1/auth/*` paths (first-login,
   * sign-in, rotation, sign-out revocation), which live on `:81`, not the
   * api-service `:82`. Defaults to the derived auth origin
   * (`getAuthBaseUrl(apiBaseUrl)`); tests omit it to keep single-origin
   * behavior.
   */
  authBaseUrl?: string;
  /**
   * Tier principal driving the T064 tier re-guard (020, US1/US2). Absent
   * (`undefined`) fails closed to Guest-level access per `tierGuard`
   * (unknown tiers deny). Embedders pass the refreshed tier snapshot
   * principal once the authoritative `/me/tier` read resolves.
   */
  tierPrincipal?: TierPrincipal | null;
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
  authBaseUrl,
  tierPrincipal,
}: AppProps = {}) {
  const [currentRoute, setCurrentRoute] = useState<string>(STATUS_ROUTE);
  useVerificationStatus(verificationStatus, currentRoute, setCurrentRoute);
  // T064 tier lifecycle re-guard (020, US1/US2): a blocked tier route open
  // on screen (deep link, cached screen, post-downgrade) redirects to the
  // denial route at once. Unknown tiers fail closed to Guest-level access
  // per the privilege matrix.
  // ASD-STE100 (020, N4): shell-owned tier snapshot. `undefined` means not
  // yet loaded (fail closed to GUEST below); `null` means revoked (denies).
  const [tierSnapshot, setTierSnapshot] = useState<TierSnapshot | null | undefined>(undefined);
  // ASD-STE100: `tierPrincipal` is a test override — explicit null (revoked)
  // must stay null so the guard denies. `??` would collapse revoked to
  // GUEST, which is the N4 gap (revoked users reached content). When the
  // prop is absent the shell snapshot drives the principal instead.
  const resolvedTierPrincipal: TierPrincipal | null =
    tierPrincipal !== undefined
      ? tierPrincipal
      : tierSnapshot === undefined
        ? { tier: 'GUEST', churchId: null }
        : tierSnapshot === null || tierSnapshot.tier === null
          ? null
          : {
              tier: tierSnapshot.tier,
              churchId: tierSnapshot.churchId,
              suspended: tierSnapshot.suspended,
              revoked: tierSnapshot.revoked,
            };
  // Product decision (Hirekaan Micheal Hemen, T086 run6): a Guest must not
  // even know contributions exist — the Contributions tab renders only for
  // STANDARD_MEMBER / VERIFIED_COMMUNICANT sessions. effectiveTier folds
  // suspended → Guest-level and revoked/unknown → null, so all of those
  // hide the tab; absent principal defaults to GUEST above and hides too.
  // Announcements/Status/Notifications stay visible to every tier.
  // Defense-in-depth is untouched: tier-deep-link guard (useTierGuard →
  // denial/status), handleNavPress → status, and the server gates.
  const visibleTier = effectiveTier(resolvedTierPrincipal);
  const canSeeContributionsTab =
    visibleTier === 'STANDARD_MEMBER' || visibleTier === 'VERIFIED_COMMUNICANT';
  useTierGuard({ principal: resolvedTierPrincipal, currentRoute, navigate: setCurrentRoute });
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
  // T157/T164: revocation routes through the shell fetcher plus the
  // resolved origins (`apiBaseUrl` prop, else `getApiBaseUrl()`; auth paths
  // via `authBaseUrl`, else the derived `getAuthBaseUrl()`), so the injected
  // transport observes the sign-out POST. Tests inject stub origins here.
  // T163: `onCleared` drops the in-memory sessions of both shell clients on
  // expiry AND explicit sign-out (keystore clearing stays in the hook), so a
  // stale LIMITED session can never block a later A1 first-login.
  const clientRef = useRef<ApiClient | null>(null);
  const signInClientRef = useRef<ApiClient | null>(null);
  const resolvedBaseUrl = apiBaseUrl ?? getApiBaseUrl();
  const resolvedBaseUrlRef = useRef(resolvedBaseUrl);
  resolvedBaseUrlRef.current = resolvedBaseUrl;
  // Auth-service origin for `/api/v1/auth/*` (derived `:82` → `:81` in
  // dev/E2E, else the API origin itself). Both shell clients and the
  // sign-out revocation route auth paths here so sign-in reaches the auth
  // service instead of 401ing on api-service (mobile-matrix §10.3).
  const resolvedAuthBaseUrl = authBaseUrl ?? getAuthBaseUrl(resolvedBaseUrl);
  const resolvedAuthBaseUrlRef = useRef(resolvedAuthBaseUrl);
  resolvedAuthBaseUrlRef.current = resolvedAuthBaseUrl;
  const { handleSessionExpiry, clearExpiry, sessionExpired } = useSignOut({
    baseUrl: resolvedBaseUrl,
    authBaseUrl: resolvedAuthBaseUrl,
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
      authBaseUrl: resolvedAuthBaseUrlRef.current,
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
      authBaseUrl: resolvedAuthBaseUrlRef.current,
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
          // ASD-STE100 (020, N4): a persisted revoked session must also land
          // on the denial route — refresh the tier the same way as sign-in.
          // Limited sessions skip the read (rotation screen must render).
          if (!stored.rotationRequired) {
            void refreshShellTier(apiClient, setTierSnapshot, () => {
              if (!cancelled) {
                setCurrentRoute(TIER_DENIAL_ROUTE);
              }
            });
          }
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

  const handleTierDenialRetry = (): void => {
    setCurrentRoute(STATUS_ROUTE);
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
  // route instead of the status route (sign-in still lands on the status
  // route; the tier upgrade/approval routes below render on this hydrated
  // shared client and members reach them from the tab shell). T163: success
  // also clears the expired render state — the member just proved a fresh
  // session, so the expiry branch must not keep precedence over the
  // rotation/onboarding routes.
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
    // ASD-STE100 (020, N4): rotation-gated sessions skip the tier read (the
    // request would resolve `undefined` while limited, and the rotation
    // screen must render first). Otherwise re-read the authoritative tier so
    // a revoked sign-in lands on the denial route instead of content. The
    // rotation screen shares this handler, so its success refreshes too.
    // Fire-and-forget: navigation above already ran, and the GUEST default
    // fail-closes while the read is in flight.
    if (!session.rotationRequired) {
      void refreshShellTier(apiClient, setTierSnapshot, () => {
        setCurrentRoute(TIER_DENIAL_ROUTE);
      });
    }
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
  // content below, so US3/AC3 taps land on real screens. The tier routes
  // below are non-restricted: the tier lifecycle re-guard (not this gate)
  // denies blocked tiers to the denial route.
  const effectiveRoute =
    isRestrictedRoute(currentRoute) && !canAccessRestricted(verificationStatus)
      ? STATUS_ROUTE
      : currentRoute;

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
  // Q3 the tier upgrade route renders `TierUpgradeScreen` and the
  // communicant approval route renders `CommunicantApprovalScreen`, both
  // on the shared client with the live tier re-guard;
  // T064 the denial route renders `AnnouncementsScreen` denied (deep links
  // into tier-gated reads land here via the lifecycle re-guard); anything
  // else fails closed on the status screen. Non-`verified` statuses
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
      <ContributionsScreen client={apiClient} />
    ) : effectiveRoute === ANNOUNCEMENTS_ROUTE ? (
      <AnnouncementsScreen announcements={[]} />
    ) : effectiveRoute === TIER_UPGRADE_ROUTE ? (
      <TierUpgradeScreen
        client={apiClient}
        onboardingComplete={(securityState?.onboardingMissing.length ?? 0) === 0}
        // ASD-STE100 (020): surface the shell snapshot so privilege-loss
        // detection compares against live state, and publish the refreshed
        // snapshot so staff-granted access renders without re-sign-in.
        current={tierSnapshot ?? null}
        onUpgraded={setTierSnapshot}
        guard={{ principal: resolvedTierPrincipal, currentRoute, navigate: setCurrentRoute }}
      />
    ) : effectiveRoute === COMMUNICANT_APPROVAL_ROUTE ? (
      <CommunicantApprovalScreen
        client={apiClient}
        mode="member"
        tierLabel={visibleTier ?? 'GUEST'}
        guard={{ principal: resolvedTierPrincipal, currentRoute, navigate: setCurrentRoute }}
        // ASD-STE100 (020, communicant): an approval upgrades the
        // authoritative tier server-side, so refresh the shell snapshot —
        // otherwise VERIFIED never surfaces and the re-guard keeps denying.
        onApproved={() => {
          void refreshShellTier(apiClient, setTierSnapshot, () => {
            setCurrentRoute(TIER_DENIAL_ROUTE);
          });
        }}
      />
    ) : effectiveRoute === SIGN_IN_ROUTE ? (
      <View testID="sign-in-route" style={styles.content}>
        <SignInScreen
          client={signInClient}
          onSuccess={handleAuthSuccess}
          onRotationRequired={() => setCurrentRoute(ROTATION_ROUTE)}
        />
      </View>
    ) : effectiveRoute === TIER_DENIAL_ROUTE ? (
      <AnnouncementsScreen announcements={[]} denied onRetry={handleTierDenialRetry} />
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
            <View testID="brand-header" style={styles.brandHeader}>
              <View style={styles.brandChip}>
                <Text style={styles.brandCross} accessibilityElementsHidden={true}>
                  +
                </Text>
              </View>
              <Text accessible={true} accessibilityRole="header" style={styles.wordmark}>
                DaChurchMan
              </Text>
              <StatusBar style="auto" />
            </View>
            <View style={styles.content}>{routeContent}</View>
            <View testID="bottom-tab-bar" style={styles.tabBar}>
              <Pressable
                testID="nav-status"
                style={styles.tab}
                onPress={() => setCurrentRoute(STATUS_ROUTE)}
                accessibilityRole="button"
                accessibilityLabel="Status"
              >
                <Text style={styles.tabText}>Status</Text>
              </Pressable>
              {canSeeContributionsTab && (
                <Pressable
                  testID="nav-contributions"
                  style={[styles.tab, styles.tabAccent]}
                  onPress={() => handleNavPress(CONTRIBUTIONS_ROUTE)}
                  accessibilityRole="button"
                  accessibilityLabel="Contributions"
                >
                  <Text style={[styles.tabText, styles.tabAccentText]}>Contributions</Text>
                </Pressable>
              )}
              <Pressable
                testID="nav-announcements"
                style={styles.tab}
                onPress={() => setCurrentRoute(ANNOUNCEMENTS_ROUTE)}
                accessibilityRole="button"
                accessibilityLabel="Announcements"
              >
                <Text style={styles.tabText}>Announcements</Text>
              </Pressable>
              <Pressable
                testID="nav-tier-upgrade"
                style={styles.tab}
                onPress={() => setCurrentRoute(TIER_UPGRADE_ROUTE)}
                accessibilityRole="button"
                accessibilityLabel="Upgrade"
              >
                <Text style={styles.tabText}>Upgrade</Text>
              </Pressable>
              <Pressable
                testID="nav-communicant-approval"
                style={styles.tab}
                onPress={() => setCurrentRoute(COMMUNICANT_APPROVAL_ROUTE)}
                accessibilityRole="button"
                accessibilityLabel="Approval"
              >
                <Text style={styles.tabText}>Approval</Text>
              </Pressable>
              <Pressable
                testID="nav-notifications"
                style={styles.tab}
                onPress={() => undefined}
                accessibilityRole="button"
                accessibilityLabel="Notifications"
              >
                <View style={styles.bellWrap}>
                  <BellIcon decorative testID="icon-bell" />
                  <View testID="notifications-dot" style={styles.dot} />
                </View>
                <Text style={styles.tabText}>Notifications</Text>
              </Pressable>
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
  brandHeader: {
    flexDirection: 'row',
    backgroundColor: colors.surface,
    alignItems: 'center',
    justifyContent: 'center',
    paddingVertical: spacing.control,
  },
  brandChip: {
    width: BRAND_CHIP_SIZE,
    height: BRAND_CHIP_SIZE,
    borderRadius: radius.pill,
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.navy,
    alignItems: 'center',
    justifyContent: 'center',
    marginRight: spacing.control,
  },
  brandCross: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.navy,
  },
  wordmark: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.navy,
  },
  content: {
    flex: 2,
    backgroundColor: colors.surface,
  },
  tabBar: {
    flexDirection: 'row',
    justifyContent: 'space-around',
    backgroundColor: colors.surface,
    borderTopWidth: 1,
    borderTopColor: colors.line,
    paddingVertical: spacing.control,
  },
  tab: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
    paddingHorizontal: spacing.control,
    borderRadius: radius.pill,
  },
  tabAccent: {
    backgroundColor: colors.accent,
  },
  tabText: {
    fontSize: typography.caption,
    color: colors.textSecondary,
  },
  tabAccentText: {
    color: colors.onPrimary,
  },
  bellWrap: {
    flexDirection: 'row',
    alignItems: 'flex-start',
  },
  dot: {
    width: spacing.control,
    height: spacing.control,
    borderRadius: radius.pill,
    backgroundColor: colors.accent,
  },
});
