// P2 draft readers and display coercions (028-platform-stabilization T112:
// split out of validation/fields.ts to hold every file under its ceiling).
// Pure functions and types only. Strict TS: no `any`.

import type { BaptismStatus, CommunicantStatus } from '../api/model';

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

export function asString(value: unknown): string {
  return typeof value === 'string' ? value : '';
}

export function asBaptismStatus(value: unknown): BaptismStatus | null {
  if (value === 'baptized' || value === 'not_baptized') return value;
  return null;
}

export function asCommunicantStatus(value: unknown): CommunicantStatus | null {
  if (value === 'communicant' || value === 'not_communicant') return value;
  return null;
}

/** Backend P3/P4 photo ids are numeric while fixtures use strings: accept both. */
export function asPhotoId(value: unknown): string | null {
  if (typeof value === 'string' && value.length > 0) return value;
  if (typeof value === 'number' && Number.isFinite(value)) return String(Math.trunc(value));
  return null;
}

/** Resume preview key varies (fixture `photoPreviewUrl`, P3 `previewUrl` /
 * `previewReference` / `storageReference`): first non-empty string wins. */
export function asPreviewRef(draft: Record<string, unknown>): string | null {
  const keys: readonly string[] = [
    'photoPreviewUrl',
    'previewUrl',
    'previewReference',
    'storageReference',
  ];
  for (const key of keys) {
    const value = draft[key];
    if (typeof value === 'string' && value.length > 0) return value;
  }
  return null;
}

/** P2 resume shape: fixtures wrap fields in `draft` while the real backend
 * (`MemberProfileService.resumeDraft`) returns the flat view.
 * An explicit `draft: null` is the empty state (no draft yet). */
export function extractDraft(body: unknown): Record<string, unknown> | null {
  if (!isRecord(body)) return null;
  if ('draft' in body) {
    const wrapped = body['draft'];
    return isRecord(wrapped) ? wrapped : null;
  }
  return body;
}

/** T096 (FR-102): client mirror of the server `countryUsesPostalCodes`
 * deny-list (`MemberProfileService`, T079). Normalized country names plus
 * ISO-3166 alpha-2 / alpha-3 codes for countries with no national postcode
 * system. Every other country - including unrecognized values - uses postal
 * codes (fail-closed). A blank country returns false: the missing-`Country`
 * error already covers it, matching the server.
 */
const COUNTRIES_WITHOUT_POSTAL_CODES: ReadonlySet<string> = new Set([
  'hong kong',
  'hongkong',
  'hk',
  'hkg',
  'uganda',
  'ug',
  'uga',
  'ghana',
  'gh',
  'gha',
  'united arab emirates',
  'uae',
  'ae',
  'are',
]);

export function countryUsesPostalCodes(country: string): boolean {
  if (country.trim().length === 0) return false;
  const normalized = country.trim().toLowerCase().replace(/\s+/g, ' ');
  return !COUNTRIES_WITHOUT_POSTAL_CODES.has(normalized);
}

