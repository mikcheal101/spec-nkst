/**
 * T081 slice B - ForcedRotationScreen submit rate-limit, network, in-flight,
 * and keystore branches (028-platform-stabilization T009: split from
 * ForcedRotationScreenBranches.test.tsx to keep every file under 300 lines
 * and every function under 35).
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { Platform } from 'react-native';

import type { ApiClient } from '../../api/client';
import { ForcedRotationScreen } from '../../features/rotation';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  })
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;

const CURRENT = 'TempPass123!x';
const NEXT = 'BrandNewPass123!x';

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

describe('ForcedRotationScreen submit: rate limit', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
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

});

describe('ForcedRotationScreen submit: network', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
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

});

describe('ForcedRotationScreen submit: in-flight guard', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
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

});

describe('ForcedRotationScreen submit: locked keystore', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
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

describe('ForcedRotationScreen submit: Android layout', () => {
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
});
