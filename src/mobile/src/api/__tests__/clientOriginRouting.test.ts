/**
 * ApiClient origin routing: the shared client sends auth paths to the auth
 * origin, announcement reads to the announcement origin, and every other
 * path to the API origin. A client without an announcements origin keeps the
 * API origin (single-gateway default). No network, no keystore.
 */

import { ApiClient, type ApiFetcher } from '../client';

interface RecordedCall {
  readonly url: string;
}

function makeClient(announcementsBaseUrl?: string): { client: ApiClient; calls: RecordedCall[] } {
  const calls: RecordedCall[] = [];
  const fetcher: ApiFetcher = async (url) => {
    calls.push({ url });
    return { status: 200, body: { ok: true } };
  };
  const client = new ApiClient({
    baseUrl: 'http://api.example',
    authBaseUrl: 'http://auth.example',
    ...(announcementsBaseUrl === undefined ? {} : { announcementsBaseUrl }),
    fetcher,
    onRotationRequired: () => undefined,
  });
  return { client, calls };
}

describe('ApiClient origin routing', () => {
  it('routes auth, announcement, and default paths to their origins', async () => {
    const { client, calls } = makeClient('http://announcements.example');

    await client.request('/api/v1/auth/sign-in');
    await client.request('/api/v1/announcements?page=0&size=20');
    await client.request('/api/v1/members/me');

    expect(calls.map((call) => call.url)).toEqual([
      'http://auth.example/api/v1/auth/sign-in',
      'http://announcements.example/api/v1/announcements?page=0&size=20',
      'http://api.example/api/v1/members/me',
    ]);
  });

  it('keeps announcements on the API origin when no announcements origin is set', async () => {
    const { client, calls } = makeClient();

    await client.request('/api/v1/announcements');

    expect(calls[0].url).toBe('http://api.example/api/v1/announcements');
  });
});
