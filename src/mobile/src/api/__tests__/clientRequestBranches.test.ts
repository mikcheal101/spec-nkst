/**
 * T081 slice A - branch coverage for `../client` request paths:
 * the `withRateLimitWait` precedence chain, request plumbing (headers,
 * methods, auth-path routing), and gate-sync early exits.
 *
 * Every case asserts an observable outcome (thrown denial body, forwarded
 * URL/headers, stored gate) against the contract shapes in
 * `specs/019-member-mobile-onboarding/contracts/auth-contract.md`. No network
 * is touched: all transports are stubbed.
 *
 * Session parsing and fetcher headers live in clientBranches.test.ts
 * (028-platform-stabilization T009: split to keep every file under 300 lines
 * and every function under 35).
 */

import {
  ApiClient,
  FIRST_LOGIN_OPERATION_PATH,
  ROTATION_OPERATION_PATH,
  ROTATION_ROUTE,
  ROTATION_STATUS_PATH,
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

describe('client rate-limit wait plumbing: pass-through', () => {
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
});

describe('client rate-limit wait plumbing: explicit wait wins', () => {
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
});

describe('client rate-limit wait plumbing: header scan', () => {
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
});

describe('client rate-limit wait plumbing: rounding and no guidance', () => {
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

describe('client request plumbing: headers and method', () => {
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
});

describe('client request plumbing: denials', () => {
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
});

describe('client request plumbing: auth routing', () => {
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
});

describe('client request plumbing: limited allow-list with query strings', () => {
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

describe('client gate sync: early exits', () => {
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
});

describe('client gate sync: stored gate and T186', () => {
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
