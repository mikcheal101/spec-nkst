// Rotation request helpers (028-platform-stabilization T009: split out of
// ForcedRotationScreen.tsx).

import {
  ROTATION_OPERATION_PATH,
  sessionPersistOf,
  type ApiClient,
} from '../../../api/client';
import { saveSession } from '../../../security/CredentialStore';
import type { AuthSession } from '../../../api/types';
import type { RotationValidationInput } from '../validation/rotationValidation';

/** A2 forced-rotation operation path; matches the client limited-session allow-list. */
const ROTATION_PATH = ROTATION_OPERATION_PATH;

/** Injectable transport: the rotation-gated `ApiClient.request`. */
export type RotationRequest = Pick<ApiClient, 'request'>;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

/** Type guard for an A2 success body (full session, gate closed). */
export function isAuthSession(value: unknown): value is AuthSession {
  if (!isRecord(value)) return false;
  return (
    typeof value.accessToken === 'string' &&
    typeof value.refreshToken === 'string' &&
    typeof value.rotationRequired === 'boolean' &&
    typeof value.credentialState === 'string'
  );
}

/**
 * Persists the session on A2 success (T133, FR-010): the token pair plus the
 * closed gate travel in the v2 keystore blob, so a restart hydrates the full
 * session. Best-effort: a locked keystore must not fail the rotation UI.
 */
export async function persistSessionIfPresent(body: unknown): Promise<void> {
  const persistable = sessionPersistOf(body);
  if (persistable === null) return;
  try {
    await saveSession(persistable);
  } catch {
    // Ephemeral keystore failure (e.g. locked store): keep the rotation UI green.
  }
}

/** Posts the rotation form with the gated client. */
export function requestRotation(
  client: RotationRequest,
  input: RotationValidationInput,
): Promise<unknown> {
  return client.request<unknown>(ROTATION_PATH, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      currentPassword: input.currentPassword,
      newPassword: input.newPassword,
      confirmPassword: input.confirmPassword,
    }),
  });
}
