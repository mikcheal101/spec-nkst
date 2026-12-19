// Onboarding model: paths, types, and defensive body readers
// (028-platform-stabilization T009: split out of OnboardingScreen.tsx).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { isApiErrorEnvelope } from '../../../api/types';
import {
  isRotationRequiredError,
  isSessionExpiredError,
  ROTATION_ROUTE,
  sessionPersistOf,
  type ApiClient,
} from '../../../api/client';
import { saveSession } from '../../../security/CredentialStore';

/** Photo payload type owned by the shared upload view; re-exported here so
 * hooks and validation read it from the api leaf instead of a view. */
export type { UploadedPhoto } from '../../../components/PhotoUpload';

/** P2 resume path: fetch the saved draft on mount (profile-contract P2). */
export const DRAFT_PATH = '/api/v1/members/me/profile/draft';

/** P1 save-draft path: persist a partial draft (profile-contract P1, PUT). */
export const SAVE_DRAFT_PATH = '/api/v1/members/me/profile/draft';

/** P4 submit path: idempotent submit moving the profile to pending_verification. */
export const SUBMIT_PATH = '/api/v1/members/me/profile/submit';

/** Shown when the rotation gate redirects without touching the network. */
export const ROTATION_REQUIRED_MESSAGE =
  'Password rotation is required before continuing. Complete rotation to proceed.';

export type BaptismStatus = 'baptized' | 'not_baptized';
export type CommunicantStatus = 'communicant' | 'not_communicant';

/** Injectable rotation-gated transport (T106): `ApiClient.request`. */
export type OnboardingRequest = Pick<ApiClient, 'request'>;

export interface OnboardingScreenProps {
  /**
   * Shell-owned rotation-gated client carrying P1/P2/P4 (auth header,
   * rotation gate, 401 intercept). Required (T165, FR-113): the screen mints
   * no per-mount default, so every request observes the same gated session.
   * The client's own callbacks still fire, and the props below additionally
   * receive any authoritative denial the screen observes (T144 forwarding).
   */
  client: OnboardingRequest;
  /**
   * Fired on the authoritative `401 UNAUTHENTICATED` denial (the request
   * itself still throws fail-closed and the screen shows the server
   * message). Fires for both the default and an injected client (T144).
   */
  onSessionExpired?: () => void;
  /**
   * Fired when the rotation gate redirects without a network call, or on an
   * authoritative `403 ROTATION_REQUIRED` denial. Fires for both the default
   * and an injected client (T144).
   */
  onRotationRequired?: (route: string) => void;
}

/** Gate callbacks the screen mirrors from props (T144). */
export interface GateDenialHooks {
  onSessionExpiredRef: { current: (() => void) | undefined };
  onRotationRequiredRef: { current: ((route: string) => void) | undefined };
}

/**
 * Persists the session when a success body carries a fresh token pair plus
 * its rotation gate (T106 plus T133/T134: `saveSession` v2 blob). P1/P2/P4
 * bodies carry no tokens, so this is a no-op there; persistence failures
 * never fail the save UI because the in-memory session in the gated client
 * still authorizes retries.
 */
export async function persistSessionIfPresent(body: unknown): Promise<void> {
  const persistable = sessionPersistOf(body);
  if (persistable === null) return;
  try {
    await saveSession(persistable);
  } catch {
    // Ephemeral keystore failure (e.g. locked store): keep the save UI green.
  }
}

/**
 * Forwards an authoritative gate denial to the screen props when the client
 * itself did not (T144): an injected client owns its callbacks, which may be
 * no-ops. Firing here is idempotent with a wired client (same route, same
 * expiry clear), so forwarding unconditionally on the denial is safe.
 */
export function forwardGateDenial(error: unknown, hooks: GateDenialHooks): void {
  if (isSessionExpiredError(error)) {
    hooks.onSessionExpiredRef.current?.();
  } else if (isRotationRequiredError(error)) {
    hooks.onRotationRequiredRef.current?.(ROTATION_ROUTE);
  }
}

/** Fresh client key per draft/submit intent; retries reuse the same key (FR-116). */
export function makeIdempotencyKey(): string {
  return `${Date.now().toString(36)}-${Math.floor(Math.random() * 1000000000).toString(36)}`;
}

/** Renders the server envelope verbatim so machine codes stay visible to the member. */
export function describeEnvelope(body: unknown): string {
  if (isApiErrorEnvelope(body)) {
    return `${body.error}: ${body.message}`;
  }
  return 'Request failed. Try again later.';
}
