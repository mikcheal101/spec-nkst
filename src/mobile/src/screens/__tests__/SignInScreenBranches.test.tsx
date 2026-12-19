/**
 * T081 slice B - SignInScreen global-coverage slice, part 1 (auth scope
 * only): error copy and session normalization
 * (028-platform-stabilization T009: split from SignInScreenBranches.test.tsx
 * to keep every file under 300 lines and every function under 35).
 *
 * Covers rate-limit guidance with/without `Retry-After`, validation failures
 * with/without rule detail, and the `normalizeSignInSession` fail-closed gate
 * branches (T186). The submit guards live in SignInScreenSubmitBranches.test.tsx.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import {
  describeSignInError,
  normalizeSignInSession,
  NON_DISCLOSING_SIGN_IN_MESSAGE,
} from '../../features/sign-in';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  })
);

function envelope(overrides: Record<string, unknown>): Record<string, unknown> {
  return {
    status: 401,
    error: 'Unauthorized',
    message: 'Denied.',
    path: '/api/v1/auth/first-login',
    correlationId: 'corr-signin-branches',
    ...overrides,
  };
}

function rateLimitedEnvelope(retryAfterSeconds?: number): Record<string, unknown> {
  const body: Record<string, unknown> = {
    status: 429,
    error: 'Too Many Requests',
    code: 'RATE_LIMITED',
    message: 'Slow down.',
    path: '/api/v1/auth/first-login',
    correlationId: 'corr-signin-rate-limited',
  };
  if (retryAfterSeconds !== undefined) body.retryAfterSeconds = retryAfterSeconds;
  return body;
}

describe('describeSignInError: expiry and retry guidance', () => {
  it('directs expired temporary passwords to admin re-provisioning', () => {
    expect(
      describeSignInError(envelope({ code: 'TEMPORARY_PASSWORD_EXPIRED', message: 'Expired.' })),
    ).toMatch(/temporary password has expired/i);
  });

  it('carries the top-level retry-after wait guidance', () => {
    expect(describeSignInError(rateLimitedEnvelope(42))).toBe(
      'Too many attempts. Wait 42 seconds before trying again.',
    );
  });

  it('carries the nested details retry-after wait guidance', () => {
    expect(
      describeSignInError({
        ...rateLimitedEnvelope(),
        retryAfterSeconds: undefined,
        details: { retryAfterSeconds: 7 },
      }),
    ).toBe('Too many attempts. Wait 7 seconds before trying again.');
  });
});

describe('describeSignInError: generic and validation copy', () => {
  it('falls back to generic wait guidance without retry-after', () => {
    expect(describeSignInError(rateLimitedEnvelope())).toBe(
      'Too many attempts. Wait a while before trying again.',
    );
  });

  it('lists validation rule detail when present', () => {
    const message = describeSignInError(
      envelope({
        status: 400,
        error: 'Bad Request',
        code: 'VALIDATION_FAILED',
        message: 'Bad request.',
        details: { violations: [{ message: 'Username is required.' }] },
      }),
    );
    expect(message).toMatch(/Some fields need attention/);
    expect(message).toMatch(/Username is required/);
  });
});

describe('describeSignInError: non-disclosing fallbacks', () => {
  it('asks for credentials when validation carries no rule detail', () => {
    expect(
      describeSignInError(
        envelope({ status: 400, error: 'Bad Request', code: 'VALIDATION_FAILED', message: 'Bad.' }),
      ),
    ).toBe('Enter your username and temporary password.');
  });

  it('discloses nothing for invalid credentials, unknown codes, and network failures', () => {
    expect(describeSignInError(envelope({ code: 'INVALID_CREDENTIALS' }))).toBe(
      NON_DISCLOSING_SIGN_IN_MESSAGE,
    );
    expect(describeSignInError(envelope({ code: 'SOMETHING_ELSE' }))).toBe(
      NON_DISCLOSING_SIGN_IN_MESSAGE,
    );
    expect(describeSignInError(new Error('boom'))).toBe(NON_DISCLOSING_SIGN_IN_MESSAGE);
    expect(describeSignInError(undefined)).toBe(NON_DISCLOSING_SIGN_IN_MESSAGE);
  });
});

describe('normalizeSignInSession: token pair', () => {
  it('rejects non-record and token-less bodies', () => {
    for (const body of [null, undefined, 'nope', {}, { accessToken: 'a' }, { refreshToken: 'r' }]) {
      expect(normalizeSignInSession(body)).toBeNull();
    }
    expect(normalizeSignInSession({ accessToken: '', refreshToken: '' })).toBeNull();
  });

  it('forces the gate closed when a TEMPORARY body claims no rotation', () => {
    expect(
      normalizeSignInSession({
        accessToken: 'a',
        refreshToken: 'r',
        rotationRequired: false,
        credentialState: 'TEMPORARY',
      }),
    ).toMatchObject({ rotationRequired: true, credentialState: 'TEMPORARY' });
  });
});

describe('normalizeSignInSession: credential state', () => {
  it('forces the gate closed for expired credentials', () => {
    expect(
      normalizeSignInSession({
        accessToken: 'a',
        refreshToken: 'r',
        rotationRequired: false,
        credentialState: 'EXPIRED',
      }),
    ).toMatchObject({ rotationRequired: true, credentialState: 'EXPIRED' });
  });

  it('keeps an ACTIVE session open', () => {
    expect(
      normalizeSignInSession({
        accessToken: 'a',
        refreshToken: 'r',
        rotationRequired: true,
        credentialState: 'ACTIVE',
      }),
    ).toMatchObject({ rotationRequired: true, credentialState: 'ACTIVE' });
  });
});

describe('normalizeSignInSession: security-state fallbacks', () => {
  it('mirrors mustChangePassword when rotationRequired is absent', () => {
    expect(
      normalizeSignInSession({ accessToken: 'a', refreshToken: 'r', mustChangePassword: true }),
    ).toMatchObject({ rotationRequired: true, credentialState: 'TEMPORARY' });
    expect(
      normalizeSignInSession({ accessToken: 'a', refreshToken: 'r', mustChangePassword: false }),
    ).toMatchObject({ rotationRequired: false, credentialState: 'ACTIVE' });
  });

  it('falls back to TEMPORARY when the security state pairs an unknown state with rotation', () => {
    const session = normalizeSignInSession({
      accessToken: 'a',
      refreshToken: 'r',
      securityState: {
        mustChangePassword: true,
        onboardingRequired: true,
        onboardingMissing: [],
        credentialState: 'mystery',
        credentialEpoch: 3,
      },
    });
    expect(session).toMatchObject({ rotationRequired: true, credentialState: 'TEMPORARY' });
    expect(session?.securityState?.credentialState).toBe('TEMPORARY');
  });
});

describe('normalizeSignInSession: absent or malformed gate signals', () => {
  it('defaults fail-closed when every gate signal is absent', () => {
    expect(normalizeSignInSession({ accessToken: 'a', refreshToken: 'r' })).toEqual({
      accessToken: 'a',
      refreshToken: 'r',
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
  });

  it('ignores a non-record securityState', () => {
    expect(
      normalizeSignInSession({ accessToken: 'a', refreshToken: 'r', securityState: 'junk' }),
    ).toMatchObject({ rotationRequired: true, credentialState: 'TEMPORARY' });
  });

  it('ignores a securityState without a boolean mustChangePassword', () => {
    expect(
      normalizeSignInSession({
        accessToken: 'a',
        refreshToken: 'r',
        rotationRequired: false,
        securityState: { onboardingRequired: false },
      }),
    ).toMatchObject({ rotationRequired: false, credentialState: 'ACTIVE' });
  });
});

describe('normalizeSignInSession: credential precedence', () => {
  it('adopts the securityState credential state when the top level is absent', () => {
    const session = normalizeSignInSession({
      accessToken: 'a',
      refreshToken: 'r',
      rotationRequired: false,
      securityState: {
        mustChangePassword: false,
        onboardingRequired: false,
        onboardingMissing: [],
        credentialState: 'ACTIVE',
        credentialEpoch: 9,
      },
    });
    expect(session).toMatchObject({ rotationRequired: false, credentialState: 'ACTIVE' });
    expect(session?.securityState).toMatchObject({ credentialEpoch: 9 });
  });

  it('prefers the top-level credential state over the security state', () => {
    expect(
      normalizeSignInSession({
        accessToken: 'a',
        refreshToken: 'r',
        rotationRequired: false,
        credentialState: 'TEMPORARY',
        securityState: {
          mustChangePassword: false,
          onboardingRequired: false,
          onboardingMissing: [],
          credentialState: 'ACTIVE',
          credentialEpoch: 9,
        },
      }),
    ).toMatchObject({ rotationRequired: true, credentialState: 'TEMPORARY' });
  });
});

describe('normalizeSignInSession: onboarding requirements', () => {
  it('keeps only known onboarding requirements and tolerates a non-array', () => {
    const session = normalizeSignInSession({
      accessToken: 'a',
      refreshToken: 'r',
      rotationRequired: true,
      securityState: {
        mustChangePassword: true,
        onboardingRequired: true,
        onboardingMissing: ['PASSWORD', 'nope', 42, 'PROFILE'],
        credentialState: 'TEMPORARY',
        credentialEpoch: 1,
      },
    });
    expect(session?.securityState?.onboardingMissing).toEqual(['PASSWORD', 'PROFILE']);
    const blank = normalizeSignInSession({
      accessToken: 'a',
      refreshToken: 'r',
      rotationRequired: true,
      securityState: {
        mustChangePassword: true,
        onboardingRequired: true,
        onboardingMissing: 'PASSWORD',
        credentialState: 'TEMPORARY',
        credentialEpoch: 1,
      },
    });
    expect(blank?.securityState?.onboardingMissing).toEqual([]);
  });
});

describe('normalizeSignInSession: credential epoch', () => {
  it('restores a zero epoch when the stored epoch is missing or non-finite', () => {
    const missing = normalizeSignInSession({
      accessToken: 'a',
      refreshToken: 'r',
      securityState: { mustChangePassword: false },
    });
    expect(missing?.securityState?.credentialEpoch).toBe(0);
    const nonFinite = normalizeSignInSession({
      accessToken: 'a',
      refreshToken: 'r',
      securityState: {
        mustChangePassword: false,
        onboardingRequired: false,
        onboardingMissing: [],
        credentialState: 'ACTIVE',
        credentialEpoch: Number.NaN,
      },
    });
    expect(nonFinite?.securityState?.credentialEpoch).toBe(0);
  });
});
