// Sign-in transport (028-platform-stabilization T009: split out of
// SignInScreen.tsx).

import { FIRST_LOGIN_OPERATION_PATH, type ApiClient } from '../../../api/client';
import { errorCodeOf, type AuthSession } from '../../../api/types';
import { normalizeSignInSession } from './sessionNormalization';

/** A1 first-login operation path (contract section 3, `FirstLoginController`). */
export const FIRST_LOGIN_PATH = FIRST_LOGIN_OPERATION_PATH;

/** A3 returning-user sign-in path (`AuthController` on the auth service). */
export const SIGN_IN_PATH = '/api/v1/auth/sign-in';

/** Injectable transport: the rotation-gated `ApiClient.request`. */
export type SignInRequest = Pick<ApiClient, 'request'>;

const JSON_HEADERS = { 'Content-Type': 'application/json' };

/**
 * A1 first-login, then A3 returning-user sign-in when A1 answers
 * INVALID_CREDENTIALS. Other denials keep their own guidance.
 */
export async function attemptSignIn(
  client: SignInRequest,
  username: string,
  password: string,
): Promise<AuthSession | null> {
  try {
    const firstLogin = await client.request<unknown>(FIRST_LOGIN_PATH, {
      method: 'POST',
      headers: JSON_HEADERS,
      body: JSON.stringify({ username, temporaryPassword: password }),
    });
    return normalizeSignInSession(firstLogin);
  } catch (firstError: unknown) {
    // Returning users hold permanent (rotated) passwords, so A1 first-login
    // rejects them with 401 INVALID_CREDENTIALS (mobile-matrix §10.3, corr
    // `bb78a0f8-…`): fall back to A3 on the same credentials. Every other A1
    // denial keeps its own guidance - expiry needs admin re-provisioning,
    // rate limits need waiting, and network failures fail closed without
    // spending a second auth attempt.
    if (errorCodeOf(firstError) !== 'INVALID_CREDENTIALS') throw firstError;
    const returning = await client.request<unknown>(SIGN_IN_PATH, {
      method: 'POST',
      headers: JSON_HEADERS,
      body: JSON.stringify({ username, password, isMobileAuthentication: true }),
    });
    return normalizeSignInSession(returning);
  }
}
