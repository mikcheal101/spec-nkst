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
