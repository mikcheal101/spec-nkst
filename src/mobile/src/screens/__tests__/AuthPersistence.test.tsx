/**
 * T133 [fail-first] — A1/A2 persist the AuthSession via `CredentialStore.saveSession` (FR-010).
 *
 * Scope: SignInScreen (A1) and ForcedRotationScreen (A2) must persist the
 * session on auth success (screen `onSuccess` or ApiClient hook), so a
 * sign-in followed by a restart hydrates from the keystore.
 *
 * Red proof: neither screen calls `saveSession` today, so the keystore stays
 * empty after success and `readSession` returns null — every persistence
 * assertion below fails until T133 lands.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { readSession } from '../../security/CredentialStore';
import type { ApiClient } from '../../api/client';
import { ForcedRotationScreen } from '../../features/rotation';
import { SignInScreen } from '../../features/sign-in';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  })
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;
const getItemMock = SecureStore.getItemAsync as unknown as jest.Mock;
const deleteItemMock = SecureStore.deleteItemAsync as unknown as jest.Mock;

const LIMITED_SESSION = {
  accessToken: 'a1-limited-access-t133',
  refreshToken: 'a1-limited-refresh-t133',
  rotationRequired: true,
  credentialState: 'TEMPORARY',
};

const FULL_SESSION = {
  accessToken: 'a2-full-access-t133',
  refreshToken: 'a2-full-refresh-t133',
  rotationRequired: false,
  credentialState: 'ACTIVE',
};

beforeEach(() => {
  const backingStore = new Map<string, string>();
  jest.clearAllMocks();
  setItemMock.mockImplementation(async (key: string, value: string) => {
    backingStore.set(key, value);
  });
  getItemMock.mockImplementation(async (key: string) => backingStore.get(key) ?? null);
  deleteItemMock.mockImplementation(async (key: string) => {
    backingStore.delete(key);
  });
});

describe('A1/A2 session persistence (T133, FR-010)', () => {

  it('persists the A1 limited session on sign-in success so restart hydration finds it', async () => {
    const request = jest.fn(<T,>(_path: string, _options?: unknown): Promise<T> =>
      Promise.resolve({ ...LIMITED_SESSION } as unknown as T),
    );
    const onSuccess = jest.fn();
    render(<SignInScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />);

    fireEvent.changeText(screen.getByTestId('signin-username'), 'member-019');
    fireEvent.changeText(screen.getByTestId('signin-temporary-password'), 'TempPass123!x');
    fireEvent.press(screen.getByTestId('signin-submit'));

    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledTimes(1);
    });
    expect(setItemMock).toHaveBeenCalled();
    const blobs = (setItemMock.mock.calls as Array<[string, string]>).map(([, value]) => value);
    expect(blobs.some((raw) => raw.includes('a1-limited-access-t133'))).toBe(true);
    expect(blobs.some((raw) => raw.includes('a1-limited-refresh-t133'))).toBe(true);
    // Restart hydration: the keystore now holds the session.
    const hydrated = await readSession();
    expect(hydrated).toMatchObject({
      accessToken: 'a1-limited-access-t133',
      refreshToken: 'a1-limited-refresh-t133',
    });
  });

  });

describe('A1/A2 session persistence 2', () => {
it('persists the A2 full session on rotation success so restart hydration finds it', async () => {
    const request = jest.fn(<T,>(_path: string, _options?: unknown): Promise<T> =>
      Promise.resolve({ ...FULL_SESSION } as unknown as T),
    );
    const onSuccess = jest.fn();
    render(
      <ForcedRotationScreen client={{ request } as Pick<ApiClient, 'request'>} onSuccess={onSuccess} />,
    );

    fireEvent.changeText(screen.getByTestId('rotation-current-password'), 'TempPass123!x');
    fireEvent.changeText(screen.getByTestId('rotation-new-password'), ' BrandNewPass123!x '.trim());
    fireEvent.changeText(screen.getByTestId('rotation-confirm-password'), 'BrandNewPass123!x');
    fireEvent.press(screen.getByTestId('rotation-submit'));

    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledTimes(1);
    });
    expect(setItemMock).toHaveBeenCalled();
    const blobs = (setItemMock.mock.calls as Array<[string, string]>).map(([, value]) => value);
    expect(blobs.some((raw) => raw.includes('a2-full-access-t133'))).toBe(true);
    expect(blobs.some((raw) => raw.includes('a2-full-refresh-t133'))).toBe(true);
    // Restart hydration: the keystore now holds the session.
    const hydrated = await readSession();
    expect(hydrated).toMatchObject({
      accessToken: 'a2-full-access-t133',
      refreshToken: 'a2-full-refresh-t133',
    });
  });
});
