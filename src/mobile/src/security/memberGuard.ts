/**
 * Member-only app guard: fail-closed deny path for leadership and admin
 * accounts (FR-012). The member app blocks ELDER, ADMIN, SUPER_ADMIN,
 * PASTOR, DEACON, CHURCH_ADMIN, TREASURER, and every account carrying a
 * leadership title. A plain member passes.
 *
 * Pure: reads its inputs only. It never clears or mutates the session, so a
 * blocked leadership account keeps its session valid while the member
 * surface stays closed. No lifecycle, network, keystore, or navigation.
 *
 * Fail-closed: a missing, blank, or malformed role claim denies because the
 * guard cannot prove the account is not leadership. Malformed title entries
 * deny too. The role denylist stays authoritative for well-formed roles.
 * Roles trim before the ROLE_ strip and every repeated prefix is stripped,
 * so `' role_deacon '` cannot slip through.
 *
 * One shared src/mobile/ codebase serves iOS and Android. Strict TS.
 *
 * Titles today: the auth service issues tokens with `authorities` only
 * (role-only), so the title rule is forward-compatible, not live evidence.
 * It stays because a future issuer may add `titles`, and a member carrying a
 * leadership title must then still be blocked.
 */

/** Leadership and admin roles blocked from the member app (FR-012). */
export const LEADERSHIP_ROLES: readonly string[] = [
  'ELDER',
  'ADMIN',
  'SUPER_ADMIN',
  'PASTOR',
  'DEACON',
  'CHURCH_ADMIN',
  'TREASURER',
];

/** Machine code of the member-app denial (same standard as the tier guard). */
export const MEMBER_DENIAL_CODE = 'AUTHZ_FORBIDDEN';

/** Human message of the member-app denial. Never varies per reason. */
export const MEMBER_DENIAL_MESSAGE = 'Access denied';

/** Standard denial body returned to a blocked account. */
export interface MemberGuardDenial {
  readonly code: string;
  readonly message: string;
}

/** Scalar or authority-list input as an entry list; absent values yield none. */
function roleEntries(role: unknown): readonly unknown[] {
  if (role === null || role === undefined) return [];
  return Array.isArray(role) ? role : [role];
}

/** Trims, upper-cases, and strips every leading ROLE_ prefix. */
function normalizeRole(value: string): string {
  return value
    .trim()
    .toUpperCase()
    .replace(/^(?:ROLE_)+/, '')
    .trim();
}

/** Non-null, non-string entries are malformed authority data, never a role. */
function isMalformedEntry(entry: unknown): boolean {
  return entry !== null && entry !== undefined && typeof entry !== 'string';
}

/** True iff the role input names a blocked leadership or admin role. */
export function isLeadershipRole(role: unknown): boolean {
  return roleEntries(role).some((entry) => {
    if (typeof entry !== 'string') return false;
    const normalized = normalizeRole(entry);
    return normalized !== '' && LEADERSHIP_ROLES.includes(normalized);
  });
}

/**
 * True iff the title input carries a non-blank title or malformed entry.
 * Forward-compatible: current tokens do not carry a `titles` claim.
 */
export function hasLeadershipTitle(titles: unknown): boolean {
  const entries =
    titles === null || titles === undefined ? [] : Array.isArray(titles) ? titles : [titles];
  return entries.some((entry) =>
    typeof entry === 'string' ? entry.trim() !== '' : isMalformedEntry(entry),
  );
}

/** True iff at least one role entry is a string and none is malformed. */
function hasVerifiableRole(role: unknown): boolean {
  const entries = roleEntries(role);
  if (entries.length === 0) return false;
  if (entries.some((entry) => isMalformedEntry(entry))) return false;
  return entries.some((entry) => typeof entry === 'string' && normalizeRole(entry) !== '');
}

/**
 * True iff the member app may open: a verifiable role claim, no leadership
 * role, and no leadership title. Pure: reads inputs only, mutates nothing,
 * and preserves the session for every outcome.
 */
export function allowsMemberApp(role: unknown, titles?: unknown): boolean {
  if (!hasVerifiableRole(role)) return false;
  if (isLeadershipRole(role)) return false;
  return !hasLeadershipTitle(titles);
}

/**
 * Standard denial for a blocked account, null for an admitted member. The
 * denial never names the reason, so role and title holders cannot be told
 * apart. Pure: returns a fresh object per call.
 */
export function memberGuardDenial(role: unknown, titles?: unknown): MemberGuardDenial | null {
  if (allowsMemberApp(role, titles)) return null;
  return { code: MEMBER_DENIAL_CODE, message: MEMBER_DENIAL_MESSAGE };
}
