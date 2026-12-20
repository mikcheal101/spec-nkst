/**
 * T081 slice A - branch coverage for `../client` paths that `client.test.ts`
 * leaves cold: `sessionPersistOf`, `sessionTokensOf`, and the
 * `headersOf`/`createGlobalFetcher` header matrix.
 *
 * Every case asserts an observable outcome (persisted gate pair, forwarded
 * headers) against the contract shapes in
 * `specs/019-member-mobile-onboarding/contracts/auth-contract.md`. No network
 * is touched: all transports are stubbed.
 *
 * Request plumbing and rate-limit branches live in clientRequestBranches.test.ts
 * (028-platform-stabilization T009: split to keep every file under 300 lines
 * and every function under 35).
 */

import { createGlobalFetcher, sessionPersistOf, sessionTokensOf } from '../client';

const fetchSlot = globalThis as unknown as { fetch?: unknown };
let previousFetch: unknown;

beforeEach(() => {
  previousFetch = fetchSlot.fetch;
});

afterEach(() => {
  if (previousFetch === undefined) {
    delete fetchSlot.fetch;
  } else {
    fetchSlot.fetch = previousFetch;
  }
});

describe('client sessionPersistOf: non-record and tokenless bodies', () => {
  it('returns null for non-record and tokenless bodies', () => {
    expect(sessionPersistOf(null)).toBeNull();
    expect(sessionPersistOf('tokens')).toBeNull();
    expect(sessionPersistOf({})).toBeNull();
    expect(sessionPersistOf({ draft: {} })).toBeNull();
    expect(sessionPersistOf({ accessToken: 'only-access' })).toBeNull();
  });
});

describe('client sessionPersistOf: fail-closed defaults', () => {
  it('defaults a tokens-only body to LIMITED fail-closed', () => {
    expect(
      sessionPersistOf({ accessToken: 'a', refreshToken: 'r' }),
    ).toEqual({
      accessToken: 'a',
      refreshToken: 'r',
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
  });
});

describe('client sessionPersistOf: ACTIVE pair', () => {
  it('restores a full ACTIVE pair exactly', () => {
    expect(
      sessionPersistOf({
        accessToken: 'a',
        refreshToken: 'r',
        rotationRequired: false,
        credentialState: 'ACTIVE',
      }),
    ).toEqual({
      accessToken: 'a',
      refreshToken: 'r',
      rotationRequired: false,
      credentialState: 'ACTIVE',
    });
  });
});

describe('client sessionPersistOf: ACTIVE stays LIMITED without explicit false', () => {
  it('keeps an ACTIVE session LIMITED unless rotationRequired is an explicit boolean false', () => {
    expect(
      sessionPersistOf({ accessToken: 'a', refreshToken: 'r', credentialState: 'ACTIVE' }),
    ).toMatchObject({ rotationRequired: true, credentialState: 'ACTIVE' });
    expect(
      sessionPersistOf({
        accessToken: 'a',
        refreshToken: 'r',
        rotationRequired: 'yes',
        credentialState: 'ACTIVE',
      }),
    ).toMatchObject({ rotationRequired: true, credentialState: 'ACTIVE' });
    expect(
      sessionPersistOf({
        accessToken: 'a',
        refreshToken: 'r',
        rotationRequired: true,
        credentialState: 'ACTIVE',
      }),
    ).toMatchObject({ rotationRequired: true, credentialState: 'ACTIVE' });
  });
});

describe('client sessionPersistOf: T186 invariant', () => {
  it('forces rotationRequired=true for every non-ACTIVE credentialState (T186)', () => {
    for (const credentialState of ['TEMPORARY', 'EXPIRED'] as const) {
      expect(
        sessionPersistOf({
          accessToken: 'a',
          refreshToken: 'r',
          rotationRequired: false,
          credentialState,
        }),
      ).toEqual({
        accessToken: 'a',
        refreshToken: 'r',
        rotationRequired: true,
        credentialState,
      });
    }
  });

  it('treats an unknown credentialState as TEMPORARY fail-closed', () => {
    expect(
      sessionPersistOf({
        accessToken: 'a',
        refreshToken: 'r',
        rotationRequired: false,
        credentialState: 'STALE',
      }),
    ).toEqual({
      accessToken: 'a',
      refreshToken: 'r',
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
  });
});

describe('client sessionTokensOf remaining edges', () => {
  it('rejects an empty refresh token and non-string tokens', () => {
    expect(sessionTokensOf({ accessToken: 'a', refreshToken: '' })).toBeNull();
    expect(sessionTokensOf({ accessToken: 42, refreshToken: 'r' })).toBeNull();
    expect(sessionTokensOf({ accessToken: 'a' })).toBeNull();
  });
});

describe('client createGlobalFetcher: forwarding', () => {
  it('forwards method, headers, and body to the platform fetch', async () => {
    let seen: { input: unknown; init: unknown } | null = null;
    fetchSlot.fetch = async (input: unknown, init: unknown) => {
      seen = { input, init };
      return { status: 200, headers: undefined, json: async () => ({ ok: true }) };
    };
    const response = await createGlobalFetcher()('https://api.test/x', {
      method: 'POST',
      headers: { Authorization: 'Bearer abc' },
      body: '{}',
    });
    expect(response).toEqual({ status: 200, headers: undefined, body: { ok: true } });
    expect(seen).toEqual({
      input: 'https://api.test/x',
      init: {
        method: 'POST',
        headers: { Authorization: 'Bearer abc' },
        body: '{}',
      },
    });
  });
});

describe('client createGlobalFetcher: header mapping', () => {
  it('maps plain-object headers and drops non-string values', async () => {
    fetchSlot.fetch = async () => ({
      status: 200,
      headers: { 'Retry-After': '45', 'X-Skip': 42 } as unknown as Record<string, string>,
      json: async () => ({}),
    });
    const response = await createGlobalFetcher()('https://api.test/x');
    expect(response.headers).toEqual({ 'Retry-After': '45' });
  });

  it('maps Headers-like forEach headers and skips non-string entries', async () => {
    const headersLike = {
      forEach(callback: (value: unknown, key: unknown) => void): void {
        callback('keep-me', 'x-keep');
        callback(42, 'x-skip-value');
        callback('skip-me', 7);
      },
    };
    fetchSlot.fetch = async () => ({
      status: 200,
      headers: headersLike,
      json: async () => ({}),
    });
    const response = await createGlobalFetcher()('https://api.test/x');
    expect(response.headers).toEqual({ 'x-keep': 'keep-me' });
  });
});

describe('client createGlobalFetcher: absent headers', () => {
  it('resolves undefined headers for missing, null, and non-object header slots', async () => {
    for (const headers of [undefined, null, 42] as const) {
      fetchSlot.fetch = async () => ({ status: 200, headers, json: async () => ({}) });
      const response = await createGlobalFetcher()('https://api.test/x');
      expect(response.headers).toBeUndefined();
      expect(response.body).toEqual({});
    }
  });
});

describe('client createGlobalFetcher: non-JSON body', () => {
  it('resolves an empty body when the payload is not JSON', async () => {
    fetchSlot.fetch = async () => ({
      status: 200,
      headers: undefined,
      json: async (): Promise<unknown> => {
        throw new Error('not JSON');
      },
    });
    const response = await createGlobalFetcher()('https://api.test/x');
    expect(response.body).toEqual({});
  });
});
