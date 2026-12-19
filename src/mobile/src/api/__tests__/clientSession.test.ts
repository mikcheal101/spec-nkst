/**
 * Mobile API-client test, part 2 (028-platform-stabilization T009: split from
 * client.test.ts to keep every file under 300 lines and every function under
 * 35): session-expiry intercept, auth-only gate sync, and session clearing.
 *
 * Contract authority: `specs/019-member-mobile-onboarding/contracts/auth-contract.md`
 *   - Section 2.1: server `{ status, error, code, message, path,
 *     correlationId, details }` envelopes; legacy bodies are tolerated.
 *   - Section 2.3: LIMITED sessions reach only A2 and the rotation-status read.
 *   - Verification-contract 4.4: `401 UNAUTHENTICATED` expires the session.
 *
 * T106 helpers and dual-origin routing live in clientTransport.test.ts.
 * Runner: Jest + React Native Testing Library per plan.md (R-08).
 */

import { ApiClient, ROTATION_ROUTE, isSessionExpiredError } from '../client';

declare function describe(name: string, body: () => void): void;
declare function it(name: string, body: () => void | Promise<void>): void;
declare function expect<T>(received: T): {
  toBe(expected: T): void;
  toEqual(expected: unknown): void;
};

type StubInit = { method?: string; headers?: Record<string, string>; body?: string | FormData };
type StubResponse = { status: number; headers?: Record<string, string>; body: unknown };
type StubFetch = (url: string, init?: StubInit) => Promise<StubResponse>;

type SessionPayload = {
  accessToken: string;
  refreshToken: string;
  rotationRequired: boolean;
  credentialState: 'TEMPORARY' | 'ACTIVE';
};

const LIMITED_SESSION: SessionPayload = {
  accessToken: 'limited-access-token',
  refreshToken: 'limited-refresh-token',
  rotationRequired: true,
  credentialState: 'TEMPORARY',
};

const FULL_SESSION: SessionPayload = {
  accessToken: 'full-access-token',
  refreshToken: 'full-refresh-token',
  rotationRequired: false,
  credentialState: 'ACTIVE',
};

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

function makeClient(session: SessionPayload, responses: StubResponse[]): {
  client: any;
  calls: Array<{ url: string; init?: StubInit }>;
  redirects: string[];
} {
  const { fetch, calls } = makeStubFetch(responses);
  const redirects: string[] = [];
  const client = new ApiClient({
    baseUrl: 'https://api.test',
    fetcher: fetch,
    onRotationRequired: (route: string) => {
      redirects.push(route);
    },
  });
  client.setSession(session);
  return { client, calls, redirects };
}

function rotationRequiredEnvelope(): Record<string, unknown> {
  return {
    status: 403,
    error: 'Forbidden',
    code: 'ROTATION_REQUIRED',
    message: 'Password rotation is required before continuing.',
    path: '/api/v1/members/profile',
    correlationId: 'corr-rotation-1',
  };
}

function sessionExpiredEnvelope(): Record<string, unknown> {
  return {
    status: 401,
    error: 'Unauthorized',
    code: 'UNAUTHENTICATED',
    message: 'Session is missing, invalid, or expired.',
    path: '/api/v1/members/restricted',
    correlationId: 'corr-expired-1',
  };
}

function makeExpiringClient(responses: StubResponse[]): {
  client: any;
  calls: Array<{ url: string; init?: StubInit }>;
  rotations: string[];
  expiryCalls: unknown[];
} {
  const { fetch, calls } = makeStubFetch(responses);
  const rotations: string[] = [];
  const expiryCalls: unknown[] = [];
  const client = new ApiClient({
    baseUrl: 'https://api.test',
    fetcher: fetch,
    onRotationRequired: (route: string) => {
      rotations.push(route);
    },
    onSessionExpired: (sentAccessToken) => {
      expiryCalls.push(sentAccessToken);
    },
  });
  client.setSession(FULL_SESSION);
  return { client, calls, rotations, expiryCalls };
}

// --- T092 session-expiry intercept (verification-contract 4.4 UNAUTHENTICATED). ---
describe('mobile API client session-expiry matcher (T092): accepted envelopes', () => {
  it('matches the canonical 401 envelope carrying UNAUTHENTICATED in the code slot', () => {
    expect(isSessionExpiredError(sessionExpiredEnvelope())).toBe(true);
  });

  it('still recognises the legacy envelope carrying the code in `error` with a `requestId`', () => {
    expect(
      isSessionExpiredError({
        status: 401,
        error: 'UNAUTHENTICATED',
        message: 'Session is missing, invalid, or expired.',
        requestId: 'req-expired-1',
      }),
    ).toBe(true);
  });
});

describe('mobile API client session-expiry matcher (T092): rejected envelopes', () => {
  it('rejects the same code on a different status and near-miss codes', () => {
    expect(
      isSessionExpiredError({
        status: 403,
        error: 'Forbidden',
        code: 'UNAUTHENTICATED',
        message: 'Session is missing, invalid, or expired.',
        path: '/api/v1/members/restricted',
        correlationId: 'corr-expired-2',
      }),
    ).toBe(false);
    expect(
      isSessionExpiredError({
        status: 401,
        error: 'Unauthorized',
        code: 'UNAUTHENTICATE',
        message: 'Session is missing, invalid, or expired.',
        path: '/api/v1/members/restricted',
        correlationId: 'corr-expired-3',
      }),
    ).toBe(false);
    expect(
      isSessionExpiredError({
        status: 401,
        error: 'Unauthorized',
        code: 'INVALID_CREDENTIALS',
        message: 'Invalid credentials.',
        path: '/api/v1/auth/first-login',
        correlationId: 'corr-expired-4',
      }),
    ).toBe(false);
    expect(isSessionExpiredError(null)).toBe(false);
  });
});

describe('mobile API client session-expiry intercept (T092): fire and throw', () => {
  it('fires onSessionExpired exactly once and throws without redirecting to rotation (fail-closed, no restricted data)', async () => {
    const captured = makeExpiringClient([{ status: 401, body: sessionExpiredEnvelope() }]);
    let thrown: unknown = null;
    let didThrow = false;
    try {
      await captured.client.request('/members/restricted', { method: 'GET' });
    } catch (error: unknown) {
      didThrow = true;
      thrown = error;
    }
    expect(didThrow).toBe(true);
    expect(captured.calls.length).toBe(1);
    expect(captured.rotations).toEqual([]);
    expect(captured.expiryCalls.length).toBe(1);
    expect(isSessionExpiredError(thrown)).toBe(true);
    // Fail-closed: the thrown denial is the error envelope itself - it
    // carries no restricted member data.
    const record = thrown as Record<string, unknown>;
    expect(record['code']).toBe('UNAUTHENTICATED');
    expect('members' in record).toBe(false);
    expect('contributions' in record).toBe(false);
  });
});

describe('mobile API client session-expiry intercept (T092): other denials', () => {
  it('does not fire onSessionExpired for non-expiry denials', async () => {
    const captured = makeExpiringClient([{ status: 403, body: rotationRequiredEnvelope() }]);
    try {
      await captured.client.request('/members/profile', { method: 'GET' });
    } catch {
      // Expected denial; only the callback counts matter here.
    }
    expect(captured.rotations).toEqual([ROTATION_ROUTE]);
    expect(captured.expiryCalls.length).toBe(0);
  });
});

/** Client whose one request stays pending until `respond` resolves it. */
function deferredExpiryClient(): {
  client: ApiClient;
  expiryCalls: unknown[];
  respond: (value: StubResponse) => void;
} {
  let respond: (value: StubResponse) => void = () => undefined;
  const fetch: StubFetch = () =>
    new Promise<StubResponse>((resolve) => {
      respond = resolve;
    });
  const expiryCalls: unknown[] = [];
  const client = new ApiClient({
    baseUrl: 'https://api.test',
    fetcher: fetch,
    onRotationRequired: () => undefined,
    onSessionExpired: (sentAccessToken) => {
      expiryCalls.push(sentAccessToken);
    },
  });
  client.setSession(FULL_SESSION);
  return { client, expiryCalls, respond: (value) => respond(value) };
}

// --- M2: a late 401 must not revoke the session that replaced its sender. ---
describe('mobile API client session-expiry correlation (M2): sending session', () => {
  it('reports the access token that sent the request', async () => {
    const captured = makeExpiringClient([{ status: 401, body: sessionExpiredEnvelope() }]);
    try {
      await captured.client.request('/members/restricted', { method: 'GET' });
    } catch {
      // Expected denial; only the reported token matters here.
    }
    expect(captured.expiryCalls).toEqual([FULL_SESSION.accessToken]);
  });

  it('does not report a late 401 after another session replaced the sender', async () => {
    const { client, expiryCalls, respond } = deferredExpiryClient();
    const pending = client.request('/members/restricted', { method: 'GET' });
    client.setSession({ ...FULL_SESSION, accessToken: 'replacement-access-token' });
    respond({ status: 401, body: sessionExpiredEnvelope() });
    let didThrow = false;
    try {
      await pending;
    } catch {
      didThrow = true;
    }
    expect(didThrow).toBe(true);
    expect(expiryCalls).toEqual([]);
  });
});

// --- T187 auth-only gate sync: non-auth 2xx bodies must not move the gate. ---
describe('mobile API client auth-only gate sync (T187)', () => {
  it('limited session on a non-auth draft path redirects with no network and stays limited', async () => {
    const { client, calls, redirects } = makeClient(LIMITED_SESSION, [
      { status: 200, body: { draft: {}, rotationRequired: false, credentialState: 'ACTIVE' } },
    ]);
    await client.request('/api/v1/members/me/profile/draft', { method: 'GET' });
    expect(calls.length).toBe(0);
    expect(redirects).toEqual([ROTATION_ROUTE]);
    expect(client.requiresRotation()).toBe(true);
  });

  it('ignores a spurious rotationRequired:true carried by a draft body on a non-auth path', async () => {
    const { client, calls } = makeClient(FULL_SESSION, [
      { status: 200, body: { draft: {}, rotationRequired: true, credentialState: 'TEMPORARY' } },
    ]);
    await client.request('/api/v1/members/me/profile/draft', { method: 'GET' });
    expect(calls.length).toBe(1);
    expect(client.requiresRotation()).toBe(false);
  });
});

// --- T163 session clearing (FR-006): `clearSession` drops the in-memory session. ---
describe('mobile API client session clearing (T163): no auth header', () => {
  it('drops the session so later requests send no Authorization header and the gate opens', async () => {
    const { client, calls } = makeClient(FULL_SESSION, [{ status: 200, body: { ok: true } }]);
    expect(client.requiresRotation()).toBe(false);
    client.clearSession();
    expect(client.requiresRotation()).toBe(false);
    await client.request('/members/restricted', { method: 'GET' });
    expect(calls.length).toBe(1);
    expect(calls[0].init?.headers?.['Authorization']).toBe(undefined);
  });
});

describe('mobile API client session clearing (T163): A1 reopens', () => {
  it('reopens the A1 path after clearing a limited session (no client-side rotation block)', async () => {
    const { client, calls, redirects } = makeClient(LIMITED_SESSION, [
      {
        status: 200,
        body: {
          accessToken: 'a1-access-t163',
          refreshToken: 'a1-refresh-t163',
          rotationRequired: true,
          credentialState: 'TEMPORARY',
        },
      },
    ]);
    // While limited, A1 (outside the allow-list) redirects without touching the network.
    await client.request('/api/v1/auth/first-login', { method: 'POST', body: '{}' });
    expect(calls.length).toBe(0);
    expect(redirects).toEqual([ROTATION_ROUTE]);
    // After expiry/sign-out clears the session, the same A1 call reaches the network.
    client.clearSession();
    redirects.length = 0;
    await client.request('/api/v1/auth/first-login', { method: 'POST', body: '{}' });
    expect(calls.length).toBe(1);
    expect(redirects).toEqual([]);
  });
});
