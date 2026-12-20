/**
 * T025 [fail-first] Mobile test for sign-out and session expiry (FR-010/FR-011, US1).
 *
 * Scope: FR-010 (credentials in the encrypted platform keystore/keychain only),
 * FR-011 (never store passwords in unencrypted storage). US1 checkpoint: sign-out
 * clears every key; session expiry clears every key too.
 *
 * Fail-first contract: `../useSignOut` (T035) does not exist yet, so this suite
 * MUST fail with a module-resolution error (TS2307) until T035 lands. The tests
 * assert behaviour through the `expo-secure-store` mock only, so they stay valid
 * regardless of the key names `CredentialStore` (T015) uses:
 *   - `signOut()` deletes every key previously written by `saveSession`, and
 *     `readSession` returns null afterwards
 *   - `handleSessionExpiry(token)` deletes every key previously written by
 *     `saveSession`, and `readSession` returns null afterwards
 *   - both are safe when no session is stored (null stays null, no throw)
 *
 * Expected T035 contract under test:
 *   - `useSignOut()` hook returns `{ signOut, handleSessionExpiry }`
 *   - both callbacks invoke `CredentialStore.clearSession` (T015)
 *
 * Runner: Jest + React Native Testing Library per plan.md (R-08). Strict TS.
 * `expo-secure-store` is mocked with an in-memory Map so key completeness is
 * observable without touching device storage.
 */

import * as SecureStore from 'expo-secure-store';
import { act, render, renderHook, screen } from '@testing-library/react-native';

import { readSession, saveSession } from '../../security/CredentialStore';
import { StatusScreen } from '../../features/status';
import type { VerificationStatusObject } from '../../api/types';
import { useSignOut } from '../useSignOut';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  }),
  // Virtual: `expo-secure-store` is a pinned package.json dependency (T002)
  // backed by native code that is not installed/resolvable in this runner,
  // and the mock fully stands in for it. Virtual mocking keeps the fail-first
  // signal focused on the missing `../useSignOut` module (T035).
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;
const getItemMock = SecureStore.getItemAsync as unknown as jest.Mock;
const deleteItemMock = SecureStore.deleteItemAsync as unknown as jest.Mock;

const ACCESS_TOKEN = 'test-access-token-abc123';
const REFRESH_TOKEN = 'test-refresh-token-xyz789';

function writtenKeys(): string[] {
  return Array.from(
    new Set<string>(setItemMock.mock.calls.map((call: Array<unknown>) => String(call[0]))),
  );
}

function deletedKeys(): string[] {
  return deleteItemMock.mock.calls.map((call: Array<unknown>) => String(call[0]));
}

/** In-memory SecureStore so key completeness is observable. */
function resetKeystore(): void {
  const backingStore = new Map<string, string>();
  jest.clearAllMocks();
  setItemMock.mockImplementation(async (key: string, value: string) => {
    backingStore.set(key, value);
  });
  getItemMock.mockImplementation(async (key: string) => backingStore.get(key) ?? null);
  deleteItemMock.mockImplementation(async (key: string) => {
    backingStore.delete(key);
  });
}

describe('useSignOut (FR-010/FR-011, US1)', () => {
  beforeEach(resetKeystore);

  it('exposes signOut and handleSessionExpiry callbacks', () => {
    const { result } = renderHook(() => useSignOut());

    expect(typeof result.current.signOut).toBe('function');
    expect(typeof result.current.handleSessionExpiry).toBe('function');
  });

  it('signOut removes every CredentialStore key written by saveSession', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const keys = writtenKeys();
    expect(keys.length).toBeGreaterThan(0);

    const { result } = renderHook(() => useSignOut());
    let cleared = false;
    await act(async () => {
      cleared = await result.current.signOut();
    });

    expect(cleared).toBe(true);
    const deleted = deletedKeys();
    for (const key of keys) {
      expect(deleted).toContain(key);
    }
    expect(await readSession()).toBeNull();
  });

});

describe('useSignOut: expiry clears every key', () => {
  beforeEach(resetKeystore);

  it('handleSessionExpiry removes every CredentialStore key written by saveSession', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const keys = writtenKeys();
    expect(keys.length).toBeGreaterThan(0);

    const { result } = renderHook(() => useSignOut());
    await act(async () => {
      await result.current.handleSessionExpiry(ACCESS_TOKEN);
    });

    const deleted = deletedKeys();
    for (const key of keys) {
      expect(deleted).toContain(key);
    }
    expect(await readSession()).toBeNull();
  });

});

describe('useSignOut: empty store and expiry state', () => {
  beforeEach(resetKeystore);

  it('signOut and handleSessionExpiry are safe when no session is stored', async () => {
    expect(await readSession()).toBeNull();

    const { result } = renderHook(() => useSignOut());
    await act(async () => {
      await result.current.signOut();
    });
    await act(async () => {
      await result.current.handleSessionExpiry(ACCESS_TOKEN);
    });

    expect(await readSession()).toBeNull();
  });

  it('starts unexpired; handleSessionExpiry marks sessionExpired while signOut resets it', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });

    const { result } = renderHook(() => useSignOut());
    expect(result.current.sessionExpired).toBe(false);

    await act(async () => {
      await result.current.handleSessionExpiry(ACCESS_TOKEN);
    });
    expect(result.current.sessionExpired).toBe(true);
    expect(await readSession()).toBeNull();

    await act(async () => {
      await result.current.signOut();
    });
    expect(result.current.sessionExpired).toBe(false);
    expect(await readSession()).toBeNull();
  });

});

describe('useSignOut: keystore clear failures', () => {
  beforeEach(resetKeystore);

  it('retries once and completes when the keystore recovers', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const onCleared = jest.fn();
    const { result } = renderHook(() => useSignOut({ onCleared }));
    deleteItemMock.mockRejectedValueOnce(new Error('keystore locked'));
    await act(async () => {
      await result.current.handleSessionExpiry(ACCESS_TOKEN);
    });
    expect(onCleared).toHaveBeenCalledTimes(1);
    expect(result.current.sessionExpired).toBe(true);
    expect(await readSession()).toBeNull();
  });

  it('keeps the session and never claims it is gone when every clear attempt fails', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const onCleared = jest.fn();
    const { result } = renderHook(() => useSignOut({ onCleared }));
    deleteItemMock.mockRejectedValue(new Error('keystore locked'));
    await act(async () => {
      await result.current.handleSessionExpiry(ACCESS_TOKEN);
    });
    expect(onCleared).not.toHaveBeenCalled();
    expect(result.current.sessionExpired).toBe(false);
    expect((await readSession())?.accessToken).toBe(ACCESS_TOKEN);
  });
});

describe('useSignOut: signOut clear failures', () => {
  beforeEach(resetKeystore);

  it('resolves false from signOut when every clear attempt fails', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const onCleared = jest.fn();
    const { result } = renderHook(() => useSignOut({ onCleared }));
    deleteItemMock.mockRejectedValue(new Error('keystore locked'));

    let cleared = true;
    await act(async () => {
      cleared = await result.current.signOut();
    });

    expect(cleared).toBe(false);
    expect(onCleared).not.toHaveBeenCalled();
    expect((await readSession())?.accessToken).toBe(ACCESS_TOKEN);
  });

  it('keeps the expiry shell when signOut cannot clear the session', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const { result } = renderHook(() => useSignOut());
    await act(async () => {
      await result.current.handleSessionExpiry(ACCESS_TOKEN);
    });
    expect(result.current.sessionExpired).toBe(true);

    deleteItemMock.mockRejectedValue(new Error('keystore locked'));
    let cleared = true;
    await act(async () => {
      cleared = await result.current.signOut();
    });

    // The expired session stays in memory/keystore: dropping the expiry
    // state would swap the expiry shell for the main shell.
    expect(cleared).toBe(false);
    expect(result.current.sessionExpired).toBe(true);
  });

});

describe('useSignOut: session-expired no-leak proof', () => {
  beforeEach(resetKeystore);

  it('sessionExpired renders the sign-in branch with no restricted data (T092 no-leak proof)', async () => {
    await saveSession({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN });
    const { result } = renderHook(() => useSignOut());
    await act(async () => {
      await result.current.handleSessionExpiry(ACCESS_TOKEN);
    });
    expect(result.current.sessionExpired).toBe(true);

    // A verified status would normally unlock restricted features; with
    // sessionExpired the screen must require sign-in again instead and
    // expose nothing restricted (verification-contract 4.4 UNAUTHENTICATED).
    const verified: VerificationStatusObject = {
      status: 'verified',
      effectiveTime: '2026-12-07T10:00:00.000Z',
      reasons: [],
      correctionSteps: [],
      churchId: 'church-019-a',
    };
    render(<StatusScreen status={verified} sessionExpired={result.current.sessionExpired} />);
    expect(screen.getByTestId('session-expired')).toBeTruthy();
    expect(screen.getByTestId('sign-in-button')).toBeTruthy();
    expect(screen.getByText(/your session has expired/i)).toBeTruthy();
    expect(screen.queryByTestId('verified-access')).toBeNull();
    expect(screen.queryByTestId('rejection-reasons')).toBeNull();
  });
});
