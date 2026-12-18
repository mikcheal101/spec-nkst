// API origin config for feature 019 (member mobile onboarding, T164, FR-010).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.
//
// The shell-owned `ApiClient` and the `useSignOut` server revocation share
// this origin instead of a hard-coded `baseUrl: ''`, so sign-out revocation
// (`POST /api/v1/auth/sign-out`) reaches the real backend in builds while
// tests keep injecting a stub origin (via the `App` `apiBaseUrl` prop or the
// `useSignOut` `baseUrl` option). Resolution order: the Expo public env var
// first (`EXPO_PUBLIC_API_BASE_URL`, inlined by the Expo/Metro bundler), then
// the empty relative-URL default (same-device / proxied fetch). A trailing
// slash is stripped so `${baseUrl}${path}` never doubles it. Reads `process`
// defensively: the value is a plain string under Jest and Hermes, and absent
// (empty) when no env is configured — never throws.
export function getApiBaseUrl(): string {
  const slot = globalThis as unknown as {
    process?: { env?: Record<string, string | undefined> };
  };
  const raw = slot.process?.env?.EXPO_PUBLIC_API_BASE_URL;
  if (typeof raw !== 'string' || raw.length === 0) {
    return '';
  }
  return raw.replace(/\/+$/, '');
}

/**
 * Replaces one origin's port only when it is exactly `from`. The origin is
 * parsed first so a longer port (`:8200`, `:8100`) is never rewritten by a
 * substring match; the authority is then rebuilt in place, keeping any path.
 * Returns null when the origin has no such exact port (or is not a URL).
 */
function derivePort(origin: string, from: number, to: number): string | null {
  if (origin.length === 0) return null;
  // Parsed by hand: Hermes' URL support is partial, and this must work on
  // device exactly as it does in tests.
  const match = /^([a-zA-Z][a-zA-Z\d+.-]*:\/\/)([^/?#]*)(.*)$/.exec(origin);
  if (match === null) return null;
  const [, scheme, authority, rest] = match;
  const portMatch = /^(.*):(\d+)$/.exec(authority);
  if (portMatch === null || portMatch[2] !== String(from)) return null;
  return `${scheme}${portMatch[1]}:${to}${rest}`;
}

/**
 * Auth-service origin for the `/api/v1/auth/*` paths (first-login, sign-in,
 * rotation, sign-out revocation).
 *
 * The mobile app ships one origin env (`EXPO_PUBLIC_API_BASE_URL`, the
 * api-service `:82` in dev/E2E) but the auth endpoints live on the auth
 * service (`:81`): sending them to `:82` 401s the login path itself on
 * api-service instead of reaching the auth service (mobile-matrix §10.3,
 * corr `00a89748-…`). Resolution order: the explicit
 * `EXPO_PUBLIC_AUTH_BASE_URL` override first, else the `:82` → `:81`
 * derivation of the resolved API origin (mirrors the E2E `authBase` helper),
 * else the API origin itself (single-gateway prod, or the empty relative-URL
 * default where the bundler/proxy splits prefixes). Reads `process`
 * defensively like {@link getApiBaseUrl}: never throws.
 *
 * @param apiBaseUrl Resolved API origin to derive from; defaults to
 * {@link getApiBaseUrl()}. Pass the shell-resolved origin so an injected
 * `apiBaseUrl` prop derives correctly.
 */
export function getAuthBaseUrl(apiBaseUrl?: string): string {
  const slot = globalThis as unknown as {
    process?: { env?: Record<string, string | undefined> };
  };
  const raw = slot.process?.env?.EXPO_PUBLIC_AUTH_BASE_URL;
  if (typeof raw === 'string' && raw.length > 0) {
    return raw.replace(/\/+$/, '');
  }
  const api = apiBaseUrl ?? getApiBaseUrl();
  return derivePort(api, 82, 81) ?? api;
}

/**
 * Announcement-service origin for the `/api/v1/announcements*` member reads.
 *
 * The app ships one origin env (`EXPO_PUBLIC_API_BASE_URL`) but api-service
 * (`:82`) serves no announcement list route (it answers 404); the read lives
 * on the announcement service (`:83`). Resolution order: the explicit
 * `EXPO_PUBLIC_ANNOUNCEMENTS_BASE_URL` override first, else the `:82` -> `:83`
 * derivation of the resolved API origin, else the `:81` -> `:83` derivation of
 * the auth origin (the E2E stack points the app at the mobile bridge `:8088`
 * while auth stays on the real `:81`), else the API origin itself (single
 * gateway).
 *
 * @param apiBaseUrl Resolved API origin to derive from; defaults to
 * {@link getApiBaseUrl()}.
 * @param authBaseUrl Resolved auth origin to derive from; defaults to
 * {@link getAuthBaseUrl} of the API origin.
 */
export function getAnnouncementsBaseUrl(apiBaseUrl?: string, authBaseUrl?: string): string {
  const slot = globalThis as unknown as {
    process?: { env?: Record<string, string | undefined> };
  };
  const raw = slot.process?.env?.EXPO_PUBLIC_ANNOUNCEMENTS_BASE_URL;
  if (typeof raw === 'string' && raw.length > 0) {
    return raw.replace(/\/+$/, '');
  }
  const api = apiBaseUrl ?? getApiBaseUrl();
  const fromApi = derivePort(api, 82, 83);
  if (fromApi !== null) return fromApi;
  const auth = authBaseUrl ?? getAuthBaseUrl(api);
  return derivePort(auth, 81, 83) ?? api;
}
