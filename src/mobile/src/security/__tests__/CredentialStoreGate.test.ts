/**
 * T134 [fail-first] — `CredentialStore` persists + restores `rotationRequired`
 * plus `credentialState`, defaulting hydration to fail-closed LIMITED (FR-010).
 *
 * Scope: hydration hardcodes `{ rotationRequired: false, credentialState:
 * 'ACTIVE' }`, so a stored LIMITED session escalates client-side until the
 * server corrects it with 403. Decided behavior (pinned here): the gate
 * travels in the blob under a versioned key (`nkst.member.session.v2`); a
 * tokens-only save or a legacy `v1` blob hydrates to LIMITED fail-closed
 * (`rotationRequired: true`, `credentialState: 'TEMPORARY'`).
 *
 * Red proof: `saveSession` drops the gate fields and `readSession` returns
 * tokens only, so every gate assertion below fails until T134 lands.
 */

import * as SecureStore from 'expo-secure-store';

import { clearSession, readSession, saveSession } from '../CredentialStore';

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

const LEGACY_SESSION_KEY_V1 = 'nkst.member.session.v1';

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

describe('CredentialStore gate persistence (T134, FR-010): round-trip', () => {
  beforeEach(resetKeystore);

  it('round-trips a LIMITED session gate exactly', async () => {
    await saveSession({
      accessToken: 'limited-access-t134',
      refreshToken: 'limited-refresh-t134',
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });

    const hydrated = await readSession();
    expect(hydrated).toMatchObject({
      accessToken: 'limited-access-t134',
      refreshToken: 'limited-refresh-t134',
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
  });

  it('round-trips a full ACTIVE session gate exactly', async () => {
    await saveSession({
      accessToken: 'full-access-t134',
      refreshToken: 'full-refresh-t134',
      rotationRequired: false,
      credentialState: 'ACTIVE',
    });

    const hydrated = await readSession();
    expect(hydrated).toMatchObject({
      accessToken: 'full-access-t134',
      refreshToken: 'full-refresh-t134',
      rotationRequired: false,
      credentialState: 'ACTIVE',
    });
  });

});

describe('CredentialStore gate persistence (T134): fail-closed defaults', () => {
  beforeEach(resetKeystore);

  it('defaults a tokens-only save to LIMITED fail-closed', async () => {
    await saveSession({
      accessToken: 'bare-access-t134',
      refreshToken: 'bare-refresh-t134',
    });

    const hydrated = await readSession();
    expect(hydrated).toMatchObject({
      accessToken: 'bare-access-t134',
      refreshToken: 'bare-refresh-t134',
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
  });

  it('hydrates a legacy v1 tokens-only blob to LIMITED fail-closed (no escalation)', async () => {
    await setItemMock(
      LEGACY_SESSION_KEY_V1,
      JSON.stringify({ accessToken: 'legacy-access-t134', refreshToken: 'legacy-refresh-t134' }),
    );

    const hydrated = await readSession();
    expect(hydrated).toMatchObject({
      accessToken: 'legacy-access-t134',
      refreshToken: 'legacy-refresh-t134',
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
  });

});

describe('CredentialStore gate persistence (T134): invariants and clearing', () => {
  beforeEach(resetKeystore);

  it('T186 forces rotationRequired=true whenever credentialState is not ACTIVE', async () => {
    await saveSession({
      accessToken: 'mismatch-access-t186',
      refreshToken: 'mismatch-refresh-t186',
      rotationRequired: false,
      credentialState: 'TEMPORARY',
    });
    const hydrated = await readSession();
    expect(hydrated).toMatchObject({
      accessToken: 'mismatch-access-t186',
      refreshToken: 'mismatch-refresh-t186',
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
  });

  it('T197 saveSession throws on empty tokens and writes nothing', async () => {
    await expect(
      saveSession({ accessToken: '', refreshToken: 'refresh-t197' }),
    ).rejects.toThrow();
    await expect(
      saveSession({ accessToken: 'access-t197', refreshToken: '' }),
    ).rejects.toThrow();
    expect(setItemMock).not.toHaveBeenCalled();
  });

});

describe('CredentialStore gate persistence (T134): clear', () => {
  beforeEach(resetKeystore);

  it('clearSession removes versioned and legacy keys so hydration finds nothing', async () => {
    await saveSession({
      accessToken: 'clear-access-t134',
      refreshToken: 'clear-refresh-t134',
      rotationRequired: false,
      credentialState: 'ACTIVE',
    });
    await setItemMock(
      LEGACY_SESSION_KEY_V1,
      JSON.stringify({ accessToken: 'legacy-access-t134', refreshToken: 'legacy-refresh-t134' }),
    );

    await clearSession();

    expect(await readSession()).toBeNull();
    const deleted = (deleteItemMock.mock.calls as Array<[string]>).map(([key]) => key);
    expect(deleted).toContain(LEGACY_SESSION_KEY_V1);
  });
});
