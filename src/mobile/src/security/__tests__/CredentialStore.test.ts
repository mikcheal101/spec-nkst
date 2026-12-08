/**
 * T012 [fail-first] Mobile unit tests for `CredentialStore`.
 *
 * Scope: FR-010 (credentials in the encrypted platform keystore/keychain only),
 * FR-011 (never store passwords in unencrypted storage), research R-03
 * (`expo-secure-store` only; single module with `saveSession`, `readSession`,
 * `clearSession`; never persist a plaintext or temporary password).
 *
 * Fail-first contract: `../CredentialStore` (T015) does not exist yet, so this
 * suite MUST fail with a module-resolution error until T015 lands. The tests
 * assert behaviour through the `expo-secure-store` mock only, so they stay
 * valid regardless of the key names T015 chooses:
 *   - no plaintext password / temporary password value ever reaches the store
 *   - `clearSession` deletes every key previously written by `saveSession`
 *   - `readSession` round-trips tokens but never a password, and returns null
 *     once the session is cleared (sign-out / expiry semantics).
 *
 * Runner: Jest (plan mandates Jest + React Native Testing Library, TS strict).
 * `expo-secure-store` is mocked with an in-memory Map so `clearSession`
 * completeness is observable without touching device storage.
 */

import * as SecureStore from 'expo-secure-store';

import { clearSession, readSession, saveSession } from '../CredentialStore';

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
  // signal focused on the missing `../CredentialStore` module (T015).
  { virtual: true },
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;
const getItemMock = SecureStore.getItemAsync as unknown as jest.Mock;
const deleteItemMock = SecureStore.deleteItemAsync as unknown as jest.Mock;

// Unique sentinel secrets: scans assert these exact values never reach storage.
const ACCESS_TOKEN = 'test-access-token-abc123';
const REFRESH_TOKEN = 'test-refresh-token-xyz789';
const PLAINTEXT_PASSWORD = 'S3cr3t-Plaintext-Pw!DoNotStore-019';
const TEMPORARY_PASSWORD = 'T3mp-Provisioned-Pw!DoNotStore-019';

type SaveSessionInput = Parameters<typeof saveSession>[0];

function sessionInputWithSecrets(): SaveSessionInput {
  return {
    accessToken: ACCESS_TOKEN,
    refreshToken: REFRESH_TOKEN,
    // Password fields must be ignored/dropped by the implementation. They are
    // attached via cast so a strict `Session` type without password fields
    // still accepts this negative-test probe.
    password: PLAINTEXT_PASSWORD,
    temporaryPassword: TEMPORARY_PASSWORD,
  } as unknown as SaveSessionInput;
}

function allStoredValues(): string[] {
  return setItemMock.mock.calls.map((call: Array<unknown>) => String(call[1] ?? ''));
}

describe('CredentialStore (FR-010/FR-011, R-03)', () => {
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

  it('never persists a plaintext or temporary password to the keystore', async () => {
    await saveSession(sessionInputWithSecrets());

    expect(setItemMock).toHaveBeenCalled();
    const values = allStoredValues();
    expect(values.length).toBeGreaterThan(0);
    for (const value of values) {
      expect(value).not.toContain(PLAINTEXT_PASSWORD);
      expect(value).not.toContain(TEMPORARY_PASSWORD);
    }
    // No stored blob may even name a password field alongside a secret.
    const blob = values.join('\n');
    expect(blob).not.toMatch(/password/i);
  });

  it('round-trips tokens via expo-secure-store without ever exposing a password', async () => {
    await saveSession(sessionInputWithSecrets());

    expect(setItemMock).toHaveBeenCalled();
    const session = await readSession();

    expect(session).toMatchObject({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
    });
    expect(JSON.stringify(session ?? null)).not.toContain(PLAINTEXT_PASSWORD);
    expect(JSON.stringify(session ?? null)).not.toContain(TEMPORARY_PASSWORD);
    expect(JSON.stringify(session ?? null)).not.toMatch(/password/i);
  });

  it('clearSession removes every key written by saveSession', async () => {
    await saveSession(sessionInputWithSecrets());
    const writtenKeys = Array.from(
      new Set<string>(
        setItemMock.mock.calls.map((call: Array<unknown>) => String(call[0])),
      ),
    );
    expect(writtenKeys.length).toBeGreaterThan(0);

    await clearSession();

    const deletedKeys = deleteItemMock.mock.calls.map((call: Array<unknown>) =>
      String(call[0]),
    );
    for (const key of writtenKeys) {
      expect(deletedKeys).toContain(key);
    }
  });

  it('readSession returns null after clearSession (sign-out / expiry clears all)', async () => {
    await saveSession(sessionInputWithSecrets());
    expect(await readSession()).not.toBeNull();

    await clearSession();

    expect(await readSession()).toBeNull();
  });
});
