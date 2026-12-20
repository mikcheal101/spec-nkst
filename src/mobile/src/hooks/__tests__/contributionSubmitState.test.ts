/**
 * Unit tests for `contributionSubmitState` (member submit helpers).
 *
 * Scope: the headless state module only — poll-bound constants, currency
 * guard, idempotency-key creation, coded error mapping, and defensive receipt
 * parsing. Transport and the hook lifecycle live in `contributionSubmitApi`
 * and `useContributionSubmit` and are covered elsewhere.
 *
 * Runner: Jest + jest-expo. Strict TS: no `any`.
 */

import {
  DEFAULT_MAX_POLL_ATTEMPTS,
  DEFAULT_POLL_INTERVAL_MS,
  errorMessageOf,
  isSupportedCurrency,
  newIdempotencyKey,
  receiptOf,
} from '../../features/contributions/api/contributionSubmitState';

// --- Fixtures. ---

function receiptBody(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id: 'contrib-1',
    church_id: 'church-1',
    category_id: 'cat-1',
    amountMinor: 5000,
    currency: 'NGN',
    status: 'pending',
    gateway_reference: 'gw-1',
    ...overrides,
  };
}

const VALID_STATUSES = ['pending', 'settled', 'reversed', 'failed'] as const;

// --- Poll bounds. ---
describe('poll-bound constants', () => {
  it('exports the default poll gap and attempt cap', () => {
    expect(DEFAULT_POLL_INTERVAL_MS).toBe(1500);
    expect(DEFAULT_MAX_POLL_ATTEMPTS).toBe(8);
  });
});

// --- Currency guard. ---
describe('isSupportedCurrency', () => {
  it('accepts NGN and USD only', () => {
    expect(isSupportedCurrency('NGN')).toBe(true);
    expect(isSupportedCurrency('USD')).toBe(true);
  });

  it('rejects unsupported currencies and non-strings (GBP waits on its spec)', () => {
    for (const value of ['GBP', 'ngn', 'usd', '', null, undefined, 42, {}, ['NGN']]) {
      expect(isSupportedCurrency(value)).toBe(false);
    }
  });
});

// --- Idempotency keys. ---
describe('newIdempotencyKey', () => {
  const cryptoDescriptor = Object.getOwnPropertyDescriptor(globalThis, 'crypto');

  afterEach(() => {
    if (cryptoDescriptor !== undefined) {
      Object.defineProperty(globalThis, 'crypto', cryptoDescriptor);
    } else {
      delete (globalThis as { crypto?: unknown }).crypto;
    }
  });

  function setCrypto(value: unknown): void {
    Object.defineProperty(globalThis, 'crypto', { configurable: true, value });
  }

  it('uses crypto.randomUUID when the runtime provides it', () => {
    setCrypto({ randomUUID: () => 'uuid-fixed-1' });
    expect(newIdempotencyKey()).toBe('uuid-fixed-1');
  });

  it('falls back to a timestamped counter key when crypto is absent', () => {
    setCrypto(undefined);
    const first = newIdempotencyKey();
    const second = newIdempotencyKey();
    expect(first).toMatch(/^contrib-\d+-\d+$/);
    expect(second).toMatch(/^contrib-\d+-\d+$/);
    expect(second).not.toBe(first);
  });

  it('falls back when randomUUID is not a function', () => {
    setCrypto({ randomUUID: 'not-a-function' });
    expect(newIdempotencyKey()).toMatch(/^contrib-\d+-\d+$/);
  });
});

// --- Error mapping. ---
describe('errorMessageOf', () => {
  it('returns the fallback for non-record values', () => {
    for (const value of [null, undefined, 'boom', 42, true]) {
      expect(errorMessageOf(value, 'fallback')).toBe('fallback');
    }
  });

  it('returns the fallback when the message is missing, empty, or not a string', () => {
    expect(errorMessageOf({}, 'fallback')).toBe('fallback');
    expect(errorMessageOf({ message: '' }, 'fallback')).toBe('fallback');
    expect(errorMessageOf({ message: 42 }, 'fallback')).toBe('fallback');
  });

  it('returns the plain message when no code or correlation id is present', () => {
    expect(errorMessageOf({ message: 'Nope' }, 'fallback')).toBe('Nope');
    expect(errorMessageOf({ message: 'Nope', code: '', correlationId: '' }, 'fallback')).toBe('Nope');
    expect(errorMessageOf({ message: 'Nope', code: 7, correlationId: 8 }, 'fallback')).toBe('Nope');
  });

  it('appends the code when present', () => {
    expect(errorMessageOf({ message: 'Nope', code: 'DENIED' }, 'fallback')).toBe('Nope (DENIED)');
  });

  it('appends code and correlation id when both are present', () => {
    expect(errorMessageOf({ message: 'Nope', code: 'DENIED', correlationId: 'corr-1' }, 'fallback')).toBe(
      'Nope (DENIED, corr-1)',
    );
  });

  it('omits a correlation id that arrives without a code', () => {
    expect(errorMessageOf({ message: 'Nope', correlationId: 'corr-1' }, 'fallback')).toBe('Nope');
  });
});

// --- Receipt parsing. ---
describe('receiptOf', () => {
  it('returns null for non-record bodies', () => {
    for (const value of [null, undefined, 'receipt', 42]) {
      expect(receiptOf(value)).toBeNull();
    }
  });

  it('maps a full snake_case receipt', () => {
    expect(receiptOf(receiptBody())).toEqual({
      id: 'contrib-1',
      churchId: 'church-1',
      categoryId: 'cat-1',
      amountMinor: 5000,
      currency: 'NGN',
      status: 'pending',
      gatewayReference: 'gw-1',
    });
  });

  it('accepts camelCase categoryId and defaults optional fields to null', () => {
    expect(
      receiptOf(receiptBody({ category_id: undefined, categoryId: 'cat-2', church_id: undefined, gateway_reference: 7 })),
    ).toEqual({
      id: 'contrib-1',
      churchId: null,
      categoryId: 'cat-2',
      amountMinor: 5000,
      currency: 'NGN',
      status: 'pending',
      gatewayReference: null,
    });
  });
});

describe('receiptOf: bank-transfer presentation', () => {
  it('never reads the nested account as a receipt', () => {
    const dvaBody = {
      ...receiptBody({ status: 'pending' }),
      channel: 'DEDICATED_VIRTUAL_ACCOUNT',
      account: {
        accountNumber: '0123456789',
        bankName: 'Example Bank',
        accountName: 'Example Member',
        amountMinor: 5000,
        currency: 'NGN',
        reference: 'gw-1',
      },
    };
    expect(receiptOf(dvaBody)).toBeNull();
    expect(receiptOf({ ...dvaBody, account: 'unexpected' })).toBeNull();
  });
});

describe('receiptOf: rejections', () => {
  it('returns null when the id is missing, empty, or not a string', () => {
    expect(receiptOf(receiptBody({ id: undefined }))).toBeNull();
    expect(receiptOf(receiptBody({ id: '' }))).toBeNull();
    expect(receiptOf(receiptBody({ id: 7 }))).toBeNull();
  });

  it('returns null when no category id is present', () => {
    expect(receiptOf(receiptBody({ category_id: undefined, categoryId: undefined }))).toBeNull();
  });

  it('returns null when amountMinor is not an integer', () => {
    expect(receiptOf(receiptBody({ amountMinor: '5000' }))).toBeNull();
    expect(receiptOf(receiptBody({ amountMinor: 50.5 }))).toBeNull();
  });

  it('returns null for unsupported or non-string currencies', () => {
    expect(receiptOf(receiptBody({ currency: 'GBP' }))).toBeNull();
    expect(receiptOf(receiptBody({ currency: 42 }))).toBeNull();
  });

  it('returns null for an unknown status', () => {
    expect(receiptOf(receiptBody({ status: 'refunded' }))).toBeNull();
  });

  it('accepts every forward-only status', () => {
    for (const status of VALID_STATUSES) {
      expect(receiptOf(receiptBody({ status }))?.status).toBe(status);
    }
  });

  it('keeps USD receipts', () => {
    expect(receiptOf(receiptBody({ currency: 'USD' }))?.currency).toBe('USD');
  });
});
