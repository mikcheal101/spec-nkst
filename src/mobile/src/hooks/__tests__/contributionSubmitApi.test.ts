/**
 * contributionSubmitApi tests: paths, category parsing, virtual-account
 * parsing, POST outcomes (receipt/transfer/denial/network), receipt reads.
 *
 * Transport is the gated `ApiClient.request` (shell-owned session: the client
 * adds `Authorization: Bearer <session-token>` itself, so paths stay
 * relative and no token ever appears in a URL). Strict TS: no `any`.
 */

import type { ContributionRequest } from '../../features/contributions/api/contributionSubmitState';
import {
  CONTRIBUTION_BANK_TRANSFER_PATH,
  CONTRIBUTION_CATEGORIES_PATH,
  CONTRIBUTION_RECEIPT_PREFIX,
  CONTRIBUTION_SUBMIT_PATH,
  categoryOf,
  fetchCategories,
  receiptPathOf,
  submitPathOf,
  transferOf,
} from '../../features/contributions/api/contributionSubmitApi';

const TRANSFER_BODY = {
  id: 'contribution-1',
  church_id: 'church-1',
  category_id: 'category-1',
  member_id: 'member-1',
  amountMinor: 125000,
  currency: 'NGN',
  status: 'pending',
  channel: 'DEDICATED_VIRTUAL_ACCOUNT',
  gateway_reference: 'gateway-ref-1',
  createdAt: '2026-12-10T00:00:00.000Z',
  account: {
    accountNumber: '0123456789',
    bankName: 'Example Bank',
    accountName: 'Example Member',
    amountMinor: 125000,
    currency: 'NGN',
    reference: 'gateway-ref-1',
  },
  expires_at: '2026-12-12T00:00:00.000Z',
};

/** Gated-transport stub: resolves with `body`, so `request` owns the URL. */
function requestOf(body: unknown): jest.Mock {
  return jest.fn().mockResolvedValue(body);
}

function throwingRequestOf(error: unknown): jest.Mock {
  return jest.fn().mockRejectedValue(error);
}

function asRequest(mock: jest.Mock): ContributionRequest {
  return { request: mock } as unknown as ContributionRequest;
}

describe('contributionSubmitApi paths', () => {
  it('exposes the gateway paths and resolves submit per channel', () => {
    expect(CONTRIBUTION_SUBMIT_PATH).toBe('/api/v1/contributions');
    expect(CONTRIBUTION_BANK_TRANSFER_PATH).toBe('/api/v1/contributions/bank-transfer/initiate');
    expect(CONTRIBUTION_CATEGORIES_PATH).toBe('/api/v1/contributions/categories');
    expect(CONTRIBUTION_RECEIPT_PREFIX).toBe('/api/v1/contributions/');
    expect(submitPathOf()).toBe(CONTRIBUTION_SUBMIT_PATH);
    expect(submitPathOf('checkout')).toBe(CONTRIBUTION_SUBMIT_PATH);
    expect(submitPathOf('bank-transfer')).toBe(CONTRIBUTION_BANK_TRANSFER_PATH);
  });

  it('encodes the contribution id into the receipt path', () => {
    expect(receiptPathOf('abc-123')).toBe(`${CONTRIBUTION_RECEIPT_PREFIX}abc-123`);
    expect(receiptPathOf('a/b c')).toBe(`${CONTRIBUTION_RECEIPT_PREFIX}a%2Fb%20c`);
  });
});

describe('categoryOf', () => {
  it('normalizes numeric and string ids and reads both key styles', () => {
    expect(categoryOf({ id: 7, name: ' Tithe ', currency: 'NGN' })).toEqual({ id: '7', name: 'Tithe', currency: 'NGN' });
    expect(
      categoryOf({ id: '8', name: 'Offering', currency: 'USD', min_amount_minor: 100, maxAmountMinor: '500000' }),
    ).toEqual({ id: '8', name: 'Offering', currency: 'USD', minAmountMinor: 100, maxAmountMinor: 500000 });
    expect(
      categoryOf({ id: '9', name: 'Seed', currency: 'NGN', minAmountMinor: '50', max_amount_minor: 900 }),
    ).toEqual({ id: '9', name: 'Seed', currency: 'NGN', minAmountMinor: 50, maxAmountMinor: 900 });
  });

  it('drops malformed rows and invalid bounds', () => {
    for (const value of [null, undefined, 'text', 42, true]) expect(categoryOf(value)).toBeNull();
    expect(categoryOf({ id: 0, name: 'x', currency: 'NGN' })).toBeNull();
    expect(categoryOf({ id: 1.5, name: 'x', currency: 'NGN' })).toBeNull();
    expect(categoryOf({ id: '', name: 'x', currency: 'NGN' })).toBeNull();
    expect(categoryOf({ id: 1, name: '', currency: 'NGN' })).toBeNull();
    expect(categoryOf({ id: 1, name: 'x', currency: '   ' })).toBeNull();
    expect(categoryOf({ id: 1, name: 'x', currency: 'NGN', min_amount_minor: -1, maxAmountMinor: 'abc' })).toEqual({ id: '1', name: 'x', currency: 'NGN' });
  });
});

describe('fetchCategories: envelope and path', () => {
  it('GETs the relative categories path and parses the data envelope', async () => {
    const request = requestOf({ data: [{ id: 7, name: 'Tithe', currency: 'NGN' }, { id: '8', name: 'Offering', currency: 'USD' }] });
    expect(await fetchCategories(asRequest(request))).toEqual({
      kind: 'categories',
      categories: [{ id: '7', name: 'Tithe', currency: 'NGN' }, { id: '8', name: 'Offering', currency: 'USD' }],
    });
    expect(request).toHaveBeenCalledWith(CONTRIBUTION_CATEGORIES_PATH, { method: 'GET' });
  });

  it('never places token material in the request path', async () => {
    const request = requestOf({ data: [] });
    await fetchCategories(asRequest(request));
    const path = String(request.mock.calls[0][0]);
    expect(path).not.toMatch(/token|bearer|accessToken|session/i);
    expect(path.startsWith('/api/v1/')).toBe(true);
  });

  it('accepts a bare array, skips malformed rows, and denies a bad envelope', async () => {
    const bare = requestOf([{ id: 7, name: 'Tithe', currency: 'NGN' }, null]);
    expect(await fetchCategories(asRequest(bare))).toEqual({
      kind: 'categories',
      categories: [{ id: '7', name: 'Tithe', currency: 'NGN' }],
    });
    const bad = requestOf({ data: 'nope' });
    expect(await fetchCategories(asRequest(bad))).toEqual({
      kind: 'denial',
      message: 'Unexpected response. Try again.',
    });
  });
});

describe('fetchCategories: denials', () => {
  it('denies a thrown coded error with the server message', async () => {
    const request = throwingRequestOf({ message: 'Service down', code: 'DOWN' });
    expect(await fetchCategories(asRequest(request))).toEqual({
      kind: 'denial',
      message: 'Service down (DOWN)',
    });
    const bare = throwingRequestOf(null);
    expect(await fetchCategories(asRequest(bare))).toEqual({
      kind: 'denial',
      message: 'Categories failed. Try again.',
    });
  });

  it('denies the rotation redirect without a network call', async () => {
    const request = requestOf(undefined);
    expect(await fetchCategories(asRequest(request))).toEqual({
      kind: 'denial',
      message: 'Password rotation is required before continuing. Complete rotation to proceed.',
    });
  });

  it('returns network when the gated transport rejects with an Error', async () => {
    const request = throwingRequestOf(new Error('offline'));
    expect(await fetchCategories(asRequest(request))).toEqual({ kind: 'network' });
  });
});

describe('transferOf', () => {
  it('returns null for non-record bodies', () => {
    for (const value of [null, undefined, 'text', 42, true]) expect(transferOf(value)).toBeNull();
  });

  it('maps the nested canonical account to the transfer view', () => {
    expect(transferOf(TRANSFER_BODY)).toEqual({
      contributionId: 'contribution-1',
      accountNumber: '0123456789',
      bankName: 'Example Bank',
      amountMinor: 125000,
      currency: 'NGN',
      reference: 'gateway-ref-1',
      expiresAt: '2026-12-12T00:00:00.000Z',
    });
  });

  it('accepts snake_case account aliases and defaults expiresAt to null', () => {
    const parsed = transferOf({
      id: 'contribution-2',
      account: {
        account_number: '9876543210',
        bank_name: 'Camel Bank',
        reference: 'gateway-ref-2',
        amountMinor: 500,
        currency: 'USD',
      },
    });
    expect(parsed?.contributionId).toBe('contribution-2');
    expect(parsed?.bankName).toBe('Camel Bank');
    expect(parsed?.expiresAt).toBeNull();
    expect(transferOf({ ...TRANSFER_BODY, expires_at: 12345 })?.expiresAt).toBeNull();
  });

});

describe('transferOf: rejections', () => {
  function withAccount(overrides: Record<string, unknown>): unknown {
    return { ...TRANSFER_BODY, account: { ...TRANSFER_BODY.account, ...overrides } };
  }

  it('is not a transfer without a nested account (canonical receipt row)', () => {
    expect(transferOf({ ...TRANSFER_BODY, account: undefined })).toBeNull();
    expect(transferOf({ ...TRANSFER_BODY, account: 'unexpected' })).toBeNull();
  });

  it('rejects a missing, empty or non-string outer contribution id', () => {
    expect(transferOf({ ...TRANSFER_BODY, id: undefined })).toBeNull();
    expect(transferOf({ ...TRANSFER_BODY, id: '' })).toBeNull();
    expect(transferOf({ ...TRANSFER_BODY, id: 42 })).toBeNull();
  });

  it('rejects missing, empty or non-string account text fields', () => {
    expect(transferOf(withAccount({ accountNumber: '' }))).toBeNull();
    expect(transferOf(withAccount({ accountNumber: 42 }))).toBeNull();
    expect(transferOf(withAccount({ bankName: undefined }))).toBeNull();
    expect(transferOf(withAccount({ reference: null }))).toBeNull();
    // The snake_case slot (even empty) wins over the camelCase fallback.
    expect(transferOf(withAccount({ account_number: '', accountNumber: 'x' }))).toBeNull();
  });

  it('rejects invalid amounts and unsupported currencies', () => {
    for (const amountMinor of ['125000', 1.5, 0, -10]) {
      expect(transferOf(withAccount({ amountMinor }))).toBeNull();
    }
    expect(transferOf(withAccount({ currency: 'GBP' }))).toBeNull();
    expect(transferOf(withAccount({ currency: undefined }))).toBeNull();
  });
});
