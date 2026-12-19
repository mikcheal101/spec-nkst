/**
 * T091 — Mobile verification-gate matcher tests (verification-contract section 4).
 *
 * Contract authority: `specs/019-member-mobile-onboarding/contracts/verification-contract.md`
 *   - Section 4.4: a restricted feature denied by verification status returns
 *     the canonical server envelope `{ status: 403, error: 'Forbidden',
 *     code: 'STATUS_GATED', message, path, correlationId, ... }` — the machine
 *     code lives in the `code` slot (`error` is the HTTP reason phrase).
 *   - Legacy `{ status, error: <CODE>, message, requestId }` bodies (machine
 *     code in `error`, `requestId` instead of `correlationId`) are still
 *     recognised: the `code` slot wins, the legacy slot is tolerated.
 *
 * Fail-first contract (TDD): `isVerificationGatedError` in
 * `../useVerificationStatus` currently matches `record.error === 'STATUS_GATED'`,
 * so the canonical-envelope assertions below MUST FAIL until T091 switches the
 * matcher to `errorCodeOf(record) === 'STATUS_GATED'`.
 *
 * Runner: Jest + React Native Testing Library per plan.md (R-08); strict TS.
 */

import {
  isVerificationGatedError,
  STATUS_ROUTE,
  RESTRICTED_ROUTES,
  canAccessRestricted,
  shouldRedirectToStatus,
} from '../useVerificationStatus';

function canonicalGatedEnvelope(): Record<string, unknown> {
  return {
    status: 403,
    error: 'Forbidden',
    code: 'STATUS_GATED',
    message: 'Verification is pending.',
    path: '/api/v1/members/restricted',
    correlationId: 'corr-gated-1',
  };
}

describe('isVerificationGatedError (T091; verification-contract section 4)', () => {
  it('matches the canonical 403 envelope carrying STATUS_GATED in the code slot', () => {
    expect(isVerificationGatedError(canonicalGatedEnvelope())).toBe(true);
  });

  it('still recognises the legacy envelope carrying the code in `error` with a `requestId`', () => {
    expect(
      isVerificationGatedError({
        status: 403,
        error: 'STATUS_GATED',
        message: 'Verification is pending.',
        requestId: 'req-gated-1',
      }),
    ).toBe(true);
  });
});

describe('isVerificationGatedError: rejections (T091)', () => {
  it('rejects the same code on a different status (401 carries no STATUS_GATED denial)', () => {
    expect(
      isVerificationGatedError({
        status: 401,
        error: 'Unauthorized',
        code: 'STATUS_GATED',
        message: 'Verification is pending.',
        path: '/api/v1/members/restricted',
        correlationId: 'corr-gated-2',
      }),
    ).toBe(false);
    expect(
      isVerificationGatedError({
        status: 401,
        error: 'STATUS_GATED',
        message: 'Verification is pending.',
        requestId: 'req-gated-2',
      }),
    ).toBe(false);
  });

});

describe('isVerificationGatedError: near-miss codes (T091)', () => {
  it('rejects near-miss codes on 403', () => {
    for (const code of ['STATUS_GATE', 'STATUS_GATED2', 'STATUS-GATED', 'status_gated']) {
      expect(
        isVerificationGatedError({
          status: 403,
          error: 'Forbidden',
          code,
          message: 'Verification is pending.',
          path: '/api/v1/members/restricted',
          correlationId: 'corr-gated-near-miss',
        }),
      ).toBe(false);
    }
  });

});

describe('isVerificationGatedError: other codes and gate constants (T091)', () => {
  it('rejects other 403 codes and envelopes with no machine-code slot', () => {
    expect(
      isVerificationGatedError({
        status: 403,
        error: 'Forbidden',
        code: 'ROTATION_REQUIRED',
        message: 'Password rotation is required before continuing.',
        path: '/api/v1/members/profile',
        correlationId: 'corr-rotation-1',
      }),
    ).toBe(false);
    expect(
      isVerificationGatedError({
        status: 403,
        error: 'Forbidden',
        message: 'Verification is pending.',
        path: '/api/v1/members/restricted',
        correlationId: 'corr-gated-no-code',
      }),
    ).toBe(false);
    expect(isVerificationGatedError(null)).toBe(false);
    expect(isVerificationGatedError('STATUS_GATED')).toBe(false);
  });

});

describe('verification gate constants (T091/T196)', () => {
  it('T196 strips #fragment: restricted route with fragment still counts as restricted', () => {
    expect(shouldRedirectToStatus('pending_verification', '/restricted/contributions#x')).toBe(true);
    expect(shouldRedirectToStatus('verified', '/restricted/contributions#x')).toBe(false);
    expect(shouldRedirectToStatus('pending_verification', '/status#done')).toBe(false);
  });

  it('keeps the surrounding gate constants intact', () => {
    expect(STATUS_ROUTE).toBe('/status');
    expect(RESTRICTED_ROUTES).toEqual([
      '/restricted/contributions',
    ]);
    expect(canAccessRestricted('verified')).toBe(true);
    expect(canAccessRestricted('pending_verification')).toBe(false);
    expect(shouldRedirectToStatus('pending_verification', '/restricted/contributions')).toBe(true);
  });
});

const E2E_KEY = 'EXPO_PUBLIC_E2E_VERIFICATION_STATUS';

afterEach(() => {
  delete process.env[E2E_KEY];
});

describe('E2E-only verification override (EXPO_PUBLIC_E2E_VERIFICATION_STATUS)', () => {
  // The Detox shell has no verification-status source wired into App, so the
  // giving spec opts in through Metro env. Production never sets it.
  async function gateWithEnv(value?: string): Promise<typeof canAccessRestricted> {
    if (value === undefined) delete process.env[E2E_KEY];
    else process.env[E2E_KEY] = value;
    let gate: typeof canAccessRestricted = () => false;
    jest.isolateModules(() => {
      // Fresh module registry so the inlined env read re-evaluates.
      // eslint-disable-next-line @typescript-eslint/no-require-imports
      ({ canAccessRestricted: gate } = require('../useVerificationStatus'));
    });
    return gate;
  }

  it('stays fail-closed when the override is unset', async () => {
    const gate = await gateWithEnv();
    expect(gate(null)).toBe(false);
    expect(gate('pending_verification')).toBe(false);
  });

  it('opens restricted navigation only for the explicit verified value', async () => {
    const gate = await gateWithEnv('verified');
    expect(gate(null)).toBe(true);
  });

  it('ignores any other override value', async () => {
    const gate = await gateWithEnv('pending_verification');
    expect(gate(null)).toBe(false);
  });
});

describe('E2E override is dev-only', () => {
  it('stays fail-closed in a production build even with the override set', async () => {
    const slot = globalThis as unknown as { __DEV__?: unknown };
    const previous = slot.__DEV__;
    slot.__DEV__ = false;
    try {
      process.env[E2E_KEY] = 'verified';
      let gate: typeof canAccessRestricted = () => false;
      jest.isolateModules(() => {
        // eslint-disable-next-line @typescript-eslint/no-require-imports
        ({ canAccessRestricted: gate } = require('../useVerificationStatus'));
      });
      expect(gate(null)).toBe(false);
      expect(gate('verified')).toBe(true);
    } finally {
      slot.__DEV__ = previous;
      delete process.env[E2E_KEY];
    }
  });
});
