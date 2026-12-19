/**
 * Odin round 5: a late gate denial is correlated with the session that sent
 * the request. A `403 ROTATION_REQUIRED` that resolves after the session was
 * replaced or cleared must not bounce the new account to rotation (the same
 * rule the 401 path already applies).
 *
 * Runner: Jest. Strict TS.
 */

import { ApiClient, ROTATION_ROUTE } from '../client';

type StubResponse = { status: number; body: unknown };

function rotationRequiredEnvelope(): Record<string, unknown> {
  return {
    status: 403,
    error: 'Forbidden',
    code: 'ROTATION_REQUIRED',
    message: 'Password rotation is required before continuing.',
    path: '/api/v1/members/profile',
    correlationId: 'corr-rotation-late',
  };
}

function session(accessToken: string) {
  return {
    accessToken,
    refreshToken: `${accessToken}-refresh`,
    rotationRequired: false,
    credentialState: 'ACTIVE' as const,
  };
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve: (value: T) => void = () => undefined;
  const promise = new Promise<T>((settle) => {
    resolve = settle;
  });
  return { promise, resolve };
}

function clientWith(redirects: string[], fetcher: jest.Mock): ApiClient {
  return new ApiClient({
    baseUrl: 'https://api.test',
    fetcher,
    onRotationRequired: (route: string) => redirects.push(route),
  });
}

describe('ApiClient stale rotation denial (Odin round 5)', () => {
  it('does not redirect a 403 that resolves after the session was replaced', async () => {    const gate = deferred<StubResponse>();
    const redirects: string[] = [];
    const client = clientWith(redirects, jest.fn(() => gate.promise));
    client.setSession(session('account-a'));

    const pending = client.request('/api/v1/members/me');
    client.setSession(session('account-b'));
    gate.resolve({ status: 403, body: rotationRequiredEnvelope() });

    await expect(pending).rejects.toMatchObject({ code: 'ROTATION_REQUIRED' });
    expect(redirects).toEqual([]);
  });

  it('does not redirect a 403 that resolves after the session was cleared', async () => {
    const gate = deferred<StubResponse>();
    const redirects: string[] = [];
    const client = clientWith(redirects, jest.fn(() => gate.promise));
    client.setSession(session('account-a'));

    const pending = client.request('/api/v1/members/me');
    client.clearSession();
    gate.resolve({ status: 403, body: rotationRequiredEnvelope() });

    await expect(pending).rejects.toMatchObject({ code: 'ROTATION_REQUIRED' });
    expect(redirects).toEqual([]);
  });
});

describe('ApiClient current rotation denial (Odin round 5)', () => {
  it('still redirects when the denial belongs to the current session', async () => {
    const redirects: string[] = [];
    const client = clientWith(
      redirects,
      jest.fn(async () => ({ status: 403, body: rotationRequiredEnvelope() })),
    );
    client.setSession(session('account-a'));

    await expect(client.request('/api/v1/members/me')).rejects.toMatchObject({
      code: 'ROTATION_REQUIRED',
    });
    expect(redirects).toEqual([ROTATION_ROUTE]);
  });
});
