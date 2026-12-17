// Announcements API adapter (T036, US1): reads the live announcement feed.
// Church and tier scope are resolved by the announcement service from the
// session principal, so this adapter carries pagination only. It accepts no
// churchId, role, or tier parameter and adds no scope header - a caller has no
// way to override scope from the client.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import type { ApiClient } from '../../../api/client';

/** Canonical member announcement read path (announcement-service). */
export const ANNOUNCEMENTS_PATH = '/api/v1/announcements';

/** One announcement row as the scoped read returns it. */
export interface Announcement {
  readonly id: number;
  readonly title: string;
  readonly content: string;
  readonly priority: string;
  /** ISO-8601 expiry; null when the server omits it. */
  readonly expiresAt: string | null;
  readonly audience: string;
  readonly eligibleStandard: boolean;
  readonly rolesAllowed: readonly string[];
}

/** Normalized Spring page of scoped announcements. */
export interface AnnouncementsPage {
  readonly items: readonly Announcement[];
  readonly page: number;
  readonly size: number;
  readonly totalElements: number;
  readonly totalPages: number;
}

/**
 * Read parameters. Deliberately pagination only: scope is server-side, so a
 * caller cannot pass a church or tier override through this adapter.
 */
interface AnnouncementsQuery {
  readonly page?: number;
  readonly size?: number;
}

/** Scoped announcement reads used by the announcements feature. */
export interface AnnouncementsApi {
  list(query?: AnnouncementsQuery): Promise<AnnouncementsPage>;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function stringOf(value: unknown): string {
  return typeof value === 'string' ? value : '';
}

function numberOr(value: unknown, fallback: number): number {
  return typeof value === 'number' && Number.isFinite(value) ? value : fallback;
}

function rolesOf(value: unknown): readonly string[] {
  if (!Array.isArray(value)) return [];
  return value.filter((role): role is string => typeof role === 'string');
}

/** One row, or null when the payload lacks the identity fields. */
function announcementOf(value: unknown): Announcement | null {
  if (!isRecord(value)) return null;
  if (typeof value.id !== 'number' || typeof value.title !== 'string') return null;
  return {
    id: value.id,
    title: value.title,
    content: stringOf(value.content),
    priority: stringOf(value.priority),
    expiresAt: typeof value.expiresAt === 'string' ? value.expiresAt : null,
    audience: stringOf(value.audience),
    eligibleStandard: value.eligibleStandard === true,
    rolesAllowed: rolesOf(value.rolesAllowed),
  };
}

/**
 * Normalizes the announcement page envelope. Malformed rows are dropped
 * instead of rendered, and a malformed body reads as an empty page, so a bad
 * payload fails closed to the empty state and never to a crash.
 */
export function announcementsPageOf(body: unknown): AnnouncementsPage {
  if (!isRecord(body) || !Array.isArray(body.content)) {
    return { items: [], page: 0, size: 0, totalElements: 0, totalPages: 0 };
  }
  const items = body.content
    .map(announcementOf)
    .filter((item): item is Announcement => item !== null);
  return {
    items,
    page: numberOr(body.number, 0),
    size: numberOr(body.size, items.length),
    totalElements: numberOr(body.totalElements, items.length),
    totalPages: numberOr(body.totalPages, items.length === 0 ? 0 : 1),
  };
}

function queryStringOf(query: AnnouncementsQuery): string {
  const parts: string[] = [];
  if (query.page !== undefined) parts.push(`page=${encodeURIComponent(String(query.page))}`);
  if (query.size !== undefined) parts.push(`size=${encodeURIComponent(String(query.size))}`);
  return parts.length === 0 ? '' : `?${parts.join('&')}`;
}

/**
 * Creates the scoped announcement read adapter over the shared
 * {@link ApiClient}, which attaches the bearer session and the shared error
 * handling. No scope headers or scope query parameters are added here.
 */
export function createAnnouncementsApi(client: ApiClient): AnnouncementsApi {
  return {
    async list(query: AnnouncementsQuery = {}): Promise<AnnouncementsPage> {
      const body = await client.request<unknown>(`${ANNOUNCEMENTS_PATH}${queryStringOf(query)}`);
      return announcementsPageOf(body);
    },
  };
}
