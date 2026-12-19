/**
 * Branch coverage for `../types` pure guards: error codes, correlation ids,
 * and retry-after parsing. Every test pins a concrete input/output pair
 * against the server envelope plus the legacy `{ status, error, requestId }`
 * fallback; no vacuous assertions, no reflection.
 */

import { correlationIdOf, errorCodeOf, retryAfterSecondsOf } from '../types';

describe('types errorCodeOf (server `code` wins, legacy `error` falls back)', () => {
  it('returns undefined for non-record bodies', () => {
    expect(errorCodeOf(null)).toBeUndefined();
    expect(errorCodeOf(undefined)).toBeUndefined();
    expect(errorCodeOf(42)).toBeUndefined();
    expect(errorCodeOf('ROTATION_REQUIRED')).toBeUndefined();
  });

  it('prefers the server `code` slot when it is a non-empty string', () => {
    expect(errorCodeOf({ code: 'ROTATION_REQUIRED', error: 'Forbidden' })).toBe(
      'ROTATION_REQUIRED',
    );
  });

  it('prefers `code` even when `error` also carries a machine code', () => {
    expect(
      errorCodeOf({ code: 'ROTATION_REQUIRED', error: 'STATUS_GATED' }),
    ).toBe('ROTATION_REQUIRED');
  });

  it('falls back to a legacy UPPER_SNAKE `error` when `code` is absent', () => {
    expect(errorCodeOf({ error: 'ROTATION_REQUIRED' })).toBe('ROTATION_REQUIRED');
  });
});

describe('types errorCodeOf: legacy fallback and rejection', () => {
  it('falls back to legacy `error` when `code` is empty or non-string', () => {
    expect(errorCodeOf({ code: '', error: 'ROTATION_REQUIRED' })).toBe(
      'ROTATION_REQUIRED',
    );
    expect(errorCodeOf({ code: 403, error: 'ROTATION_REQUIRED' })).toBe(
      'ROTATION_REQUIRED',
    );
  });

  it('rejects HTTP reason phrases and lowercase strings in the legacy slot', () => {
    expect(errorCodeOf({ error: 'Forbidden' })).toBeUndefined();
    expect(errorCodeOf({ error: 'rotation_required' })).toBeUndefined();
    expect(errorCodeOf({ error: '' })).toBeUndefined();
  });

  it('returns undefined when neither slot carries a code', () => {
    expect(errorCodeOf({})).toBeUndefined();
    expect(errorCodeOf({ code: 7, error: 7 })).toBeUndefined();
    expect(errorCodeOf([])).toBeUndefined();
  });
});

describe('types correlationIdOf (`correlationId` first, legacy `requestId` next)', () => {
  it('returns undefined for non-record bodies', () => {
    expect(correlationIdOf(null)).toBeUndefined();
    expect(correlationIdOf('corr-1')).toBeUndefined();
  });

  it('prefers a non-empty `correlationId`', () => {
    expect(
      correlationIdOf({ correlationId: 'corr-1', requestId: 'req-1' }),
    ).toBe('corr-1');
  });

  it('falls back to a non-empty legacy `requestId`', () => {
    expect(correlationIdOf({ correlationId: '', requestId: 'req-1' })).toBe(
      'req-1',
    );
    expect(correlationIdOf({ requestId: 'req-1' })).toBe('req-1');
  });

  it('ignores non-string tracing slots', () => {
    expect(correlationIdOf({ correlationId: 42, requestId: 'req-1' })).toBe(
      'req-1',
    );
    expect(correlationIdOf({ correlationId: 'corr-1', requestId: 42 })).toBe(
      'corr-1',
    );
  });

  it('returns undefined when both slots are absent or empty', () => {
    expect(correlationIdOf({})).toBeUndefined();
    expect(correlationIdOf({ correlationId: '', requestId: '' })).toBeUndefined();
  });
});

describe('types retryAfterSecondsOf (top level wins, then `details`)', () => {
  it('returns undefined for non-record bodies', () => {
    expect(retryAfterSecondsOf(null)).toBeUndefined();
    expect(retryAfterSecondsOf(30)).toBeUndefined();
  });

  it('resolves a positive top-level value, rounding fractions up', () => {
    expect(retryAfterSecondsOf({ retryAfterSeconds: 45 })).toBe(45);
    expect(retryAfterSecondsOf({ retryAfterSeconds: 30.2 })).toBe(31);
  });
});

describe('types retryAfterSecondsOf: details fallback', () => {
  it('rejects non-positive, non-finite, and non-numeric top-level values', () => {
    expect(retryAfterSecondsOf({ retryAfterSeconds: 0 })).toBeUndefined();
    expect(retryAfterSecondsOf({ retryAfterSeconds: -5 })).toBeUndefined();
    expect(retryAfterSecondsOf({ retryAfterSeconds: Number.NaN })).toBeUndefined();
    expect(retryAfterSecondsOf({ retryAfterSeconds: Number.POSITIVE_INFINITY })).toBeUndefined();
    expect(retryAfterSecondsOf({ retryAfterSeconds: '45' })).toBeUndefined();
  });

  it('falls back to `details.retryAfterSeconds` when the top level is absent', () => {
    expect(
      retryAfterSecondsOf({ details: { retryAfterSeconds: 20 } }),
    ).toBe(20);
  });

  it('lets the top level win over `details`', () => {
    expect(
      retryAfterSecondsOf({
        retryAfterSeconds: 45,
        details: { retryAfterSeconds: 20 },
      }),
    ).toBe(45);
  });

  it('returns undefined when `details` is absent, malformed, or non-positive', () => {
    expect(retryAfterSecondsOf({})).toBeUndefined();
    expect(retryAfterSecondsOf({ details: 'soon' })).toBeUndefined();
    expect(retryAfterSecondsOf({ details: { retryAfterSeconds: 0 } })).toBeUndefined();
    expect(
      retryAfterSecondsOf({
        retryAfterSeconds: 0,
        details: { retryAfterSeconds: -3 },
      }),
    ).toBeUndefined();
  });
});
