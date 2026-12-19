// Shell session mappings (028-platform-stabilization T009: extracted from
// App.tsx).

import type {
  AuthSession,
  VerificationStatusObject,
  VerificationStatusValue,
} from '../api/types';
import type { VerificationGateStatus } from '../hooks/useVerificationStatus';

/** Verification statuses the shell maps to a `StatusScreen` object. */
const KNOWN_VERIFICATION_STATUSES: readonly VerificationStatusValue[] = [
  'onboarding_incomplete',
  'pending_verification',
  'verified',
  'rejected',
];

/**
 * Maps the gate status string to the status object `StatusScreen` renders.
 * Unknown or absent statuses map to null (the loading branch): the expiry
 * branch only needs a non-null object on the paths the shell actually
 * reaches with a known status.
 */
export function toStatusObject(status: VerificationGateStatus): VerificationStatusObject | null {
  if (typeof status !== 'string') return null;
  if (!(KNOWN_VERIFICATION_STATUSES as readonly string[]).includes(status)) return null;
  return {
    status: status as VerificationStatusValue,
    effectiveTime: new Date().toISOString(),
    reasons: [],
    correctionSteps: [],
    churchId: '',
  };
}

/**
 * Reads the `status` value from the member verification-status payload
 * (`GET /api/v1/members/me/verification/status`). Unknown, absent, or
 * malformed values return null so the shell fails closed: the status branch
 * stays on the loading screen and restricted content stays locked.
 */
export function toVerificationGateStatus(payload: unknown): VerificationGateStatus {
  if (typeof payload !== 'object' || payload === null) return null;
  const status = (payload as Record<string, unknown>).status;
  if (typeof status !== 'string') return null;
  return (KNOWN_VERIFICATION_STATUSES as readonly string[]).includes(status) ? status : null;
}

/**
 * Post-rotation onboarding decision (T162, FR-002): after the password gate
 * closes, a session that still misses the PROFILE requirement belongs on the
 * onboarding route; anything else lands on the status route (never on
 * restricted content). Absent `securityState` (older A2 bodies) defaults to
 * the status route, preserving the pre-T162 behavior.
 */
export function isOnboardingIncompleteSession(session: AuthSession): boolean {
  return session.securityState?.onboardingMissing.includes('PROFILE') ?? false;
}
