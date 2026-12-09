/**
 * T081 slice A — branch coverage for `../client` paths that `client.test.ts`
 * leaves cold: `sessionPersistOf`, the `headersOf`/`createGlobalFetcher`
 * header matrix, the `withRateLimitWait` precedence chain, auth-path routing
 * edge shapes, and the gate-sync early exits.
 *
 * Every case asserts an observable outcome (persisted gate pair, thrown
 * denial body, forwarded URL/headers, stored gate) against the contract
 * shapes in `specs/019-member-mobile-onboarding/contracts/auth-contract.md`.
 * No network is touched: all transports are stubbed.
 */

import {
  ApiClient,
  FIRST_LOGIN_OPERATION_PATH,
  ROTATION_OPERATION_PATH,
  ROTATION_ROUTE,
  ROTATION_STATUS_PATH,
  createGlobalFetcher,
  sessionPersistOf,
  sessionTokensOf,
} from '../client';

type StubResponse = {
  status: number;
  headers?: Record<string, string>;
  body: unknown;
};
type StubFetch = (url: string, init?: { method?: string; headers?: Record<string, string>; body?: string | FormData }) => Promise<StubResponse>;

type SessionPayload = {
  accessToken: string;
  refreshToken: string;
  rotationRequired: boolean;
  credentialState: 'TEMPORARY' | 'ACTIVE' | 'EXPIRED';
};

const LIMITED: SessionPayload = {
  accessToken: 'limited-access-t081',
  refreshToken: 'limited-refresh-t081',
  rotationRequired: true,
  credentialState: 'TEMPORARY',
};

const FULL: SessionPayload = {
  accessToken: 'full-access-t081',
  refreshToken: 'full-refresh-t081',
  rotationRequired: false,
  credentialState: 'ACTIVE',
};

function makeStubFetch(responses: StubResponse[]): {
  fetch: StubFetch;
  calls: Array<{ url: string; init?: { method?: string; headers?: Record<string, string>; body?: string | FormData } }>;
} {
  const calls: Array<{ url: string; init?: { method?: string; headers?: Record<string, string>; body?: string | FormData } }> = [];
  let cursor = 0;
  const fetch: StubFetch = async (url, init) => {
    calls.push({ url, init });
    const next = responses[Math.min(cursor, responses.length - 1)];
    cursor += 1;
    return next;
  };
  return { fetch, calls };
}

function makeClient(
  session: SessionPayload | null,
  responses: StubResponse[],
  options?: { authBaseUrl?: string; onSessionExpired?: () => void },
): {
  client: ApiClient;
  calls: Array<{ url: string; init?: { method?: string; headers?: Record<string, string>; body?: string | FormData } }>;
  redirects: string[];
} {
  const { fetch, calls } = makeStubFetch(responses);
  const redirects: string[] = [];
  const client = new ApiClient({
    baseUrl: 'https://api.test',
    ...(options?.authBaseUrl !== undefined ? { authBaseUrl: options.authBaseUrl } : {}),
    fetcher: fetch,
    onRotationRequired: (route: string) => {
      redirects.push(route);
    },
    onSessionExpired:
      options?.onSessionExpired ??
      (() => {
        redirects.push('expired');
      }),
  });
  if (session !== null) client.setSession(session);
  return { client, calls, redirects };
}

async function throwsBody(promise: Promise<unknown>): Promise<unknown> {
  try {
    await promise;
  } catch (error: unknown) {
    return error;
  }
  throw new Error('Expected the request to throw, but it resolved.');
}

describe('client sessionPersistOf (fail-closed gate pairing, T134/T186)', () => {
  it('returns null for non-record and tokenless bodies', () => {
    expect(sessionPersistOf(null)).toBeNull();
    expect(sessionPersistOf('tokens')).toBeNull();
    expect(sessionPersistOf({})).toBeNull();
    expect(sessionPersistOf({ draft: {} })).toBeNull();
    expect(sessionPersistOf({ accessToken: 'only-access' })).toBeNull();
  });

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

describe('client createGlobalFetcher transport adapter', () => {
  const slot = globalThis as unknown as { fetch?: unknown };
  let previous: unknown;

  beforeEach(() => {
    previous = slot.fetch;
  });

  afterEach(() => {
    if (previous === undefined) {
      delete slot.fetch;
    } else {
      slot.fetch = previous;
    }
  });

  it('forwards method, headers, and body to the platform fetch', async () => {
    let seen: { input: unknown; init: unknown } | null = null;
    slot.fetch = async (input: unknown, init: unknown) => {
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

  it('maps plain-object headers and drops non-string values', async () => {
    slot.fetch = async () => ({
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
    slot.fetch = async () => ({
      status: 200,
      headers: headersLike,
      json: async () => ({}),
    });
    const response = await createGlobalFetcher()('https://api.test/x');
    expect(response.headers).toEqual({ 'x-keep': 'keep-me' });
  });

  it('resolves undefined headers for missing, null, and non-object header slots', async () => {
    for (const headers of [undefined, null, 42] as const) {
      slot.fetch = async () => ({ status: 200, headers, json: async () => ({}) });
      const response = await createGlobalFetcher()('https://api.test/x');
      expect(response.headers).toBeUndefined();
      expect(response.body).toEqual({});
    }
  });

  it('resolves an empty body when the payload is not JSON', async () => {
    slot.fetch = async () => ({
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

describe('client rate-limit wait plumbing (Retry-After precedence)', () => {
  it('leaves non-429 error bodies untouched', async () => {
    const { client } = makeClient(FULL, [
      { status: 400, body: { status: 400, message: 'Bad request.' } },
    ]);
    const thrown = await throwsBody(client.request('/api/v1/members/me'));
    expect(thrown).toEqual({ status: 400, message: 'Bad request.' });
  });

  it('throws a sub-200 response without touching the body', async () => {
    const { client } = makeClient(FULL, [{ status: 150, body: { ok: false } }]);
    const thrown = await throwsBody(client.request('/api/v1/members/me'));
    expect(thrown).toEqual({ ok: false });
  });

  it('never overwrites an explicitly present top-level wait', async () => {
    const { client } = makeClient(FULL, [
      {
        status: 429,
        headers: { 'Retry-After': '120' },
        body: { status: 429, retryAfterSeconds: 45 },
      },
    ]);
    const thrown = (await throwsBody(
      client.request(FIRST_LOGIN_OPERATION_PATH, { method: 'POST', body: '{}' }),
    )) as Record<string, unknown>;
    expect(thrown['retryAfterSeconds']).toBe(45);
  });

  it('reads a lowercase retry-after header when the body carries no guidance', async () => {
    const { client } = makeClient(FULL, [
      { status: 429, headers: { 'retry-after': '15' }, body: { status: 429 } },
    ]);
    const thrown = (await throwsBody(client.request('/api/v1/members/me'))) as Record<
      string,
      unknown
    >;
    expect(thrown['retryAfterSeconds']).toBe(15);
  });

  it('keeps scanning past an unparsable header and uses details instead', async () => {
    const { client } = makeClient(FULL, [
      {
        status: 429,
        headers: { 'X-Other': '1', 'Retry-After': 'soon' },
        body: { status: 429, details: { retryAfterSeconds: 30 } },
      },
    ]);
    const thrown = (await throwsBody(client.request('/api/v1/members/me'))) as Record<
      string,
      unknown
    >;
    expect(thrown['retryAfterSeconds']).toBe(30);
  });

  it('rounds a fractional details wait up', async () => {
    const { client } = makeClient(FULL, [
      { status: 429, body: { status: 429, details: { retryAfterSeconds: 2.2 } } },
    ]);
    const thrown = (await throwsBody(client.request('/api/v1/members/me'))) as Record<
      string,
      unknown
    >;
    expect(thrown['retryAfterSeconds']).toBe(3);
  });

  it('leaves a 429 body without any guidance untouched', async () => {
    const { client } = makeClient(FULL, [
      {
        status: 429,
        headers: { 'Retry-After': '0' },
        body: { status: 429, message: 'Slow down.' },
      },
    ]);
    const thrown = await throwsBody(client.request('/api/v1/members/me'));
    expect(thrown).toEqual({ status: 429, message: 'Slow down.' });
  });

  it('passes a non-object 429 body through untouched', async () => {
    const { client } = makeClient(FULL, [{ status: 429, body: 'slow down' }]);
    const thrown = await throwsBody(client.request('/api/v1/members/me'));
    expect(thrown).toBe('slow down');
  });
});

describe('client request plumbing (headers, methods, auth routing)', () => {
  it('preserves a caller-supplied Authorization header', async () => {
    const { client, calls } = makeClient(FULL, [{ status: 200, body: { ok: true } }]);
    await client.request('/api/v1/members/me', {
      headers: { Authorization: 'Bearer caller-token' },
    });
    expect(calls[0].init?.headers?.['Authorization']).toBe('Bearer caller-token');
  });

  it('defaults to GET and attaches the session bearer token', async () => {
    const { client, calls } = makeClient(FULL, [{ status: 200, body: { ok: true } }]);
    const body = await client.request('/api/v1/members/me');
    expect(body).toEqual({ ok: true });
    expect(calls[0].init?.method).toBe('GET');
    expect(calls[0].init?.headers?.['Authorization']).toBe('Bearer full-access-t081');
  });

  it('sends no Authorization header and reports an open gate without a session', async () => {
    const { client, calls } = makeClient(null, [{ status: 200, body: { ok: true } }]);
    expect(client.requiresRotation()).toBe(false);
    await client.request('/api/v1/members/me');
    expect(calls[0].init?.headers?.['Authorization']).toBe(undefined);
  });

  it('throws a 500 denial body without redirecting', async () => {
    const { client, redirects } = makeClient(FULL, [
      { status: 500, body: { status: 500, message: 'Broken.' } },
    ]);
    const thrown = await throwsBody(client.request('/api/v1/members/me'));
    expect(thrown).toEqual({ status: 500, message: 'Broken.' });
    expect(redirects).toEqual([]);
  });

  it('throws a 401 UNAUTHENTICATED denial without a session-expiry callback wired', async () => {
    const { fetch } = makeStubFetch([
      {
        status: 401,
        body: {
          status: 401,
          error: 'Unauthorized',
          code: 'UNAUTHENTICATED',
          message: 'Expired.',
          requestId: 'req-1',
        },
      },
    ]);
    const client = new ApiClient({
      baseUrl: 'https://api.test',
      fetcher: fetch,
      onRotationRequired: () => undefined,
    });
    client.setSession(FULL);
    const thrown = await throwsBody(client.request('/api/v1/members/me'));
    expect(thrown).toMatchObject({ status: 401, code: 'UNAUTHENTICATED' });
  });

  it('routes the exact /api/v1/auth path and hash variants to the auth origin', async () => {
    const { client, calls } = makeClient(FULL, [
      { status: 200, body: { ok: true } },
      { status: 200, body: { ok: true } },
      { status: 200, body: { ok: true } },
    ], { authBaseUrl: 'http://localhost:81' });
    await client.request('/api/v1/auth');
    await client.request('/api/v1/auth#session');
    await client.request('/api/v1/authentic');
    expect(calls[0].url).toBe('http://localhost:81/api/v1/auth');
    expect(calls[1].url).toBe('http://localhost:81/api/v1/auth#session');
    expect(calls[2].url).toBe('https://api.test/api/v1/authentic');
  });

  it('lets allow-listed rotation paths with query strings through while limited', async () => {
    const { client, calls, redirects } = makeClient(LIMITED, [
      { status: 200, body: { rotationRequired: true, credentialState: 'TEMPORARY' } },
    ]);
    await client.request(`${ROTATION_OPERATION_PATH}?attempt=2`, { method: 'POST', body: '{}' });
    expect(calls.length).toBe(1);
    expect(redirects).toEqual([]);
    expect(client.requiresRotation()).toBe(true);
  });

  it('still blocks non-allow-listed paths with query strings while limited', async () => {
    const { client, calls, redirects } = makeClient(LIMITED, []);
    await client.request('/api/v1/members/me?expand=tier');
    expect(calls.length).toBe(0);
    expect(redirects).toEqual([ROTATION_ROUTE]);
  });
});

describe('client gate sync from auth responses (T186/T187)', () => {
  it('ignores the gate sync entirely without a session', async () => {
    const { client } = makeClient(null, [
      { status: 200, body: { rotationRequired: false, credentialState: 'ACTIVE' } },
    ]);
    const body = await client.request(FIRST_LOGIN_OPERATION_PATH, {
      method: 'POST',
      body: '{}',
    });
    expect(body).toEqual({ rotationRequired: false, credentialState: 'ACTIVE' });
    expect(client.requiresRotation()).toBe(false);
  });

  it('ignores a non-object auth body without moving the gate', async () => {
    const { client } = makeClient(LIMITED, [{ status: 200, body: 'ok' }]);
    const body = await client.request(ROTATION_OPERATION_PATH, {
      method: 'POST',
      body: '{}',
    });
    expect(body).toBe('ok');
    expect(client.requiresRotation()).toBe(true);
  });

  it('keeps the stored gate when an auth body carries no gate fields', async () => {
    const full = makeClient(FULL, [{ status: 200, body: { ok: true } }]);
    await full.client.request(FIRST_LOGIN_OPERATION_PATH, { method: 'POST', body: '{}' });
    expect(full.client.requiresRotation()).toBe(false);

    const limited = makeClient(LIMITED, [{ status: 200, body: { ok: true } }]);
    await limited.client.request(ROTATION_STATUS_PATH);
    expect(limited.client.requiresRotation()).toBe(true);
  });

  it('forces a non-ACTIVE credentialState back to LIMITED on auth responses (T186)', async () => {
    const { client } = makeClient(FULL, [
      { status: 200, body: { rotationRequired: false, credentialState: 'TEMPORARY' } },
    ]);
    await client.request(ROTATION_STATUS_PATH);
    expect(client.requiresRotation()).toBe(true);
  });

  it('keeps an ACTIVE session LIMITED until rotationRequired is an explicit false', async () => {
    const { client } = makeClient(LIMITED, [
      { status: 200, body: { credentialState: 'ACTIVE' } },
    ]);
    await client.request(ROTATION_OPERATION_PATH, { method: 'POST', body: '{}' });
    expect(client.requiresRotation()).toBe(true);
  });
});
