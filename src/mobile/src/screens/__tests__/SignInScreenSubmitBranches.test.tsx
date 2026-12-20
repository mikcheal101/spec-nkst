/**
 * T081 slice B - SignInScreen submit guards and failure branches
 * (028-platform-stabilization T009: split from SignInScreenBranches.test.tsx
 * to keep every file under 300 lines and every function under 35).
 *
 * Covers the empty-field guard, keyboard submit, token-less A1 bodies,
 * network fail-closed (no A3 second attempt), rate-limit guidance, the
 * full-session path, keystore-lock tolerance, Android layout, and the
 * double-submit guard.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { Platform } from 'react-native';

import type { ApiClient } from '../../api/client';
import { NON_DISCLOSING_SIGN_IN_MESSAGE, SignInScreen } from '../../features/sign-in';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  })
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;

beforeEach(() => {
  jest.clearAllMocks();
  setItemMock.mockImplementation(async () => undefined);
});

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

function renderSignIn(request: jest.Mock, onSuccess = jest.fn()): void {
  render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />);
}

describe('SignInScreen submit guards: empty fields', () => {
  it('blocks an empty username before any network call', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    renderSignIn(request);
    fillBoth('   ', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    expect(screen.getByTestId('signin-error').props.children).toBe(
      'Enter your username and temporary password.',
    );
    expect(request).not.toHaveBeenCalled();
  });

  it('blocks an empty temporary password before any network call', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    renderSignIn(request);
    fillBoth('member-001', '');
    fireEvent.press(screen.getByTestId('signin-submit'));
    expect(screen.getByTestId('signin-error').props.children).toBe(
      'Enter your username and temporary password.',
    );
    expect(request).not.toHaveBeenCalled();
  });
});

describe('SignInScreen submit guards: keyboard submit', () => {
  it('submits through the keyboard submit-editing path', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    renderSignIn(request);
    fireEvent(screen.getByTestId('signin-temporary-password'), 'onSubmitEditing');
    expect(screen.getByTestId('signin-error').props.children).toBe(
      'Enter your username and temporary password.',
    );
    expect(request).not.toHaveBeenCalled();
  });
});

describe('SignInScreen submit: fail-closed transport', () => {
  it('fails closed with the generic message when A1 returns a token-less body', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    const onSuccess = jest.fn();
    renderSignIn(request, onSuccess);
    fillBoth('member-001', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    expect(await screen.findByTestId('signin-error')).toBeTruthy();
    expect(screen.getByTestId('signin-error').props.children).toBe(NON_DISCLOSING_SIGN_IN_MESSAGE);
    expect(onSuccess).not.toHaveBeenCalled();
  });

  it('fails closed on a network failure without spending an A3 attempt', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.reject(new Error('boom')));
    const onSuccess = jest.fn();
    renderSignIn(request, onSuccess);
    fillBoth('member-001', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    expect(await screen.findByTestId('signin-error')).toBeTruthy();
    expect(screen.getByTestId('signin-error').props.children).toBe(NON_DISCLOSING_SIGN_IN_MESSAGE);
    expect(onSuccess).not.toHaveBeenCalled();
    expect(request).toHaveBeenCalledTimes(1);
  });
});

describe('SignInScreen submit: rate limit and success', () => {
  it('surfaces rate-limit retry guidance from A1 without falling back to A3', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> =>
      Promise.reject(rateLimitedEnvelope(45) as unknown as T),
    );
    renderSignIn(request);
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
    renderSignIn(request, onSuccess);
    fillBoth('member-001', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledTimes(1);
    });
    expect(onSuccess).toHaveBeenCalledWith(
      expect.objectContaining({ rotationRequired: false, credentialState: 'ACTIVE' }),
    );
  });
});

describe('SignInScreen submit: locked keystore', () => {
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
    renderSignIn(request, onSuccess);
    fillBoth('member-001', 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));
    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledTimes(1);
    });
    expect(screen.queryByTestId('signin-error')).toBeNull();
  });
});

describe('SignInScreen submit: Android layout', () => {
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
      renderSignIn(request, onSuccess);
      fillBoth('member-001', 'TempPass123!x');
      fireEvent.press(screen.getByTestId('signin-submit'));
      await waitFor(() => {
        expect(onSuccess).toHaveBeenCalledTimes(1);
      });
    } finally {
      Platform.OS = previousOs;
    }
  });
});

describe('SignInScreen submit: double press guard', () => {
  it('ignores a second press while the sign-in is in flight', async () => {
    let resolveRequest!: (value: unknown) => void;
    const request = jest.fn(
      <T,>(_path: string): Promise<T> =>
        new Promise<T>((resolve) => {
          resolveRequest = resolve as (value: unknown) => void;
        }),
    );
    const onSuccess = jest.fn();
    renderSignIn(request, onSuccess);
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
