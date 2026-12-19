/**
 * Direct unit tests for `contributionSubmitPoll` (validation, receipt
 * opening, poll ends). The hook suite covers the same paths end to end;
 * these pin the extraction. Runner: Jest. Strict TS: no `any`.
 */

import type { PostOutcome } from '../../features/contributions/api/contributionSubmitApi';
import type { ContributionRequest, ContributionSubmitInput } from '../../features/contributions/api/contributionSubmitState';
import { openedReceiptOf, pollReceipt, submitInputError } from '../../features/contributions/hooks/contributionSubmitPoll';

const INPUT: ContributionSubmitInput = { categoryId: 'cat-1', amountMinor: 500, currency: 'NGN' };

function requestOf(outcomes: unknown[]): ContributionRequest {
  const queue = [...outcomes];
  const request = jest.fn(async () => {
    const next = queue.length > 1 ? queue.shift() : queue[0];
    if (next instanceof Error) throw next;
    return next;
  });
  return { request } as unknown as ContributionRequest;
}

function settled(): Record<string, unknown> {
  return { id: 'c-1', category_id: 'cat-1', amountMinor: 500, currency: 'NGN', status: 'settled' };
}

describe('submitInputError', () => {
  it('accepts a submittable attempt', () => {
    expect(submitInputError(INPUT)).toBeNull();
  });

  it('rejects bad currency, bad amounts, and a missing category', () => {
    expect(submitInputError({ ...INPUT, currency: 'GBP' })).toBe('Unsupported currency GBP. Use NGN or USD.');
    expect(submitInputError({ ...INPUT, amountMinor: 0 })).toBe('Enter a positive amount.');
    expect(submitInputError({ ...INPUT, categoryId: '' })).toBe('Choose a category.');
  });
});

describe('openedReceiptOf', () => {
  it('passes a posted receipt through', () => {
    const receiptBody = { ...settled(), churchId: 'church-a' };
    const posted = { kind: 'receipt', receipt: receiptBody } as unknown as Extract<
      PostOutcome,
      { kind: 'receipt' }
    >;
    expect(openedReceiptOf(posted, INPUT)).toBe(posted.receipt);
  });

  it('synthesizes a pending receipt with null display-only scope', () => {
    const posted: Extract<PostOutcome, { kind: 'receipt' | 'transfer' }> = {
      kind: 'transfer',
      transfer: {
        contributionId: 'c-t', accountNumber: '01', bankName: 'B', amountMinor: 500, currency: 'NGN', reference: 'r', expiresAt: null,
      },
    };
    expect(openedReceiptOf(posted, INPUT)).toEqual({
      id: 'c-t', churchId: null, categoryId: 'cat-1', amountMinor: 500, currency: 'NGN', status: 'pending', gatewayReference: 'r',
    });
  });
});

describe('pollReceipt', () => {
  it('settles and reports each receipt read', async () => {
    const seen: string[] = [];
    const outcome = await pollReceipt(requestOf([settled()]), 'c-1', 3, 1, () => false, (receipt) => {
      seen.push(receipt.status);
    });
    expect(outcome).toEqual({ kind: 'settled', receipt: expect.objectContaining({ status: 'settled' }) });
    expect(seen).toEqual(['settled']);
  });

  it('breaks immediately on a coded denial with no timeout', async () => {
    const denying = { request: jest.fn(async () => {
      throw { message: 'Gone', code: 'GONE' };
    }) } as unknown as ContributionRequest;
    const outcome = await pollReceipt(denying, 'c-1', 3, 1, () => false, jest.fn());
    expect(outcome).toEqual({ kind: 'terminal', message: 'Gone (GONE)' });
    expect(denying.request).toHaveBeenCalledTimes(1);
  });

  it('retries network faults and times out offline', async () => {
    const outcome = await pollReceipt(requestOf([new Error('down')]), 'c-1', 2, 1, () => false, jest.fn());
    expect(outcome).toEqual({ kind: 'timeout', offline: true });
  });
});

describe('pollReceipt: terminal and cancel', () => {
  it('maps terminal payment statuses to their message', async () => {
    const outcome = await pollReceipt(
      requestOf([{ ...settled(), status: 'failed' }]),
      'c-1',
      2,
      1,
      () => false,
      jest.fn(),
    );
    expect(outcome).toEqual({ kind: 'terminal', message: 'Payment failed. Try again with a new attempt.' });
  });

  it('stops when cancelled without further reads', async () => {
    const client = requestOf([settled()]);
    const outcome = await pollReceipt(client, 'c-1', 3, 1, () => true, jest.fn());
    expect(outcome).toEqual({ kind: 'cancelled' });
  });
});
