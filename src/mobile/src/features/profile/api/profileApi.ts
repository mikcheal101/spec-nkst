// Member self-service profile transport (T031, US1): GET and PATCH
// `/api/v1/members/me/profile` (member-profile-api.openapi.yaml). The server
// scopes by principal claims, so no member or church identifier is ever sent.
// Responses are parsed into the contract shape; an unreadable 2xx body fails
// closed with a retryable error instead of leaking a half-typed object.
// Strict TS: no `any`.

import type { ApiClient } from '../../../api/client';

/** Self-service profile path (api-service). */
export const PROFILE_PATH = '/api/v1/members/me/profile';

/** Shown when a 2xx body does not match the contract shape. */
export const PROFILE_UNREADABLE_MESSAGE = 'Profile response was not readable. Try again.';

const JSON_HEADERS = { 'Content-Type': 'application/json' };

/** Injectable transport: the rotation-gated `ApiClient.request`. */
export type ProfileRequest = Pick<ApiClient, 'request'>;

/** Contract MemberProfile (member-profile-api.openapi.yaml). */
export interface MemberProfile {
  readonly id: number;
  readonly firstName: string;
  readonly lastName: string;
  readonly memberClass: string;
  readonly role: string;
  readonly churchId: number;
  readonly status: string;
  readonly phone: string;
  readonly email: string | null;
  readonly address: string | null;
  readonly photoId: number | null;
}

/** Contract ProfileUpdateRequest: only these three fields are accepted. */
export interface ProfileUpdateRequest {
  readonly phone: string;
  readonly email: string | null;
  readonly address: string | null;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

/** Positive integer id from a numeric or numeric-string slot, or null. */
function idOf(value: unknown): number | null {
  if (typeof value === 'number' && Number.isInteger(value) && value > 0) return value;
  if (typeof value === 'string' && /^\d+$/.test(value.trim())) {
    const parsed = Number.parseInt(value.trim(), 10);
    return parsed > 0 ? parsed : null;
  }
  return null;
}

/** Required text slot; blank values are missing. */
function textOf(value: unknown): string | null {
  return typeof value === 'string' && value.trim().length > 0 ? value.trim() : null;
}

/** Optional text slot: blank or absent becomes null. */
function optionalTextOf(value: unknown): string | null {
  return textOf(value);
}

/** Optional id slot: absent or null becomes null. */
function optionalIdOf(value: unknown): number | null {
  return idOf(value);
}

/** Required identity fields every readable profile carries. */
interface ProfileIdentity {
  id: number;
  churchId: number;
  firstName: string;
  lastName: string;
  memberClass: string;
  role: string;
  status: string;
  phone: string;
}

function identityOf(body: Record<string, unknown>): ProfileIdentity | null {
  const id = idOf(body.id);
  const churchId = idOf(body.churchId);
  const firstName = textOf(body.firstName);
  const lastName = textOf(body.lastName);
  const memberClass = textOf(body.memberClass);
  const role = textOf(body.role);
  const status = textOf(body.status);
  const phone = textOf(body.phone);
  if (
    id === null ||
    churchId === null ||
    firstName === null ||
    lastName === null ||
    memberClass === null ||
    role === null ||
    status === null ||
    phone === null
  ) {
    return null;
  }
  return { id, churchId, firstName, lastName, memberClass, role, status, phone };
}

/**
 * Parses one MemberProfile body. Required identity fields must be present;
 * optional contact fields normalize blank strings to null. Returns null when
 * the body cannot be trusted as a profile.
 */
export function parseMemberProfile(body: unknown): MemberProfile | null {
  if (!isRecord(body)) return null;
  const identity = identityOf(body);
  if (identity === null) return null;
  return {
    ...identity,
    email: optionalTextOf(body.email),
    address: optionalTextOf(body.address),
    photoId: optionalIdOf(body.photoId),
  };
}

function requireProfile(body: unknown): MemberProfile {
  const profile = parseMemberProfile(body);
  if (profile === null) throw new Error(PROFILE_UNREADABLE_MESSAGE);
  return profile;
}

/** Reads the signed-in member profile. */
export async function fetchProfile(
  client: ProfileRequest,
  path: string = PROFILE_PATH,
): Promise<MemberProfile> {
  const body = await client.request<unknown>(path, { method: 'GET' });
  return requireProfile(body);
}

/**
 * Updates the allowed contact fields. The caller sends an already-normalized
 * payload (T030), so the server sees one canonical phone, a null-or-valid
 * email, and a trimmed address.
 */
export async function updateProfile(
  client: ProfileRequest,
  update: ProfileUpdateRequest,
  path: string = PROFILE_PATH,
): Promise<MemberProfile> {
  const body = await client.request<unknown>(path, {
    method: 'PATCH',
    headers: JSON_HEADERS,
    body: JSON.stringify({
      phone: update.phone,
      email: update.email,
      address: update.address,
    }),
  });
  return requireProfile(body);
}
