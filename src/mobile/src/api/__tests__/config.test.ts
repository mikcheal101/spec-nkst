/**
 * T164 [fail-first] — API origin config (FR-010).
 *
 * The shell-owned `ApiClient` and the `useSignOut` server revocation share
 * this origin instead of a hard-coded `baseUrl: ''`. Resolution order: the
 * Expo public env var first (`EXPO_PUBLIC_API_BASE_URL`), else the empty
 * relative-URL default. A trailing slash is stripped so
 * `${baseUrl}${path}` never doubles it.
 */

import { getApiBaseUrl } from '../config';

const KEY = 'EXPO_PUBLIC_API_BASE_URL';

describe('api origin config (T164, FR-010)', () => {
  let previous: string | undefined;

  beforeEach(() => {
    previous = process.env[KEY];
  });

  afterEach(() => {
    if (previous === undefined) {
      delete process.env[KEY];
    } else {
      process.env[KEY] = previous;
    }
  });

  it('returns empty when no origin is configured', () => {
    delete process.env[KEY];
    expect(getApiBaseUrl()).toBe('');
  });

  it('returns the configured origin and strips trailing slashes', () => {
    process.env[KEY] = 'https://api.test///';
    expect(getApiBaseUrl()).toBe('https://api.test');
  });
});
