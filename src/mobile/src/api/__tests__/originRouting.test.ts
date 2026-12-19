/**
 * Origin routing for the shell-owned API client: auth paths, announcement
 * reads, and everything else resolve to their own origin, and near-miss
 * prefixes never cross over. Pure unit tests, no network.
 */

import {
  isAnnouncementsPath,
  isAuthPath,
  originForPath,
  pathnameOf,
  type ApiOrigins,
} from '../originRouting';

const ORIGINS: ApiOrigins = {
  baseUrl: 'http://api.example',
  authBaseUrl: 'http://auth.example',
  announcementsBaseUrl: 'http://announcements.example',
};

describe('pathnameOf', () => {
  it('drops the query string and fragment', () => {
    expect(pathnameOf('/api/v1/announcements?page=0#top')).toBe('/api/v1/announcements');
    expect(pathnameOf('/api/v1/announcements')).toBe('/api/v1/announcements');
  });
});

describe('isAuthPath', () => {
  it('matches the exact auth root and children only', () => {
    expect(isAuthPath('/api/v1/auth')).toBe(true);
    expect(isAuthPath('/api/v1/auth/sign-in?x=1')).toBe(true);
    expect(isAuthPath('/api/v1/auth#session')).toBe(true);
    expect(isAuthPath('/api/v1/authentic')).toBe(false);
    expect(isAuthPath('/api/v1/members/me')).toBe(false);
  });
});

describe('isAnnouncementsPath', () => {
  it('matches the announcement root and children only', () => {
    expect(isAnnouncementsPath('/api/v1/announcements')).toBe(true);
    expect(isAnnouncementsPath('/api/v1/announcements?page=1&size=20')).toBe(true);
    expect(isAnnouncementsPath('/api/v1/announcements/7')).toBe(true);
    expect(isAnnouncementsPath('/api/v1/announcementscount')).toBe(false);
    expect(isAnnouncementsPath('/api/v1/auth/announcements')).toBe(false);
  });
});

describe('originForPath', () => {
  it('routes each path family to its own origin', () => {
    expect(originForPath('/api/v1/auth/sign-in', ORIGINS)).toBe('http://auth.example');
    expect(originForPath('/api/v1/announcements?page=0', ORIGINS)).toBe(
      'http://announcements.example',
    );
    expect(originForPath('/api/v1/members/me', ORIGINS)).toBe('http://api.example');
  });

  it('keeps a near-miss announcement prefix on the API origin', () => {
    expect(originForPath('/api/v1/announcementscount', ORIGINS)).toBe('http://api.example');
  });
});
