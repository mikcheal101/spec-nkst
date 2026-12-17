// Rotation denial copy (028-platform-stabilization T009: split out of
// ForcedRotationScreen.tsx).

import { errorCodeOf, isApiErrorEnvelope, retryAfterSecondsOf, violationMessagesOf } from '../../../api/types';

const GENERIC_FAILURE = 'Rotation failed. Check your temporary password and try again.';

/**
 * Maps an A2 failure to display text. Validation lists every violation and
 * keeps the gate active; a concurrent winner (409) sends the member back to
 * sign-in; rate limiting carries retry guidance (contract 2.2/4.4).
 */
export function describeRotationError(error: unknown): string {
  if (!isApiErrorEnvelope(error)) return GENERIC_FAILURE;
  switch (errorCodeOf(error)) {
    case 'VALIDATION_FAILED':
      return validationFailureOf(error);
    case 'ROTATION_ALREADY_COMPLETED':
      return 'This password was already rotated. Sign in with your new password.';
    case 'ROTATION_NOT_REQUIRED':
      return 'Rotation is not required for this account. Continue to sign-in.';
    case 'RATE_LIMITED':
      return rateLimitFailureOf(error);
    case 'INVALID_CREDENTIALS':
    case 'UNAUTHENTICATED':
    default:
      return GENERIC_FAILURE;
  }
}

function validationFailureOf(error: unknown): string {
  const violations = violationMessagesOf(error);
  if (violations.length > 0) {
    return `The new password was rejected. ${violations.join(' ')} The rotation step is still required.`;
  }
  return 'The new password was rejected. Fix each issue and try again. The rotation step is still required.';
}

function rateLimitFailureOf(error: unknown): string {
  const retryAfter = retryAfterSecondsOf(error);
  if (retryAfter !== undefined) {
    return `Too many attempts. Wait ${retryAfter} seconds before trying again.`;
  }
  return 'Too many attempts. Wait a while before trying again.';
}
