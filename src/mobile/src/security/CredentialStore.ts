/**
 * T015 CredentialStore — encrypted session persistence (FR-010/FR-011, R-03).
 * T134: the blob also carries the rotation gate (`rotationRequired` plus
 * `credentialState`) under a versioned key (`SESSION_KEY`, v2), so restart
 * hydration restores a stored LIMITED session as limited instead of
 * escalating it client-side to full access. Tokens-only saves and legacy v1
 * blobs hydrate to LIMITED fail-closed (`rotationRequired: true`,
 * `credentialState: 'TEMPORARY'`); the server stays authoritative and
 * corrects any drift with `403 ROTATION_REQUIRED`.
 *
 * Single shared iOS/Android module backed ONLY by `expo-secure-store`
 * (the encrypted platform keystore/keychain). No other storage backend
 * (AsyncStorage, SQLite, files, in-memory caches) is used here.
 *
 * Secret hygiene: only tokens/session fields are persisted. Any
 * password-like fields (`password`, `temporaryPassword`, …) present on a
 * caller-supplied object are dropped — never serialized, never passed to
 * the keystore. Stored blobs never contain a `password` field name.
 */

import * as SecureStore from 'expo-secure-store';

import type { CredentialState } from '../api/types';

/** Session fields accepted by {@link saveSession}. No password fields. */
export interface SaveSessionInput {
  readonly accessToken: string;
  readonly refreshToken: string;
  /**
   * T134 gate fields. Absent values default fail-closed to LIMITED
   * (`rotationRequired: true`, `credentialState: 'TEMPORARY'`), so a partial
   * save can never escalate a session client-side.
   */
  readonly rotationRequired?: boolean;
  readonly credentialState?: CredentialState;
}

/** Session returned by {@link readSession}. Tokens plus the gate, never a password. */
export interface PersistedSession {
  readonly accessToken: string;
  readonly refreshToken: string;
  readonly rotationRequired: boolean;
  readonly credentialState: CredentialState;
}

/**
 * Sole keystore key holding the serialized v2 session blob (T134: versioned
 * because the shape grew the gate fields; the legacy v1 key below stays
 * readable for migration).
 */
const SESSION_KEY = 'nkst.member.session.v2';

/** Pre-T134 key holding a tokens-only blob; read (fail-closed) and cleared, never written. */
const LEGACY_SESSION_KEY_V1 = 'nkst.member.session.v1';

/** Every key this module may have written; `clearSession` deletes all of them. */
const SESSION_KEYS: readonly string[] = [SESSION_KEY, LEGACY_SESSION_KEY_V1];

/**
 * Serializes keystore mutations (Odin round 8): a save issued while a clear
 * is in flight runs after it, so a slow clear can never delete a newer
 * session. Reads stay unserialized (they never mutate).
 */
let mutationQueue: Promise<unknown> = Promise.resolve();

function serialize<T>(operation: () => Promise<T>): Promise<T> {
  const run = mutationQueue.then(operation);
  mutationQueue = run.then(
    () => undefined,
    () => undefined,
  );
  return run;
}

interface SessionBlobV2 {
  readonly version: 2;
  readonly accessToken: string;
  readonly refreshToken: string;
  readonly rotationRequired: boolean;
  readonly credentialState: CredentialState;
}

interface SessionBlobV1 {
  readonly accessToken: string;
  readonly refreshToken: string;
}

function isNonEmptyString(value: unknown): value is string {
  return typeof value === 'string' && value.length > 0;
}

function isCredentialState(value: unknown): value is CredentialState {
  return value === 'TEMPORARY' || value === 'ACTIVE' || value === 'EXPIRED';
}

function tokensOf(value: Record<string, unknown>): SessionBlobV1 | null {
  if (!isNonEmptyString(value.accessToken) || !isNonEmptyString(value.refreshToken)) {
    return null;
  }
  return { accessToken: value.accessToken, refreshToken: value.refreshToken };
}

function isSessionBlobV2(value: unknown): value is SessionBlobV2 {
  if (typeof value !== 'object' || value === null) {
    return false;
  }
  const record = value as Record<string, unknown>;
  return (
    record.version === 2 &&
    tokensOf(record) !== null &&
    typeof record.rotationRequired === 'boolean' &&
    isCredentialState(record.credentialState)
  );
}

function isSessionBlobV1(value: unknown): value is SessionBlobV1 {
  if (typeof value !== 'object' || value === null) {
    return false;
  }
  return tokensOf(value as Record<string, unknown>) !== null;
}

/**
 * Fail-closed gate defaults: a partial save hydrates as LIMITED, never full.
 * T186 invariant: whenever `credentialState` is not `ACTIVE`, `rotationRequired`
 * is forced to `true` — a `{ rotationRequired: false, credentialState:
 * 'TEMPORARY' }` pair can never persist or hydrate as full access.
 */
function gateOf(session: SaveSessionInput): { rotationRequired: boolean; credentialState: CredentialState } {
  const credentialState = isCredentialState(session.credentialState) ? session.credentialState : 'TEMPORARY';
  return {
    rotationRequired:
      credentialState === 'ACTIVE'
        ? (typeof session.rotationRequired === 'boolean' ? session.rotationRequired : true)
        : true,
    credentialState,
  };
}

/**
 * Persist the session tokens plus the rotation gate in the encrypted
 * keystore (T134: v2 blob under {@link SESSION_KEY}).
 *
 * Only `accessToken`/`refreshToken`/`rotationRequired`/`credentialState` are
 * extracted and stored. Any extra properties on the input (notably
 * password-like fields) are ignored and never reach the keystore. Absent
 * gate fields default fail-closed to LIMITED.
 */
export async function saveSession(session: SaveSessionInput): Promise<void> {
  await serialize(() => writeSession(session));
}

/** Queued write behind any in-flight clear (see {@link serialize}). */
async function writeSession(session: SaveSessionInput): Promise<void> {
  if (!isNonEmptyString(session.accessToken) || !isNonEmptyString(session.refreshToken)) {
    throw new Error('saveSession requires non-empty accessToken and refreshToken; nothing was written.');
  }
  const gate = gateOf(session);
  const blob: SessionBlobV2 = {
    version: 2,
    accessToken: session.accessToken,
    refreshToken: session.refreshToken,
    rotationRequired: gate.rotationRequired,
    credentialState: gate.credentialState,
  };
  await SecureStore.setItemAsync(SESSION_KEY, JSON.stringify(blob));
}

/**
 * Read the persisted session, or `null` when absent/invalid/cleared.
 * A v2 blob restores its stored gate exactly; a legacy v1 tokens-only blob
 * hydrates to LIMITED fail-closed (T134: never escalate client-side - the
 * server corrects drift with authoritative `403 ROTATION_REQUIRED`).
 * Never returns password material - only tokens plus the gate are stored
 * or returned.
 */
export async function readSession(): Promise<PersistedSession | null> {
  const raw = await SecureStore.getItemAsync(SESSION_KEY);
  if (raw !== null) return v2SessionOf(parseStored(raw));
  const legacyRaw = await SecureStore.getItemAsync(LEGACY_SESSION_KEY_V1);
  if (legacyRaw === null) return null;
  return legacySessionOf(parseStored(legacyRaw));
}

/** JSON parse that maps a malformed blob to null (treated as invalid). */
function parseStored(raw: string): unknown {
  try {
    return JSON.parse(raw) as unknown;
  } catch {
    return null;
  }
}

/** Restores a v2 blob, enforcing the T186 gate invariant on the read path. */
function v2SessionOf(parsed: unknown): PersistedSession | null {
  if (!isSessionBlobV2(parsed)) return null;
  return {
    accessToken: parsed.accessToken,
    refreshToken: parsed.refreshToken,
    // T186: a stale blob pairing `rotationRequired: false` with a non-ACTIVE
    // state hydrates as LIMITED.
    rotationRequired: parsed.credentialState === 'ACTIVE' ? parsed.rotationRequired : true,
    credentialState: parsed.credentialState,
  };
}

/** Hydrates a legacy tokens-only blob as LIMITED, fail-closed. */
function legacySessionOf(parsed: unknown): PersistedSession | null {
  if (!isSessionBlobV1(parsed)) return null;
  return {
    accessToken: parsed.accessToken,
    refreshToken: parsed.refreshToken,
    rotationRequired: true,
    credentialState: 'TEMPORARY',
  };
}

/**
 * Delete every key previously written by {@link saveSession} (plus the
 * legacy v1 key; sign-out / expiry semantics). Afterwards `readSession`
 * returns null.
 */
export async function clearSession(): Promise<void> {
  await serialize(async () => {
    for (const key of SESSION_KEYS) {
      await SecureStore.deleteItemAsync(key);
    }
  });
}
