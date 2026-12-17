// Sign-in denial copy (028-platform-stabilization T009: split out of
// SignInScreen.tsx).

import { errorCodeOf, isApiErrorEnvelope, retryAfterSecondsOf, violationMessagesOf } from '../../../api/types';

/** Generic message used for every credential failure: discloses nothing. */
export const NON_DISCLOSING_SIGN_IN_MESSAGE =
  'Sign-in failed. Check your username and temporary password and try again.';

/**
 * Maps an A1 failure to display text. Wrong username and wrong password share
 * one generic message (contract 2.4); expiry directs the member to
 * admin re-provisioning; rate limiting carries retry guidance (contract 2.2).
 */
export function describeSignInError(error: unknown): string {
  if (!isApiErrorEnvelope(error)) return NON_DISCLOSING_SIGN_IN_MESSAGE;
  switch (errorCodeOf(error)) {
    case 'TEMPORARY_PASSWORD_EXPIRED':
      return 'Your temporary password has expired. Ask your administrator to issue new credentials.';
    case 'RATE_LIMITED':
      return rateLimitCopy(error);
    case 'VALIDATION_FAILED':
      return validationCopy(error);
    case 'INVALID_CREDENTIALS':
    default:
      return NON_DISCLOSING_SIGN_IN_MESSAGE;
  }
}

function rateLimitCopy(error: unknown): string {
  const retryAfter = retryAfterSecondsOf(error);
  if (retryAfter !== undefined) {
    return `Too many attempts. Wait ${retryAfter} seconds before trying again.`;
  }
  return 'Too many attempts. Wait a while before trying again.';
}

function validationCopy(error: unknown): string {
  const violations = violationMessagesOf(error);
  if (violations.length > 0) return `Some fields need attention. ${violations.join(' ')}`;
  return 'Enter your username and temporary password.';
}
