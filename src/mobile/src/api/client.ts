// Mobile API client rotation gate for feature 019 (member mobile onboarding).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.
//
// Contract authority: `specs/019-member-mobile-onboarding/contracts/auth-contract.md`
//   - Section 2.1: every error uses the server `{ status, error, code, message,
//     path, correlationId, details }` envelope (`error` is the HTTP reason
//     phrase, `code` is the stable machine code, `correlationId` traces the
//     request, `details` carries `violations` / `retryAfterSeconds`). Legacy
//     `{ status, error: <CODE>, message, requestId }` bodies are tolerated by
//     the matcher below, with the server `code` slot winning.
//   - Section 2.3: a member who has not completed rotation holds a LIMITED session that
//     reaches only the rotation operation (A2) and the rotation-status read; any other
//     authenticated call receives authoritative `403 ROTATION_REQUIRED`. Refresh never
//     clears the gate.
//   - Sections 3.3/4.3: A1 success returns `rotationRequired: true` plus
//     `credentialState: TEMPORARY`; A2 success returns `rotationRequired: false` plus
//     `credentialState: ACTIVE` and closes the gate.
// Research R-01 describes the same two-layer gate, but the contract code table is
// authoritative: stale `011` B1 names are historical only and must NOT trigger the
// rotation redirect (contracts win over research).

import { errorCodeOf, retryAfterSecondsOf, type AuthSession } from './types';
import { isCredentialState } from './session';
import { originForPath, pathnameOf } from './originRouting';

// Re-exported for existing call sites (kept stable while the parsing lives in
// session.ts to stay inside the 200-line logic ceiling).
export { sessionPersistOf, sessionTokensOf } from './session';

/** Navigation route for the forced-rotation screen. */
export const ROTATION_ROUTE = '/rotation';

/** A1 first-login operation (unauthenticated; `FirstLoginController`). */
export const FIRST_LOGIN_OPERATION_PATH = '/api/v1/auth/first-login';

/** A2 forced-rotation operation: allowed through on a limited session. */
export const ROTATION_OPERATION_PATH = '/api/v1/auth/first-login/change-password';

/** Rotation-status read: allowed through on a limited session. */
export const ROTATION_STATUS_PATH = '/api/v1/auth/onboarding/status';

/** Paths reachable while the session is rotation-gated (A2 + status read). */
const LIMITED_SESSION_ALLOWLIST: readonly string[] = [
  ROTATION_OPERATION_PATH,
  ROTATION_STATUS_PATH,
];

// Re-exported transport types keep every existing import site stable while
// the adapter lives in globalFetcher.ts.
export type { ApiFetcher, ApiFetcherResponse, ApiRequestInit } from './globalFetcher';
export { createGlobalFetcher } from './globalFetcher';

import type { ApiFetcher, ApiFetcherResponse } from './globalFetcher';

/** Per-request options. */
export interface ApiRequestOptions {
  method?: string;
  headers?: Record<string, string>;
  /** JSON payloads send a string; the P3 photo upload sends multipart `FormData`. */
  body?: string | FormData;
}

/** Constructor dependencies for `ApiClient`. */
export interface ApiClientOptions {
  baseUrl: string;
  /**
   * Origin for the `/api/v1/auth/*` paths (first-login, sign-in, rotation,
   * sign-out revocation), which live on the auth service (`:81`), not the
   * api-service (`:82`). Defaults to `baseUrl` (single-gateway behavior);
   * the App shell injects the derived auth origin (`getAuthBaseUrl()`) so
   * the sign-in path reaches the auth service in dev/E2E instead of 401ing
   * on api-service itself (mobile-matrix §10.3, corr `00a89748-…`).
   */
  authBaseUrl?: string;
  /**
   * Origin for the `/api/v1/announcements*` member reads, which live on the
   * announcement service in the local/E2E stack. Defaults to `baseUrl`
   * (single-gateway behavior); the App shell injects the resolved origin
   * (`getAnnouncementsBaseUrl()`).
   */
  announcementsBaseUrl?: string;
  fetcher: ApiFetcher;
  onRotationRequired: (route: string) => void;
  /**
   * Session-expiry callback (T092, verification-contract 4.4
   * `401 UNAUTHENTICATED`). The App shell wires this to
   * `useSignOut.handleSessionExpiry` plus the `sessionExpired` render state,
   * which clears stored credentials and shows the sign-in branch with no
   * restricted data. The callback receives the access token that sent the
   * failed request (M2), so a late 401 can never revoke a newer session.
   * Optional so rotation-only callers keep working.
   */
  onSessionExpired?: (sentAccessToken: string | null) => void;
}

/**
 * Matches ONLY the exact denial: numeric `status` 403 plus the machine code
 * `ROTATION_REQUIRED` read from the server `code` slot (legacy bodies
 * carrying the code in `error` are tolerated). Other 403 codes (e.g.
 * `STATUS_GATED`), other statuses carrying the same code (e.g. 401),
 * near-miss codes (e.g. `ROTATION_NOT_REQUIRED`), and historical `011` B1
 * names all return false. Either tracing slot (`correlationId`/`requestId`)
 * satisfies envelope recognition; the match itself never depends on it.
 */
export function isRotationRequiredError(value: unknown): boolean {
  if (typeof value !== 'object' || value === null) return false;
  const record = value as Record<string, unknown>;
  return record.status === 403 && errorCodeOf(record) === 'ROTATION_REQUIRED';
}

/**
 * Matches ONLY the exact authoritative session-expiry denial: numeric
 * `status` 401 plus the machine code `UNAUTHENTICATED` read from the server
 * `code` slot (legacy bodies carrying the code in `error` are tolerated).
 * Other 401 codes (e.g. `INVALID_CREDENTIALS`), other statuses carrying the
 * same code (e.g. 403), and near-miss codes all return false. Either tracing
 * slot (`correlationId`/`requestId`) satisfies envelope recognition; the
 * match itself never depends on it.
 */
export function isSessionExpiredError(value: unknown): boolean {
  if (typeof value !== 'object' || value === null) return false;
  const record = value as Record<string, unknown>;
  return record.status === 401 && errorCodeOf(record) === 'UNAUTHENTICATED';
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

/**
 * Copies 429 wait guidance onto the thrown denial so rate-limit messages can
 * render it. Precedence: the `Retry-After` response header (server
 * `GlobalExceptionHandler` mirrors `details.retryAfterSeconds` there), then
 * `details.retryAfterSeconds`, then a top-level `retryAfterSeconds` already
 * present on the body. Non-record bodies and non-429 statuses pass through
 * untouched; an explicitly present top-level value is never overwritten.
 */
function withRateLimitWait(response: ApiFetcherResponse): unknown {
  if (response.status !== 429) return response.body;
  if (!isRecord(response.body)) return response.body;
  if (typeof response.body.retryAfterSeconds === 'number') return response.body;
  const wait = retryAfterFromHeaders(response.headers) ?? retryAfterSecondsOf(response.body);
  if (wait === undefined) return response.body;
  return { ...response.body, retryAfterSeconds: wait };
}

/** Positive integer `Retry-After` header value, or undefined. */
function retryAfterFromHeaders(headers: Record<string, string> | undefined): number | undefined {
  if (headers === undefined) return undefined;
  for (const [name, value] of Object.entries(headers)) {
    if (name.toLowerCase() !== 'retry-after') continue;
    const parsed = Number.parseInt(value, 10);
    if (Number.isFinite(parsed) && parsed > 0) return parsed;
  }
  return undefined;
}

function isAllowedWhileLimited(path: string): boolean {
  const pathname = path.split('?')[0];
  return LIMITED_SESSION_ALLOWLIST.includes(pathname);
}

/** Paths whose response bodies may move the rotation gate (T187). */
const GATE_SYNC_PATHS: readonly string[] = [
  FIRST_LOGIN_OPERATION_PATH,
  ROTATION_OPERATION_PATH,
  ROTATION_STATUS_PATH,
];

function isSuccessStatus(status: number): boolean {
  return status >= 200 && status < 300;
}

/**
 * Rotation-gated API client. Two layers (contract 2.3):
 * client-side — a limited session redirects non-rotation requests to the
 * rotation route with zero network calls, while A2 and the rotation-status read
 * pass through; server-side — an authoritative `403 ROTATION_REQUIRED` denial
 * redirects exactly once with no retry.
 * Plus the T092 session-expiry intercept (verification-contract 4.4): an
 * authoritative `401 UNAUTHENTICATED` denial fires `onSessionExpired` exactly
 * once with no retry and is thrown fail-closed (no restricted data ever
 * resolves from a denied request).
 */
export class ApiClient {
  private readonly baseUrl: string;
  private readonly authBaseUrl: string;
  private readonly announcementsBaseUrl: string;
  private readonly fetcher: ApiFetcher;
  private readonly onRotationRequired: (route: string) => void;
  private readonly onSessionExpired: ((sentAccessToken: string | null) => void) | undefined;
  private session: AuthSession | null = null;

  constructor(options: ApiClientOptions) {
    this.baseUrl = options.baseUrl;
    this.authBaseUrl = options.authBaseUrl ?? options.baseUrl;
    this.announcementsBaseUrl = options.announcementsBaseUrl ?? options.baseUrl;
    this.fetcher = options.fetcher;
    this.onRotationRequired = options.onRotationRequired;
    this.onSessionExpired = options.onSessionExpired;
  }

  /** Stores the current session (limited after A1, full after A2/A3). */
  setSession(session: AuthSession): void {
    this.session = { ...session };
  }

  /**
   * Clears the in-memory session (T163, FR-006): the client becomes
   * unauthenticated (no `Authorization` header, `requiresRotation()` false).
   * Called by the App shell on session expiry and explicit sign-out via the
   * `useSignOut` `onCleared` hook so a stale LIMITED session can never block
   * a later A1 first-login (the A1 path is outside the LIMITED allow-list).
   * Keystore clearing stays in `useSignOut`/`CredentialStore.clearSession` —
   * this method touches memory only and never throws.
   */
  clearSession(): void {
    this.session = null;
  }

  /** True while the session is rotation-gated (limited session). */
  requiresRotation(): boolean {
    return this.session?.rotationRequired ?? false;
  }

  /**
   * Performs one request. While limited, non-rotation paths redirect to
   * `ROTATION_ROUTE` without touching the network and resolve `undefined`.
   * An authoritative `403 ROTATION_REQUIRED` denial redirects (exactly one call,
   * no retry) and is thrown; an authoritative `401 UNAUTHENTICATED` denial
   * fires `onSessionExpired` (exactly one call, no retry) and is thrown
   * fail-closed with no restricted data; other errors are thrown without
   * redirecting. Successful bodies carrying `rotationRequired`/`credentialState`
   * update the gate, so A2 success clears it.
   */
  async request<T = unknown>(path: string, options: ApiRequestOptions = {}): Promise<T> {
    if (this.requiresRotation() && !isAllowedWhileLimited(path)) {
      this.onRotationRequired(ROTATION_ROUTE);
      return undefined as T;
    }

    const origin = originForPath(path, {
      baseUrl: this.baseUrl,
      authBaseUrl: this.authBaseUrl,
      announcementsBaseUrl: this.announcementsBaseUrl,
    });
    // M2: remember which session sent this request. A 401 that resolves after
    // re-auth must not expire the session that replaced it.
    const sentAccessToken = this.session?.accessToken ?? null;
    const response = await this.fetcher(`${origin}${path}`, {
      method: options.method ?? 'GET',
      headers: this.requestHeaders(options),
      body: options.body,
    });

    this.throwForDenial(response.body, sentAccessToken);
    if (!isSuccessStatus(response.status)) throw withRateLimitWait(response);
    this.syncGateFromBody(path, response.body);
    return response.body as T;
  }

  /** Copies caller headers and adds the bearer token when none is set. */
  private requestHeaders(options: ApiRequestOptions): Record<string, string> {
    const headers: Record<string, string> = { ...(options.headers ?? {}) };
    if (this.session !== null && headers['Authorization'] === undefined) {
      headers['Authorization'] = `Bearer ${this.session.accessToken}`;
    }
    return headers;
  }

  /** Fires the gate callbacks for an authoritative denial, then throws it. */
  private throwForDenial(body: unknown, sentAccessToken: string | null): void {
    if (isRotationRequiredError(body)) {
      // Odin round 5: only the session that sent the request may be bounced
      // to rotation. A late 403 from a replaced or cleared session is silent
      // (the same correlation the 401 path below applies).
      if ((this.session?.accessToken ?? null) === sentAccessToken) {
        this.onRotationRequired(ROTATION_ROUTE);
      }
      throw body;
    }
    if (isSessionExpiredError(body)) {
      // M2: only the session that sent the request may be expired. When a
      // newer session is already installed, the late 401 is stale and silent.
      if ((this.session?.accessToken ?? null) === sentAccessToken) {
        this.onSessionExpired?.(sentAccessToken);
      }
      throw body;
    }
  }

  /**
   * T187 auth-only gate sync: only auth-operation responses (first-login,
   * rotation, rotation-status) may move the gate. Draft/profile/photo (P1-P4)
   * 2xx bodies - which carry no gate authority - are ignored, so a stray
   * `rotationRequired` field on a non-auth body can neither clear nor set the
   * gate. T186 invariant is enforced on the applied pair: a non-ACTIVE
   * `credentialState` always pairs with `rotationRequired: true`.
   */
  private syncGateFromBody(path: string, body: unknown): void {
    if (this.session === null) return;
    if (!GATE_SYNC_PATHS.includes(pathnameOf(path))) return;
    if (!isRecord(body)) return;
    this.session = { ...this.session, ...gatePairOf(this.session, body) };
  }
}

/** Next gate pair, keeping the T186 invariant (non-ACTIVE is always limited). */
function gatePairOf(
  session: AuthSession,
  body: Record<string, unknown>,
): { rotationRequired: boolean; credentialState: AuthSession['credentialState'] } {
  const credentialState = isCredentialState(body.credentialState)
    ? body.credentialState
    : session.credentialState;
  const rotationRequired =
    typeof body.rotationRequired === 'boolean'
      ? body.rotationRequired
      : session.rotationRequired;
  return {
    credentialState,
    rotationRequired: credentialState === 'ACTIVE' ? rotationRequired : true,
  };
}
