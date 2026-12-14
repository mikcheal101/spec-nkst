/**
 * T063 mobile self-service deny-path tests (spec 024 mutual separation).
 *
 * Contract authority: specs/024-web-portal-access-hardening/contracts/
 * web-denial.md (mobile admits plain members, denies leadership and admin
 * roles with a standard error and zero state change) mirroring web
 * `portalAllows` in src/web/src/App.tsx.
 *
 * Runner: Jest per src/mobile/jest.config.js. Strict TS.
 */

import {
  allowsSelfService,
  MOBILE_ROLE_DENIAL_CODE,
  MOBILE_ROLE_DENIAL_MESSAGE,
  PORTAL_ROLES,
  selfServiceDenial,
} from '../mobileRoleGuard';

describe('allowsSelfService', () => {
  it('admits plain members with no role or title', () => {
    expect(allowsSelfService(undefined)).toBe(true);
    expect(allowsSelfService(null)).toBe(true);
    expect(allowsSelfService('')).toBe(true);
    expect(allowsSelfService('MEMBER')).toBe(true);
  });

  it('denies every portal role the web admits', () => {
    expect(PORTAL_ROLES).toEqual(['ELDER', 'ADMIN', 'SUPER_ADMIN', 'PASTOR', 'DEACON', 'CHURCH_ADMIN']);
    for (const role of PORTAL_ROLES) {
      expect(allowsSelfService(role)).toBe(false);
    }
  });

  it('denies portal roles regardless of case or ROLE_ prefix', () => {
    expect(allowsSelfService('elder')).toBe(false);
    expect(allowsSelfService('ROLE_PASTOR')).toBe(false);
    expect(allowsSelfService('ROLE_DEACON')).toBe(false);
    expect(allowsSelfService(['MEMBER', 'CHURCH_ADMIN'])).toBe(false);
  });

  it('matches web cleanRole parity: leading space defeats the ROLE_ strip', () => {
    // Web `cleanRole` upper-cases, then strips a leading ROLE_, then trims,
    // so ' role_deacon ' never equals DEACON there either; mobile mirrors it.
    expect(allowsSelfService(' role_deacon ')).toBe(true);
  });

  it('denies assigned leadership titles and admits blank ones', () => {
    expect(allowsSelfService('MEMBER', 'Youth Leader')).toBe(false);
    expect(allowsSelfService('MEMBER', ['  ', 'Choir Head'])).toBe(false);
    expect(allowsSelfService('MEMBER', '   ')).toBe(true);
    expect(allowsSelfService('MEMBER', [])).toBe(true);
    expect(allowsSelfService('MEMBER', [42, null])).toBe(true);
  });
});

describe('selfServiceDenial', () => {
  it('returns the standard error for denied roles', () => {
    expect(selfServiceDenial('ELDER')).toEqual({ code: MOBILE_ROLE_DENIAL_CODE, message: 'Access denied' });
    expect(MOBILE_ROLE_DENIAL_CODE).toBe('AUTHZ_FORBIDDEN');
    expect(MOBILE_ROLE_DENIAL_MESSAGE).toBe('Access denied');
    expect(selfServiceDenial('MEMBER', 'Leader')).not.toBeNull();
  });

  it('returns null for admitted plain members', () => {
    expect(selfServiceDenial('MEMBER')).toBeNull();
    expect(selfServiceDenial(undefined)).toBeNull();
  });

  it('changes no state: pure, fresh objects, frozen inputs untouched', () => {
    const titles = Object.freeze(['Leader']);
    const first = selfServiceDenial('PASTOR', titles);
    const second = selfServiceDenial('PASTOR', titles);
    expect(first).toEqual(second);
    expect(first).not.toBe(second);
    expect(titles).toEqual(['Leader']);
  });
});
