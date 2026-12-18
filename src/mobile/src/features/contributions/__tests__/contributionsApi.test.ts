/**
 * T063 Contributions API adapter: one gated call per endpoint, strict parsing
 * of success bodies, denial and transport mapping, and the history query path.
 *
 * Runner: Jest with a stubbed `ApiClient.request`. Strict TS: no `any`.
 */

import {
  CONTRIBUTION_OFFLINE_MESSAGE,
  CONTRIBUTION_ROTATION_MESSAGE,
  createContribution,
  denialMessageOf,
  getContribution,
  getReceipt,
  historyPath,
  initiateBankTransfer,
  listCategories,
  listContributions,
  newIdempotencyKey,
  outcomeMessageOf,
  type ContributionTransport,
} from '../api/contributionsApi';

function transportWith(request: jest.Mock): ContributionTransport {
  return { request } as unknown as ContributionTransport;
}

function contributionBody(): Record<string, unknown> {
  return {
    id: 42,
    categoryId: 7,
    amountMinor: 1250,
    currency: 'NGN',
    status: 'SETTLED',
    channel: 'PAYSTACK_CHECKOUT',
    createdAt: '2026-01-01T00:00:00Z',
  };
}

function receiptBody(): Record<string, unknown> {
  return {
    reference: 'NKS-1',
    amountMinor: 1250,
    currency: 'NGN',
    settledAt: '2026-01-02T00:00:00Z',
    status: 'SETTLED',
    shareText: 'Thank you.',
  };
}

type RequestOptions = { method?: string; headers?: Record<string, string>; body?: string };

const SUBMIT = {
  categoryId: '7',
  amountMinor: 1250,
  currency: 'NGN',
  channel: 'PAYSTACK_CHECKOUT',
  idempotencyKey: 'idem-key-000000000001',
} as const;

describe('listCategories', () => {
  it('parses a bare array and an envelope, dropping malformed rows', async () => {
    const array = transportWith(jest.fn(async () => [{ id: 7, name: 'Tithe' }, { id: 0 }]));
    const envelope = transportWith(jest.fn(async () => ({ data: [{ id: 8, name: 'Offering' }] })));
    expect((await listCategories(array)).kind).toBe('ok');
    const parsed = await listCategories(envelope);
    expect(parsed).toEqual({
      kind: 'ok',
      data: [{ id: '8', name: 'Offering', type: 'GENERAL', active: true }],
    });
  });

  it('denies a malformed body', async () => {
    const transport = transportWith(jest.fn(async () => ({ data: 'nope' })));
    expect(await listCategories(transport)).toEqual({
      kind: 'denied',
      message: 'Unexpected response. Try again.',
    });
  });
});

describe('gated denial mapping', () => {
  it('keeps the coded denial message', async () => {
    const denied = { status: 403, code: 'AUTHZ_FORBIDDEN', message: 'Access denied' };
    const transport = transportWith(jest.fn().mockRejectedValueOnce(denied));
    expect(await listCategories(transport)).toEqual({
      kind: 'denied',
      message: 'Access denied (AUTHZ_FORBIDDEN)',
    });
  });

  it('maps a thrown Error to offline', async () => {
    const transport = transportWith(jest.fn().mockRejectedValueOnce(new Error('socket closed')));
    expect(await listCategories(transport)).toEqual({ kind: 'offline' });
  });

  it('denies an undefined body (rotation redirect) without a network call', async () => {
    const transport = transportWith(jest.fn(async () => undefined));
    expect(await listCategories(transport)).toEqual({
      kind: 'denied',
      message: CONTRIBUTION_ROTATION_MESSAGE,
    });
  });
});

describe('createContribution', () => {
  it('posts the contract body and parses the intent', async () => {
    const request = jest.fn(async (_path: string, _options?: RequestOptions) => contributionBody());
    const outcome = await createContribution(transportWith(request), SUBMIT);
    expect(outcome.kind).toBe('ok');
    const [path, options] = request.mock.calls[0] as [string, RequestOptions];
    expect(path).toBe('/api/v1/contributions');
    expect(options.method).toBe('POST');
    expect(options.headers).toEqual({
      'Content-Type': 'application/json',
      'Idempotency-Key': SUBMIT.idempotencyKey,
    });
    expect(JSON.parse(options.body ?? '')).toEqual({
      categoryId: 7,
      category_id: 7,
      amountMinor: 1250,
      currency: 'NGN',
      idempotencyKey: SUBMIT.idempotencyKey,
      channel: 'PAYSTACK_CHECKOUT',
    });
  });

  it('keeps a non-numeric category id as a string', async () => {
    const request = jest.fn(async (_path: string, _options?: RequestOptions) => contributionBody());
    await createContribution(transportWith(request), { ...SUBMIT, categoryId: 'tithe-7' });
    expect(JSON.parse(request.mock.calls[0][1]?.body ?? '').categoryId).toBe('tithe-7');
  });

  it('denies a malformed intent body', async () => {
    const transport = transportWith(jest.fn(async () => ({ id: 42 })));
    expect((await createContribution(transport, SUBMIT)).kind).toBe('denied');
  });
});

describe('historyPath', () => {
  it('omits defaults and empty filters', () => {
    expect(historyPath()).toBe('/api/v1/contributions');
    expect(historyPath({ page: 0, size: 20 })).toBe('/api/v1/contributions');
  });

  it('encodes every set filter', () => {
    const path = historyPath({
      categoryId: ' 7 ',
      status: 'SETTLED',
      currency: 'GBP',
      from: '2026-01-01',
      to: '2026-01-31',
    });
    expect(path).toBe(
      '/api/v1/contributions?categoryId=7&status=SETTLED&currency=GBP&from=2026-01-01&to=2026-01-31',
    );
  });

  it('keeps a non-default page and clamps the size', () => {
    expect(historyPath({ page: 2, size: 10 })).toBe('/api/v1/contributions?page=2&size=10');
    expect(historyPath({ size: 500 })).toBe('/api/v1/contributions?size=50');
    expect(historyPath({ size: 0 })).toBe('/api/v1/contributions?size=1');
    expect(historyPath({ page: -1, size: 1.5 })).toBe('/api/v1/contributions');
  });
});

describe('listContributions', () => {
  it('reads the page through the history path', async () => {
    const request = jest.fn(async (_path: string, _options?: RequestOptions) => ({
      items: [contributionBody()],
      page: 1,
      size: 10,
      totalItems: 1,
      totals: { NGN: 1250 },
    }));
    const outcome = await listContributions(transportWith(request), { status: 'SETTLED', page: 1, size: 10 });
    expect(request.mock.calls[0][0]).toBe(
      '/api/v1/contributions?status=SETTLED&page=1&size=10',
    );
    expect(outcome.kind === 'ok' && outcome.data.items).toHaveLength(1);
  });
});

describe('single member resources', () => {
  it('reads one contribution and one receipt by encoded id', async () => {
    const request = jest
      .fn()
      .mockResolvedValueOnce(contributionBody())
      .mockResolvedValueOnce(receiptBody());
    const transport = transportWith(request);
    expect((await getContribution(transport, '4/2')).kind).toBe('ok');
    expect((await getReceipt(transport, '42')).kind).toBe('ok');
    expect(request.mock.calls[0][0]).toBe('/api/v1/contributions/4%2F2');
    expect(request.mock.calls[1][0]).toBe('/api/v1/contributions/42/receipt');
  });

  it('denies a receipt that is not settled-shaped', async () => {
    const transport = transportWith(jest.fn(async () => ({ ...receiptBody(), status: 'PENDING' })));
    expect((await getReceipt(transport, '42')).kind).toBe('denied');
  });
});

describe('initiateBankTransfer', () => {
  it('posts the contribution id and parses the account', async () => {
    const request = jest.fn(async (_path: string, _options?: RequestOptions) => ({
      bankName: 'Bank',
      accountNumber: '0123',
      accountName: 'NKST',
    }));
    const outcome = await initiateBankTransfer(transportWith(request), '42');
    expect(JSON.parse(request.mock.calls[0][1]?.body ?? '')).toEqual({ contributionId: 42 });
    expect(request.mock.calls[0][1]?.headers?.['Idempotency-Key']).toBe('transfer-42');
    expect(outcome).toEqual({
      kind: 'ok',
      data: { bankName: 'Bank', accountNumber: '0123', accountName: 'NKST', expiresAt: null },
    });
  });

  it('denies a malformed account body', async () => {
    const transport = transportWith(jest.fn(async () => ({ bankName: 'Bank' })));
    expect((await initiateBankTransfer(transport, '42')).kind).toBe('denied');
  });
});

describe('shared message helpers', () => {
  it('maps denial bodies to readable text', () => {
    expect(denialMessageOf(null)).toBe('Request failed. Try again.');
    expect(denialMessageOf({ message: 'Denied' })).toBe('Denied');
    expect(denialMessageOf({ code: 'X' })).toBe('Request failed. (X)');
    expect(denialMessageOf({ message: 'Denied', code: 'X', correlationId: 'c1' })).toBe(
      'Denied (X, c1)',
    );
  });

  it('maps non-success outcomes to display text', () => {
    expect(outcomeMessageOf({ kind: 'offline' })).toBe(CONTRIBUTION_OFFLINE_MESSAGE);
    expect(outcomeMessageOf({ kind: 'denied', message: 'No' })).toBe('No');
  });
});

describe('newIdempotencyKey', () => {
  it('returns a contract-length key that differs per call', () => {
    const first = newIdempotencyKey();
    const second = newIdempotencyKey();
    expect(first.length).toBeGreaterThanOrEqual(16);
    expect(first.length).toBeLessThanOrEqual(64);
    expect(first).not.toBe(second);
  });

  it('falls back when no usable crypto uuid exists', () => {
    const uuid = jest.spyOn(globalThis.crypto, 'randomUUID');
    uuid.mockReturnValueOnce('short' as never).mockReturnValueOnce(undefined as never);
    const first = newIdempotencyKey();
    const second = newIdempotencyKey();
    expect(first.startsWith('contrib-')).toBe(true);
    expect(second.startsWith('contrib-')).toBe(true);
    expect(first).not.toBe(second);
    uuid.mockRestore();
  });
});
