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

import { errorCodeOf, retryAfterSecondsOf, type AuthSession, type CredentialState } from './types';

/** Navigation route for the forced-rotation screen. */
export const ROTATION_ROUTE = '/rotation';

/** A1 first-login operation (unauthenticated; `FirstLoginController`). */
export const FIRST_LOGIN_OPERATION_PATH = '/api/v1/auth/first-login';

/** A2 forced-rotation operation: allowed through on a limited session. */
export const ROTATION_OPERATION_PATH = '/api/v1/auth/first-login/change-password';

/** Rotation-status read: allowed through on a limited session. */
export const ROTATION_STATUS_PATH = '/api/v1/auth/onboarding/status';

/** Paths reachable while the session is rotation-gated (A2 + status read). */
export const LIMITED_SESSION_ALLOWLIST: readonly string[] = [
  ROTATION_OPERATION_PATH,
  ROTATION_STATUS_PATH,
];

/** Request init accepted by the injectable fetcher (no network in tests). */
export interface ApiRequestInit {
  method?: string;
  headers?: Record<string, string>;
  /** JSON payloads send a string; the P3 photo upload sends multipart `FormData`. */
  body?: string | FormData;
}

/** Minimal response shape produced by the injectable fetcher. */
export interface ApiFetcherResponse {
  status: number;
  /** Raw response headers (names preserved as sent); used for `Retry-After`. */
  headers?: Record<string, string>;
  body: unknown;
}

/** Injectable transport; `(url, init) => response`. */
export type ApiFetcher = (url: string, init?: ApiRequestInit) => Promise<ApiFetcherResponse>;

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
  fetcher: ApiFetcher;
  onRotationRequired: (route: string) => void;
  /**
   * Session-expiry callback (T092, verification-contract 4.4
   * `401 UNAUTHENTICATED`). The App shell wires this to
   * `useSignOut.handleSessionExpiry` plus the `sessionExpired` render state,
   * which clears stored credentials and shows the sign-in branch with no
   * restricted data. Optional so rotation-only callers keep working.
   */
  onSessionExpired?: () => void;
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

function isCredentialState(value: unknown): value is CredentialState {
  return value === 'TEMPORARY' || value === 'ACTIVE' || value === 'EXPIRED';
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

/**
 * Extracts a persistable session (token pair plus rotation gate) from an
 * auth-success body (T133/T134): any 2xx response body whose body carries
 * non-empty `accessToken`/`refreshToken` strings (A1/A2/A3 shapes). Returns
 * null otherwise — notably for every P1–P4 draft/profile/photo body, which
 * carries no tokens and must not touch the keystore. Callers persist the
 * result via `CredentialStore.saveSession`, which drops every non-session
 * field (never stores passwords).
 *
 * Gate fail-closed defaults (T134): an absent/non-boolean
 * `rotationRequired` restores as `true` (LIMITED) and an absent/invalid
 * `credentialState` restores as `'TEMPORARY'`, so a partial body can never
 * escalate a session client-side; the server corrects drift with
 * authoritative `403 ROTATION_REQUIRED`.
 */
export function sessionPersistOf(value: unknown): {
  accessToken: string;
  refreshToken: string;
  rotationRequired: boolean;
  credentialState: CredentialState;
} | null {
  if (!isRecord(value)) return null;
  const tokens = sessionTokensOf(value);
  if (tokens === null) return null;
  // T186 invariant: a non-ACTIVE credentialState always pairs with
  // `rotationRequired: true`, so a partial/mismatched auth body can never
  // persist as full access.
  const credentialState = isCredentialState(value.credentialState) ? value.credentialState : 'TEMPORARY';
  return {
    ...tokens,
    rotationRequired:
      credentialState === 'ACTIVE'
        ? (typeof value.rotationRequired === 'boolean' ? value.rotationRequired : true)
        : true,
    credentialState,
  };
}

/**
 * Extracts a persistable token pair from an auth-success body (T106): any
 * 2xx response whose body carries non-empty `accessToken`/`refreshToken`
 * strings (A1/A2/A3 shapes). Returns null otherwise — notably for every P1–P4
 * draft/profile/photo body, which carries no tokens and must not touch the
 * keystore. Callers persist the pair via `CredentialStore.saveSession`, which
 * drops every non-token field (never stores passwords).
 */
export function sessionTokensOf(value: unknown): { accessToken: string; refreshToken: string } | null {
  if (!isRecord(value)) return null;
  const { accessToken, refreshToken } = value;
  if (typeof accessToken !== 'string' || accessToken.length === 0) return null;
  if (typeof refreshToken !== 'string' || refreshToken.length === 0) return null;
  return { accessToken, refreshToken };
}

interface GlobalFetchResponse {
  readonly status: number;
  readonly headers?: unknown;
  json(): Promise<unknown>;
}

type GlobalFetchFn = (
  input: string,
  init?: { method?: string; headers?: Record<string, string>; body?: string | FormData },
) => Promise<GlobalFetchResponse>;

function headersOf(value: unknown): Record<string, string> | undefined {
  if (typeof value !== 'object' || value === null) return undefined;
  const out: Record<string, string> = {};
  const candidate = value as { forEach?: unknown } & Record<string, unknown>;
  if (typeof candidate.forEach === 'function') {
    (candidate.forEach as (callback: (itemValue: unknown, key: unknown) => void) => void)(
      (itemValue, key) => {
        if (typeof key === 'string' && typeof itemValue === 'string') {
          out[key] = itemValue;
        }
      },
    );
    return out;
  }
  for (const [key, itemValue] of Object.entries(candidate)) {
    if (typeof itemValue === 'string') {
      out[key] = itemValue;
    }
  }
  return out;
}

/**
 * Default transport adapting the platform `fetch` to the `ApiFetcher` shape
 * (T106): resolves `{ status, headers, body }` with the body JSON-parsed
 * (unparseable bodies become `{}`), and rejects with `Network unavailable`
 * when no `fetch` transport exists. Lets rotation-gated screens
 * (`OnboardingScreen`, `PhotoUpload`) route P1–P4/P3 through `ApiClient`
 * without each screen reimplementing auth headers or the 401 intercept.
 */
export function createGlobalFetcher(): ApiFetcher {
  return async (url: string, init?: ApiRequestInit): Promise<ApiFetcherResponse> => {
    const slot = globalThis as unknown as { fetch?: GlobalFetchFn };
    if (typeof slot.fetch !== 'function') {
      return Promise.reject(new Error('Network unavailable.'));
    }
    const response = await slot.fetch(url, {
      method: init?.method,
      headers: init?.headers,
      body: init?.body,
    });
    let body: unknown = {};
    try {
      body = await response.json();
    } catch {
      body = {};
    }
    return { status: response.status, headers: headersOf(response.headers), body };
  };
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
  if (typeof response.body !== 'object' || response.body === null) return response.body;
  const record = response.body as Record<string, unknown>;
  if (typeof record.retryAfterSeconds === 'number') return response.body;
  let wait = retryAfterSecondsOf(record);
  const headers = response.headers;
  if (headers !== undefined) {
    for (const [name, value] of Object.entries(headers)) {
      if (name.toLowerCase() !== 'retry-after') continue;
      const parsed = Number.parseInt(value, 10);
      if (Number.isFinite(parsed) && parsed > 0) {
        wait = parsed;
        break;
      }
    }
  }
  if (wait === undefined) return response.body;
  return { ...record, retryAfterSeconds: wait };
}

function isAllowedWhileLimited(path: string): boolean {
  const pathname = path.split('?')[0];
  return LIMITED_SESSION_ALLOWLIST.includes(pathname);
}

/**
 * True iff the request targets the auth service (`/api/v1/auth/*`:
 * first-login, sign-in, rotation, sign-out revocation). The shell routes
 * these to the auth origin (`:81`) instead of the api-service origin
 * (`:82`); every other path stays on the API origin.
 */
function isAuthPath(path: string): boolean {
  const pathname = path.split('?')[0]?.split('#')[0] ?? path;
  return pathname === '/api/v1/auth' || pathname.startsWith('/api/v1/auth/');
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
  private readonly fetcher: ApiFetcher;
  private readonly onRotationRequired: (route: string) => void;
  private readonly onSessionExpired: (() => void) | undefined;
  private session: AuthSession | null = null;

  constructor(options: ApiClientOptions) {
    this.baseUrl = options.baseUrl;
    this.authBaseUrl = options.authBaseUrl ?? options.baseUrl;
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

    const headers: Record<string, string> = { ...(options.headers ?? {}) };
    if (this.session !== null && headers['Authorization'] === undefined) {
      headers['Authorization'] = `Bearer ${this.session.accessToken}`;
    }
    const origin = isAuthPath(path) ? this.authBaseUrl : this.baseUrl;
    const response = await this.fetcher(`${origin}${path}`, {
      method: options.method ?? 'GET',
      headers,
      body: options.body,
    });

    if (isRotationRequiredError(response.body)) {
      this.onRotationRequired(ROTATION_ROUTE);
      throw response.body;
    }
    if (isSessionExpiredError(response.body)) {
      this.onSessionExpired?.();
      throw response.body;
    }
    if (response.status < 200 || response.status >= 300) {
      throw withRateLimitWait(response);
    }
    this.syncGateFromBody(path, response.body);
    return response.body as T;
  }

  /**
   * T187 auth-only gate sync: only auth-operation responses (first-login,
   * rotation, rotation-status) may move the gate. Draft/profile/photo (P1–P4)
   * 2xx bodies — which carry no gate authority — are ignored, so a stray
   * `rotationRequired` field on a non-auth body can neither clear nor set the
   * gate. T186 invariant is enforced on the applied pair: a non-ACTIVE
   * `credentialState` always pairs with `rotationRequired: true`.
   */
  private syncGateFromBody(path: string, body: unknown): void {
    if (this.session === null) return;
    const pathname = path.split('?')[0]?.split('#')[0];
    if (
      pathname !== FIRST_LOGIN_OPERATION_PATH &&
      pathname !== ROTATION_OPERATION_PATH &&
      pathname !== ROTATION_STATUS_PATH
    ) {
      return;
    }
    if (typeof body !== 'object' || body === null) return;
    const record = body as Record<string, unknown>;
    const nextCredentialState = isCredentialState(record.credentialState)
      ? record.credentialState
      : this.session.credentialState;
    const nextRotationRequired =
      typeof record.rotationRequired === 'boolean'
        ? record.rotationRequired
        : this.session.rotationRequired;
    this.session = {
      ...this.session,
      rotationRequired: nextCredentialState === 'ACTIVE' ? nextRotationRequired : true,
      credentialState: nextCredentialState,
    };
  }
}
