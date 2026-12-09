/**
 * T013 — Mobile API-client test: limited-session handling plus
 * `403 ROTATION_REQUIRED` redirect to rotation (fail-first).
 *
 * Contract authority: `specs/019-member-mobile-onboarding/contracts/auth-contract.md`
 *   - Section 2.1: every error uses the server `{ status, error, code, message,
 *     path, correlationId, details }` envelope (`error` is the HTTP reason
 *     phrase, `code` is the stable machine code, `details` carries e.g.
 *     `violations` / `retryAfterSeconds`). Legacy `{ status, error: <CODE>,
 *     message, requestId }` bodies are still recognised (fail-open parsing
 *     would gate wrong, so the matcher tolerates the legacy code slot but the
 *     server `code` slot wins).
 *   - Section 2.3: a member who has not completed rotation holds a LIMITED session that
 *     reaches only the rotation operation (A2) and the rotation-status read; any other
 *     authenticated call receives authoritative `403 ROTATION_REQUIRED` with no state
 *     change except audit. Refresh never clears the gate.
 *   - Sections 3.3/4.3: A1 success returns `rotationRequired: true` plus
 *     `credentialState: TEMPORARY`; A2 success returns `rotationRequired: false` plus
 *     `credentialState: ACTIVE`.
 * Research R-01 describes the same two-layer gate, but the contract code table is
 * authoritative: stale `011` B1 names are historical only and must NOT trigger the
 * rotation redirect (contracts win over research).
 *
 * Constitution IV (test-first): this test is written BEFORE `../client` exists
 * (see T016). It MUST FAIL with "cannot find module '../client'" until T016 lands.
 *
 * Runner: Jest + React Native Testing Library per plan.md (R-08). The minimal
 * module-scoped `describe`/`it`/`expect` declarations below are a type-only stand-in
 * until T003 installs Jest plus `@types/jest`; they are erased at compile time, so at
 * runtime the identifiers resolve to the real Jest globals. Being module-scoped, they
 * shadow — and never clash with — a future `@types/jest` install.
 */

import { ApiClient, ROTATION_ROUTE, createGlobalFetcher, isRotationRequiredError, isSessionExpiredError, sessionTokensOf } from '../client';

// --- Minimal Jest ambient stand-in (type-only, erased at compile; see header). ---
declare function describe(name: string, body: () => void): void;
declare function it(name: string, body: () => void | Promise<void>): void;
declare function expect<T>(received: T): {
  toBe(expected: T): void;
  toEqual(expected: unknown): void;
};

// --- Test doubles (no network, no keystore). ---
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

function rateLimitedEnvelope(): Record<string, unknown> {
  return {
    status: 429,
    error: 'Too Many Requests',
    code: 'RATE_LIMITED',
    message: 'Too many requests. Try again later.',
    path: '/api/v1/auth/first-login',
    correlationId: 'corr-rate-limited-1',
  };
}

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
  // `client` exercises the real `../client` module through a stub fetcher.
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

// --- Tests. ---
describe('mobile API client rotation gate (T013)', () => {
  it('marks a first-login session as rotation-gated (limited session)', () => {
    const { client, calls, redirects } = makeClient(LIMITED_SESSION, []);
    expect(client.requiresRotation()).toBe(true);
    expect(calls.length).toBe(0);
    expect(redirects).toEqual([]);
  });

  it('lets the rotation operation (A2) through on a limited session and clears the gate on success', async () => {
    const { client, calls, redirects } = makeClient(LIMITED_SESSION, [
      { status: 200, body: { rotationRequired: false, credentialState: 'ACTIVE' } },
    ]);
    await client.request('/api/v1/auth/first-login/change-password', {
      method: 'POST',
      body: '{}',
    });
    expect(calls.length).toBe(1);
    expect(redirects).toEqual([]);
    expect(client.requiresRotation()).toBe(false);
  });

  it('lets the rotation-status read through on a limited session', async () => {
    const { client, calls, redirects } = makeClient(LIMITED_SESSION, [
      { status: 200, body: { rotationRequired: true, credentialState: 'TEMPORARY' } },
    ]);
    await client.request('/api/v1/auth/onboarding/status', { method: 'GET' });
    expect(calls.length).toBe(1);
    expect(redirects).toEqual([]);
    expect(client.requiresRotation()).toBe(true);
  });

  it('redirects non-rotation requests to rotation without touching the network while limited', async () => {
    const { client, calls, redirects } = makeClient(LIMITED_SESSION, []);
    await client.request('/members/profile', { method: 'GET' });
    expect(calls.length).toBe(0);
    expect(redirects).toEqual([ROTATION_ROUTE]);
    expect(ROTATION_ROUTE).toBe('/rotation');
  });

  it('redirects to rotation on the authoritative 403 ROTATION_REQUIRED denial without retrying', async () => {
    const { client, calls, redirects } = makeClient(FULL_SESSION, [
      { status: 403, body: rotationRequiredEnvelope() },
    ]);
    let thrown: unknown = null;
    let didThrow = false;
    try {
      await client.request('/members/profile', { method: 'GET' });
    } catch (error: unknown) {
      didThrow = true;
      thrown = error;
    }
    expect(didThrow).toBe(true);
    expect(calls.length).toBe(1);
    expect(redirects).toEqual([ROTATION_ROUTE]);
    expect(isRotationRequiredError(thrown)).toBe(true);
  });

  it('does not redirect on other 403 codes (e.g. STATUS_GATED)', async () => {
    const { client, calls, redirects } = makeClient(FULL_SESSION, [
      {
        status: 403,
        body: {
          status: 403,
          error: 'Forbidden',
          code: 'STATUS_GATED',
          message: 'Verification is pending.',
          path: '/api/v1/members/restricted',
          correlationId: 'corr-gated-1',
        },
      },
    ]);
    let thrown: unknown = null;
    let didThrow = false;
    try {
      await client.request('/members/restricted', { method: 'GET' });
    } catch (error: unknown) {
      didThrow = true;
      thrown = error;
    }
    expect(didThrow).toBe(true);
    expect(calls.length).toBe(1);
    expect(redirects).toEqual([]);
    expect(isRotationRequiredError(thrown)).toBe(false);
  });

  it('recognises only the exact server code ROTATION_REQUIRED with status 403', () => {
    expect(
      isRotationRequiredError({
        status: 403,
        error: 'Forbidden',
        code: 'ROTATION_REQUIRED',
        message: 'Password rotation is required before continuing.',
        path: '/api/v1/members/profile',
        correlationId: 'corr-rotation-1',
      }),
    ).toBe(true);
    expect(
      isRotationRequiredError({
        status: 401,
        error: 'Unauthorized',
        code: 'ROTATION_REQUIRED',
        message: 'Password rotation is required before continuing.',
        path: '/api/v1/members/profile',
        correlationId: 'corr-rotation-1',
      }),
    ).toBe(false);
    expect(
      isRotationRequiredError({
        status: 403,
        error: 'Forbidden',
        code: 'ROTATION_NOT_REQUIRED',
        message: 'Rotation is not required.',
        path: '/api/v1/auth/onboarding/status',
        correlationId: 'corr-rotation-2',
      }),
    ).toBe(false);
    expect(isRotationRequiredError(null)).toBe(false);
  });

  it('still recognises the legacy envelope carrying the code in `error` with a `requestId`', () => {
    expect(
      isRotationRequiredError({
        status: 403,
        error: 'ROTATION_REQUIRED',
        message: 'Password rotation is required before continuing.',
        requestId: 'req-rotation-1',
      }),
    ).toBe(true);
    expect(
      isRotationRequiredError({
        status: 401,
        error: 'ROTATION_REQUIRED',
        message: 'Password rotation is required before continuing.',
        requestId: 'req-rotation-1',
      }),
    ).toBe(false);
  });

  it('plumbs the Retry-After header into a 429 denial body', async () => {
    const { client, calls, redirects } = makeClient(FULL_SESSION, [
      {
        status: 429,
        headers: { 'Retry-After': '45' },
        body: {
          ...rateLimitedEnvelope(),
          details: { retryAfterSeconds: 45 },
        },
      },
    ]);
    let thrown: unknown = null;
    let didThrow = false;
    try {
      await client.request('/api/v1/auth/first-login', { method: 'POST', body: '{}' });
    } catch (error: unknown) {
      didThrow = true;
      thrown = error;
    }
    expect(didThrow).toBe(true);
    expect(calls.length).toBe(1);
    expect(redirects).toEqual([]);
    const record = thrown as Record<string, unknown>;
    expect(record['retryAfterSeconds']).toBe(45);
  });

  it('falls back to details.retryAfterSeconds when the Retry-After header is absent', async () => {
    const { client } = makeClient(FULL_SESSION, [
      {
        status: 429,
        body: {
          ...rateLimitedEnvelope(),
          details: { retryAfterSeconds: 30 },
        },
      },
    ]);
    let thrown: unknown = null;
    try {
      await client.request('/api/v1/auth/first-login', { method: 'POST', body: '{}' });
    } catch (error: unknown) {
      thrown = error;
    }
    const record = thrown as Record<string, unknown>;
    expect(record['retryAfterSeconds']).toBe(30);
  });

  it('does not treat historical 011 B1 names as rotation denials (contracts win over research R-01)', () => {
    expect(
      isRotationRequiredError({
        status: 403,
        error: 'B1_ROTATION_REQUIRED',
        message: 'Historical code.',
        requestId: 'req-legacy-1',
      }),
    ).toBe(false);
  });
});

// --- T106 helpers: token extraction plus the global-fetch adapter. ---
describe('mobile API client T106 helpers (sessionTokensOf plus createGlobalFetcher)', () => {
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
  // `client` exercises the real `../client` module through a stub fetcher.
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
    onSessionExpired: () => {
      expiryCalls.push('expired');
    },
  });
  client.setSession(FULL_SESSION);
  return { client, calls, rotations, expiryCalls };
}

// --- T092 session-expiry intercept (verification-contract 4.4 UNAUTHENTICATED). ---
describe('mobile API client session-expiry gate (T092)', () => {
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

  it('fires onSessionExpired exactly once and throws without redirecting to rotation (fail-closed, no restricted data)', async () => {    const captured = makeExpiringClient([{ status: 401, body: sessionExpiredEnvelope() }]);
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
    // Fail-closed: the thrown denial is the error envelope itself — it
    // carries no restricted member data.
    const record = thrown as Record<string, unknown>;
    expect(record['code']).toBe('UNAUTHENTICATED');
    expect('members' in record).toBe(false);
    expect('contributions' in record).toBe(false);
  });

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

// --- T187 auth-only gate sync: non-auth 2xx bodies must not move the gate. ---
describe('mobile API client auth-only gate sync (T187)', () => {
  it('T187 limited session on a non-auth draft path redirects with no network and stays limited', async () => {
    const { client, calls, redirects } = makeClient(LIMITED_SESSION, [
      { status: 200, body: { draft: {}, rotationRequired: false, credentialState: 'ACTIVE' } },
    ]);
    await client.request('/api/v1/members/me/profile/draft', { method: 'GET' });
    expect(calls.length).toBe(0);
    expect(redirects).toEqual([ROTATION_ROUTE]);
    expect(client.requiresRotation()).toBe(true);
  });

  it('T187 ignores a spurious rotationRequired:true carried by a draft body on a non-auth path', async () => {
    const { client, calls } = makeClient(FULL_SESSION, [
      { status: 200, body: { draft: {}, rotationRequired: true, credentialState: 'TEMPORARY' } },
    ]);
    await client.request('/api/v1/members/me/profile/draft', { method: 'GET' });
    expect(calls.length).toBe(1);
    expect(client.requiresRotation()).toBe(false);
  });
});

// --- T163 session clearing (FR-006): `clearSession` drops the in-memory session. ---
describe('mobile API client session clearing (T163)', () => {
  it('drops the session so later requests send no Authorization header and the gate opens', async () => {
    const { client, calls } = makeClient(FULL_SESSION, [{ status: 200, body: { ok: true } }]);
    expect(client.requiresRotation()).toBe(false);
    client.clearSession();
    expect(client.requiresRotation()).toBe(false);
    await client.request('/members/restricted', { method: 'GET' });
    expect(calls.length).toBe(1);
    expect(calls[0].init?.headers?.['Authorization']).toBe(undefined);
  });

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

// --- Dual-origin auth routing (mobile-matrix §10.3): `/api/v1/auth/*` targets
// the auth service origin, every other path the API origin. ---
describe('mobile API client dual-origin auth routing (§10.3)', () => {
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
