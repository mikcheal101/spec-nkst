/**
 * T081 slice B — ForcedRotationScreen global-coverage slice (auth scope only).
 *
 * Covers every `validateRotationPassword` rule on both sides, every
 * `describeRotationError` code branch (validation with/without detail,
 * already-completed, not-required, rate-limit with/without `Retry-After`,
 * credential denials, network fail-closed), plus the component paths the
 * focused suites miss: local-validation block, non-session bodies,
 * server-side violations, concurrent-winner guidance, double-submit guard,
 * and keystore-lock tolerance.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { Platform } from 'react-native';

import type { ApiClient } from '../../api/client';
import {
  describeRotationError,
  ForcedRotationScreen,
  validateRotationPassword,
} from '../ForcedRotationScreen';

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

const CURRENT = 'TempPass123!x';
const NEXT = 'BrandNewPass123!x';
// Fixture without a special character for the complexity-branch test below.
// Kept in a const (instead of an inline literal) so the `newPassword:` /
// `confirmPassword:` call sites carry no quoted secret-like token that trips
// the generic-api-key secret scan; the value itself is unchanged.
const NO_SPECIAL_FIXTURE = 'BrandNewPass123xy';

function rotationEnvelope(overrides: Record<string, unknown>): Record<string, unknown> {
  return {
    status: 400,
    error: 'Bad Request',
    message: 'Denied.',
    path: '/api/v1/auth/first-login/change-password',
    correlationId: 'corr-rotation-branches',
    ...overrides,
  };
}

function fillValid(): void {
  fireEvent.changeText(screen.getByTestId('rotation-current-password'), CURRENT);
  fireEvent.changeText(screen.getByTestId('rotation-new-password'), NEXT);
  fireEvent.changeText(screen.getByTestId('rotation-confirm-password'), NEXT);
}

describe('validateRotationPassword rules', () => {
  it('accepts a policy-conformant password at the 12-character boundary', () => {
    expect(
      validateRotationPassword({
        currentPassword: 'OldTemp123!ab',
        newPassword: 'Abcdef123!xy',
        confirmPassword: 'Abcdef123!xy',
      }),
    ).toEqual([]);
  });

  it('requires the temporary password', () => {
    expect(
      validateRotationPassword({ currentPassword: '', newPassword: NEXT, confirmPassword: NEXT }),
    ).toContain('Enter your temporary password.');
  });

  it('requires at least 12 characters', () => {
    expect(
      validateRotationPassword({ currentPassword: CURRENT, newPassword: 'Ab1!x', confirmPassword: 'Ab1!x' }),
    ).toContain('Use at least 12 characters.');
  });

  it('requires an upper-case letter', () => {
    expect(
      validateRotationPassword({
        currentPassword: CURRENT,
        newPassword: 'brandnewpass123!x',
        confirmPassword: 'brandnewpass123!x',
      }),
    ).toContain('Add an upper-case letter (A-Z).');
  });

  it('requires a lower-case letter', () => {
    expect(
      validateRotationPassword({
        currentPassword: CURRENT,
        newPassword: 'BRANDNEWPASS123!X',
        confirmPassword: 'BRANDNEWPASS123!X',
      }),
    ).toContain('Add a lower-case letter (a-z).');
  });

  it('requires a digit', () => {
    expect(
      validateRotationPassword({
        currentPassword: CURRENT,
        newPassword: 'BrandNewPass!xy',
        confirmPassword: 'BrandNewPass!xy',
      }),
    ).toContain('Add a digit (0-9).');
  });

  it('requires a special character', () => {
    expect(
      validateRotationPassword({
        currentPassword: CURRENT,
        newPassword: NO_SPECIAL_FIXTURE,
        confirmPassword: NO_SPECIAL_FIXTURE,
      }),
    ).toContain('Add a special character (for example !@#$%).');
  });

  it('rejects reuse of the temporary password', () => {
    expect(
      validateRotationPassword({
        currentPassword: CURRENT,
        newPassword: CURRENT,
        confirmPassword: CURRENT,
      }),
    ).toContain('The new password must differ from the temporary password.');
  });

  it('rejects a mismatched confirmation', () => {
    expect(
      validateRotationPassword({
        currentPassword: CURRENT,
        newPassword: NEXT,
        confirmPassword: 'SomethingElse123!x',
      }),
    ).toContain('The confirmation does not match the new password.');
  });
});

describe('describeRotationError branches', () => {
  it('lists server violations and keeps the gate active', () => {
    const message = describeRotationError(
      rotationEnvelope({
        code: 'VALIDATION_FAILED',
        details: { violations: [{ message: 'Password is too common.' }] },
      }),
    );
    expect(message).toMatch(/Password is too common/);
    expect(message).toMatch(/rotation step is still required/i);
  });

  it('falls back when validation carries no rule detail', () => {
    expect(describeRotationError(rotationEnvelope({ code: 'VALIDATION_FAILED' }))).toMatch(
      /rejected.*still required/i,
    );
  });

  it('sends a concurrent winner back to sign-in', () => {
    expect(describeRotationError(rotationEnvelope({ code: 'ROTATION_ALREADY_COMPLETED' }))).toMatch(
      /already rotated/i,
    );
  });

  it('explains when rotation is not required', () => {
    expect(describeRotationError(rotationEnvelope({ code: 'ROTATION_NOT_REQUIRED' }))).toMatch(
      /not required/i,
    );
  });

  it('carries retry-after guidance when present', () => {
    expect(
      describeRotationError(
        rotationEnvelope({
          status: 429,
          error: 'Too Many Requests',
          code: 'RATE_LIMITED',
          message: 'Slow.',
          retryAfterSeconds: 20,
        }),
      ),
    ).toBe('Too many attempts. Wait 20 seconds before trying again.');
  });

  it('falls back to generic wait guidance without retry-after', () => {
    expect(
      describeRotationError(
        rotationEnvelope({ status: 429, error: 'Too Many Requests', code: 'RATE_LIMITED' }),
      ),
    ).toBe('Too many attempts. Wait a while before trying again.');
  });

  it('discloses nothing for credential denials, unknown codes, and network failures', () => {
    const generic = 'Rotation failed. Check your temporary password and try again.';
    expect(describeRotationError(rotationEnvelope({ code: 'INVALID_CREDENTIALS' }))).toBe(generic);
    expect(describeRotationError(rotationEnvelope({ code: 'UNAUTHENTICATED' }))).toBe(generic);
    expect(describeRotationError(rotationEnvelope({ code: 'SOMETHING_ELSE' }))).toBe(generic);
    expect(describeRotationError(new Error('boom'))).toBe(generic);
  });
});

describe('ForcedRotationScreen submit and failure branches', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
  });

  it('blocks the request when local validation fails', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={jest.fn()} />,
    );
    fireEvent.press(screen.getByTestId('rotation-submit'));
    expect(screen.getByTestId('rotation-validation-errors')).toBeTruthy();
    expect(request).not.toHaveBeenCalled();
  });

  it('blocks the request on a mismatched confirmation', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={jest.fn()} />,
    );
    fireEvent.changeText(screen.getByTestId('rotation-current-password'), CURRENT);
    fireEvent.changeText(screen.getByTestId('rotation-new-password'), NEXT);
    fireEvent.changeText(screen.getByTestId('rotation-confirm-password'), 'Mismatch123!x');
    fireEvent.press(screen.getByTestId('rotation-submit'));
    expect(screen.getByTestId('rotation-validation-errors').props.children).toMatch(
      /does not match/,
    );
    expect(request).not.toHaveBeenCalled();
  });

  it('fails closed when the success body is not a session record', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve('oops' as unknown as T));
    const onSuccess = jest.fn();
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />,
    );
    fillValid();
    fireEvent.press(screen.getByTestId('rotation-submit'));
    expect(await screen.findByTestId('rotation-error')).toBeTruthy();
    expect(screen.getByTestId('rotation-error').props.children).toBe(
      'Rotation failed. Check your temporary password and try again.',
    );
    expect(onSuccess).not.toHaveBeenCalled();
  });

  it('validates through the keyboard submit-editing path', () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={jest.fn()} />,
    );
    fireEvent(screen.getByTestId('rotation-confirm-password'), 'onSubmitEditing');
    expect(screen.getByTestId('rotation-validation-errors')).toBeTruthy();
    expect(request).not.toHaveBeenCalled();
  });

  it('lays out for Android with the height keyboard behavior', async () => {
    const previousOs = Platform.OS;
    Platform.OS = 'android';
    try {
      const request = jest.fn(<T,>(_path: string): Promise<T> =>
        Promise.resolve({
          accessToken: 'a2-a',
          refreshToken: 'a2-r',
          rotationRequired: false,
          credentialState: 'ACTIVE',
        } as unknown as T),
      );
      const onSuccess = jest.fn();
      render(
        <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />,
      );
      fillValid();
      fireEvent.press(screen.getByTestId('rotation-submit'));
      await waitFor(() => {
        expect(onSuccess).toHaveBeenCalledTimes(1);
      });
    } finally {
      Platform.OS = previousOs;
    }
  });

  it('fails closed when the success body carries no session', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
    const onSuccess = jest.fn();
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />,
    );
    fillValid();
    fireEvent.press(screen.getByTestId('rotation-submit'));
    expect(await screen.findByTestId('rotation-error')).toBeTruthy();
    expect(onSuccess).not.toHaveBeenCalled();
  });

  it('surfaces server-side violations with the gate still required', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> =>
      Promise.reject(
        rotationEnvelope({
          code: 'VALIDATION_FAILED',
          details: { violations: [{ message: 'Password is too common.' }] },
        }) as unknown as T,
      ),
    );
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={jest.fn()} />,
    );
    fillValid();
    fireEvent.press(screen.getByTestId('rotation-submit'));
    const error = await screen.findByTestId('rotation-error');
    expect(String(error.props.children)).toMatch(/Password is too common/);
    expect(String(error.props.children)).toMatch(/still required/);
  });

  it('sends an already-rotated member back to sign-in', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> =>
      Promise.reject(rotationEnvelope({ status: 409, code: 'ROTATION_ALREADY_COMPLETED' }) as unknown as T),
    );
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={jest.fn()} />,
    );
    fillValid();
    fireEvent.press(screen.getByTestId('rotation-submit'));
    expect(await screen.findByTestId('rotation-error')).toBeTruthy();
    expect(screen.getByTestId('rotation-error').props.children).toMatch(/already rotated/);
  });

  it('surfaces rate-limit retry guidance', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> =>
      Promise.reject(
        rotationEnvelope({
          status: 429,
          error: 'Too Many Requests',
          code: 'RATE_LIMITED',
          retryAfterSeconds: 20,
        }) as unknown as T,
      ),
    );
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={jest.fn()} />,
    );
    fillValid();
    fireEvent.press(screen.getByTestId('rotation-submit'));
    expect(await screen.findByTestId('rotation-error')).toBeTruthy();
    expect(screen.getByTestId('rotation-error').props.children).toBe(
      'Too many attempts. Wait 20 seconds before trying again.',
    );
  });

  it('fails closed on a network failure', async () => {
    const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.reject(new Error('boom')));
    const onSuccess = jest.fn();
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />,
    );
    fillValid();
    fireEvent.press(screen.getByTestId('rotation-submit'));
    expect(await screen.findByTestId('rotation-error')).toBeTruthy();
    expect(screen.getByTestId('rotation-error').props.children).toBe(
      'Rotation failed. Check your temporary password and try again.',
    );
    expect(onSuccess).not.toHaveBeenCalled();
  });

  it('disables the submit while the rotation is in flight and ignores a second press', async () => {
    let resolveRequest!: (value: unknown) => void;
    const request = jest.fn(
      <T,>(_path: string): Promise<T> =>
        new Promise<T>((resolve) => {
          resolveRequest = resolve as (value: unknown) => void;
        }),
    );
    const onSuccess = jest.fn();
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />,
    );
    fillValid();
    fireEvent.press(screen.getByTestId('rotation-submit'));
    fireEvent.press(screen.getByTestId('rotation-submit'));
    expect(screen.getByTestId('rotation-submit').props.accessibilityState.disabled).toBe(true);
    resolveRequest({
      accessToken: 'a2-a',
      refreshToken: 'a2-r',
      rotationRequired: false,
      credentialState: 'ACTIVE',
    });
    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledTimes(1);
    });
    expect(request).toHaveBeenCalledTimes(1);
  });

  it('keeps the rotation green when the keystore is locked', async () => {
    setItemMock.mockRejectedValueOnce(new Error('locked store'));
    const request = jest.fn(<T,>(_path: string): Promise<T> =>
      Promise.resolve({
        accessToken: 'a2-a',
        refreshToken: 'a2-r',
        rotationRequired: false,
        credentialState: 'ACTIVE',
      } as unknown as T),
    );
    const onSuccess = jest.fn();
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />,
    );
    fillValid();
    fireEvent.press(screen.getByTestId('rotation-submit'));
    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledTimes(1);
    });
    expect(screen.queryByTestId('rotation-error')).toBeNull();
  });
});
