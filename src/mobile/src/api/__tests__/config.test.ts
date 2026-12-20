/**
 * T164 [fail-first] — API origin config (FR-010).
 *
 * The shell-owned `ApiClient` and the `useSignOut` server revocation share
 * this origin instead of a hard-coded `baseUrl: ''`. Resolution order: the
 * Expo public env var first (`EXPO_PUBLIC_API_BASE_URL`), else the empty
 * relative-URL default. A trailing slash is stripped so
 * `${baseUrl}${path}` never doubles it.
 */

import { getAnnouncementsBaseUrl, getApiBaseUrl, getAuthBaseUrl } from '../config';

const KEY = 'EXPO_PUBLIC_API_BASE_URL';
const AUTH_KEY = 'EXPO_PUBLIC_AUTH_BASE_URL';
const ANNOUNCEMENTS_KEY = 'EXPO_PUBLIC_ANNOUNCEMENTS_BASE_URL';

const previousEnv: { api?: string; auth?: string; announcements?: string } = {};

beforeEach(() => {
  previousEnv.api = process.env[KEY];
  previousEnv.auth = process.env[AUTH_KEY];
  previousEnv.announcements = process.env[ANNOUNCEMENTS_KEY];
});

afterEach(() => {
  restoreEnv(KEY, previousEnv.api);
  restoreEnv(AUTH_KEY, previousEnv.auth);
  restoreEnv(ANNOUNCEMENTS_KEY, previousEnv.announcements);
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

  it('keeps a port that merely starts with 82 unchanged', () => {
    delete process.env[AUTH_KEY];
    expect(getAuthBaseUrl('http://localhost:8200')).toBe('http://localhost:8200');
  });

  it('returns empty when no origin is configured', () => {
    delete process.env[AUTH_KEY];
    delete process.env[KEY];
    expect(getAuthBaseUrl()).toBe('');
    expect(getAuthBaseUrl('')).toBe('');
  });
});

describe('announcements origin config', () => {
  it('prefers the explicit announcements origin override and strips trailing slashes', () => {
    process.env[KEY] = 'http://localhost:82';
    process.env[ANNOUNCEMENTS_KEY] = 'https://announcements.test///';
    expect(getAnnouncementsBaseUrl()).toBe('https://announcements.test');
  });

  it('derives the announcements origin from a :82 API origin', () => {
    delete process.env[ANNOUNCEMENTS_KEY];
    expect(getAnnouncementsBaseUrl('http://localhost:82')).toBe('http://localhost:83');
  });

  it('derives from the auth origin when the API origin is the E2E bridge', () => {
    delete process.env[ANNOUNCEMENTS_KEY];
    expect(getAnnouncementsBaseUrl('http://localhost:8088', 'http://localhost:81')).toBe(
      'http://localhost:83',
    );
  });

  it('derives from the configured auth origin when no argument is given', () => {
    delete process.env[ANNOUNCEMENTS_KEY];
    process.env[KEY] = 'http://localhost:8088';
    process.env[AUTH_KEY] = 'http://10.0.2.2:81';
    expect(getAnnouncementsBaseUrl()).toBe('http://10.0.2.2:83');
  });

  it('keeps a single-gateway origin without a local port as is', () => {
    delete process.env[ANNOUNCEMENTS_KEY];
    expect(getAnnouncementsBaseUrl('https://api.test')).toBe('https://api.test');
  });
});

describe('announcements origin exact-port matching', () => {
  it('keeps a port that merely starts with 82 unchanged', () => {
    delete process.env[ANNOUNCEMENTS_KEY];
    expect(getAnnouncementsBaseUrl('http://localhost:8200')).toBe('http://localhost:8200');
  });

  it('keeps an auth port that merely starts with 81 unchanged', () => {
    delete process.env[ANNOUNCEMENTS_KEY];
    expect(getAnnouncementsBaseUrl('http://localhost:8088', 'http://localhost:8100')).toBe(
      'http://localhost:8088',
    );
  });

  it('returns empty when no origin is configured', () => {
    delete process.env[ANNOUNCEMENTS_KEY];
    delete process.env[AUTH_KEY];
    delete process.env[KEY];
    expect(getAnnouncementsBaseUrl()).toBe('');
  });
});
