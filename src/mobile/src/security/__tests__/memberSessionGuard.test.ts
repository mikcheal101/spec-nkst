/**
 * Member-app denial from token claims (FR-012). The guard is pure and the
 * decoder never throws on malformed input.
 *
 * Runner: Jest. Strict TS: no `any`.
 */

import { denialFromAccessToken, payloadOf } from '../memberSessionGuard';

function token(claims: Record<string, unknown>): string {
  const encode = (value: object): string =>
    Buffer.from(JSON.stringify(value)).toString('base64url');
  return `${encode({ alg: 'none' })}.${encode(claims)}.signature`;
}

describe('denialFromAccessToken', () => {
  it('denies every leadership role, including a ROLE_ prefix', () => {
    for (const role of ['ROLE_ELDER', 'ADMIN', 'ROLE_SUPER_ADMIN', 'PASTOR',
      'ROLE_DEACON', 'CHURCH_ADMIN', 'ROLE_TREASURER']) {
      expect(denialFromAccessToken(token({ authorities: [role] }))?.code)
        .toBe('AUTHZ_FORBIDDEN');
    }
  });

  it('denies a member who also carries a leadership title', () => {
    expect(denialFromAccessToken(
      token({ authorities: ['ROLE_MEMBER'], titles: ['Lead Pastor'] }),
    )).not.toBeNull();
  });

  it('admits a plain member and a token without a readable payload', () => {
    expect(denialFromAccessToken(token({ authorities: ['ROLE_MEMBER'] }))).toBeNull();
    expect(denialFromAccessToken(null)).toBeNull();
    expect(denialFromAccessToken('not-a-token')).toBeNull();
    expect(denialFromAccessToken('a.!!!.c')).toBeNull();
  });
});

describe('payloadOf', () => {
  it('decodes base64url claims and rejects non-object payloads', () => {
    expect(payloadOf(token({ uid: 7 }))).toEqual({ uid: 7 });
    expect(payloadOf(`h.${Buffer.from('42').toString('base64url')}.s`)).toBeNull();
  });
});
