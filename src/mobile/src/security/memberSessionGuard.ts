/**
 * Member-app denial read from an access token. The token payload is used for
 * rendering decisions only: the server stays the authority, and the signature
 * is not checked here because a forged token can only close the app, never
 * open it. A token without a readable payload admits nothing extra - the
 * existing tier and verification guards still run.
 *
 * Real claims: tokens issued today carry `authorities` (role-only) plus the
 * standard JWT slots (`sub`, `iat`, `exp`). No issuer sends `titles`, so the
 * titles branch stays forward-compatible only - it is documented here rather
 * than assumed to be live. An expired payload reads as null (no denial): the
 * server rejects the token anyway, and expiry must never be rendered as the
 * leadership denial.
 */

import { memberGuardDenial, type MemberGuardDenial } from './memberGuard';

const BASE64_ALPHABET =
  'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';

/** Decodes base64url text without a runtime dependency (Hermes has no Buffer). */
function decodeBase64Url(text: string): string | null {
  let bits = 0;
  let value = 0;
  let out = '';
  for (const char of text.replace(/-/g, '+').replace(/_/g, '/')) {
    if (char === '=') break;
    const index = BASE64_ALPHABET.indexOf(char);
    if (index < 0) return null;
    value = (value << 6) | index;
    bits += 6;
    if (bits >= 8) {
      bits -= 8;
      out += String.fromCharCode((value >> bits) & 0xff);
    }
  }
  return out;
}

/**
 * UTF-8 text from the decoded byte string (L4): the payload is UTF-8 JSON,
 * so reading it as Latin-1 would corrupt every non-ASCII claim. A malformed
 * sequence falls back to the raw bytes, which JSON parsing then rejects.
 */
function decodeUtf8(binary: string): string {
  try {
    const escaped = Array.from(binary, (char) =>
      `%${char.charCodeAt(0).toString(16).padStart(2, '0')}`,
    ).join('');
    return decodeURIComponent(escaped);
  } catch {
    return binary;
  }
}

/** True when the numeric JWT `exp` claim is in the past (seconds since epoch). */
function isExpired(claims: Record<string, unknown>): boolean {
  const exp = claims.exp;
  return typeof exp === 'number' && Number.isFinite(exp) && exp * 1000 <= Date.now();
}

/** Token payload claims, or null when absent, unreadable, non-object, or expired. */
export function payloadOf(token: string | null | undefined): Record<string, unknown> | null {
  if (typeof token !== 'string') return null;
  const part = token.split('.')[1];
  if (part === undefined || part === '') return null;
  const decoded = decodeBase64Url(part);
  if (decoded === null) return null;
  let parsed: unknown;
  try {
    parsed = JSON.parse(decodeUtf8(decoded));
  } catch {
    return null;
  }
  // L3: an array is an object in JS but never a JWT claims map.
  if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) return null;
  const claims = parsed as Record<string, unknown>;
  return isExpired(claims) ? null : claims;
}

/** Standard denial for a leadership/admin account, null for an admitted member. */
export function denialFromAccessToken(
  token: string | null | undefined,
): MemberGuardDenial | null {
  const claims = payloadOf(token);
  if (claims === null) return null;
  return memberGuardDenial(claims.authorities, claims.titles);
}
