/**
 * Pure mobile self-service role guard: fail-closed deny path for leadership
 * and admin roles. No lifecycle, network, keystore, or navigation; callers
 * render the returned standard error and change no state.
 *
 * Inversion of web `portalAllows` (src/web/src/App.tsx): every role the web
 * portal admits is denied mobile self-service; plain members (baptised and
 * non-baptised, no leadership) are admitted. One shared src/mobile/ codebase
 * serves iOS and Android. Strict TS.
 */

export type MobileRoleDenial = {
  readonly code: string;
  readonly message: string;
};

/** Web portal roles denied mobile self-service (mirrors web PORTAL_ROLES). */
export const PORTAL_ROLES: readonly string[] = [
  'ELDER',
  'ADMIN',
  'SUPER_ADMIN',
  'PASTOR',
  'DEACON',
  'CHURCH_ADMIN',
];

/** Machine code of the mobile self-service denial (tier-guard standard). */
export const MOBILE_ROLE_DENIAL_CODE = 'AUTHZ_FORBIDDEN';

/** Human message of the mobile self-service denial. Never varies per role. */
export const MOBILE_ROLE_DENIAL_MESSAGE = 'Access denied';

/** Normalizes a role like web `cleanRole`: upper-case, strip ROLE_, trim. */
function cleanRole(value: unknown): string {
  return String(value ?? '')
    .toUpperCase()
    .replace(/^ROLE_/, '')
    .trim();
}

/** True iff the titles input carries at least one non-blank leadership title. */
function hasLeadershipTitle(titles: unknown): boolean {
  if (typeof titles === 'string') return titles.trim() !== '';
  if (Array.isArray(titles)) {
    return titles.some((entry) => typeof entry === 'string' && entry.trim() !== '');
  }
  return false;
}

function hasPortalRole(role: unknown): boolean {
  const roles = Array.isArray(role) ? role : [role];
  return roles.some((entry) => {
    const cleaned = cleanRole(entry);
    return cleaned !== '' && PORTAL_ROLES.includes(cleaned);
  });
}

/**
 * True iff mobile self-service is allowed: no portal role and no assigned
 * leadership title. Pure: reads inputs only, mutates nothing, no side
 * effects. Unknown, missing, or blank roles with no title admit (plain
 * member); any portal role or non-blank title denies.
 */
export function allowsSelfService(role: unknown, titles?: unknown): boolean {
  if (hasPortalRole(role)) return false;
  if (hasLeadershipTitle(titles)) return false;
  return true;
}

/**
 * Standard denial for a denied caller, null for an admitted caller. Pure:
 * returns a fresh object per call so callers can never mutate shared state.
 */
export function selfServiceDenial(role: unknown, titles?: unknown): MobileRoleDenial | null {
  if (allowsSelfService(role, titles)) return null;
  return { code: MOBILE_ROLE_DENIAL_CODE, message: MOBILE_ROLE_DENIAL_MESSAGE };
}
