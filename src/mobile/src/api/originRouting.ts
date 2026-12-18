// Path-to-origin routing for the shell-owned API client (028-platform-
// stabilization). One shared src/mobile/ codebase serves iOS and Android.
// Strict TS: no `any`.
//
// The app speaks to more than one origin in the local/E2E stack: auth paths
// live on the auth service, announcement reads on the announcement service,
// and every other path on the API origin. This module keeps that decision
// pure and unit-testable instead of growing the client.

/** Origins one request path can resolve to. */
export interface ApiOrigins {
  readonly baseUrl: string;
  readonly authBaseUrl: string;
  readonly announcementsBaseUrl: string;
}

const AUTH_PREFIX = '/api/v1/auth';
const ANNOUNCEMENTS_PREFIX = '/api/v1/announcements';

/** Path without query string or fragment. */
export function pathnameOf(path: string): string {
  return path.replace(/[?#].*$/, '');
}

/** Exact prefix or a slash-delimited child of it (never a string near-miss). */
function isUnder(pathname: string, prefix: string): boolean {
  return pathname === prefix || pathname.startsWith(`${prefix}/`);
}

/** True iff the request targets the auth service (`/api/v1/auth/*`). */
export function isAuthPath(path: string): boolean {
  return isUnder(pathnameOf(path), AUTH_PREFIX);
}

/**
 * True iff the request targets the announcement read paths
 * (`/api/v1/announcements` and children). A near-miss such as
 * `/api/v1/announcementscount` is not matched.
 */
export function isAnnouncementsPath(path: string): boolean {
  return isUnder(pathnameOf(path), ANNOUNCEMENTS_PREFIX);
}

/**
 * Origin for one request path: auth paths use the auth origin, announcement
 * paths use the announcement origin, every other path uses the API origin.
 */
export function originForPath(path: string, origins: ApiOrigins): string {
  if (isAuthPath(path)) return origins.authBaseUrl;
  if (isAnnouncementsPath(path)) return origins.announcementsBaseUrl;
  return origins.baseUrl;
}
