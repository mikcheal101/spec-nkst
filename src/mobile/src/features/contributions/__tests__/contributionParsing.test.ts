/**
 * Defensive parsers for the member contributions payloads.
 *
 * Every parser accepts `unknown`: valid rows normalize, malformed rows return
 * null (or are dropped from a page), and ids always normalize to strings.
 *
 * Runner: Jest. Strict TS: no `any`.
 */

import {
  categoryOf,
  channelOf,
  contributionOf,
  currencyOf,
  historyPageOf,
  idOf,
  integerOf,
  isRecord,
  nonEmptyTextOf,
  receiptOf,
  statusOf,
  totalsOf,
  virtualAccountOf,
} from '../api/contributionParsing';
import type { ContributionStatus } from '../api/contributionTypes';

function contributionRow(): Record<string, unknown> {
  return {
    id: 42,
    categoryId: 7,
    amountMinor: 1250,
    currency: 'NGN',
    status: 'SETTLED',
    channel: 'PAYSTACK_CHECKOUT',
    gatewayReference: 'gw-1',
    checkoutUrl: 'https://checkout.example/1',
    createdAt: '2026-01-01T00:00:00Z',
    settledAt: '2026-01-02T00:00:00Z',
  };
}

describe('primitive guards', () => {
  it('recognizes records and trims text', () => {
    expect(isRecord({})).toBe(true);
    expect(isRecord(null)).toBe(false);
    expect(isRecord('x')).toBe(false);
    expect(nonEmptyTextOf('  hello ')).toBe('hello');
    expect(nonEmptyTextOf('   ')).toBeNull();
    expect(nonEmptyTextOf(3)).toBeNull();
  });

  it('normalizes positive ids to strings and rejects others', () => {
    expect(idOf(42)).toBe('42');
    expect(idOf('abc')).toBe('abc');
    expect(idOf(0)).toBeNull();
    expect(idOf(-1)).toBeNull();
    expect(idOf(1.5)).toBeNull();
    expect(idOf(null)).toBeNull();
  });

  it('accepts only integers for amounts', () => {
    expect(integerOf(10)).toBe(10);
    expect(integerOf(-10)).toBe(-10);
    expect(integerOf(1.5)).toBeNull();
    expect(integerOf('10')).toBeNull();
  });

  it('narrows the contract enums', () => {
    expect(currencyOf('GBP')).toBe('GBP');
    expect(currencyOf('EUR')).toBeNull();
    expect(statusOf('FAILED')).toBe('FAILED');
    expect(statusOf('reversed')).toBe('REVERSED');
    expect(statusOf('REVERSED')).toBe('REVERSED');
    expect(statusOf('UNKNOWN')).toBeNull();
    expect(channelOf('DEDICATED_VIRTUAL_ACCOUNT')).toBe('DEDICATED_VIRTUAL_ACCOUNT');
    expect(channelOf('CARD')).toBeNull();
  });
});

describe('served status coverage', () => {
  // Compile-time guard: every served status has a normalized domain value.
  type ServedStatus = 'pending' | 'settled' | 'reversed' | 'failed';
  type ServedIsCovered = ServedStatus extends Lowercase<ContributionStatus> ? true : false;
  const servedIsCovered: ServedIsCovered = true;

  it('covers every served contribution status', () => {
    expect(servedIsCovered).toBe(true);
  });
});

describe('categoryOf', () => {
  it('normalizes a row and defaults the type', () => {
    expect(categoryOf({ id: 7, name: ' Tithe ', active: false })).toEqual({
      id: '7',
      name: 'Tithe',
      type: 'GENERAL',
      active: false,
    });
  });

  it('rejects a row without an id or name', () => {
    expect(categoryOf({ name: 'Tithe' })).toBeNull();
    expect(categoryOf({ id: 7 })).toBeNull();
    expect(categoryOf(null)).toBeNull();
  });

  it('keeps a valid fund currency and drops an unknown one (M6)', () => {
    expect(categoryOf({ id: 7, name: 'Tithe', currency: 'NGN' })?.currency).toBe('NGN');
    expect(categoryOf({ id: 7, name: 'Tithe', currency: 'EUR' })?.currency).toBeUndefined();
  });
});

describe('contributionOf', () => {
  it('reads the camelCase row with every optional field', () => {
    const parsed = contributionOf(contributionRow());
    expect(parsed?.id).toBe('42');
    expect(parsed?.gatewayReference).toBe('gw-1');
    expect(parsed?.checkoutUrl).toBe('https://checkout.example/1');
    expect(parsed?.settledAt).toBe('2026-01-02T00:00:00Z');
  });

  it('reads the snake_case row and keeps absent optionals null', () => {
    const parsed = contributionOf({
      id: '42',
      category_id: '7',
      amountMinor: 1250,
      currency: 'USD',
      status: 'PENDING',
      channel: 'DEDICATED_VIRTUAL_ACCOUNT',
      created_at: '2026-01-01T00:00:00Z',
    });
    expect(parsed?.categoryId).toBe('7');
    expect(parsed?.gatewayReference).toBeNull();
    expect(parsed?.checkoutUrl).toBeNull();
    expect(parsed?.settledAt).toBeNull();
  });

  it('rejects a row with a missing or malformed required field', () => {
    expect(contributionOf(null)).toBeNull();
    expect(contributionOf({ ...contributionRow(), id: 0 })).toBeNull();
    expect(contributionOf({ ...contributionRow(), amountMinor: 1.5 })).toBeNull();
    expect(contributionOf({ ...contributionRow(), currency: 'EUR' })).toBeNull();
    expect(contributionOf({ ...contributionRow(), status: 'UNKNOWN' })).toBeNull();
    expect(contributionOf({ ...contributionRow(), channel: 'CARD' })).toBeNull();
    expect(contributionOf({ ...contributionRow(), createdAt: '' })).toBeNull();
  });
});

describe('historyPageOf', () => {
  it('parses a page and drops malformed items', () => {
    const parsed = historyPageOf({
      items: [contributionRow(), { id: 'bad' }],
      page: 0,
      size: 20,
      totalItems: 1,
      totals: { NGN: 1250, USD: 100 },
    });
    expect(parsed?.items).toHaveLength(1);
    expect(parsed?.totalItems).toBe(1);
    expect(parsed?.totals).toEqual({ NGN: 1250, USD: 100 });
  });

  it('reads snake_case counts and defaults totals', () => {
    const parsed = historyPageOf({ items: [], page: 1, size: 10, total_items: 0 });
    expect(parsed?.totalItems).toBe(0);
    expect(parsed?.totals).toEqual({});
  });

  it('rejects a body without an item array or counts', () => {
    expect(historyPageOf(null)).toBeNull();
    expect(historyPageOf({ items: [] })).toBeNull();
    expect(historyPageOf({ page: 0, size: 20, totalItems: 0 })).toBeNull();
  });
});

describe('totalsOf', () => {
  it('keeps integer entries only', () => {
    expect(totalsOf({ NGN: 10, USD: 'x', GBP: 1.5 })).toEqual({ NGN: 10 });
    expect(totalsOf(null)).toEqual({});
  });
});

describe('receiptOf', () => {
  it('parses a settled receipt', () => {
    const parsed = receiptOf({
      reference: 'NKS-1',
      amountMinor: 100,
      currency: 'GBP',
      settledAt: '2026-01-01T00:00:00Z',
      status: 'SETTLED',
      shareText: 'Thank you.',
    });
    expect(parsed?.reference).toBe('NKS-1');
    expect(parsed?.status).toBe('SETTLED');
  });

  it('rejects a non-settled or incomplete receipt', () => {
    const settled = {
      reference: 'NKS-1',
      amountMinor: 100,
      currency: 'GBP',
      settledAt: '2026-01-01T00:00:00Z',
      shareText: 'Thank you.',
    };
    expect(receiptOf({ ...settled, status: 'PENDING' })).toBeNull();
    expect(receiptOf({ ...settled, status: 'SETTLED', shareText: '' })).toBeNull();
    expect(receiptOf({ ...settled, status: 'SETTLED', amountMinor: 1.5 })).toBeNull();
  });
});

describe('virtualAccountOf', () => {
  it('reads camelCase and snake_case rows', () => {
    expect(
      virtualAccountOf({ bankName: 'Bank', accountNumber: '0123', accountName: 'NKST' }),
    ).toEqual({ bankName: 'Bank', accountNumber: '0123', accountName: 'NKST', expiresAt: null });
    const snake = virtualAccountOf({
      bank_name: 'Bank',
      account_number: '0123',
      account_name: 'NKST',
      expires_at: '2026-01-01T00:00:00Z',
    });
    expect(snake?.expiresAt).toBe('2026-01-01T00:00:00Z');
  });

  it('rejects an incomplete account', () => {
    expect(virtualAccountOf({ bankName: 'Bank' })).toBeNull();
    expect(virtualAccountOf(null)).toBeNull();
  });
});
