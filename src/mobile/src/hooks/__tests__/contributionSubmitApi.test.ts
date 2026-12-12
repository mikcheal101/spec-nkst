/**
 * contributionSubmitApi tests: paths, category parsing, virtual-account
 * parsing, POST outcomes (receipt/transfer/denial/network), receipt reads.
 *
 * Transport is the gated `ApiClient.request` (shell-owned session: the client
 * adds `Authorization: Bearer <session-token>` itself, so paths stay
 * relative and no token ever appears in a URL). Strict TS: no `any`.
 */

import type { ContributionRequest } from '../contributionSubmitState';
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
  it('posts minor units with the idempotency key and no church scope', async () => {
    const request = requestOf(RECEIPT_BODY);
    await postContribution(asRequest(request), CONTRIBUTION_SUBMIT_PATH, 'key-1', INPUT);
    expect(request).toHaveBeenCalledWith(CONTRIBUTION_SUBMIT_PATH, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Idempotency-Key': 'key-1' },
      body: JSON.stringify({ category_id: 'category-1', amountMinor: 125000, currency: 'NGN' }),
    });
  });

  it('never sends church_id: scope derives from the session claims', async () => {
    const request = requestOf(RECEIPT_BODY);
    const outcome = await postContribution(asRequest(request), CONTRIBUTION_SUBMIT_PATH, 'key-2', INPUT);
    const sent = JSON.parse(String(request.mock.calls[0][1].body)) as Record<string, unknown>;
    expect(sent).not.toHaveProperty('church_id');
    expect(sent).not.toHaveProperty('churchId');
    expect(outcome.kind).toBe('receipt');
  });

  it('never places token material in the submit path', async () => {
    const request = requestOf(RECEIPT_BODY);
    await postContribution(asRequest(request), CONTRIBUTION_SUBMIT_PATH, 'key-3', INPUT);
    const path = String(request.mock.calls[0][0]);
    expect(path).not.toMatch(/token|bearer|accessToken|session/i);
  });

  it('returns the receipt for a 2xx receipt body', async () => {
    const request = requestOf(RECEIPT_BODY);
    const outcome = await postContribution(asRequest(request), CONTRIBUTION_SUBMIT_PATH, 'k', INPUT);
    expect(outcome.kind === 'receipt' && outcome.receipt.id).toBe('contribution-1');
  });

  it('returns the transfer on the bank-transfer path', async () => {
    const request = requestOf(TRANSFER_BODY);
    const outcome = await postContribution(asRequest(request), CONTRIBUTION_BANK_TRANSFER_PATH, 'k', INPUT);
    expect(outcome.kind === 'transfer' && outcome.transfer.bankName).toBe('Example Bank');
  });

  it('denies a thrown coded error with the server message', async () => {
    const request = throwingRequestOf({ message: 'Amount too low', code: 'VALIDATION', correlationId: 'corr-1' });
    const outcome = await postContribution(asRequest(request), CONTRIBUTION_SUBMIT_PATH, 'k', INPUT);
    expect(outcome).toEqual({ kind: 'denial', message: 'Amount too low (VALIDATION, corr-1)' });
  });

  it('falls back to a status message when the thrown body has no message', async () => {
    const bare = throwingRequestOf(null);
    expect(await postContribution(asRequest(bare), CONTRIBUTION_SUBMIT_PATH, 'k', INPUT)).toEqual({
      kind: 'denial',
      message: 'Contribution failed. Try again.',
    });
    const coded = throwingRequestOf({ status: 500 });
    expect(await postContribution(asRequest(coded), CONTRIBUTION_SUBMIT_PATH, 'k', INPUT)).toEqual({
      kind: 'denial',
      message: 'Contribution failed (500).',
    });
  });

  it('denies the rotation redirect without a network call', async () => {
    const request = requestOf(undefined);
    expect(await postContribution(asRequest(request), CONTRIBUTION_SUBMIT_PATH, 'k', INPUT)).toEqual({
      kind: 'denial',
      message: 'Password rotation is required before continuing. Complete rotation to proceed.',
    });
  });

  it('denies an unexpected 2xx body on both paths', async () => {
    const transferOnCheckout = requestOf(TRANSFER_BODY);
    expect(await postContribution(asRequest(transferOnCheckout), CONTRIBUTION_SUBMIT_PATH, 'k', INPUT)).toEqual({
      kind: 'denial',
      message: 'Unexpected response. Try again.',
    });
    const badTransfer = requestOf({ ...TRANSFER_BODY, currency: 'GBP' });
    expect(await postContribution(asRequest(badTransfer), CONTRIBUTION_BANK_TRANSFER_PATH, 'k', INPUT)).toEqual({
      kind: 'denial',
      message: 'Unexpected response. Try again.',
    });
  });

  it('returns network when the gated transport rejects with an Error', async () => {
    const request = throwingRequestOf(new Error('offline'));
    expect(await postContribution(asRequest(request), CONTRIBUTION_SUBMIT_PATH, 'k', INPUT)).toEqual({
      kind: 'network',
    });
  });
});

describe('readReceipt', () => {
  it('GETs the encoded relative receipt path and returns the receipt', async () => {
    const request = requestOf(RECEIPT_BODY);
    const outcome = await readReceipt(asRequest(request), 'a/b');
    expect(request).toHaveBeenCalledWith(`${CONTRIBUTION_RECEIPT_PREFIX}a%2Fb`, { method: 'GET' });
    expect(outcome.kind).toBe('receipt');
  });

  it('never places token material in the receipt path', async () => {
    const request = requestOf(RECEIPT_BODY);
    await readReceipt(asRequest(request), 'id-9');
    const path = String(request.mock.calls[0][0]);
    expect(path).not.toMatch(/token|bearer|accessToken|session/i);
  });

  it('denies a thrown coded error with the server message', async () => {
    const request = throwingRequestOf({ message: 'Not found', code: 'NOT_FOUND' });
    expect(await readReceipt(asRequest(request), 'id-1')).toEqual({
      kind: 'denial',
      message: 'Not found (NOT_FOUND)',
    });
    const bare = throwingRequestOf('nope');
    expect(await readReceipt(asRequest(bare), 'id-1')).toEqual({
      kind: 'denial',
      message: 'Receipt failed. Try again.',
    });
  });

  it('denies an unexpected 2xx body', async () => {
    const request = requestOf({ id: '' });
    expect(await readReceipt(asRequest(request), 'id-1')).toEqual({
      kind: 'denial',
      message: 'Unexpected response. Try again.',
    });
  });

  it('returns network when the gated transport rejects with an Error', async () => {
    const request = throwingRequestOf(new Error('offline'));
    expect(await readReceipt(asRequest(request), 'id-1')).toEqual({ kind: 'network' });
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
