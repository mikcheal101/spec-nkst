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

/**
 * T081 slice A: reinstalls a fresh in-memory keystore and drops every stale
 * mock implementation. `mockReset` clears implementations as well as call
 * history, so a leaked implementation from an earlier registry load can
 * never silently swallow writes (the 0-writes round-trip failure mode).
 */
function resetBackingStore(): void {
  const backingStore = new Map<string, string>();
  setItemMock.mockReset();
  getItemMock.mockReset();
  deleteItemMock.mockReset();
  setItemMock.mockImplementation(async (key: string, value: string) => {
    backingStore.set(key, value);
  });
  getItemMock.mockImplementation(async (key: string) => backingStore.get(key) ?? null);
  deleteItemMock.mockImplementation(async (key: string) => {
    backingStore.delete(key);
  });
}

describe('CredentialStore (FR-010/FR-011, R-03)', () => {
  beforeEach(() => {
    // T081 hardening: `mockReset` (not just `mockClear`) guarantees no
    // implementation leaks in from a previously loaded module registry
    // (worker reuse / `--watch`), which previously surfaced as round-trip
    // failures with the SecureStore mock recording 0 writes. Fresh
    // implementations close over a fresh backing store immediately below,
    // so every test starts from a known-good in-memory keystore.
    resetBackingStore();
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

});

describe('CredentialStore: clearing (FR-010/FR-011)', () => {
  beforeEach(() => {
    resetBackingStore();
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

/** Pre-T134 key: readable fail-closed, never written (see `CredentialStore` docs). */
const LEGACY_SESSION_KEY_V1 = 'nkst.member.session.v1';

describe('CredentialStore branch coverage (T081 slice A)', () => {
  beforeEach(() => {
    resetBackingStore();
  });

  it('rejects an empty access token and writes nothing', async () => {
    await expect(
      saveSession({ accessToken: '', refreshToken: REFRESH_TOKEN }),
    ).rejects.toThrow(/non-empty accessToken/);
    expect(setItemMock).not.toHaveBeenCalled();
  });

  it('rejects an empty refresh token and writes nothing', async () => {
    await expect(
      saveSession({ accessToken: ACCESS_TOKEN, refreshToken: '' }),
    ).rejects.toThrow(/non-empty accessToken/);
    expect(setItemMock).not.toHaveBeenCalled();
  });

});

describe('CredentialStore: gate round-trip (T081 slice A)', () => {
  beforeEach(() => {
    resetBackingStore();
  });

  it('restores a full ACTIVE session exactly', async () => {
    await saveSession({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
      rotationRequired: false,
      credentialState: 'ACTIVE',
    });

    expect(await readSession()).toEqual({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
      rotationRequired: false,
      credentialState: 'ACTIVE',
    });
  });

  it('keeps an explicit rotationRequired:true on an ACTIVE save', async () => {
    await saveSession({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
      rotationRequired: true,
      credentialState: 'ACTIVE',
    });

    expect(await readSession()).toEqual({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
      rotationRequired: true,
      credentialState: 'ACTIVE',
    });
  });

});

describe('CredentialStore: fail-closed gate defaults (T081 slice A)', () => {
  beforeEach(() => {
    resetBackingStore();
  });

  it('defaults an ACTIVE save without rotationRequired to LIMITED (never escalate)', async () => {
    await saveSession({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
      credentialState: 'ACTIVE',
    });

    expect(await readSession()).toEqual({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
      rotationRequired: true,
      credentialState: 'ACTIVE',
    });
  });

  it('coerces an unknown credentialState to TEMPORARY fail-closed', async () => {
    await saveSession({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
      rotationRequired: false,
      credentialState: 'STALE',
    } as unknown as SaveSessionInput);

    expect(await readSession()).toEqual({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
  });

});

describe('CredentialStore: T186 invariant on save (T081 slice A)', () => {
  beforeEach(() => {
    resetBackingStore();
  });

  it('round-trips an EXPIRED session gate exactly', async () => {
    await saveSession({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
      rotationRequired: true,
      credentialState: 'EXPIRED',
    });

    expect(await readSession()).toEqual({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
      rotationRequired: true,
      credentialState: 'EXPIRED',
    });
  });

  it('forces rotationRequired=true when EXPIRED is saved as full access (T186)', async () => {
    await saveSession({
      accessToken: ACCESS_TOKEN,
      refreshToken: REFRESH_TOKEN,
      rotationRequired: false,
      credentialState: 'EXPIRED',
    });

    expect(await readSession()).toMatchObject({
      rotationRequired: true,
      credentialState: 'EXPIRED',
    });
  });

});

describe('CredentialStore: invalid v2 blobs (T081 slice A)', () => {
  beforeEach(() => {
    resetBackingStore();
  });

  it('returns null on a fresh install where neither slot holds a blob', async () => {
    expect(await readSession()).toBeNull();
    expect(getItemMock).toHaveBeenCalledTimes(2);
  });

  it('returns null when the versioned blob is not JSON', async () => {
    await saveSession(sessionInputWithSecrets());
    const key = String(setItemMock.mock.calls[0]?.[0]);

    await setItemMock(key, 'not-json{{{');
    expect(await readSession()).toBeNull();
  });

  it('returns null for a non-object versioned blob without consulting legacy', async () => {
    await saveSession(sessionInputWithSecrets());
    const key = String(setItemMock.mock.calls[0]?.[0]);

    await setItemMock(key, '42');
    expect(await readSession()).toBeNull();
    expect(getItemMock.mock.calls.map((call: Array<unknown>) => String(call[0]))).toEqual([key]);

    await setItemMock(key, 'null');
    expect(await readSession()).toBeNull();
    expect(getItemMock.mock.calls.map((call: Array<unknown>) => String(call[0]))).toEqual([
      key,
      key,
    ]);
  });

});

describe('CredentialStore: versionless blobs (T081 slice A)', () => {
  beforeEach(() => {
    resetBackingStore();
  });

  it('returns null for a well-formed but versionless blob without consulting legacy', async () => {
    await saveSession(sessionInputWithSecrets());
    const key = String(setItemMock.mock.calls[0]?.[0]);

    await setItemMock(
      key,
      JSON.stringify({ accessToken: ACCESS_TOKEN, refreshToken: REFRESH_TOKEN }),
    );
    expect(await readSession()).toBeNull();
    expect(getItemMock.mock.calls.map((call: Array<unknown>) => String(call[0]))).toEqual([key]);
  });

});

describe('CredentialStore: legacy v1 blobs (T081 slice A)', () => {
  beforeEach(() => {
    resetBackingStore();
  });

  it('returns null when the legacy blob is not JSON', async () => {
    await setItemMock(LEGACY_SESSION_KEY_V1, 'not-json{{{');

    expect(await readSession()).toBeNull();
  });

  it('returns null when the legacy blob carries empty or missing tokens', async () => {
    await setItemMock(
      LEGACY_SESSION_KEY_V1,
      JSON.stringify({ accessToken: '', refreshToken: REFRESH_TOKEN }),
    );
    expect(await readSession()).toBeNull();

    await setItemMock(
      LEGACY_SESSION_KEY_V1,
      JSON.stringify({ accessToken: ACCESS_TOKEN }),
    );
    expect(await readSession()).toBeNull();
  });

  it('returns null when the legacy blob is not an object', async () => {
    await setItemMock(LEGACY_SESSION_KEY_V1, '"just-a-string"');
    expect(await readSession()).toBeNull();

    await setItemMock(LEGACY_SESSION_KEY_V1, 'null');
    expect(await readSession()).toBeNull();
  });
});
