/**
 * contributionSubmitApi tests: paths, category parsing, virtual-account
 * parsing, POST outcomes (receipt/transfer/denial/network), receipt reads.
 * Transport is the injectable `ApiFetcher`. Strict TS: no `any`.
 */

import type { ApiFetcher, ApiFetcherResponse } from '../../api/client';
import type { ContributionSubmitInput } from '../contributionSubmitState';
import {
  CONTRIBUTION_BANK_TRANSFER_PATH,
  CONTRIBUTION_CATEGORIES_PATH,
  CONTRIBUTION_RECEIPT_PREFIX,
  CONTRIBUTION_SUBMIT_PATH,
  categoryOf,
  delay,
  fetchCategories,
  postContribution,
  readReceipt,
  receiptPathOf,
  submitPathOf,
  transferOf,
} from '../contributionSubmitApi';

const BASE_URL = 'https://gateway.example.test';
const INPUT: ContributionSubmitInput = { categoryId: 'category-1', amountMinor: 125000, currency: 'NGN' };
const RECEIPT_BODY = { id: 'contribution-1', category_id: 'category-1', amountMinor: 125000, currency: 'NGN', status: 'pending' };
const TRANSFER_BODY = {
  contribution_id: 'contribution-1',
  account_number: '0123456789',
  bank_name: 'Example Bank',
  amountMinor: 125000,
  currency: 'NGN',
  reference: 'gateway-ref-1',
  expires_at: '2026-12-12T00:00:00.000Z',
};

function fetcherOf(response: ApiFetcherResponse): jest.Mock {
  return jest.fn().mockResolvedValue(response);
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

describe('categoryOf / fetchCategories', () => {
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

  it('GETs the categories path and parses the data envelope', async () => {
    const fetcher = fetcherOf({
      status: 200,
      body: { data: [{ id: 7, name: 'Tithe', currency: 'NGN' }, { id: '8', name: 'Offering', currency: 'USD' }] },
    });
    expect(await fetchCategories(fetcher as ApiFetcher, BASE_URL)).toEqual({
      kind: 'categories',
      categories: [{ id: '7', name: 'Tithe', currency: 'NGN' }, { id: '8', name: 'Offering', currency: 'USD' }],
    });
    expect(fetcher).toHaveBeenCalledWith(`${BASE_URL}${CONTRIBUTION_CATEGORIES_PATH}`, { method: 'GET' });
  });

  it('accepts a bare array, skips malformed rows, and denies a bad envelope', async () => {
    const bare = fetcherOf({ status: 200, body: [{ id: 7, name: 'Tithe', currency: 'NGN' }, null] });
    expect(await fetchCategories(bare as ApiFetcher, BASE_URL)).toEqual({
      kind: 'categories',
      categories: [{ id: '7', name: 'Tithe', currency: 'NGN' }],
    });
    const bad = fetcherOf({ status: 200, body: { data: 'nope' } });
    expect(await fetchCategories(bad as ApiFetcher, BASE_URL)).toEqual({
      kind: 'denial',
      message: 'Unexpected response. Try again.',
    });
  });

  it('denies a non-2xx read with the coded message', async () => {
    const fetcher = fetcherOf({ status: 503, body: { message: 'Service down', code: 'DOWN' } });
    expect(await fetchCategories(fetcher as ApiFetcher, BASE_URL)).toEqual({
      kind: 'denial',
      message: 'Service down (DOWN)',
    });
    const bare = fetcherOf({ status: 500, body: null });
    expect(await fetchCategories(bare as ApiFetcher, BASE_URL)).toEqual({
      kind: 'denial',
      message: 'Categories failed (500).',
    });
  });

  it('returns network when the category transport rejects', async () => {
    const fetcher = jest.fn().mockRejectedValue(new Error('offline'));
    expect(await fetchCategories(fetcher as ApiFetcher, BASE_URL)).toEqual({ kind: 'network' });
  });
});

describe('transferOf', () => {
  it('returns null for non-record bodies', () => {
    for (const value of [null, undefined, 'text', 42, true]) expect(transferOf(value)).toBeNull();
  });

  it('parses snake_case virtual-account details', () => {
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

  it('accepts camelCase keys and defaults expiresAt to null', () => {
    const parsed = transferOf({
      contributionId: 'contribution-2',
      accountNumber: '9876543210',
      bankName: 'Camel Bank',
      gateway_reference: 'gateway-ref-2',
      amountMinor: 500,
      currency: 'USD',
    });
    expect(parsed?.contributionId).toBe('contribution-2');
    expect(parsed?.reference).toBe('gateway-ref-2');
    expect(parsed?.expiresAt).toBeNull();
    expect(transferOf({ ...TRANSFER_BODY, expires_at: 12345 })?.expiresAt).toBeNull();
  });

  it('rejects missing, empty or non-string required text fields', () => {
    expect(transferOf({ ...TRANSFER_BODY, contribution_id: '' })).toBeNull();
    expect(transferOf({ ...TRANSFER_BODY, contribution_id: 42 })).toBeNull();
    expect(transferOf({ ...TRANSFER_BODY, account_number: undefined })).toBeNull();
    expect(transferOf({ ...TRANSFER_BODY, bank_name: null })).toBeNull();
    expect(transferOf({ ...TRANSFER_BODY, reference: '' })).toBeNull();
    // The snake_case slot (even empty) wins over the camelCase fallback.
    expect(transferOf({ ...TRANSFER_BODY, contribution_id: '', contributionId: 'x' })).toBeNull();
  });

  it('rejects invalid amounts and unsupported currencies', () => {
    for (const amountMinor of ['125000', 1.5, 0, -10]) {
      expect(transferOf({ ...TRANSFER_BODY, amountMinor })).toBeNull();
    }
    expect(transferOf({ ...TRANSFER_BODY, currency: 'GBP' })).toBeNull();
    expect(transferOf({ ...TRANSFER_BODY, currency: undefined })).toBeNull();
  });
});

describe('postContribution', () => {
  it('posts JSON with the idempotency key and includes a non-empty church id', async () => {
    const fetcher = fetcherOf({ status: 201, body: RECEIPT_BODY });
    await postContribution(fetcher as ApiFetcher, BASE_URL, CONTRIBUTION_SUBMIT_PATH, 'key-1', {
      ...INPUT,
      churchId: 'church-1',
    });
    expect(fetcher).toHaveBeenCalledWith(`${BASE_URL}${CONTRIBUTION_SUBMIT_PATH}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Idempotency-Key': 'key-1' },
      body: JSON.stringify({ category_id: 'category-1', amountMinor: 125000, currency: 'NGN', church_id: 'church-1' }),
    });
  });

  it('omits church_id when absent or empty', async () => {
    for (const churchId of [undefined, '']) {
      const fetcher = fetcherOf({ status: 200, body: RECEIPT_BODY });
      await postContribution(fetcher as ApiFetcher, BASE_URL, CONTRIBUTION_SUBMIT_PATH, 'key-2', { ...INPUT, churchId });
      expect(JSON.parse(String(fetcher.mock.calls[0][1].body))).not.toHaveProperty('church_id');
    }
  });

  it('returns the receipt for a 2xx receipt body', async () => {
    const fetcher = fetcherOf({ status: 200, body: RECEIPT_BODY });
    const outcome = await postContribution(fetcher as ApiFetcher, BASE_URL, CONTRIBUTION_SUBMIT_PATH, 'k', INPUT);
    expect(outcome.kind === 'receipt' && outcome.receipt.id).toBe('contribution-1');
  });

  it('returns the transfer on the bank-transfer path', async () => {
    const fetcher = fetcherOf({ status: 201, body: TRANSFER_BODY });
    const outcome = await postContribution(fetcher as ApiFetcher, BASE_URL, CONTRIBUTION_BANK_TRANSFER_PATH, 'k', INPUT);
    expect(outcome.kind === 'transfer' && outcome.transfer.bankName).toBe('Example Bank');
  });

  it('denies with the coded server message on a non-2xx status', async () => {
    const fetcher = fetcherOf({ status: 422, body: { message: 'Amount too low', code: 'VALIDATION', correlationId: 'corr-1' } });
    const outcome = await postContribution(fetcher as ApiFetcher, BASE_URL, CONTRIBUTION_SUBMIT_PATH, 'k', INPUT);
    expect(outcome).toEqual({ kind: 'denial', message: 'Amount too low (VALIDATION, corr-1)' });
  });

  it('falls back to the status message when the error body has no message', async () => {
    const fetcher = fetcherOf({ status: 500, body: null });
    const fallback = await postContribution(fetcher as ApiFetcher, BASE_URL, CONTRIBUTION_SUBMIT_PATH, 'k', INPUT);
    expect(fallback).toEqual({ kind: 'denial', message: 'Contribution failed (500).' });
    const early = fetcherOf({ status: 199, body: {} });
    expect(await postContribution(early as ApiFetcher, BASE_URL, CONTRIBUTION_SUBMIT_PATH, 'k', INPUT)).toEqual({ kind: 'denial', message: 'Contribution failed (199).' });
  });

  it('denies an unexpected 2xx body on both paths', async () => {
    const transferOnCheckout = fetcherOf({ status: 200, body: TRANSFER_BODY });
    expect(await postContribution(transferOnCheckout as ApiFetcher, BASE_URL, CONTRIBUTION_SUBMIT_PATH, 'k', INPUT)).toEqual({
      kind: 'denial',
      message: 'Unexpected response. Try again.',
    });
    const badTransfer = fetcherOf({ status: 200, body: { ...TRANSFER_BODY, currency: 'GBP' } });
    expect(await postContribution(badTransfer as ApiFetcher, BASE_URL, CONTRIBUTION_BANK_TRANSFER_PATH, 'k', INPUT)).toEqual({
      kind: 'denial',
      message: 'Unexpected response. Try again.',
    });
  });

  it('returns network when the transport rejects', async () => {
    const fetcher = jest.fn().mockRejectedValue(new Error('offline'));
    expect(await postContribution(fetcher as ApiFetcher, BASE_URL, CONTRIBUTION_SUBMIT_PATH, 'k', INPUT)).toEqual({
      kind: 'network',
    });
  });
});

describe('readReceipt', () => {
  it('GETs the encoded receipt path and returns the receipt', async () => {
    const fetcher = fetcherOf({ status: 200, body: RECEIPT_BODY });
    const outcome = await readReceipt(fetcher as ApiFetcher, BASE_URL, 'a/b');
    expect(fetcher).toHaveBeenCalledWith(`${BASE_URL}${CONTRIBUTION_RECEIPT_PREFIX}a%2Fb`, { method: 'GET' });
    expect(outcome.kind).toBe('receipt');
  });

  it('denies on a non-2xx status with the coded message', async () => {
    const fetcher = fetcherOf({ status: 404, body: { message: 'Not found', code: 'NOT_FOUND' } });
    expect(await readReceipt(fetcher as ApiFetcher, BASE_URL, 'id-1')).toEqual({
      kind: 'denial',
      message: 'Not found (NOT_FOUND)',
    });
    const bare = fetcherOf({ status: 503, body: 'nope' });
    expect(await readReceipt(bare as ApiFetcher, BASE_URL, 'id-1')).toEqual({
      kind: 'denial',
      message: 'Receipt failed (503).',
    });
  });

  it('denies an unexpected 2xx body', async () => {
    const fetcher = fetcherOf({ status: 200, body: { id: '' } });
    expect(await readReceipt(fetcher as ApiFetcher, BASE_URL, 'id-1')).toEqual({
      kind: 'denial',
      message: 'Unexpected response. Try again.',
    });
  });

  it('returns network when the transport rejects', async () => {
    const fetcher = jest.fn().mockRejectedValue(new Error('offline'));
    expect(await readReceipt(fetcher as ApiFetcher, BASE_URL, 'id-1')).toEqual({ kind: 'network' });
  });
});

describe('delay', () => {
  it('resolves after the requested wait', async () => {
    jest.useFakeTimers();
    try {
      const pending = delay(1500);
      jest.advanceTimersByTime(1499);
      let settled = false;
      void pending.then(() => {
        settled = true;
      });
      await Promise.resolve();
      expect(settled).toBe(false);
      jest.advanceTimersByTime(1);
      await expect(pending).resolves.toBeUndefined();
    } finally {
      jest.useRealTimers();
    }
  });
});
