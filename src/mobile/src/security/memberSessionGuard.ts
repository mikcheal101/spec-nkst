/**
 * Member-app denial read from an access token. The token payload is used for
 * rendering decisions only: the server stays the authority, and the signature
 * is not checked here because a forged token can only close the app, never
 * open it. A token without a readable payload admits nothing extra - the
 * existing tier and verification guards still run.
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

/** Token payload claims, or null when the token is absent or unreadable. */
export function payloadOf(token: string | null | undefined): Record<string, unknown> | null {
  if (typeof token !== 'string') return null;
  const part = token.split('.')[1];
  if (part === undefined || part === '') return null;
  const decoded = decodeBase64Url(part);
  if (decoded === null) return null;
  try {
    const parsed: unknown = JSON.parse(decoded);
    return parsed !== null && typeof parsed === 'object'
      ? (parsed as Record<string, unknown>)
      : null;
  } catch {
    return null;
  }
}

/** Standard denial for a leadership/admin account, null for an admitted member. */
export function denialFromAccessToken(
  token: string | null | undefined,
): MemberGuardDenial | null {
  const claims = payloadOf(token);
  if (claims === null) return null;
  return memberGuardDenial(claims.authorities, claims.titles);
}
