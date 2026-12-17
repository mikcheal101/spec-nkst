// Session-body parsing for the mobile API client (extracted from client.ts,
// 028-platform-stabilization T009, to keep the file inside the 200-line logic
// ceiling). One shared src/mobile/ codebase serves iOS and Android.
// Strict TS: no `any`.

import type { CredentialState } from './types';

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

export function isCredentialState(value: unknown): value is CredentialState {
  return value === 'TEMPORARY' || value === 'ACTIVE' || value === 'EXPIRED';
}

/**
 * Extracts a persistable token pair from an auth-success body (T106): any
 * 2xx response whose body carries non-empty `accessToken`/`refreshToken`
 * strings (A1/A2/A3 shapes). Returns null otherwise - notably for every
 * P1-P4 draft/profile/photo body, which carries no tokens and must not touch
 * the keystore. Callers persist the pair via `CredentialStore.saveSession`,
 * which drops every non-token field (never stores passwords).
 */
export function sessionTokensOf(
  value: unknown,
): { accessToken: string; refreshToken: string } | null {
  if (!isRecord(value)) return null;
  const { accessToken, refreshToken } = value;
  if (typeof accessToken !== 'string' || accessToken.length === 0) return null;
  if (typeof refreshToken !== 'string' || refreshToken.length === 0) return null;
  return { accessToken, refreshToken };
}

/**
 * Extracts a persistable session (token pair plus rotation gate) from an
 * auth-success body (T133/T134): any 2xx response body whose body carries
 * non-empty `accessToken`/`refreshToken` strings (A1/A2/A3 shapes). Returns
 * null otherwise - notably for every P1-P4 draft/profile/photo body, which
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
  const credentialState = isCredentialState(value.credentialState)
    ? value.credentialState
    : 'TEMPORARY';
  return {
    ...tokens,
    rotationRequired: rotationRequiredOf(value, credentialState),
    credentialState,
  };
}

/** Applies the T186 invariant: only ACTIVE honors the body's gate value. */
function rotationRequiredOf(
  value: Record<string, unknown>,
  credentialState: CredentialState,
): boolean {
  if (credentialState !== 'ACTIVE') return true;
  return typeof value.rotationRequired === 'boolean' ? value.rotationRequired : true;
}
