/**
 * T164 [fail-first] — API origin config (FR-010).
 *
 * The shell-owned `ApiClient` and the `useSignOut` server revocation share
 * this origin instead of a hard-coded `baseUrl: ''`. Resolution order: the
 * Expo public env var first (`EXPO_PUBLIC_API_BASE_URL`), else the empty
 * relative-URL default. A trailing slash is stripped so
 * `${baseUrl}${path}` never doubles it.
 */

import { getApiBaseUrl, getAuthBaseUrl } from '../config';

const KEY = 'EXPO_PUBLIC_API_BASE_URL';
const AUTH_KEY = 'EXPO_PUBLIC_AUTH_BASE_URL';

const previousEnv: { api?: string; auth?: string } = {};

beforeEach(() => {
  previousEnv.api = process.env[KEY];
  previousEnv.auth = process.env[AUTH_KEY];
});

afterEach(() => {
  restoreEnv(KEY, previousEnv.api);
  restoreEnv(AUTH_KEY, previousEnv.auth);
});

function restoreEnv(key: string, previous: string | undefined): void {
  if (previous === undefined) {
    delete process.env[key];
  } else {
    process.env[key] = previous;
  }
}

describe('api origin config (T164, FR-010)', () => {
  it('returns empty when no origin is configured', () => {
    delete process.env[KEY];
    expect(getApiBaseUrl()).toBe('');
  });

  it('returns the configured origin and strips trailing slashes', () => {
    process.env[KEY] = 'https://api.test///';
    expect(getApiBaseUrl()).toBe('https://api.test');
  });
});

describe('auth origin config (mobile-matrix §10.3)', () => {
  it('prefers the explicit auth origin override and strips trailing slashes', () => {
    process.env[KEY] = 'http://localhost:82';
    process.env[AUTH_KEY] = 'https://auth.test///';
    expect(getAuthBaseUrl()).toBe('https://auth.test');
  });

  it('derives the auth origin from a :82 API origin', () => {
    delete process.env[AUTH_KEY];
    expect(getAuthBaseUrl('http://localhost:82')).toBe('http://localhost:81');
  });

  it('derives from the configured API origin when no argument is given', () => {
    delete process.env[AUTH_KEY];
    process.env[KEY] = 'http://localhost:82';
    expect(getAuthBaseUrl()).toBe('http://localhost:81');
  });

  it('keeps a single-gateway origin without a :82 port as is', () => {
    delete process.env[AUTH_KEY];
    expect(getAuthBaseUrl('https://api.test')).toBe('https://api.test');
  });

  it('returns empty when no origin is configured', () => {
    delete process.env[AUTH_KEY];
    delete process.env[KEY];
    expect(getAuthBaseUrl()).toBe('');
    expect(getAuthBaseUrl('')).toBe('');
  });
});
