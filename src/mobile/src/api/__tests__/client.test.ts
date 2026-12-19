/**
 * T013 - Mobile API-client test: limited-session handling plus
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
 *
 * Session-expiry, gate-sync, clearing, dual-origin, and T106 helper cases live
 * in clientSession.test.ts (028-platform-stabilization T009: split to keep
 * every file under 300 lines and every function under 35).
 */

import { ApiClient, ROTATION_ROUTE, isRotationRequiredError } from '../client';

// --- Minimal Jest ambient stand-in (type-only, erased at compile). ---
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
describe('mobile API client rotation gate (T013): limited session', () => {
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
});

describe('mobile API client rotation gate (T013): limited redirect', () => {
  it('redirects non-rotation requests to rotation without touching the network while limited', async () => {
    const { client, calls, redirects } = makeClient(LIMITED_SESSION, []);
    await client.request('/members/profile', { method: 'GET' });
    expect(calls.length).toBe(0);
    expect(redirects).toEqual([ROTATION_ROUTE]);
    expect(ROTATION_ROUTE).toBe('/rotation');
  });
});

describe('mobile API client rotation gate (T013): authoritative denial', () => {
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
});

describe('mobile API client rotation gate (T013): non-rotation 403', () => {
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
});

describe('mobile API client rotation matcher (T013): canonical code', () => {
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
});

describe('mobile API client rotation matcher (T013): legacy envelope', () => {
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
});

describe('mobile API client rotation matcher (T013): historical names', () => {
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

describe('mobile API client retry guidance (T013): header wins', () => {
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
});

describe('mobile API client retry guidance (T013): details fallback', () => {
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
});
