/**
 * Member-app denial from token claims (FR-012). The guard is pure and the
 * decoder never throws on malformed input.
 *
 * Claim shapes: issued tokens carry `authorities` (role-only) plus standard
 * JWT slots (`sub`, `iat`, `exp`). No token carries `titles` today - the
 * titles branch is forward-compatible and unit-tested in memberGuard.test.ts.
 *
 * Runner: Jest. Strict TS: no `any`.
 */

import { denialFromAccessToken, payloadOf } from '../memberSessionGuard';

function token(claims: Record<string, unknown>): string {
  const encode = (value: object): string =>
    Buffer.from(JSON.stringify(value)).toString('base64url');
  return `${encode({ alg: 'none' })}.${encode(claims)}.signature`;
}

function rawPayloadToken(bytes: readonly number[]): string {
  const header = Buffer.from(JSON.stringify({ alg: 'none' })).toString('base64url');
  return `${header}.${Buffer.from(bytes).toString('base64url')}.signature`;
}

describe('denialFromAccessToken', () => {
  it('denies every leadership role, including a ROLE_ prefix', () => {
    for (const role of ['ROLE_ELDER', 'ADMIN', 'ROLE_SUPER_ADMIN', 'PASTOR',
      'ROLE_DEACON', 'CHURCH_ADMIN', 'ROLE_TREASURER']) {
      expect(denialFromAccessToken(token({ authorities: [role] }))?.code)
        .toBe('AUTHZ_FORBIDDEN');
    }
  });

  it('admits the real issued claim shape: authorities only, no titles', () => {
    const realShape = {
      sub: 'member-1',
      authorities: ['ROLE_MEMBER'],
      iat: 1_700_000_000,
      exp: 4_000_000_000,
    };
    expect(denialFromAccessToken(token(realShape))).toBeNull();
  });

  it('admits a plain member and a token without a readable payload', () => {
    expect(denialFromAccessToken(token({ authorities: ['ROLE_MEMBER'] }))).toBeNull();
    expect(denialFromAccessToken(null)).toBeNull();
    expect(denialFromAccessToken('not-a-token')).toBeNull();
    expect(denialFromAccessToken('a.!!!.c')).toBeNull();
  });

  it('treats an expired payload as null, never as a leadership denial', () => {
    const expired = token({
      authorities: ['ROLE_ELDER'],
      exp: Math.floor(Date.now() / 1000) - 60,
    });
    expect(payloadOf(expired)).toBeNull();
    expect(denialFromAccessToken(expired)).toBeNull();
  });
});

describe('denialFromAccessToken titles wiring', () => {
  it('denies a member authority carrying a non-blank leadership title', () => {
    expect(
      denialFromAccessToken(token({ authorities: ['ROLE_MEMBER'], titles: ['Youth Leader'] }))?.code,
    ).toBe('AUTHZ_FORBIDDEN');
  });
});

describe('payloadOf', () => {
  it('decodes base64url claims and rejects non-object payloads', () => {
    expect(payloadOf(token({ uid: 7 }))).toEqual({ uid: 7 });
    expect(payloadOf(`h.${Buffer.from('42').toString('base64url')}.s`)).toBeNull();
  });

  it('rejects an array payload (arrays are objects in JS)', () => {
    expect(payloadOf(`h.${Buffer.from('[1,2]').toString('base64url')}.s`)).toBeNull();
  });

  it('decodes the payload as UTF-8 (L4)', () => {
    expect(payloadOf(token({ authorities: ['ROLE_MEMBER'], fullName: 'José Nguéma' })))
      .toEqual({ authorities: ['ROLE_MEMBER'], fullName: 'José Nguéma' });
  });

  it('rejects a payload with invalid UTF-8 instead of throwing', () => {
    // '{' + invalid continuation byte + '}' -> JSON parse fails after fallback.
    expect(payloadOf(rawPayloadToken([0x7b, 0xff, 0x7d]))).toBeNull();
  });

  it('keeps a payload without exp and drops one with a past exp (L2)', () => {
    expect(payloadOf(token({ authorities: ['ROLE_MEMBER'] }))).not.toBeNull();
    expect(payloadOf(token({ exp: Math.floor(Date.now() / 1000) - 1 }))).toBeNull();
  });

  it('ignores a non-numeric or non-finite exp', () => {
    expect(payloadOf(token({ exp: 'soon' }))).not.toBeNull();
    // 1e400 parses to Infinity: not a finite past instant, so not expired.
    expect(payloadOf(`h.${Buffer.from('{"exp":1e400}').toString('base64url')}.s`)).not.toBeNull();
  });

  it('rejects an empty payload segment', () => {
    expect(payloadOf('a..c')).toBeNull();
  });
});
