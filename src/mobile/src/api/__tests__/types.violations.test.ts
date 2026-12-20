/**
 * Branch coverage for `../types` detail guards: violation messages and the
 * error envelope shape. Every test pins a concrete input/output pair against
 * the server envelope plus the legacy `{ status, error, requestId }`
 * fallback; no vacuous assertions, no reflection.
 */

import { isApiErrorEnvelope, violationMessagesOf } from '../types';

describe('types violationMessagesOf (rule entries first, legacy `fields` next)', () => {
  it('returns [] for non-record bodies and bodies without rule detail', () => {
    expect(violationMessagesOf(null)).toEqual([]);
    expect(violationMessagesOf('oops')).toEqual([]);
    expect(violationMessagesOf({})).toEqual([]);
    expect(violationMessagesOf({ details: {} })).toEqual([]);
  });

  it('lists one message per `{ code, message }` violation entry', () => {
    expect(
      violationMessagesOf({
        details: {
          violations: [
            { code: 'TOO_SHORT', message: 'Password is too short.' },
            { code: 'NO_DIGIT', message: 'Password needs a digit.' },
          ],
        },
      }),
    ).toEqual(['Password is too short.', 'Password needs a digit.']);
  });
});

describe('types violationMessagesOf: entry shapes', () => {
  it('accepts bare-string violation entries and skips empty strings', () => {
    expect(
      violationMessagesOf({ details: { violations: ['Too short.', ''] } }),
    ).toEqual(['Too short.']);
  });

  it('falls back to the violation `code` when its message is empty or absent', () => {
    expect(
      violationMessagesOf({
        details: { violations: [{ code: 'TOO_SHORT', message: '' }, { code: 'NO_DIGIT' }] },
      }),
    ).toEqual(['TOO_SHORT', 'NO_DIGIT']);
  });

  it('skips violation entries that carry neither a message nor a code', () => {
    expect(
      violationMessagesOf({
        details: { violations: [42, null, { code: '', message: '' }, 'usable'] },
      }),
    ).toEqual(['usable']);
  });
});

describe('types violationMessagesOf: legacy `fields` fallback', () => {
  it('falls through to legacy `fields` when violations carry no usable message', () => {
    expect(
      violationMessagesOf({
        details: { violations: ['', { code: '', message: '' }] },
        fields: { password: ['Too short.', 'Needs a digit.'] },
      }),
    ).toEqual(['password: Too short., Needs a digit.']);
  });

  it('renders the legacy `fields` map and skips non-string or empty entries', () => {
    expect(
      violationMessagesOf({
        fields: {
          email: ['Already taken.'],
          phone: [42, 'Invalid.'],
          nickname: [],
          age: 'not-an-array',
        },
      }),
    ).toEqual(['email: Already taken.', 'phone: Invalid.']);
  });

  it('ignores violation lists that are not arrays', () => {
    expect(
      violationMessagesOf({
        details: { violations: 'Too short.' },
        fields: { password: ['Too short.'] },
      }),
    ).toEqual(['password: Too short.']);
  });
});

describe('types violationMessagesOf: precedence', () => {
  it('prefers violation messages over the legacy `fields` map', () => {
    expect(
      violationMessagesOf({
        details: { violations: [{ code: 'X', message: 'Rule message.' }] },
        fields: { password: ['Field message.'] },
      }),
    ).toEqual(['Rule message.']);
  });
});

describe('types isApiErrorEnvelope (server and legacy shapes)', () => {
  it('rejects non-record bodies', () => {
    expect(isApiErrorEnvelope(null)).toBe(false);
    expect(isApiErrorEnvelope('nope')).toBe(false);
    expect(isApiErrorEnvelope(42)).toBe(false);
  });

  it('accepts the canonical server envelope', () => {
    expect(
      isApiErrorEnvelope({
        status: 403,
        error: 'Forbidden',
        code: 'ROTATION_REQUIRED',
        message: 'Password rotation is required before continuing.',
        path: '/api/v1/members/profile',
        correlationId: 'corr-1',
      }),
    ).toBe(true);
  });

  it('accepts the legacy envelope with the code in `error` and `requestId`', () => {
    expect(
      isApiErrorEnvelope({
        status: 403,
        error: 'ROTATION_REQUIRED',
        message: 'Password rotation is required before continuing.',
        requestId: 'req-1',
      }),
    ).toBe(true);
  });
});

describe('types isApiErrorEnvelope: tracing slots and rejections', () => {
  it('accepts a `code`-only body paired with either tracing slot', () => {
    expect(
      isApiErrorEnvelope({
        status: 401,
        message: 'Expired.',
        code: 'UNAUTHENTICATED',
        requestId: 'req-1',
      }),
    ).toBe(true);
  });
});

describe('types isApiErrorEnvelope: malformed envelopes', () => {
  it('rejects bodies missing the numeric status, message, or any code slot', () => {
    expect(
      isApiErrorEnvelope({
        status: '403',
        error: 'Forbidden',
        code: 'ROTATION_REQUIRED',
        message: 'msg',
        correlationId: 'corr-1',
      }),
    ).toBe(false);
    expect(
      isApiErrorEnvelope({
        status: 403,
        error: 'Forbidden',
        code: 'ROTATION_REQUIRED',
        message: 7,
        correlationId: 'corr-1',
      }),
    ).toBe(false);
    expect(
      isApiErrorEnvelope({
        status: 403,
        message: 'msg',
        correlationId: 'corr-1',
      }),
    ).toBe(false);
  });
});

describe('types isApiErrorEnvelope: tracing slot required', () => {
  it('rejects bodies missing both tracing slots', () => {
    expect(
      isApiErrorEnvelope({
        status: 403,
        error: 'Forbidden',
        code: 'ROTATION_REQUIRED',
        message: 'msg',
      }),
    ).toBe(false);
  });
});
