/**
 * T081 slice B — SignInScreen global-coverage slice (auth scope only).
 *
 * Covers the branches the focused suites miss on `SignInScreen`:
 * rate-limit guidance with/without `Retry-After`, validation failures
 * with/without rule detail, network fail-closed (no A3 second attempt),
 * empty-field guard, token-less A1 bodies, the `normalizeSignInSession`
 * fail-closed gate branches (T186), the submit-editing path, keystore-lock
 * tolerance, and the double-submit guard.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { Platform } from 'react-native';

import type { ApiClient } from '../../api/client';
import {
  describeSignInError,
  normalizeSignInSession,
  NON_DISCLOSING_SIGN_IN_MESSAGE,
  SignInScreen,
} from '../SignInScreen';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  }),
  { virtual: true },
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;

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

function fillBoth(username: string, password: string): void {
  fireEvent.changeText(screen.getByTestId('signin-username'), username);
  fireEvent.changeText(screen.getByTestId('signin-temporary-password'), password);
}

describe('describeSignInError branches', () => {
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

describe('normalizeSignInSession fail-closed branches', () => {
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

describe('SignInScreen submit guards and failure branches', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
  });

  it('blocks an empty username before any network call', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={jest.fn()} />);
    fillBoth('   ', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    expect(screen.getByTestId('signin-error').props.children).toBe(
      'Enter your username and temporary password.',
    );
    expect(request).not.toHaveBeenCalled();
  });

  it('blocks an empty temporary password before any network call', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={jest.fn()} />);
    fillBoth('member-001', '');
    fireEvent.press(screen.getByTestId('signin-submit'));
    expect(screen.getByTestId('signin-error').props.children).toBe(
      'Enter your username and temporary password.',
    );
    expect(request).not.toHaveBeenCalled();
  });

  it('submits through the keyboard submit-editing path', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={jest.fn()} />);
    fireEvent(screen.getByTestId('signin-temporary-password'), 'onSubmitEditing');
    expect(screen.getByTestId('signin-error').props.children).toBe(
      'Enter your username and temporary password.',
    );
    expect(request).not.toHaveBeenCalled();
  });

  it('fails closed with the generic message when A1 returns a token-less body', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    const onSuccess = jest.fn();
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />);
    fillBoth('member-001', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    expect(await screen.findByTestId('signin-error')).toBeTruthy();
    expect(screen.getByTestId('signin-error').props.children).toBe(NON_DISCLOSING_SIGN_IN_MESSAGE);
    expect(onSuccess).not.toHaveBeenCalled();
  });

  it('fails closed on a network failure without spending an A3 attempt', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.reject(new Error('boom')));
    const onSuccess = jest.fn();
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />);
    fillBoth('member-001', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    expect(await screen.findByTestId('signin-error')).toBeTruthy();
    expect(screen.getByTestId('signin-error').props.children).toBe(NON_DISCLOSING_SIGN_IN_MESSAGE);
    expect(onSuccess).not.toHaveBeenCalled();
    expect(request).toHaveBeenCalledTimes(1);
  });

  it('surfaces rate-limit retry guidance from A1 without falling back to A3', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> =>
      Promise.reject(rateLimitedEnvelope(45) as unknown as T),
    );
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={jest.fn()} />);
    fillBoth('member-001', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    expect(await screen.findByTestId('signin-error')).toBeTruthy();
    expect(screen.getByTestId('signin-error').props.children).toBe(
      'Too many attempts. Wait 45 seconds before trying again.',
    );
    expect(request).toHaveBeenCalledTimes(1);
  });

  it('completes a full session without the optional rotation hook', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> =>
      Promise.resolve({
        accessToken: 'full-a',
        refreshToken: 'full-r',
        rotationRequired: false,
        credentialState: 'ACTIVE',
      } as unknown as T),
    );
    const onSuccess = jest.fn();
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />);
    fillBoth('member-001', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledTimes(1);
    });
    expect(onSuccess).toHaveBeenCalledWith(
      expect.objectContaining({ rotationRequired: false, credentialState: 'ACTIVE' }),
    );
  });

  it('keeps the sign-in green when the keystore is locked', async () => {
    setItemMock.mockRejectedValueOnce(new Error('locked store'));
    const request = jest.fn(<T,>(_path: string): Promise<T> =>
      Promise.resolve({
        accessToken: 'a1-a',
        refreshToken: 'a1-r',
        rotationRequired: true,
        credentialState: 'TEMPORARY',
      } as unknown as T),
    );
    const onSuccess = jest.fn();
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />);
    fillBoth('member-001', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledTimes(1);
    });
    expect(screen.queryByTestId('signin-error')).toBeNull();
  });

  it('lays out for Android with the height keyboard behavior', async () => {
    const previousOs = Platform.OS;
    Platform.OS = 'android';
    try {
      const request = jest.fn(<T,>(_path: string): Promise<T> =>
        Promise.resolve({
          accessToken: 'a1-a',
          refreshToken: 'a1-r',
          rotationRequired: false,
          credentialState: 'ACTIVE',
        } as unknown as T),
      );
      const onSuccess = jest.fn();
      render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />);
      fillBoth('member-001', 'TempPass123!x');
      fireEvent.press(screen.getByTestId('signin-submit'));
      await waitFor(() => {
        expect(onSuccess).toHaveBeenCalledTimes(1);
      });
    } finally {
      Platform.OS = previousOs;
    }
  });
  it('ignores a second press while the sign-in is in flight', async () => {
    let resolveRequest!: (value: unknown) => void;
    const request = jest.fn(
      <T,>(_path: string): Promise<T> =>
        new Promise<T>((resolve) => {
          resolveRequest = resolve as (value: unknown) => void;
        }),
    );
    const onSuccess = jest.fn();
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />);
    fillBoth('member-001', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    fireEvent.press(screen.getByTestId('signin-submit'));
    resolveRequest({ accessToken: 'a', refreshToken: 'r', rotationRequired: true, credentialState: 'TEMPORARY' });
    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledTimes(1);
    });
    expect(request).toHaveBeenCalledTimes(1);
  });
});
