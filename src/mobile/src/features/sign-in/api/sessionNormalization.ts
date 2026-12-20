// Sign-in session normalization (028-platform-stabilization T009: split out
// of SignInScreen.tsx).

import { sessionPersistOf } from '../../../api/client';
import { saveSession } from '../../../security/CredentialStore';
import type {
  AuthSession,
  CredentialState,
  OnboardingRequirement,
  SecurityState,
} from '../../../api/types';

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function asCredentialState(value: unknown): CredentialState | null {
  if (value === 'TEMPORARY' || value === 'ACTIVE' || value === 'EXPIRED') return value;
  return null;
}

function asOnboardingMissing(value: unknown): OnboardingRequirement[] {
  if (!Array.isArray(value)) return [];
  const missing: OnboardingRequirement[] = [];
  for (const entry of value) {
    if (entry === 'PASSWORD' || entry === 'PROFILE') missing.push(entry);
  }
  return missing;
}

function securityStateOf(body: Record<string, unknown>): SecurityState | undefined {
  const raw = body.securityState;
  if (!isRecord(raw)) return undefined;
  if (typeof raw.mustChangePassword !== 'boolean') return undefined;
  return {
    mustChangePassword: raw.mustChangePassword,
    onboardingRequired: raw.onboardingRequired === true,
    onboardingMissing: asOnboardingMissing(raw.onboardingMissing),
    credentialState:
      asCredentialState(raw.credentialState) ?? (raw.mustChangePassword ? 'TEMPORARY' : 'ACTIVE'),
    credentialEpoch:
      typeof raw.credentialEpoch === 'number' && Number.isFinite(raw.credentialEpoch)
        ? raw.credentialEpoch
        : 0,
  };
}

/** Token pair from a success body, or null when either token is missing. */
function tokensOf(body: Record<string, unknown>): { accessToken: string; refreshToken: string } | null {
  const { accessToken, refreshToken } = body;
  if (typeof accessToken !== 'string' || accessToken.length === 0) return null;
  if (typeof refreshToken !== 'string' || refreshToken.length === 0) return null;
  return { accessToken, refreshToken };
}

/** Fail-closed gate: only ACTIVE honors the body value; non-ACTIVE is limited. */
function rotationGateOf(
  body: Record<string, unknown>,
  securityState: SecurityState | undefined,
): { rotationRequired: boolean; credentialState: CredentialState } {
  const rotationRequired =
    typeof body.rotationRequired === 'boolean'
      ? body.rotationRequired
      : typeof body.mustChangePassword === 'boolean'
        ? body.mustChangePassword
        : (securityState?.mustChangePassword ?? true);
  const credentialState =
    asCredentialState(body.credentialState) ??
    securityState?.credentialState ??
    (rotationRequired ? 'TEMPORARY' : 'ACTIVE');
  return {
    rotationRequired: credentialState === 'ACTIVE' ? rotationRequired : true,
    credentialState,
  };
}

/**
 * Normalizes BOTH sign-in success shapes to an `AuthSession`: A1
 * first-login (top-level `rotationRequired` plus `credentialState`) and A3
 * returning-user sign-in (nested `securityState` plus the
 * `rotationRequired`/`mustChangePassword` mirrors). Returns null when the
 * body carries no usable token pair. Gate resolution is fail-closed: an
 * absent gate restores as LIMITED, and a non-`ACTIVE` state always pairs
 * with `rotationRequired: true` (T186), so a partial body can never
 * escalate a session client-side - the server corrects drift with
 * authoritative `403 ROTATION_REQUIRED`.
 */
export function normalizeSignInSession(body: unknown): AuthSession | null {
  if (!isRecord(body)) return null;
  const tokens = tokensOf(body);
  if (tokens === null) return null;
  const securityState = securityStateOf(body);
  const session: AuthSession = { ...tokens, ...rotationGateOf(body, securityState) };
  if (securityState !== undefined) {
    session.securityState = securityState;
  }
  return session;
}

/**
 * Persists the session on A1 success (T133, FR-010): the token pair plus the
 * rotation gate travel in the v2 keystore blob, so a restart hydrates the
 * same gate instead of escalating client-side. Best-effort: a locked
 * keystore must not fail the sign-in UI - the in-memory session still
 * authorizes the rotation step.
 */
export async function persistSessionIfPresent(body: unknown): Promise<void> {
  const persistable = sessionPersistOf(body);
  if (persistable === null) return;
  try {
    await saveSession(persistable);
  } catch {
    // Ephemeral keystore failure (e.g. locked store): keep the sign-in UI green.
  }
}
