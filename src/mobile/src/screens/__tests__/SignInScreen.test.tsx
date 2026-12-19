/**
 * Sign-in screen returning-user fallback (mobile-matrix §10.3).
 *
 * Scope: `SignInScreen` calls A1 first-login only, which rejects already
 * rotated users with 401 INVALID_CREDENTIALS (corr `bb78a0f8-…`), so the
 * app's only sign-in screen can never sign in returning users. The screen
 * now falls back to the A3 returning-user sign-in
 * (`POST /api/v1/auth/sign-in`) on the same credentials when A1 reports
 * INVALID_CREDENTIALS. Every other A1 denial keeps its own guidance.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen } from '@testing-library/react-native';

import type { ApiClient } from '../../api/client';
import { FIRST_LOGIN_PATH, SIGN_IN_PATH, SignInScreen, normalizeSignInSession } from '../../features/sign-in';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  })
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;

function invalidCredentials(path: string): Record<string, unknown> {
  return {
    status: 401,
    error: 'Unauthorized',
    code: 'INVALID_CREDENTIALS',
    message: 'Invalid credentials',
    path,
    correlationId: 'corr-signin-invalid',
  };
}

function expiredTemporary(path: string): Record<string, unknown> {
  return {
    status: 401,
    error: 'Unauthorized',
    code: 'TEMPORARY_PASSWORD_EXPIRED',
    message: 'Temporary password expired.',
    path,
    correlationId: 'corr-signin-expired-temp',
  };
}

function limitedA1(): Record<string, unknown> {
  return {
    accessToken: 'a1-access',
    refreshToken: 'a1-refresh',
    rotationRequired: true,
    credentialState: 'TEMPORARY',
  };
}

function fullA3(): Record<string, unknown> {
  return {
    accessToken: 'a3-access',
    refreshToken: 'a3-refresh',
    rotationRequired: false,
    mustChangePassword: false,
    securityState: {
      mustChangePassword: false,
      onboardingRequired: false,
      onboardingMissing: [],
      credentialState: 'ACTIVE',
      credentialEpoch: 3,
    },
  };
}

function fillAndSubmit(): void {
  fireEvent.changeText(screen.getByTestId('signin-username'), 'member-001');
  fireEvent.changeText(screen.getByTestId('signin-temporary-password'), 'PermanentPass1!');
  fireEvent.press(screen.getByTestId('signin-submit'));
}

beforeEach(() => {
  jest.clearAllMocks();
});

describe('SignInScreen A1 success (preserved behavior)', () => {
  it('completes first-login with the limited session and rotation hook', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({ ...limitedA1() } as unknown as T));
    const onSuccess: jest.Mock = jest.fn();
    const onRotationRequired: jest.Mock = jest.fn();
    render(
      <SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} onRotationRequired={onRotationRequired} />,
    );
    fillAndSubmit();
    await screen.findByText('Member sign-in');
    expect(onSuccess).toHaveBeenCalledWith(
      expect.objectContaining({ accessToken: 'a1-access', rotationRequired: true, credentialState: 'TEMPORARY' }),
    );
    expect(onRotationRequired).toHaveBeenCalledTimes(1);
    expect(request).toHaveBeenCalledTimes(1);
    expect(setItemMock).toHaveBeenCalled();
  });
});

describe('SignInScreen returning-user fallback (§10.3)', () => {
  it('falls back to A3 sign-in when A1 reports INVALID_CREDENTIALS', async () => {
    const request = jest.fn(<T,>(path: string): Promise<T> => {
      if (path === FIRST_LOGIN_PATH) return Promise.reject(invalidCredentials(path)) as unknown as Promise<T>;
      if (path === SIGN_IN_PATH) return Promise.resolve({ ...fullA3() } as unknown as T);
      throw new Error(`unexpected path ${path}`);
    });
    const onSuccess: jest.Mock = jest.fn();
    const onRotationRequired: jest.Mock = jest.fn();
    render(
      <SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} onRotationRequired={onRotationRequired} />,
    );
    fillAndSubmit();
    await screen.findByText('Member sign-in');
    expect(onSuccess).toHaveBeenCalledWith(
      expect.objectContaining({
        accessToken: 'a3-access',
        refreshToken: 'a3-refresh',
        rotationRequired: false,
        credentialState: 'ACTIVE',
      }),
    );
    expect(onRotationRequired).not.toHaveBeenCalled();
    expect(request).toHaveBeenCalledTimes(2);
    const a3Call = request.mock.calls[1] as unknown as [string, { body?: unknown }];
    expect(a3Call[0]).toBe(SIGN_IN_PATH);
    expect(JSON.parse(String(a3Call[1]?.body ?? '{}'))).toEqual({
      username: 'member-001',
      password: 'PermanentPass1!',
      isMobileAuthentication: true,
    });
    expect(setItemMock).toHaveBeenCalled();
  });

  });

describe('SignInScreen returning-user fallback 2', () => {
it('does not attempt A3 when A1 reports an expired temporary password', async () => {
    const request = jest.fn(<T,>(path: string): Promise<T> => Promise.reject(expiredTemporary(path)) as unknown as Promise<T>);
    const onSuccess: jest.Mock = jest.fn();
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />);
    fillAndSubmit();
    expect(await screen.findByTestId('signin-error')).toBeTruthy();
    expect(screen.getByTestId('signin-error').props.children).toMatch(/temporary password has expired/i);
    expect(onSuccess).not.toHaveBeenCalled();
    expect(request).toHaveBeenCalledTimes(1);
  });

  });

describe('SignInScreen returning-user fallback 3', () => {
it('maps an A3 denial to the non-disclosing message', async () => {
    const request = jest.fn(<T,>(path: string): Promise<T> => Promise.reject(invalidCredentials(path)) as unknown as Promise<T>);
    const onSuccess: jest.Mock = jest.fn();
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />);
    fillAndSubmit();
    expect(await screen.findByTestId('signin-error')).toBeTruthy();
    expect(onSuccess).not.toHaveBeenCalled();
    expect(request).toHaveBeenCalledTimes(2);
  });
});

describe('normalizeSignInSession', () => {
  it('normalizes an A1 limited body', () => {
    expect(normalizeSignInSession(limitedA1())).toEqual({
      accessToken: 'a1-access',
      refreshToken: 'a1-refresh',
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
  });

  });

describe('normalizeSignInSession 2', () => {
it('normalizes an A3 full body with its security state', () => {
    expect(normalizeSignInSession(fullA3())).toEqual({
      accessToken: 'a3-access',
      refreshToken: 'a3-refresh',
      rotationRequired: false,
      credentialState: 'ACTIVE',
      securityState: {
        mustChangePassword: false,
        onboardingRequired: false,
        onboardingMissing: [],
        credentialState: 'ACTIVE',
        credentialEpoch: 3,
      },
    });
  });

  });

describe('normalizeSignInSession 3', () => {
it('resolves the gate from the A3 mirrors when securityState is absent', () => {
    expect(
      normalizeSignInSession({ accessToken: 'a', refreshToken: 'r', rotationRequired: false }),
    ).toMatchObject({ rotationRequired: false, credentialState: 'ACTIVE' });
    expect(normalizeSignInSession({ accessToken: 'a', refreshToken: 'r', mustChangePassword: true })).toMatchObject({
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
  });

  });

describe('normalizeSignInSession 4', () => {
it('returns null for bodies without a token pair', () => {
    expect(normalizeSignInSession(null)).toBeNull();
    expect(normalizeSignInSession({})).toBeNull();
    expect(normalizeSignInSession({ accessToken: 'a' })).toBeNull();
  });
});
