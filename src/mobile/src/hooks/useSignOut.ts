/**
 * T035 useSignOut — sign-out and session-expiry hook (FR-010/FR-011, US1).
 * T082: both callbacks also revoke server-side via
 * `POST /api/v1/auth/sign-out` (SignOutRequest `{ accessToken, refreshToken }`)
 * so the server refresh token does not survive a local-only clear. The
 * server call is best-effort: the idempotent local clear via
 * `CredentialStore.clearSession` (T015) always runs in a `finally`, even when
 * the network fails or no session is stored. With no stored session there is
 * nothing to revoke, so the server call is skipped and only the local clear
 * runs. Neither callback throws for network or missing-session reasons.
 *
 * T143 transport: revocation routes through the injectable `ApiClient`
 * fetcher plus the auth origin (`authBaseUrl`, else `baseUrl`, else the
 * derived `getAuthBaseUrl()`). Defaults to platform `fetch`. The call is deliberately unauthenticated
 * best-effort — the tokens travel in the request body (per `SignOutRequest`,
 * so no `Authorization` header is attached) and no 401 intercept runs (the
 * local clear is authoritative for the device). This is a documented
 * exception to gated transport, not a gate bypass: sign-out never resolves
 * restricted data.
 */

import { useCallback, useRef, useState } from 'react';

import type { ApiFetcher } from '../api/client';
import { getApiBaseUrl } from '../api/config';
import { clearSession, readSession } from '../security/CredentialStore';

/** Server sign-out path (`AuthController` `/api/v1/auth` + `/sign-out`). */
export const SIGN_OUT_PATH = '/api/v1/auth/sign-out';

export interface UseSignOutOptions {
  /**
   * Base URL prefixing the sign-out path (T143). Defaults to the shared API
   * origin (`getApiBaseUrl()`); tests inject a stub origin.
   */
  baseUrl?: string;
  /**
   * Auth-service origin prefixing the sign-out path (`/api/v1/auth/*` lives
   * on `:81`, not the api-service `:82`). Defaults to `baseUrl` (or the
   * derived auth origin when the shell passes it); keeping this separate
   * stops revocation from 401ing on api-service itself in dev/E2E
   * (mobile-matrix §10.3, corr `00a89748-…`).
   */
  authBaseUrl?: string;
  /**
   * Injectable transport (T143): the same `(url, init) => response` shape the
   * `ApiClient` uses, so revocation runs through the injected fetcher.
   * Defaults to platform `fetch` adapted inline.
   */
  fetcher?: ApiFetcher;
  /**
   * In-memory session hook (T163, FR-006): invoked after the keystore clear
   * on BOTH explicit sign-out and session expiry so the App shell can drop
   * the shared (and fresh sign-in) `ApiClient` sessions. Keystore clearing
   * stays here in the hook; client clearing stays with the shell-owned
   * clients. Never throws for the shell wiring (`ApiClient.clearSession` is
   * synchronous memory-only); a throwing hook would surface from the
   * sign-out/expiry callbacks, so keep implementations total.
   */
  onCleared?: () => void;
}

export interface UseSignOutResult {
  /**
   * Clears the stored and in-memory session. Resolves true when the keystore
   * was cleared; false when every clear attempt failed, so the caller must
   * not navigate as if the sign-out happened (the old session still owns
   * the device).
   */
  readonly signOut: () => Promise<boolean>;
  /**
   * M2: `sentAccessToken` is the access token that sent the request whose
   * 401 requested expiry (passed by `ApiClient`). A callback carrying an
   * older token than the stored session is stale and changes nothing.
   */
  readonly handleSessionExpiry: (sentAccessToken?: string | null) => Promise<void>;
  /**
   * T163: clears the expired render state after a fresh successful
   * authentication (A1/A2 via `handleAuthSuccess`) without touching the
   * keystore or the in-memory clients — the new session already hydrated
   * both. Without this, the expiry branch would keep precedence over the
   * rotation/onboarding routes after the member signs in again.
   */
  readonly clearExpiry: () => void;
  /**
   * T092 session-expired render state (verification-contract 4.4
   * `401 UNAUTHENTICATED`). `handleSessionExpiry` sets it `true` so the App
   * shell can pass it to `StatusScreen sessionExpired`, which requires
   * sign-in again and exposes no restricted data. Explicit `signOut` resets
   * it to `false` only when the keystore clear succeeds; a failed clear keeps
   * the expired session (and this expiry state) in place. The `ApiClient
   * onSessionExpired` callback is the prod trigger: wire it to
   * `handleSessionExpiry` in the App shell.
   */
  readonly sessionExpired: boolean;
}

interface FetchResponseShape {
  readonly ok: boolean;
  readonly status: number;
  json(): Promise<unknown>;
}

type FetchFn = (
  input: string,
  init?: { method?: string; headers?: Record<string, string>; body?: string },
) => Promise<FetchResponseShape>;

/**
 * Upper bound on the best-effort server revoke (Odin round 8). A transport
 * that never settles must not latch the caller's in-flight guard forever:
 * the local clear is authoritative and runs once this deadline passes.
 */
const REVOKE_TIMEOUT_MS = 5_000;

/**
 * Races the revoke against {@link REVOKE_TIMEOUT_MS}. Resolves undefined at
 * the deadline even when the request never settles; a late rejection is
 * swallowed so it can never surface as an unhandled rejection.
 */
function boundedRevoke(work: Promise<unknown>): Promise<unknown> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const deadline = new Promise<undefined>((resolve) => {
    timer = setTimeout(() => resolve(undefined), REVOKE_TIMEOUT_MS);
  });
  return Promise.race([work.catch(() => undefined), deadline]).finally(() => {
    if (timer !== undefined) clearTimeout(timer);
  });
}

/**
 * Best-effort server revocation. Never throws: a missing fetch transport, a
 * network failure, or a non-2xx denial all resolve silently — the local
 * clear in the caller `finally` is authoritative for the device.
 */
async function revokeServerSession(
  accessToken: string,
  refreshToken: string,
  options: Required<Pick<UseSignOutOptions, 'baseUrl'>> & Pick<UseSignOutOptions, 'fetcher'>,
): Promise<void> {
  const url = `${options.baseUrl}${SIGN_OUT_PATH}`;
  const init = {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ accessToken, refreshToken }),
  };
  try {
    if (options.fetcher !== undefined) {
      await boundedRevoke(options.fetcher(url, init));
      return;
    }
    const slot = globalThis as unknown as { fetch?: FetchFn };
    if (typeof slot.fetch !== 'function') {
      return;
    }
    await boundedRevoke(slot.fetch(url, init));
  } catch {
    // Best-effort only: the device may be offline and the server token may
    // already be expired or rotated. Local clear still runs in the caller.
  }
}

/**
 * One clear cycle: optional staleness check, revoke-then-clear shared by
 * explicit sign-out and session expiry. The keystore clear retries once and
 * `onCleared` runs only after it succeeds: a locked/failing store must never
 * be reported as a cleared session (the keystore would re-apply it on the
 * next launch), and both callbacks still resolve instead of rejecting. A
 * throwing `read` likewise falls through to the clear (revocation itself is
 * already best-effort and never throws). Resolves false when the caller's
 * staleness check says a newer session owns the store, or when the keystore
 * could not be cleared.
 */
interface ClearOptions {
  baseUrl: string;
  fetcher?: UseSignOutOptions['fetcher'];
  onCleared?: () => void;
  /** Checked just before the local clear: a stale callback must not wipe a newer session. */
  isStale?: () => Promise<boolean>;
  /**
   * Checked after the local clear (Odin round 8): the clear awaits the
   * keystore, and auth success can clear the expiry state and save a new
   * session inside that window. The newer session owns the store then, so
   * the old callback must neither fire `onCleared` nor restore the expiry
   * shell. Stored mutations are serialized, so that save survives the clear.
   */
  hasNewerSession?: () => Promise<boolean>;
}

/** Stored access token for the staleness check; a locked store reports null. */
async function storedAccessToken(): Promise<string | null> {
  try {
    return (await readSession())?.accessToken ?? null;
  } catch {
    return null;
  }
}

/** Runs an optional async guard; absent means "not stale". */
async function staleBy(check: (() => Promise<boolean>) | undefined): Promise<boolean> {
  return check !== undefined && (await check());
}

async function signOutAndClear(resolved: ClearOptions): Promise<boolean> {
  let session: Awaited<ReturnType<typeof readSession>> = null;
  try {
    session = await readSession();
  } catch {
    session = null;
  }
  // M2: check before revoking as well: a stale callback must never spend the
  // newer session's tokens on the server, even though the clear is skipped.
  if (await staleBy(resolved.isStale)) return false;
  if (session !== null) {
    await revokeServerSession(session.accessToken, session.refreshToken, resolved);
  }
  if (await staleBy(resolved.isStale)) return false;
  if (!(await clearStoredSession())) return false;
  if (await staleBy(resolved.hasNewerSession)) return false;
  resolved.onCleared?.();
  return true;
}

/**
 * Clears the keystore with one retry for a transient locked store. Resolves
 * false when the session may still be stored, so the caller keeps the
 * in-memory session and never pretends the sign-out completed.
 */
async function clearStoredSession(): Promise<boolean> {
  for (let attempt = 0; attempt < 2; attempt += 1) {
    try {
      await clearSession();
      return true;
    } catch {
      // Locked/failing keystore: retry once, then report the failure.
    }
  }
  return false;
}

export function useSignOut(options: UseSignOutOptions = {}): UseSignOutResult {
  const baseUrl = options.baseUrl ?? getApiBaseUrl();
  const authBaseUrl = options.authBaseUrl ?? baseUrl;
  const fetcherRef = useRef(options.fetcher);
  fetcherRef.current = options.fetcher;
  const onClearedRef = useRef(options.onCleared);
  onClearedRef.current = options.onCleared;
  const [sessionExpired, setSessionExpired] = useState(false);
  // M2: serializes auth transitions. Every sign-out, expiry reset, and auth
  // success advances it, so an expiry callback that started earlier can tell
  // its session is gone and must not clear the newer one.
  const authEpochRef = useRef(0);

  const signOut = useCallback(async (): Promise<boolean> => {
    authEpochRef.current += 1;
    const cleared = await signOutAndClear({ baseUrl: authBaseUrl, fetcher: fetcherRef.current, onCleared: onClearedRef.current });
    // Odin round 6: a failed clear leaves the expired session in memory and
    // in the keystore. Dropping the expiry state here would swap the expiry
    // shell for the main shell, so keep it until a clear actually succeeds.
    if (cleared) setSessionExpired(false);
    return cleared;
  }, [authBaseUrl]);

  const handleSessionExpiry = useCallback(async (sentAccessToken?: string | null): Promise<void> => {
    const epoch = authEpochRef.current;
    const token = await storedAccessToken();
    // M2: a 401 that starts after re-auth captures the NEW epoch and token,
    // so the epoch alone cannot prove it is current. The token that sent the
    // failed request can: when the store already holds another session, the
    // late 401 is stale and must not revoke or clear it.
    // A null sent token is no correlation at all (the request was
    // session-less): it can never prove the stored session expired, so it
    // never clears one either.
    if (token !== null && sentAccessToken !== token) return;
    const cleared = await signOutAndClear({
      baseUrl: authBaseUrl,
      fetcher: fetcherRef.current,
      onCleared: onClearedRef.current,
      isStale: async () => authEpochRef.current !== epoch || (await storedAccessToken()) !== token,
      // Post-clear: an empty store is the expected end state, so only a
      // changed epoch or a re-appeared session marks a newer owner.
      hasNewerSession: async () =>
        authEpochRef.current !== epoch || (await storedAccessToken()) !== null,
    });
    if (cleared) setSessionExpired(true);
  }, [authBaseUrl]);

  const clearExpiry = useCallback((): void => {
    authEpochRef.current += 1;
    setSessionExpired(false);
  }, []);

  return { signOut, handleSessionExpiry, clearExpiry, sessionExpired };
}
