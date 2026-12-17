/**
 * Shell session mappings: gate status to status-object translation and the
 * post-rotation onboarding decision.
 *
 * Runner: Jest. Strict TS.
 */

import type { AuthSession, SecurityState } from '../../api/types';
import type { VerificationGateStatus } from '../../hooks/useVerificationStatus';
import { isOnboardingIncompleteSession, toStatusObject, toVerificationGateStatus } from '../sessionMappings';

function securityState(overrides: Partial<SecurityState> = {}): SecurityState {
  return {
    mustChangePassword: false,
    onboardingRequired: true,
    onboardingMissing: [],
    credentialState: 'ACTIVE',
    credentialEpoch: 0,
    ...overrides,
  };
}

function session(overrides: Partial<AuthSession> = {}): AuthSession {
  return {
    accessToken: 'access',
    refreshToken: 'refresh',
    rotationRequired: false,
    credentialState: 'ACTIVE',
    ...overrides,
  };
}

describe('toStatusObject', () => {
  it('maps every known gate status to a status object', () => {
    const known = ['onboarding_incomplete', 'pending_verification', 'verified', 'rejected'] as const;
    for (const status of known) {
      const mapped = toStatusObject(status);
      expect(mapped?.status).toBe(status);
      expect(mapped?.reasons).toEqual([]);
      expect(mapped?.correctionSteps).toEqual([]);
      expect(mapped?.churchId).toBe('');
      expect(Number.isNaN(Date.parse(mapped?.effectiveTime ?? ''))).toBe(false);
    }
  });

  it('returns null for unknown or absent statuses', () => {
    expect(toStatusObject('mystery')).toBeNull();
    expect(toStatusObject(null)).toBeNull();
    expect(toStatusObject(undefined)).toBeNull();
    expect(toStatusObject(7 as unknown as VerificationGateStatus)).toBeNull();
  });
});

describe('isOnboardingIncompleteSession', () => {
  it('detects a session still missing the PROFILE requirement', () => {
    expect(
      isOnboardingIncompleteSession(session({ securityState: securityState({ onboardingMissing: ['PROFILE'] }) })),
    ).toBe(true);
    expect(
      isOnboardingIncompleteSession(
        session({ securityState: securityState({ onboardingMissing: ['PASSWORD', 'PROFILE'] }) }),
      ),
    ).toBe(true);
  });

  it('rejects a session with nothing missing or no security state', () => {
    expect(
      isOnboardingIncompleteSession(session({ securityState: securityState({ onboardingMissing: ['PASSWORD'] }) })),
    ).toBe(false);
    expect(isOnboardingIncompleteSession(session())).toBe(false);
  });
});

describe('toVerificationGateStatus', () => {
  it('returns every known status from the server payload', () => {
    for (const status of ['onboarding_incomplete', 'pending_verification', 'verified', 'rejected']) {
      expect(toVerificationGateStatus({ status })).toBe(status);
    }
  });

  it('fails closed on unknown or malformed payloads', () => {
    expect(toVerificationGateStatus({ status: 'super_admin' })).toBeNull();
    expect(toVerificationGateStatus({ status: 42 })).toBeNull();
    expect(toVerificationGateStatus({})).toBeNull();
    expect(toVerificationGateStatus(null)).toBeNull();
    expect(toVerificationGateStatus('verified')).toBeNull();
  });
});
