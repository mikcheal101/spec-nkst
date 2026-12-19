/**
 * contributionSubmitApi POST/GET outcome tests (028-platform-stabilization
 * T009: split from contributionSubmitApi.test.ts to keep every file under
 * 300 lines and every function under 35): POST outcomes
 * (receipt/transfer/denial/network), receipt reads, and the delay helper.
 *
 * Transport is the gated `ApiClient.request` (shell-owned session: the client
 * adds `Authorization: Bearer <session-token>` itself, so paths stay
 * relative and no token ever appears in a URL). Strict TS: no `any`.
 */

import type { ContributionRequest } from '../../features/contributions/api/contributionSubmitState';
import type { ContributionSubmitInput } from '../../features/contributions/api/contributionSubmitState';
import {
  CONTRIBUTION_BANK_TRANSFER_PATH,
  CONTRIBUTION_RECEIPT_PREFIX,
  CONTRIBUTION_SUBMIT_PATH,
  delay,
  postContribution,
  readReceipt,
} from '../../features/contributions/api/contributionSubmitApi';

const INPUT: ContributionSubmitInput = { categoryId: 'category-1', amountMinor: 125000, currency: 'NGN' };
const RECEIPT_BODY = { id: 'contribution-1', category_id: 'category-1', amountMinor: 125000, currency: 'NGN', status: 'pending' };
/** Canonical DVA presentation: the contribution row plus the issued account. */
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

describe('postContribution: payload safety', () => {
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
});

describe('postContribution: outcomes', () => {
  it('returns the receipt for a 2xx receipt body', async () => {
    const request = requestOf(RECEIPT_BODY);
    const outcome = await postContribution(asRequest(request), CONTRIBUTION_SUBMIT_PATH, 'k', INPUT);
    expect(outcome.kind === 'receipt' && outcome.receipt.id).toBe('contribution-1');
  });

  it('returns the transfer (never a receipt) for the canonical DVA body', async () => {
    const request = requestOf(TRANSFER_BODY);
    const outcome = await postContribution(asRequest(request), CONTRIBUTION_BANK_TRANSFER_PATH, 'k', INPUT);
    expect(outcome.kind).toBe('transfer');
    expect(outcome.kind === 'transfer' && outcome.transfer.bankName).toBe('Example Bank');
    expect(outcome.kind === 'transfer' && outcome.transfer.accountNumber).toBe('0123456789');
  });

  it('denies a thrown coded error with the server message', async () => {
    const request = throwingRequestOf({ message: 'Amount too low', code: 'VALIDATION', correlationId: 'corr-1' });
    const outcome = await postContribution(asRequest(request), CONTRIBUTION_SUBMIT_PATH, 'k', INPUT);
    expect(outcome).toEqual({ kind: 'denial', message: 'Amount too low (VALIDATION, corr-1)' });
  });
});

describe('postContribution: fallbacks', () => {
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
});

describe('postContribution: rotation and unexpected bodies', () => {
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
    const badTransfer = requestOf({
      ...TRANSFER_BODY,
      account: { ...TRANSFER_BODY.account, currency: 'GBP' },
    });
    expect(await postContribution(asRequest(badTransfer), CONTRIBUTION_BANK_TRANSFER_PATH, 'k', INPUT)).toEqual({
      kind: 'denial',
      message: 'Unexpected response. Try again.',
    });
  });
});

describe('postContribution: network', () => {
  it('returns network when the gated transport rejects with an Error', async () => {
    const request = throwingRequestOf(new Error('offline'));
    expect(await postContribution(asRequest(request), CONTRIBUTION_SUBMIT_PATH, 'k', INPUT)).toEqual({
      kind: 'network',
    });
  });
});

describe('readReceipt: paths and denials', () => {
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
});

describe('readReceipt: unexpected bodies', () => {
  it('denies an unexpected 2xx body', async () => {
    const request = requestOf({ id: '' });
    expect(await readReceipt(asRequest(request), 'id-1')).toEqual({
      kind: 'denial',
      message: 'Unexpected response. Try again.',
    });
  });

  it('denies the bank-transfer presentation instead of reading it as a receipt', async () => {
    const request = requestOf(TRANSFER_BODY);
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
