/**
 * T013 member-app guard tests (028-platform-stabilization US1).
 *
 * Contract authority: spec FR-012 and acceptance scenario 5. A leadership or
 * admin account (ELDER, ADMIN, SUPER_ADMIN, PASTOR, DEACON, CHURCH_ADMIN,
 * TREASURER) or any account carrying a leadership title is blocked from the
 * member app. A plain member passes. The guard is pure and never clears the
 * session, so a blocked leadership account keeps its session while the member
 * surface stays closed.
 *
 * Fail-closed additions over the 024 sign-in guard: role claims are trimmed
 * before the ROLE_ strip (no `' role_deacon '` bypass), repeated ROLE_
 * prefixes are stripped, and a missing, blank, or malformed role claim denies
 * because the guard cannot prove the account is not leadership.
 *
 * Runner: Jest per src/mobile/jest.config.js. Strict TS.
 */

import {
  allowsMemberApp,
  hasLeadershipTitle,
  isLeadershipRole,
  LEADERSHIP_ROLES,
  MEMBER_DENIAL_CODE,
  MEMBER_DENIAL_MESSAGE,
  memberGuardDenial,
} from '../memberGuard';

describe('LEADERSHIP_ROLES', () => {
  it('lists exactly the FR-012 leadership and admin roles', () => {
    expect(LEADERSHIP_ROLES).toEqual([
      'ELDER',
      'ADMIN',
      'SUPER_ADMIN',
      'PASTOR',
      'DEACON',
      'CHURCH_ADMIN',
      'TREASURER',
    ]);
  });
});

describe('isLeadershipRole', () => {
  it('detects every blocked role exactly', () => {
    for (const role of LEADERSHIP_ROLES) {
      expect(isLeadershipRole(role)).toBe(true);
    }
  });

  it('normalizes case, surrounding space, and the ROLE_ prefix', () => {
    expect(isLeadershipRole('elder')).toBe(true);
    expect(isLeadershipRole(' Role_Pastor ')).toBe(true);
    expect(isLeadershipRole('ROLE_ROLE_SUPER_ADMIN')).toBe(true);
  });

  it('detects a blocked role inside a multi-role authority list', () => {
    expect(isLeadershipRole(['MEMBER', 'CHURCH_ADMIN'])).toBe(true);
    expect(isLeadershipRole(['ROLE_MEMBER', 'role_deacon'])).toBe(true);
  });

  it('reports no leadership role for plain members and absent roles', () => {
    expect(isLeadershipRole('MEMBER')).toBe(false);
    expect(isLeadershipRole('MEMBER_BAPTISED')).toBe(false);
    expect(isLeadershipRole(['ROLE_MEMBER', 'MEMBER_UNBAPTISED'])).toBe(false);
    expect(isLeadershipRole(undefined)).toBe(false);
    expect(isLeadershipRole(null)).toBe(false);
    expect(isLeadershipRole('')).toBe(false);
  });

  it('leaves malformed entries to the fail-closed allowance check', () => {
    // A number is not a leadership name, so this narrow predicate is false.
    // allowsMemberApp still denies it because the authority is unverifiable.
    expect(isLeadershipRole(42)).toBe(false);
    expect(allowsMemberApp(42)).toBe(false);
  });
});

describe('hasLeadershipTitle', () => {
  it('treats any non-blank title as leadership', () => {
    expect(hasLeadershipTitle('Youth Leader')).toBe(true);
    expect(hasLeadershipTitle(['  ', 'Choir Head'])).toBe(true);
    expect(hasLeadershipTitle('PASTOR')).toBe(true);
  });

  it('admits absent, blank, and empty titles', () => {
    expect(hasLeadershipTitle(undefined)).toBe(false);
    expect(hasLeadershipTitle(null)).toBe(false);
    expect(hasLeadershipTitle('   ')).toBe(false);
    expect(hasLeadershipTitle([])).toBe(false);
    expect(hasLeadershipTitle(['', '  '])).toBe(false);
  });

  it('treats malformed title entries as leadership (fail closed)', () => {
    expect(hasLeadershipTitle(42)).toBe(true);
    expect(hasLeadershipTitle([{ name: 'PASTOR' }])).toBe(true);
  });
});

describe('allowsMemberApp member pass', () => {
  it('admits plain member roles in any casing or shape', () => {
    for (const role of ['MEMBER', 'MEMBER_BAPTISED', 'MEMBER_UNBAPTISED', 'role_member', ' ROLE_MEMBER ']) {
      expect(allowsMemberApp(role)).toBe(true);
    }
    expect(allowsMemberApp(['ROLE_MEMBER', 'MEMBER_BAPTISED'])).toBe(true);
  });

  it('reads frozen inputs without mutating them', () => {
    const roles = Object.freeze(['MEMBER']);
    const titles = Object.freeze(['']);
    expect(allowsMemberApp(roles, titles)).toBe(true);
    expect(roles).toEqual(['MEMBER']);
    expect(titles).toEqual(['']);
  });
});

describe('allowsMemberApp leadership block', () => {
  it('blocks every leadership and admin role in any spelling', () => {
    for (const role of LEADERSHIP_ROLES) {
      expect(allowsMemberApp(role)).toBe(false);
      expect(allowsMemberApp(`role_${role.toLowerCase()}`)).toBe(false);
    }
  });

  it('blocks a member who also carries a leadership role', () => {
    expect(allowsMemberApp(['MEMBER', 'ELDER'])).toBe(false);
    expect(allowsMemberApp(['ROLE_MEMBER', 'ROLE_ADMIN'])).toBe(false);
  });

  it('blocks a member role that carries a leadership title', () => {
    expect(allowsMemberApp('MEMBER', 'Youth Leader')).toBe(false);
    expect(allowsMemberApp('MEMBER', ['', 'Deacon'])).toBe(false);
  });
});

describe('allowsMemberApp fail-closed', () => {
  it('denies a missing, blank, or malformed role claim', () => {
    expect(allowsMemberApp(undefined)).toBe(false);
    expect(allowsMemberApp(null)).toBe(false);
    expect(allowsMemberApp('')).toBe(false);
    expect(allowsMemberApp('   ')).toBe(false);
    expect(allowsMemberApp([])).toBe(false);
    expect(allowsMemberApp(['', '  '])).toBe(false);
    expect(allowsMemberApp(42)).toBe(false);
    expect(allowsMemberApp({ role: 'MEMBER' })).toBe(false);
    expect(allowsMemberApp(['MEMBER', 42])).toBe(false);
  });

  it('blocks TREASURER as a leadership role', () => {
    // Fail-closed default: a treasurer holds financial authority and the
    // member-only app excludes leadership. No owner ruling is recorded for
    // T136; reverse this only with an explicit owner decision.
    expect(allowsMemberApp('TREASURER')).toBe(false);
    expect(isLeadershipRole('TREASURER')).toBe(true);
  });
});

describe('memberGuardDenial', () => {
  it('returns one identical standard denial for every block reason', () => {
    const denials = [
      memberGuardDenial('ELDER'),
      memberGuardDenial('MEMBER', 'Youth Leader'),
      memberGuardDenial(undefined),
      memberGuardDenial(42),
    ];
    for (const denial of denials) {
      expect(denial).toEqual({ code: MEMBER_DENIAL_CODE, message: MEMBER_DENIAL_MESSAGE });
    }
    expect(MEMBER_DENIAL_CODE).toBe('AUTHZ_FORBIDDEN');
    expect(MEMBER_DENIAL_MESSAGE).toBe('Access denied');
  });

  it('returns null for an admitted member', () => {
    expect(memberGuardDenial('MEMBER')).toBeNull();
    expect(memberGuardDenial('ROLE_MEMBER_BAPTISED', [])).toBeNull();
  });

  it('returns a fresh object per call', () => {
    const first = memberGuardDenial('PASTOR');
    const second = memberGuardDenial('PASTOR');
    expect(first).toEqual(second);
    expect(first).not.toBe(second);
  });
});
