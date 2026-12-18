// Shell public types (028-platform-stabilization T009: moved out of App.tsx).

import type { ApiClient, ApiFetcher } from '../api/client';
import type { VerificationGateStatus } from '../hooks/useVerificationStatus';
import type { TierPrincipal } from '../security/tierGuard';

export interface AppProps {
  /**
   * Verification status driving the T056 gate. Absent (`null`) fails closed
   * per verification-contract section 4.4 - restricted taps redirect to the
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
   * tests fire denials through it. The client is owned by the shell - its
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
   * Announcement-service origin for the `/api/v1/announcements*` member
   * reads, which api-service does not serve. Defaults to the derived origin
   * (`getAnnouncementsBaseUrl(apiBaseUrl, authBaseUrl)`); tests inject a stub
   * origin here instead of reaching the network.
   */
  announcementsBaseUrl?: string;
  /**
   * Tier principal driving the T064 tier re-guard (020, US1/US2). Absent
   * (`undefined`) fails closed to Guest-level access per `tierGuard`
   * (unknown tiers deny). Embedders pass the refreshed tier snapshot
   * principal once the authoritative `/me/tier` read resolves.
   */
  tierPrincipal?: TierPrincipal | null;
}
