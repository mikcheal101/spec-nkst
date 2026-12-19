/**
 * Mobile API-client transport tests (028-platform-stabilization T009: split
 * from client.test.ts / clientSession.test.ts to keep every file under 300
 * lines and every function under 35): T106 token extraction plus the global
 * fetch adapter, and dual-origin auth routing (mobile-matrix section 10.3).
 *
 * Runner: Jest + React Native Testing Library per plan.md (R-08).
 */

import { ApiClient, createGlobalFetcher, sessionTokensOf } from '../client';

declare function describe(name: string, body: () => void): void;
declare function it(name: string, body: () => void | Promise<void>): void;
declare function expect<T>(received: T): {
  toBe(expected: T): void;
  toEqual(expected: unknown): void;
};

type StubInit = { method?: string; headers?: Record<string, string>; body?: string | FormData };
type StubResponse = { status: number; headers?: Record<string, string>; body: unknown };
type StubFetch = (url: string, init?: StubInit) => Promise<StubResponse>;

function makeStubFetch(responses: StubResponse[]): {
  fetch: StubFetch;
  calls: Array<{ url: string; init?: StubInit }>;
} {
  const calls: Array<{ url: string; init?: StubInit }> = [];
  let cursor = 0;
  const fetch: StubFetch = async (url, init) => {
    calls.push({ url, init });
    const next = responses[Math.min(cursor, responses.length - 1)];
    cursor += 1;
    return next;
  };
  return { fetch, calls };
}

function makeDualOriginClient(responses: StubResponse[]): {
  client: InstanceType<typeof ApiClient>;
  calls: Array<{ url: string; init?: StubInit }>;
} {
  const { fetch, calls } = makeStubFetch(responses);
  const client = new ApiClient({
    baseUrl: 'http://localhost:82',
    authBaseUrl: 'http://localhost:81',
    fetcher: fetch,
    onRotationRequired: () => undefined,
  });
  return { client, calls };
}

describe('mobile API client T106 helpers: sessionTokensOf', () => {
  it('extracts a persistable token pair from an auth-success body', () => {
    expect(
      sessionTokensOf({ accessToken: 'a-t106', refreshToken: 'r-t106', rotationRequired: false }),
    ).toEqual({ accessToken: 'a-t106', refreshToken: 'r-t106' });
  });

  it('returns null when either token is absent, empty, or non-string', () => {
    expect(sessionTokensOf(null)).toBe(null);
    expect(sessionTokensOf({})).toBe(null);
    expect(sessionTokensOf({ accessToken: '', refreshToken: 'r' })).toBe(null);
    expect(sessionTokensOf({ accessToken: 'a', refreshToken: 7 })).toBe(null);
    expect(sessionTokensOf({ draft: null })).toBe(null);
  });
});

describe('mobile API client T106 helpers: createGlobalFetcher', () => {
  it('adapts platform fetch to the fetcher shape and rejects without a transport', async () => {
    const slot = globalThis as unknown as { fetch?: unknown };
    const previous = slot.fetch;
    try {
      slot.fetch = async () => ({ ok: true, status: 200, json: async () => ({ saved: true }) });
      const response = await createGlobalFetcher()('https://api.test/x', { method: 'GET' });
      expect(response.status).toBe(200);
      expect(response.body).toEqual({ saved: true });
      delete slot.fetch;
      let thrown: unknown = null;
      try {
        await createGlobalFetcher()('https://api.test/x', { method: 'GET' });
      } catch (error: unknown) {
        thrown = error;
      }
      expect(thrown instanceof Error).toBe(true);
    } finally {
      if (previous === undefined) {
        delete slot.fetch;
      } else {
        slot.fetch = previous;
      }
    }
  });
});

describe('mobile API client dual-origin routing: auth origin', () => {
  it('routes auth paths to the auth origin', async () => {
    const { client, calls } = makeDualOriginClient([
      { status: 200, body: { ok: true } },
      { status: 200, body: { ok: true } },
    ]);
    await client.request('/api/v1/auth/sign-in', { method: 'POST', body: '{}' });
    await client.request('/api/v1/auth/first-login', { method: 'POST', body: '{}' });
    expect(calls[0].url).toBe('http://localhost:81/api/v1/auth/sign-in');
    expect(calls[1].url).toBe('http://localhost:81/api/v1/auth/first-login');
  });
});

describe('mobile API client dual-origin routing: API origin', () => {
  it('keeps member paths on the API origin', async () => {
    const { client, calls } = makeDualOriginClient([{ status: 200, body: { ok: true } }]);
    await client.request('/api/v1/members/me/tier', { method: 'GET' });
    expect(calls[0].url).toBe('http://localhost:82/api/v1/members/me/tier');
  });

  it('defaults the auth origin to the base URL when none is given (single-gateway)', async () => {
    const { fetch, calls } = makeStubFetch([{ status: 200, body: { ok: true } }]);
    const client = new ApiClient({
      baseUrl: 'https://api.test',
      fetcher: fetch,
      onRotationRequired: () => undefined,
    });
    await client.request('/api/v1/auth/sign-in', { method: 'POST', body: '{}' });
    expect(calls[0].url).toBe('https://api.test/api/v1/auth/sign-in');
  });
});
